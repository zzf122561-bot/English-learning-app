# Manager-owned execution: this feature task only prepares the spec.
from pathlib import Path
import hashlib
import importlib.metadata
import sys
from PyInstaller.utils.hooks import collect_all, copy_metadata

root = Path(SPECPATH)
sys.path.insert(0, str(root))
from studio.worker import verify_model
from build_support.freezing import assert_binary_sources, isolated_dll_search, language_tag_data
from build_support.spacy_registry import registry_dependencies

model_source = Path("D:/Codex_Project/Codex_EnglishApp/_manager/local/pc-tts-audition/models/kokoro")
verify_model(model_source)
# The source card is pinned along with the already approved fixed model revision.
if hashlib.sha256((model_source / "MODEL_CARD.md").read_bytes()).hexdigest() != "91dcabced89db6f109b8786642f50402d3ee87450e8189589b6f85520e7f4d78":
    raise RuntimeError("Fixed model license/source card hash mismatch")
datas, binaries, hidden = [], [], []
datas += [(str(model_source / name), "models/kokoro") for name in
          ("config.json", "model.pth", "af_heart.pt", "sources.json", "MODEL_CARD.md")]
datas += [(str(root / "THIRD_PARTY_NOTICES.md"), "licenses")]
datas += language_tag_data()
registry_data, registry_binaries, registry_hidden = registry_dependencies()
datas += registry_data
binaries += registry_binaries
hidden += registry_hidden
for package in ("kokoro", "misaki", "espeakng_loader", "phonemizer", "en_core_web_sm"):
    data, binary, imports = collect_all(package)
    datas += data
    binaries += binary
    hidden += imports
# Preserve each installed dependency's metadata and accompanying license/notice directories.
# build.ps1 uses the isolated locked environment, not the developer read-only .pth environment.
for distribution in sorted({d.metadata["Name"] for d in importlib.metadata.distributions() if d.metadata.get("Name")}):
    datas += copy_metadata(distribution)
hidden += ["docx", "lxml.etree", "lxml._elementpath", "typing_extensions", "sqlite3",
           "PySide6.QtMultimedia", "PySide6.QtNetwork", "reportlab.pdfbase.ttfonts", "openpyxl",
           "spacy.lang.en", "spacy.lang.en.syntax_iterators", "spacy.pipeline.tok2vec"]
# An inherited Codex/Poppler PATH otherwise contributes a conflicting icuuc.dll
# (renamed ICU 78 exports) instead of the Windows ICU shim expected by Qt.
with isolated_dll_search():
    a = Analysis(
        [str(root / "run_studio.py")], pathex=[str(root)], binaries=binaries, datas=datas,
        hiddenimports=hidden, hookspath=[], hooksconfig={}, runtime_hooks=[],
        excludes=["tests", "pytest", "fitz", "PyQt5", "PyQt6", "tkinter"],
        noarchive=False,
    )
assert_binary_sources(a.binaries)
pyz = PYZ(a.pure)
exe = EXE(pyz, a.scripts, [], exclude_binaries=True, name="SaberStudio", debug=False,
          bootloader_ignore_signals=False, strip=False, upx=False, console=False,
          disable_windowed_traceback=False)
coll = COLLECT(exe, a.binaries, a.datas, strip=False, upx=False, name="SaberStudio")
