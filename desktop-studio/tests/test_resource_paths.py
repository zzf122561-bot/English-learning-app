"""Only the manager-authorized frozen resource path delta; no engine/GUI re-runs."""
import sys
from pathlib import Path

from studio.contracts import dumps
from studio.settings import DEFAULT_MODEL, default_model_path, generation_config, load_settings


def test_developer_default_remains_authorized_model(monkeypatch, tmp_path):
    monkeypatch.delenv("SABER_KOKORO_DIR", raising=False)
    monkeypatch.delattr(sys, "frozen", raising=False)
    assert default_model_path() == Path(DEFAULT_MODEL)
    assert generation_config({})["modelPath"] == str(Path(DEFAULT_MODEL).resolve())
    assert Path(load_settings(tmp_path)["modelPath"]) == Path(DEFAULT_MODEL)


def test_frozen_default_moves_with_resource_directory(monkeypatch, tmp_path):
    monkeypatch.setenv("SABER_KOKORO_DIR", str(tmp_path / "developer"))
    monkeypatch.setattr(sys, "frozen", True, raising=False)
    resources = tmp_path / "moved-distribution" / "_internal"
    monkeypatch.setattr(sys, "_MEIPASS", str(resources), raising=False)
    expected = resources / "models" / "kokoro"
    assert default_model_path() == expected
    assert generation_config({})["modelPath"] == str(expected.resolve())
    assert Path(load_settings(tmp_path)["modelPath"]) == expected


def test_developer_model_override(monkeypatch, tmp_path):
    monkeypatch.delattr(sys, "frozen", raising=False)
    model = tmp_path / "离线 资源"
    monkeypatch.setenv("SABER_KOKORO_DIR", str(model))
    assert default_model_path() == model
    assert generation_config({})["modelPath"] == str(model)
    monkeypatch.setenv("SABER_KOKORO_DIR", "  ")
    assert default_model_path() == Path(DEFAULT_MODEL)


def test_user_override_and_existing_job_snapshot_are_preserved(monkeypatch, tmp_path):
    original_snapshot = generation_config({"modelPath": str(tmp_path / "old-job-resources")})
    original_bytes = dumps(original_snapshot)
    custom = tmp_path / "user-selected-model"
    (tmp_path / "settings.json").write_text(dumps(dict(modelPath=str(custom))), encoding="utf-8")
    monkeypatch.setattr(sys, "frozen", True, raising=False)
    monkeypatch.setattr(sys, "_MEIPASS", str(tmp_path / "new-distribution"), raising=False)
    assert generation_config(load_settings(tmp_path))["modelPath"] == str(custom.resolve())
    assert dumps(original_snapshot) == original_bytes
    assert Path(original_snapshot["modelPath"]) == tmp_path / "old-job-resources"
