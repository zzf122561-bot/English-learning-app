"""Only the newly observed spaCy/Thinc entry-point closure, no synthesis or product tests."""
import importlib.metadata
import json
from pathlib import Path

from build_support.spacy_registry import registration_entries, registry_dependencies


def test_registered_modules_extensions_and_resources_are_in_build_plan():
    entries = registration_entries()
    data, binaries, hidden = registry_dependencies()
    assert entries
    missing = [entry.value for _, entry in entries if entry.module not in hidden]
    assert not missing, missing
    assert {"curated_tokenizers._bbpe", "curated_tokenizers._spp", "curated_tokenizers._wordpiece"}.issubset(hidden)
    assert "spacy_curated_transformers.pipeline.transformer" in hidden
    assert "spacy_legacy.layers.staticvectors_v1" in hidden
    assert "spacy_loggers.wandb" in hidden
    assert not any("tests" in module.split(".") for module in hidden)
    assert not any("tests" in Path(source).parts for source, _ in data)
    # Only installed dependencies and packaged resources; no new model weights.
    assert not any(Path(source).suffix in (".pt", ".pth", ".safetensors", ".model") for source, _ in data)
    assert any("spacy_curated_transformers" in destination and destination.endswith(".dist-info") for _, destination in data)
    root = Path(__file__).resolve().parents[1] / ".local/spacy-registries"
    root.mkdir(parents=True, exist_ok=True)
    summary = dict(
        providers=sorted({provider for provider, _ in entries}),
        groups=sorted({entry.group for _, entry in entries}),
        entries=[dict(provider=provider, group=entry.group, name=entry.name, module=entry.module, value=entry.value)
                 for provider, entry in entries],
        hiddenImports=hidden, data=data, binaries=binaries,
    )
    (root / "collection.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")


def test_every_registered_entry_point_loads_without_network(monkeypatch):
    import socket

    def deny(*args, **kwargs):
        raise AssertionError("Registration validation must not access the network")

    monkeypatch.setattr(socket.socket, "connect", deny)
    monkeypatch.setattr(socket, "create_connection", deny)
    resolved = []
    for provider, entry in registration_entries():
        value = entry.load()
        assert value is not None
        resolved.append(dict(provider=provider, group=entry.group, name=entry.name,
                             module=entry.module, resolvedType=type(value).__name__))
    # Resolve the actual registry paths that catalogue/spaCy consume; do not call loaders or fetch weights.
    from spacy.util import registry as spacy_registry
    from thinc.api import registry as thinc_registry
    assert spacy_registry.factories.get("curated_transformer")
    assert spacy_registry.architectures.get("spacy-curated-transformers.BertTransformer.v1")
    assert thinc_registry.layers.get("spacy-legacy.StaticVectors.v1")
    assert thinc_registry.model_loaders.get("spacy-curated-transformers.HFTransformerEncoderLoader.v1")
    root = Path(__file__).resolve().parents[1] / ".local/spacy-registries"
    root.mkdir(parents=True, exist_ok=True)
    (root / "entrypoint-loads.json").write_text(json.dumps(dict(status="PASS", networkBlocked=True, entries=resolved),
                                                            ensure_ascii=False, indent=2), encoding="utf-8")
