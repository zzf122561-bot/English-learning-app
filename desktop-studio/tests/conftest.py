import json
import uuid
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]


@pytest.fixture
def tmp_path():
    # Python 3.12's Windows mode=0700 temp ACL excludes the restricted execution token.
    # Inherit our workspace ACL instead. Each run has a new evidence folder; no old evidence is removed.
    path = ROOT / ".local" / "test-runs" / uuid.uuid4().hex
    path.mkdir(parents=True)
    return path


@pytest.fixture
def identity_fixture():
    return json.loads((ROOT.parent / "study-contracts/fixtures/identity-v1.json").read_text(encoding="utf-8"))


@pytest.fixture
def source_docx(tmp_path, identity_fixture):
    from studio.story import write_docx
    path = tmp_path / "synthetic.docx"
    write_docx(identity_fixture["document"], path)
    return path


@pytest.fixture
def library(tmp_path):
    from studio.storage import Library
    return Library(tmp_path / "data")


@pytest.fixture
def config():
    from studio.settings import generation_config
    return generation_config({})


@pytest.fixture
def vocab_fixture(tmp_path):
    from tests.fake_gateway import create_fixture
    path = tmp_path / "synthetic-vocabulary.json"
    create_fixture(path)
    return path
