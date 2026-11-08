"""Static source-access mapping only; the manager owns the real frozen worker probe."""
import ast
import importlib.metadata
import json
from pathlib import Path
import shutil

from build_support.spacy_registry import registry_dependencies


def test_curated_runtime_sources_keep_frozen_paths_and_original_bytes(tmp_path):
    data, _, _ = registry_dependencies()
    sources = {(Path(destination) / Path(source).name).as_posix(): Path(source)
               for source, destination in data if Path(source).suffix == ".py"}
    required = {
        "curated_transformers/models/output.py",
        "curated_transformers/models/attention.py",
        "spacy_curated_transformers/models/output.py",
        "spacy_curated_transformers/models/architectures.py",
        "curated_tokenizers/__init__.py",
    }
    assert required.issubset(sources), required - sources.keys()
    expected = set()
    counts = {}
    for distribution, package in (
        ("spacy-curated-transformers", "spacy_curated_transformers"),
        ("curated-transformers", "curated_transformers"),
        ("curated-tokenizers", "curated_tokenizers"),
    ):
        installed = Path(importlib.metadata.distribution(distribution).locate_file(package))
        package_files = []
        for path in installed.rglob("*.py"):
            relative = path.relative_to(installed)
            if any(part in ("tests", "testing") or part.startswith("test_") for part in relative.parts):
                continue
            target = (Path(package) / relative).as_posix()
            expected.add(target)
            package_files.append(target)
        counts[package] = len(package_files)
    assert expected and expected.issubset(sources), expected - sources.keys()
    assert not any(part in ("tests", "testing") for target in sources for part in Path(target).parts)
    for target in expected:
        staged = tmp_path / target
        staged.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(sources[target], staged)
        assert staged.read_bytes() == sources[target].read_bytes()
        ast.parse(staged.read_text(encoding="utf-8"))
    output = tmp_path / "curated_transformers/models/output.py"
    tree = ast.parse(output.read_text(encoding="utf-8"))
    assert any(isinstance(node, ast.ClassDef) and node.name == "PyTorchTransformerOutput" for node in tree.body)
    evidence = Path(__file__).resolve().parents[1] / ".local/spacy-source-access"
    evidence.mkdir(parents=True, exist_ok=True)
    (evidence / "mapping.json").write_text(json.dumps(dict(
        status="PASS", runtimeSourceCounts=counts, requiredPaths=sorted(required),
        mappedSources=sorted(expected), sourceBytesPreserved=True,
        torchscriptDisabled=False, workerExecuted=False,
    ), ensure_ascii=False, indent=2), encoding="utf-8")
