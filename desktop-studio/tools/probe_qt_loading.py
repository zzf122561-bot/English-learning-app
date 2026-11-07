"""Minimal DLL A/B in .local, leaving the manager candidate read-only. No Qt app/worker tests."""
from pathlib import Path
import json
import os
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
SOURCE = Path("D:/Codex_Project/Codex_EnglishApp/_manager/local/studio-build/24eb07e-t1/SaberStudio/_internal")
OUT = ROOT / ".local/qt-loading"
OUT.mkdir(parents=True, exist_ok=True)
CHILD = r'''
import ctypes, json, sys
from pathlib import Path
base = Path(sys.argv[1])
results = []
for name in sys.argv[2:]:
    try:
        ctypes.WinDLL(str(base / name), winmode=0x8)
        results.append(dict(file=name, loaded=True))
    except OSError as exc:
        results.append(dict(file=name, loaded=False, winerror=exc.winerror, message=str(exc)))
print(json.dumps(results))
'''
env = os.environ.copy()
env["PATH"] = str(Path(os.environ.get("WINDIR", "C:/Windows")) / "System32")
results = {}
for contaminated in (True, False):
    label = "foreign-icu" if contaminated else "system-icu"
    folder = OUT / label
    folder.mkdir(exist_ok=True)
    names = ["Qt6Core.dll"] if contaminated else ["Qt6Core.dll", "Qt6Gui.dll", "Qt6Widgets.dll"]
    for name in names:
        shutil.copyfile(SOURCE / "PySide6" / name, folder / name)
    if contaminated:
        for name in ("icuuc.dll", "icudt78.dll"):
            shutil.copyfile(SOURCE / name, folder / name)
    child = subprocess.run([sys.executable, "-c", CHILD, str(folder), *names], env=env,
                           capture_output=True, timeout=30, creationflags=subprocess.CREATE_NO_WINDOW)
    assert child.returncode == 0, child.stderr
    results[label] = json.loads(child.stdout)
assert results["foreign-icu"][0]["loaded"] is False
assert results["foreign-icu"][0]["winerror"] == 127
assert all(r["loaded"] for r in results["system-icu"])
(OUT / "load-ab.json").write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding="utf-8")
print(json.dumps(results, ensure_ascii=False))
