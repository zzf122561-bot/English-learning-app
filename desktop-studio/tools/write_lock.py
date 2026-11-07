"""Combine the explicitly authorized audition dependency lock with this venv's added GUI/QA packages."""
import re
from pathlib import Path

root = Path(__file__).resolve().parents[1]
base = Path("D:/Codex_Project/Codex_EnglishApp/_manager/probes/pc-tts/kokoro-requirements.txt")
extra = root / ".local/dependencies-freeze.txt"
pins = {}
for path in (base, extra):
    for line in path.read_text(encoding="utf-8-sig").splitlines():
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        name = re.split(r"==| @ ", line)[0].lower().replace("_", "-")
        if name in pins and pins[name] != line:
            raise ValueError(f"Dependency version conflict: {name}")
        pins[name] = line
(root / "requirements.lock").write_text(
    "# Kokoro audition lock + Studio GUI/export/QA dependencies. Windows x64 / Python 3.12.\n"
    "\n".join(pins[name] for name in sorted(pins)) + "\n", encoding="utf-8")
print(f"Locked {len(pins)} distributions")
