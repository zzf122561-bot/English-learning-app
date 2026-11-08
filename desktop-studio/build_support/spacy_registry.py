"""Build-only collection of the installed spaCy/Thinc entry-point registration chain."""
import importlib.metadata


def registration_entries():
    return sorted(
        [(distribution.metadata["Name"], entry) for distribution in importlib.metadata.distributions()
         for entry in distribution.entry_points if entry.group.startswith(("spacy_", "thinc_"))],
        key=lambda pair: (pair[1].group, pair[1].name, pair[0]),
    )


def runtime_module(name):
    return not any(part in ("tests", "testing") or part.startswith("test_") for part in name.split("."))


def registry_dependencies():
    from PyInstaller.utils.hooks import collect_all, collect_entry_point
    entries = registration_entries()
    groups = sorted({entry.group for _, entry in entries})
    if not {"spacy_factories", "spacy_architectures", "thinc_layers", "thinc_model_loaders"}.issubset(groups):
        raise RuntimeError("Locked spaCy/Thinc entry-point providers are missing from the build environment")
    data, binaries, hidden = [], [], []
    # Metadata-only collection makes catalogue see plugins but does not include their modules.
    for group in groups:
        group_data, group_hidden = collect_entry_point(group)
        data += group_data
        hidden += group_hidden
    # Registered callables also depend on Cython tokenizers and model components.
    # TorchScript inspects the original class/function source at runtime (including
    # curated_transformers.models.output.PyTorchTransformerOutput). Preserve the .py
    # files alongside the importable modules, excluding upstream tests/toy fixtures.
    for package in ("spacy_curated_transformers", "curated_transformers", "curated_tokenizers"):
        package_data, package_binaries, package_hidden = collect_all(
            package, include_py_files=True, filter_submodules=runtime_module,
            exclude_datas=["tests/**", "**/tests/**"], on_error="raise",
        )
        data += package_data
        binaries += package_binaries
        hidden += package_hidden
    return list(dict.fromkeys(data)), list(dict.fromkeys(binaries)), sorted(set(hidden))
