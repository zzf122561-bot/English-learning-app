"""Exercise the locked native pronunciation backend without starting Kokoro or a queue."""
import json
from pathlib import Path
import shutil
import subprocess
import sys

import pytest

pytestmark = pytest.mark.skipif(sys.platform != "win32", reason="Windows espeak-ng path regression")

_CHECK_NATIVE = r"""
import json
import os
from pathlib import Path
import sys
import tempfile

import espeakng_loader
from phonemizer.backend import EspeakBackend
from studio.pronunciation import bundled_espeak

espeakng_loader.get_library_path = lambda: sys.argv[1]
original_get_data_path = espeakng_loader.get_data_path
tempfile.tempdir = sys.argv[2]
expected_cwd = Path.cwd()
os.environ['ESPEAK_DATA_PATH'] = 'unused native override'
os.environ['PHONEMIZER_ESPEAK_DATA_PATH'] = 'unused wrapper override'
with bundled_espeak():
    from misaki.espeak import EspeakFallback
    assert espeakng_loader.get_data_path is original_get_data_path
    fallback = EspeakFallback(british=False)
    fallback_ipa, = fallback.backend.phonemize(['Quetzalcoatlus, giant!'])
    assert ',' in fallback_ipa and '!' in fallback_ipa
    assert 'ˈ' in fallback_ipa and '^' in fallback_ipa
    backend = EspeakBackend('en-us')
    # A second call also exercises a retained backend after initialization.
    backend.phonemize(['A quokka.'])
    ipa = backend.phonemize(['Quokka and xylophone'])
    _, raw = backend._espeak._espeak.info()
    native = raw.decode('utf-8')
    data = Path(native).absolute()
    assert (data / 'phontab').is_file()
    staged = data.is_relative_to(Path(tempfile.tempdir))
assert Path.cwd() == expected_cwd
assert os.environ['ESPEAK_DATA_PATH'] == 'unused native override'
assert os.environ['PHONEMIZER_ESPEAK_DATA_PATH'] == 'unused wrapper override'
assert not staged or not data.parent.exists(), data
print(json.dumps(dict(ipa=ipa, fallback_ipa=fallback_ipa, native=native, staged=staged), ensure_ascii=False))
"""


@pytest.mark.parametrize(("name", "long", "unicode_temp"), [
    ("install with spaces", False, False),
    ("自选位置 with spaces", False, False),
    ("install with spaces", True, False),
    ("自选位置 with spaces", True, False),
    ("自选位置 with spaces", True, True),
], ids=["spaces", "chinese-spaces", "long-ascii", "long-chinese", "long-chinese-with-unicode-temp"])
def test_bundled_espeak_native_initialization(tmp_path, name, long, unicode_temp):
    from espeakng_loader import get_data_path, get_library_path

    folder = tmp_path / name
    if long:
        for i in range(3):
            folder /= f"nested installation folder {i:02d}-" + "x" * 35
    library = folder / "espeak-ng.dll"
    # Simulate files installed via wide Windows APIs even when the OS MAX_PATH policy is off.
    extended = Path("\\\\?\\" + str(folder))
    extended.mkdir(parents=True)
    shutil.copyfile(get_library_path(), extended / library.name)
    shutil.copytree(get_data_path(), extended / "espeak-ng-data")
    assert (len(str(folder / "espeak-ng-data")) > 260) == long
    scratch = tmp_path / ("临时" if unicode_temp else "t")
    scratch.mkdir()
    if long:
        leftover = scratch / "saber-espeak" / "espeak-ng-data"
        leftover.mkdir(parents=True)
        (leftover.parent / ".studio-espeak-staging").touch()
        (leftover / "phontab").write_bytes(b"interrupted copy")
    unrelated = scratch / "unrelated.txt"
    unrelated.write_text("keep", encoding="utf-8")
    result = subprocess.run(
        [sys.executable, "-B", "-X", "utf8", "-c", _CHECK_NATIVE, str(library), str(scratch)],
        cwd=Path(__file__).resolve().parents[1], capture_output=True, encoding="utf-8", timeout=30,
        creationflags=subprocess.CREATE_NO_WINDOW,
    )
    assert result.returncode == 0, result.stderr
    evidence = json.loads(result.stdout)
    assert evidence["ipa"] == ["kwɑːkə ænd zaɪləfoʊn "]
    assert evidence["staged"] == long
    expected_relative = unicode_temp or (not long and not name.isascii())
    assert Path(evidence["native"]).is_absolute() != expected_relative
    assert unrelated.read_text(encoding="utf-8") == "keep"
    (tmp_path / "espeak-path-result.json").write_text(json.dumps(evidence, ensure_ascii=False), encoding="utf-8")


def test_missing_phontab_is_reported_before_native_init(tmp_path, monkeypatch):
    import espeakng_loader
    from studio.contracts import StudioError
    from studio.pronunciation import bundled_espeak

    fake_library = tmp_path / "espeak-ng.dll"
    fake_library.write_bytes(b"not invoked")
    monkeypatch.setattr(espeakng_loader, "get_library_path", lambda: str(fake_library))
    with pytest.raises(StudioError, match="phontab"):
        with bundled_espeak():
            pytest.fail("Invalid resources must stop before loading the native library")


def test_staging_never_reclaims_unowned_directory(tmp_path, monkeypatch):
    import tempfile
    from studio.contracts import StudioError
    from studio.pronunciation import _stage_native_data

    monkeypatch.setattr(tempfile, "tempdir", str(tmp_path))
    staging = tmp_path / "saber-espeak"
    staging.mkdir()
    existing = staging / "user-file.txt"
    existing.write_text("keep", encoding="utf-8")
    with pytest.raises(StudioError, match="专用暂存位置被其他文件占用"):
        with _stage_native_data(tmp_path / "espeak-ng-data"):
            pytest.fail("An unowned directory must not be reused")
    assert existing.read_text(encoding="utf-8") == "keep"
