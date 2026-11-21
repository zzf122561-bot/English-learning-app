"""Pick a filesystem path the bundled espeak-ng can actually read on Windows."""
from contextlib import ExitStack, contextmanager
from importlib import import_module
import os
from pathlib import Path
import shutil
import sys
import tempfile

from .contracts import StudioError

# Leave room below MAX_PATH for the relative filenames espeak appends to its data directory.
_MAX_DATA_PATH_UNITS = 200
_DATA_DIR = "espeak-ng-data"
_STAGING_DIR = "saber-espeak"
_REQUIRED_DATA = ("phontab", "phondata", "phonindex", "intonations", "en_dict", "lang/gmw/en-US")


def _windows_long_path(path: Path) -> Path:
    """Extended paths are for Python and the wide DLL loader, never the espeak data argument."""
    name = str(path)
    if name.startswith("\\\\?\\"):
        return path
    if name.startswith("\\\\"):
        return Path("\\\\?\\UNC\\" + name[2:])
    return Path("\\\\?\\" + name)


def _fits_native_data_path(path: Path) -> bool:
    return len(str(path).encode("utf-16-le")) // 2 <= _MAX_DATA_PATH_UNITS


@contextmanager
def _stage_native_data(source: Path):
    scratch = Path(tempfile.gettempdir()).resolve()
    staging = scratch / _STAGING_DIR
    data = staging / _DATA_DIR
    marker = staging / ".studio-espeak-staging"
    if not _fits_native_data_path(data):
        raise StudioError(f"Studio 的临时目录过长，无法暂存 espeak-ng 发音数据：{staging}")
    if source.is_relative_to(_windows_long_path(staging)):
        raise StudioError(f"espeak-ng 安装资源位于 Studio 的专用暂存目录内：{staging}")

    def clear_staging():
        # The worker lock makes this slot exclusive. Reclaim only this slot after a forced exit.
        if staging.is_symlink() or staging.is_junction() or staging.resolve() != staging:
            raise StudioError(f"espeak-ng 的临时目录不能是链接：{staging}")
        if staging.is_dir():
            if marker.is_file() and not marker.is_symlink():
                shutil.rmtree(staging)
            else:
                # A crash before writing the marker leaves an empty directory. Never remove its contents.
                try:
                    staging.rmdir()
                except OSError as exc:
                    raise StudioError(f"espeak-ng 专用暂存位置被其他文件占用：{staging}") from exc

    try:
        clear_staging()
        staging.mkdir()
        try:
            marker.touch(exist_ok=False)
            shutil.copytree(source, data)
        except OSError:
            clear_staging()
            raise
    except OSError as exc:
        raise StudioError(f"无法暂存 espeak-ng 发音数据：{exc}") from exc
    try:
        yield data
    finally:
        clear_staging()


@contextmanager
def _relative_native_data(data: Path):
    # The wrapper resolves its explicit data argument to an absolute UTF-8 path.
    # The native environment setting accepts a short relative name instead. The
    # serial worker keeps this directory current through pronunciation, which can read data lazily.
    names = ("ESPEAK_DATA_PATH", "PHONEMIZER_ESPEAK_DATA_PATH")
    previous = {name: os.environ.get(name) for name in names}
    original_directory = Path.cwd()
    try:
        os.chdir(data.parent)
    except OSError as exc:
        raise StudioError(f"无法进入 espeak-ng 发音数据所在目录：{data.parent}（{exc}）") from exc
    try:
        os.environ["ESPEAK_DATA_PATH"] = _DATA_DIR
        os.environ.pop("PHONEMIZER_ESPEAK_DATA_PATH", None)
        yield
    finally:
        for name, value in previous.items():
            if value is None:
                os.environ.pop(name, None)
            else:
                os.environ[name] = value
        os.chdir(original_directory)


@contextmanager
def bundled_espeak():
    import espeakng_loader
    from phonemizer.backend.espeak.wrapper import EspeakWrapper

    library = Path(espeakng_loader.get_library_path())
    if sys.platform != "win32":
        import_module("misaki.espeak")
        EspeakWrapper.set_library(str(library))
        EspeakWrapper.set_data_path(espeakng_loader.get_data_path())
        yield
        return

    # get_data_path() checks existence without the Windows extended-path prefix.
    # Resolve the resource directory with wide APIs before choosing its native representation.
    library = _windows_long_path(library.absolute()).resolve()
    data = library.with_name(_DATA_DIR)
    for file in (library, *(data / name for name in _REQUIRED_DATA)):
        if not file.is_file() or file.stat().st_size == 0:
            raise StudioError(f"随程序附带的 espeak-ng 发音资源缺失或为空：{file}")

    # Turn the extended path back into a normal path for the narrow native call, if it is usable.
    native_name = str(data)
    if native_name.startswith("\\\\?\\UNC\\"):
        native_name = "\\\\" + native_name[8:]
    elif native_name.startswith("\\\\?\\"):
        native_name = native_name[4:]
    usable = Path(native_name)

    with ExitStack() as resources:
        if not _fits_native_data_path(usable):
            usable = resources.enter_context(_stage_native_data(data))

        # Misaki resets both wrapper paths on its first import. Finish that import
        # before configuring the native path. Its own lookup cannot open long paths.
        original_get_data_path = espeakng_loader.get_data_path
        try:
            espeakng_loader.get_data_path = lambda: str(usable)
            import_module("misaki.espeak")
        finally:
            espeakng_loader.get_data_path = original_get_data_path

        EspeakWrapper.set_library(str(library))
        if str(usable).isascii():
            EspeakWrapper.set_data_path(str(usable))
        else:
            resources.enter_context(_relative_native_data(usable))
            EspeakWrapper.set_data_path(None)
        yield
