"""Keep PyInstaller's native dependency discovery inside the locked build environment and Windows."""
from contextlib import contextmanager
import os
from pathlib import Path
import sys


def binary_roots():
    return tuple(dict.fromkeys(Path(p).resolve() for p in (
        sys.prefix, sys.base_prefix, os.environ.get("SystemRoot", os.environ.get("WINDIR", "C:/Windows")),
    )))


@contextmanager
def isolated_dll_search():
    original = os.environ.get("PATH")
    windows = Path(os.environ.get("SystemRoot", os.environ.get("WINDIR", "C:/Windows")))
    directories = [windows / "System32", windows, Path(sys.base_prefix),
                   Path(sys.base_prefix) / "DLLs", Path(sys.prefix) / "Scripts"]
    os.environ["PATH"] = os.pathsep.join(map(str, directories))
    try:
        yield
    finally:
        if original is None:
            os.environ.pop("PATH", None)
        else:
            os.environ["PATH"] = original


def assert_binary_sources(binaries, allowed=None):
    roots = tuple(Path(p).resolve() for p in (allowed or binary_roots()))
    unexpected = [(name, source) for name, source, kind in binaries
                  if kind in ("BINARY", "EXTENSION") and not any(Path(source).resolve().is_relative_to(root) for root in roots)]
    if unexpected:
        raise RuntimeError("Native dependencies escaped the locked environment/Windows; use a fresh build cache: " + repr(unexpected[:8]))


def language_tag_data():
    from PyInstaller.utils.hooks import collect_data_files
    files = collect_data_files("language_tags", includes=["data/json/*.json"])
    destinations = {(Path(destination) / Path(source).name).as_posix() for source, destination in files}
    if not {"language_tags/data/json/index.json", "language_tags/data/json/registry.json"}.issubset(destinations):
        raise RuntimeError("language_tags static pronunciation data missing from the build environment")
    return files
