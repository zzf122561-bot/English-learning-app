"""Binding import and PyInstaller resolver checks for the identified ICU collision only."""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from build_support.freezing import isolated_dll_search
from PyInstaller.depend.bindepend import resolve_library_path

OUT = ROOT / ".local/qt-loading"
CANDIDATE = Path("D:/Codex_Project/Codex_EnglishApp/_manager/local/studio-build/24eb07e-t1/SaberStudio/_internal")
INSTALLED = ROOT / ".local/build-venv/Lib/site-packages/PySide6"
for name in ("QtWidgets.pyd", "Qt6Core.dll", "Qt6Gui.dll", "Qt6Widgets.dll"):
    assert hashlib.sha256((CANDIDATE / "PySide6" / name).read_bytes()).digest() == hashlib.sha256((INSTALLED / name).read_bytes()).digest()

CHILD = r'''
import ctypes, json, sys
from pathlib import Path
folder = Path(sys.argv[1])
if sys.argv[2] == 'bad':
    ctypes.WinDLL(str(folder / 'icuuc.dll'), winmode=0x8)
else:
    for name in ('Qt6Core.dll', 'Qt6Gui.dll', 'Qt6Widgets.dll'):
        ctypes.WinDLL(str(folder / name), winmode=0x8)
try:
    from PySide6 import QtWidgets, QtCore
    kernel = ctypes.WinDLL('kernel32', use_last_error=True)
    kernel.GetModuleHandleW.argtypes = [ctypes.c_wchar_p]
    kernel.GetModuleHandleW.restype = ctypes.c_void_p
    kernel.GetModuleFileNameW.argtypes = [ctypes.c_void_p, ctypes.c_wchar_p, ctypes.c_uint32]
    buffer = ctypes.create_unicode_buffer(32768)
    kernel.GetModuleFileNameW(kernel.GetModuleHandleW('Qt6Core.dll'), buffer, len(buffer))
    print(json.dumps(dict(imported=True, qtVersion=QtCore.qVersion(), loadedQtCore=buffer.value)))
except ImportError as exc:
    print(json.dumps(dict(imported=False, error=str(exc))))
'''
env = os.environ.copy()
env["PATH"] = str(Path(os.environ.get("WINDIR", "C:/Windows")) / "System32")
results = {}
for label, flag in (("foreign-icu", "bad"), ("system-icu", "good")):
    proc = subprocess.run([sys.executable, "-c", CHILD, str(OUT / label), flag], capture_output=True,
                          env=env, timeout=30, creationflags=subprocess.CREATE_NO_WINDOW)
    assert proc.returncode == 0, proc.stderr
    results[label] = json.loads(proc.stdout)
assert results["foreign-icu"]["imported"] is False
assert "QtWidgets" in results["foreign-icu"]["error"]
assert results["system-icu"]["imported"] is True
assert Path(results["system-icu"]["loadedQtCore"]).parent == OUT / "system-icu"
resolutions = {}
for name in ("icuuc.dll", "msvcp140.dll", "libcrypto-3.dll"):
    before = resolve_library_path(name)
    with isolated_dll_search():
        after = resolve_library_path(name)
    assert after is not None and "CodexPrimaryRuntime" not in after
    resolutions[name] = dict(before=before, after=after)
assert Path(resolutions["icuuc.dll"]["after"]).parent == Path(os.environ.get("WINDIR", "C:/Windows")) / "System32"
(OUT / "import-and-resolution.json").write_text(json.dumps(dict(imports=results, resolution=resolutions), ensure_ascii=False, indent=2), encoding="utf-8")
print(json.dumps(dict(imports=results, resolution=resolutions), ensure_ascii=False))
