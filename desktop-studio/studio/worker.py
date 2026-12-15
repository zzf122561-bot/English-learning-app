"""Single persistent background process. A crash cannot promote partial audio."""
from __future__ import annotations

from contextlib import ExitStack
import json
import os
import socket
import sys
import tempfile
import time
import uuid
from pathlib import Path

from .contracts import StudioError, dumps
from .package import file_sha, wav_frames
from .processes import ParentWatch, ProcessLock
from .pronunciation import bundled_espeak
from .settings import MODEL_HASHES, MODEL_REVISION, validate_generation
from .storage import Library

_interop_initialized = False


def verify_model(folder: Path):
    manifest_path = folder / "sources.json"
    if not manifest_path.is_file():
        raise StudioError(f"找不到本地模型清单：{manifest_path}；请在设置中选择已验收模型目录")
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    for name, expected in MODEL_HASHES.items():
        row = next((r for r in manifest if r.get("file") == name), None)
        path = folder / name
        if (not row or row.get("revision") != MODEL_REVISION or row.get("sha256") != expected
                or not path.is_file() or file_sha(path) != expected):
            raise StudioError(f"固定模型校验失败：{name}；未加载、未联网下载")


def offline(root: Path):
    tmp = root / "tmp"
    tmp.mkdir(parents=True, exist_ok=True)
    tempfile.tempdir = str(tmp)
    for name in ("TEMP", "TMP", "TMPDIR"):
        os.environ[name] = str(tmp)
    os.environ.update(HF_HOME=str(root / "hf-cache"), HF_HUB_OFFLINE="1",
                      HF_HUB_DISABLE_IMPLICIT_TOKEN="1", TRANSFORMERS_OFFLINE="1")

    def deny(*a, **kw):
        raise RuntimeError("离线生成进程禁止网络连接")

    socket.socket.connect = deny
    socket.create_connection = deny


class KokoroEngine:
    def __init__(self, config: dict, resources: ExitStack):
        global _interop_initialized
        validate_generation(config)
        folder = Path(config["modelPath"])
        verify_model(folder)
        import importlib.metadata
        if importlib.metadata.version("kokoro") != "0.9.4":
            raise StudioError("Kokoro 运行库版本不是已固定的 0.9.4")
        import torch
        resources.enter_context(bundled_espeak())
        from kokoro import KModel, KPipeline
        from loguru import logger
        torch.set_num_threads(config["cpuThreads"])
        if not _interop_initialized:
            torch.set_num_interop_threads(1)
            _interop_initialized = True
        model = KModel(repo_id="hexgrad/Kokoro-82M", config=str(folder / "config.json"),
                       model=str(folder / "model.pth")).to("cpu").eval()
        # Kokoro disables its logger and catches fallback construction errors.
        # Preserve its original diagnostic on stderr during startup.
        logger.enable("kokoro.pipeline")
        try:
            self.pipeline = KPipeline(lang_code="a", repo_id="hexgrad/Kokoro-82M", model=model, device="cpu")
        finally:
            logger.disable("kokoro.pipeline")
        if self.pipeline.g2p.fallback is None:
            raise StudioError("缺少 espeak-ng 生僻词发音回退；拒绝静默漏词")
        self.voice = torch.load(folder / "af_heart.pt", map_location="cpu", weights_only=True)

    def synthesize(self, text: str, config: dict, path: Path):
        import numpy as np
        import soundfile as sf
        import torch
        torch.set_num_threads(config["cpuThreads"])
        torch.manual_seed(42)
        with torch.inference_mode():
            chunks = list(self.pipeline(text, voice=self.voice, speed=config["speed"], split_pattern=r"\n+"))
        if not chunks or any(p.audio is None for p in chunks):
            raise StudioError("Kokoro 没有完整返回段落音频")
        audio = np.concatenate([p.audio.detach().cpu().numpy() for p in chunks]).astype(np.float32).reshape(-1)
        if (not audio.size or not np.isfinite(audio).all() or float(np.abs(audio).max()) < 1e-4
                or float(np.sqrt(np.mean(audio**2))) < 1e-5):
            raise StudioError("Kokoro 返回空白、非有限或近静音音频")
        sf.write(str(path), audio, 24000, subtype="PCM_16", format="WAV")


def process_one(library: Library, task: dict, engine):
    relative = f'audio/{task["article_id"]}/{task["paragraph_index"]:06d}-{uuid.uuid4().hex}.wav'
    path = library.path(relative)
    path.parent.mkdir(parents=True, exist_ok=True)
    temp = path.with_suffix(".wav.part")
    published = False
    try:
        engine.synthesize(task["spoken_text"], task["config"], temp)
        frames = wav_frames(temp)
        with temp.open("r+b") as f:
            os.fsync(f.fileno())
        os.replace(temp, path)
        library.publish(task, relative, frames)
        published = True
    except Exception as exc:
        library.fail(task, str(exc))
        raise
    finally:
        temp.unlink(missing_ok=True)
        if not published:
            path.unlink(missing_ok=True)


def run_worker(root: Path, once=False, parent_pid=None) -> int:
    library = Library(root)
    offline(library.root)
    engine, model_path = None, None
    with ProcessLock(library.root / "worker.lock"), ExitStack() as resources:
        library.recover()
        library.collect_audio()
        parent = ParentWatch(parent_pid)
        idle_delay = 0.3
        while True:
            if not parent.alive():
                parent.close()
                return 0
            task = library.claim()
            if not task:
                if once:
                    return 0
                time.sleep(idle_delay)
                idle_delay = min(idle_delay * 2, 2.4)
                continue
            idle_delay = 0.3
            started = time.perf_counter()
            try:
                if engine is None or model_path != task["config"]["modelPath"]:
                    # A model path change requires a fresh process (interop threads may be set once).
                    if engine is not None:
                        library.recover()
                        return 75
                    with ExitStack() as loading:
                        engine = KokoroEngine(task["config"], loading)
                        resources.callback(loading.pop_all().close)
                    model_path = task["config"]["modelPath"]
                process_one(library, task, engine)
                print(dumps(dict(event="paragraph_completed", jobId=task["job_id"],
                                 index=task["paragraph_index"], seconds=round(time.perf_counter() - started, 3))), flush=True)
            except Exception as exc:
                library.fail(task, str(exc))
                print(dumps(dict(event="paragraph_failed", jobId=task["job_id"],
                                 index=task["paragraph_index"], error=str(exc))), flush=True)
                # Failed tasks wait for explicit retry. Other queued jobs can continue.
            if once and not library.has_work():
                return 0
