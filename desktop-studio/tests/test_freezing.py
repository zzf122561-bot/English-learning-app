"""Only the newly exposed frozen dependency boundary and language_tags resource mapping."""
import json
import os
from pathlib import Path
import shutil

import pytest

from build_support.freezing import assert_binary_sources, isolated_dll_search, language_tag_data


def test_analysis_path_excludes_inherited_native_tools_and_restores(monkeypatch):
    original = "C:/unrelated/Poppler;C:/unrelated/libheif"
    monkeypatch.setenv("PATH", original)
    with pytest.raises(RuntimeError, match="synthetic"):
        with isolated_dll_search():
            paths = os.environ["PATH"].casefold()
            assert "poppler" not in paths and "libheif" not in paths
            assert "system32" in paths
            raise RuntimeError("synthetic")
    assert os.environ["PATH"] == original


def test_binary_policy_allows_locked_environment_and_windows(tmp_path):
    build, windows = tmp_path / "build-venv", tmp_path / "Windows"
    rows = [("Qt6Core.dll", str(build / "Lib/site-packages/PySide6/Qt6Core.dll"), "BINARY"),
            ("msvcp140.dll", str(windows / "System32/msvcp140.dll"), "BINARY")]
    assert_binary_sources(rows, allowed=(build, windows))


def test_binary_policy_rejects_foreign_icu_and_similar_prefix(tmp_path):
    build = tmp_path / "build-venv"
    for origin in (tmp_path / "Poppler/icuuc.dll", tmp_path / "build-venv-shadow/icuuc.dll"):
        with pytest.raises(RuntimeError, match="Native dependencies escaped"):
            assert_binary_sources([("icuuc.dll", str(origin), "BINARY")], allowed=(build,))


def test_static_tag_data_is_available_at_exact_frozen_relative_path(tmp_path):
    records = language_tag_data()
    for source, relative in records:
        target = tmp_path / relative / Path(source).name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, target)
    index = tmp_path / "language_tags/data/json/index.json"
    registry = tmp_path / "language_tags/data/json/registry.json"
    assert json.loads(index.read_text(encoding="utf-8"))
    assert json.loads(registry.read_text(encoding="utf-8"))
    assert len(list(index.parent.glob("*.json"))) == 14
