from __future__ import annotations

import os
import sys
from pathlib import Path

from .contracts import StudioError, dumps, loads

MODEL_REVISION = "f3ff3571791e39611d31c381e3a41a3af07b4987"
DEFAULT_MODEL = "D:/Codex_Project/Codex_EnglishApp/_manager/local/pc-tts-audition/models/kokoro"
SKILL_SCRIPT = Path("D:/CodexData/skills/english-vocabulary-story/scripts/vocab_story.py")
VOCAB_DB = Path("D:/CodexData/skills-data/english-vocabulary-story/vocabulary.sqlite3")
DEFAULT_INTERVALS = [1, 2, 4, 7, 15, 30]
MODEL_HASHES = {
    "config.json": "5abb01e2403b072bf03d04fde160443e209d7a0dad49a423be15196b9b43c17f",
    "model.pth": "496dba118d1a58f5f3db2efc88dbdc216e0483fc89fe6e47ee1f2c53f18ad1e4",
    "af_heart.pt": "0ab5709b8ffab19bfd849cd11d98f75b60af7733253ad0d67b12382a102cb4ff",
}


def default_data_dir() -> Path:
    return Path(os.environ.get("LOCALAPPDATA", str(Path.home() / ".local/share"))) / "saber" / "Studio"


def default_model_path() -> Path:
    """Frozen resources move with the onedir distribution; developer resources remain read-only."""
    if getattr(sys, "frozen", False):
        resource_root = Path(getattr(sys, "_MEIPASS", Path(sys.executable).parent))
        return resource_root / "models" / "kokoro"
    override = os.environ.get("SABER_KOKORO_DIR", "").strip()
    return Path(override).expanduser().resolve() if override else Path(DEFAULT_MODEL)


def generation_config(settings: dict) -> dict:
    config = {
        "engine": "kokoro", "modelRevision": MODEL_REVISION,
        "voice": "af_heart", "speed": float(settings.get("speed", 1.0)),
        "cpuThreads": int(settings.get("cpuThreads", 2)),
        "modelPath": str(Path(settings.get("modelPath", default_model_path())).resolve()),
    }
    validate_generation(config)
    return config


def validate_generation(config: dict):
    if config.get("engine") != "kokoro" or config.get("modelRevision") != MODEL_REVISION or config.get("voice") != "af_heart":
        raise StudioError("0.1.0 仅支持固定 Kokoro 0.9.4 / Heart 模型")
    speed, threads = config.get("speed"), config.get("cpuThreads")
    if isinstance(speed, bool) or not isinstance(speed, (int, float)) or not 0.5 <= speed <= 2:
        raise StudioError("生成语速必须在 0.5–2.0 之间")
    if type(threads) is not int or not 1 <= threads <= 8:
        raise StudioError("CPU 线程必须在 1–8 之间")


def intervals(values) -> list[int]:
    if not isinstance(values, list) or not 1 <= len(values) <= 20 or any(type(v) is not int or not 1 <= v <= 3650 for v in values):
        raise StudioError("复习间隔需要 1–20 个正整数天数，单项不超过 3650")
    if values != sorted(set(values)):
        raise StudioError("复习间隔必须从小到大且不重复")
    return values


def load_settings(root: Path) -> dict:
    path = root / "settings.json"
    value = loads(path.read_bytes()) if path.exists() else {}
    if not isinstance(value, dict):
        raise StudioError("设置文件必须为 JSON 对象")
    result = {"modelPath": str(default_model_path()), "speed": 1.0, "cpuThreads": 2,
              "intervals": DEFAULT_INTERVALS, **value}
    generation_config(result)
    intervals(result["intervals"])
    return result


def save_settings(root: Path, value: dict):
    generation_config(value)
    intervals(value["intervals"])
    root.mkdir(parents=True, exist_ok=True)
    temp = root / "settings.json.part"
    temp.write_text(dumps(value), encoding="utf-8")
    os.replace(temp, root / "settings.json")
