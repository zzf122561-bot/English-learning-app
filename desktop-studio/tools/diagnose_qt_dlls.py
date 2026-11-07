"""Read-only PE import/export diagnostic for the authorized frozen Qt candidate."""
from pathlib import Path
import json
import os
import sys

import pefile

ROOT = Path(__file__).resolve().parents[1]
CANDIDATE = Path("D:/Codex_Project/Codex_EnglishApp/_manager/local/studio-build/24eb07e-t1/SaberStudio/_internal")
SOURCE = ROOT / ".local/build-venv/Lib/site-packages"
SYSTEM = Path(os.environ.get("WINDIR", "C:/Windows")) / "System32"
OUT = ROOT / ".local/qt-loading"
OUT.mkdir(parents=True, exist_ok=True)
cache = {}


def pe(path):
    path = str(path)
    if path not in cache:
        # Qt DLLs export more than pefile's default 8192 names. Do not report truncation as a mismatch.
        value = pefile.PE(path, fast_load=True, max_symbol_exports=1000000)
        value.parse_data_directories(directories=[0, 1, 13])
        cache[path] = value
    return cache[path]


def exports(path):
    result = set()
    for x in getattr(getattr(pe(path), "DIRECTORY_ENTRY_EXPORT", None), "symbols", []):
        result.add(x.ordinal)
        if x.name:
            result.add(x.name.decode("ascii", "replace"))
    return result


files = list(CANDIDATE.rglob("*.dll"))
lookup = {}
for path in sorted(files, key=lambda p: (len(p.relative_to(CANDIDATE).parts), str(p))):
    lookup.setdefault(path.name.lower(), path)


def resolve(name):
    return lookup.get(name.lower()) or (SYSTEM / name if (SYSTEM / name).is_file() else None)


report = []
roots = [CANDIDATE / "PySide6" / name for name in
         ("QtWidgets.pyd", "QtGui.pyd", "QtCore.pyd", "pyside6.abi3.dll", "Qt6Widgets.dll", "Qt6Gui.dll", "Qt6Core.dll")]
roots += [CANDIDATE / "shiboken6/shiboken6.abi3.dll"]
for path in roots:
    if not path.is_file():
        report.append(dict(file=str(path), absent=True))
        continue
    item = dict(file=str(path), unresolved=[], missingSymbols=[])
    for entry in getattr(pe(path), "DIRECTORY_ENTRY_IMPORT", []) + getattr(pe(path), "DIRECTORY_ENTRY_DELAY_IMPORT", []):
        name = entry.dll.decode("ascii")
        if name.lower().startswith(("api-ms-", "ext-ms-")):
            continue
        target = resolve(name)
        if target is None:
            item["unresolved"].append(name)
            continue
        available = exports(target)
        missing = [(imp.name.decode("ascii", "replace") if imp.name else imp.ordinal) for imp in entry.imports
                   if (imp.name.decode("ascii", "replace") if imp.name else imp.ordinal) not in available]
        if missing:
            source_options = list(SOURCE.rglob(name))
            item["missingSymbols"].append(dict(dependency=name, selected=str(target), missing=missing,
                                                installedMatches=[str(p) for p in source_options]))
    report.append(item)
(OUT / "pe-imports.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
print(json.dumps([dict(file=Path(r["file"]).name, unresolved=r.get("unresolved", []),
                      missing=[dict(dependency=m["dependency"], count=len(m["missing"]),
                                    examples=m["missing"][:3]) for m in r.get("missingSymbols", [])])
                  for r in report], ensure_ascii=False, indent=2))
