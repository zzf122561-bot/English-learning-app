"""Studio-only real Kokoro integration. Writes only this module's .local/runtime-<id>."""
from __future__ import annotations

import argparse
import json
import subprocess
import sys
import time
import uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from studio.contracts import dumps
from studio.package import export_package, validate_package, wav_frames
from studio.processes import command, hidden_kwargs
from studio.settings import generation_config
from studio.storage import Library

SYNTHETIC = Path("D:/Codex_Project/Codex_EnglishApp/short-story-generator/fixtures/story-docx-v1/20261014/（A0001-A0004）20261014.docx")
LONG = Path("D:/Codex_Project/Codex_EnglishApp/short-story-generator/（A0001-A1412）20260822.docx")


def invoke_worker(library, log, timeout=300):
    with log.open("ab") as out:
        result = subprocess.run(command("--data-dir", str(library.root), "--worker", "--once"),
                                stdin=subprocess.DEVNULL, stdout=out, stderr=out, timeout=timeout, **hidden_kwargs())
    if result.returncode:
        raise RuntimeError(f"worker exit={result.returncode}; see {log}")
    failed = [j for j in library.jobs() if j["state"] == "failed"]
    if failed:
        raise RuntimeError(failed[0]["error"])


def run(root: Path):
    root.mkdir(parents=True, exist_ok=True)
    short = Library(root / "short")
    identity, _ = short.import_docx(SYNTHETIC)
    config = generation_config({})
    job = short.enqueue(identity, config)
    started = time.monotonic()
    invoke_worker(short, root / "short-worker.log")
    first_seconds = round(time.monotonic() - started, 3)
    assert all(t["state"] == "completed" for t in short.task_rows(job))
    manifest = export_package(short, identity, root / "synthetic.saber.zip")
    assert validate_package(root / "synthetic.saber.zip", root / "validation") == manifest
    print(dumps(dict(event="short_package_complete", paragraphs=len(manifest["paragraphs"]), seconds=first_seconds)), flush=True)

    # Kill a real worker after it has atomically committed the first paragraph, with another running.
    resume_job = short.enqueue(identity, config)
    with (root / "interrupted-worker.log").open("ab") as out:
        proc = subprocess.Popen(command("--data-dir", str(short.root), "--worker", "--once"),
                                stdin=subprocess.DEVNULL, stdout=out, stderr=out, **hidden_kwargs())
        deadline = time.monotonic() + 180
        try:
            while time.monotonic() < deadline:
                tasks = short.task_rows(resume_job)
                if tasks[0]["state"] == "completed" and tasks[1]["state"] == "running":
                    proc.terminate()
                    proc.wait(timeout=10)
                    break
                if proc.poll() is not None:
                    raise RuntimeError("worker exited before interruption checkpoint")
                time.sleep(0.1)
            else:
                raise RuntimeError("interruption checkpoint timeout")
        finally:
            if proc.poll() is None:
                proc.kill()
                proc.wait(timeout=10)
    first_audio = short.audio(identity)[0]
    first_bytes = short.path(first_audio["relative_path"]).read_bytes()
    invoke_worker(short, root / "resumed-worker.log")
    after = short.task_rows(resume_job)
    assert after[0]["attempts"] == 1 and after[1]["attempts"] == 2
    assert short.path(short.audio(identity)[0]["relative_path"]).read_bytes() == first_bytes
    export_package(short, identity, root / "synthetic-resumed.saber.zip")
    print(dumps(dict(event="interrupted_worker_recovered", attempts=[t["attempts"] for t in after])), flush=True)

    long_summary = dict(sourceExists=LONG.exists())
    if LONG.exists():
        long_library = Library(root / "long")
        long_id, _ = long_library.import_docx(LONG)
        document = long_library.document(long_id)
        index = max(range(len(document["paragraphs"])), key=lambda i: len(document["paragraphs"][i]["english"]))
        long_library.enqueue(long_id, config, [index])
        started = time.monotonic()
        invoke_worker(long_library, root / "long-worker.log")
        record = long_library.audio(long_id)[index]
        frames = wav_frames(long_library.path(record["relative_path"]))
        long_summary.update(paragraphsParsed=len(document["paragraphs"]),
                            targetsParsed=sum(len(p["targets"]) for p in document["paragraphs"]),
                            generatedParagraphIndex=index, generatedParagraphs=1,
                            largestEnglishChars=len(document["paragraphs"][index]["english"]),
                            audioSeconds=round(frames / 24000, 3),
                            wallSeconds=round(time.monotonic() - started, 3),
                            fullLongAudioVerified=False)
        print(dumps(dict(event="longest_paragraph_completed", **long_summary)), flush=True)
    result = dict(status="PASS", engine="kokoro-0.9.4", networkBlockedInWorker=True,
                  shortParagraphs=2, shortWallSeconds=first_seconds,
                  interruptedResumeAttempts=[t["attempts"] for t in after], long=long_summary,
                  auditoryAcceptance="not_performed", frozenRuntime="not_built_by_feature_agent")
    (root / "RESULT.json").write_text(dumps(result), encoding="utf-8")
    print(dumps(dict(event="complete", evidence=str(root))), flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path, default=ROOT / ".local" / ("runtime-" + uuid.uuid4().hex[:8]))
    args = parser.parse_args()
    output = args.output.resolve()
    if not output.is_relative_to(ROOT / ".local"):
        raise ValueError("evidence must stay in this module's .local")
    run(output)
