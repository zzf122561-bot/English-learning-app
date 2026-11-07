from __future__ import annotations

import os
import subprocess
import sys
from pathlib import Path


def command(*args: str) -> list[str]:
    if getattr(sys, "frozen", False):
        return [sys.executable, *map(str, args)]
    return [sys.executable, str(Path(__file__).resolve().parent.parent / "run_studio.py"), *map(str, args)]


def hidden_kwargs() -> dict:
    return {"creationflags": subprocess.CREATE_NO_WINDOW} if os.name == "nt" else {}


def restore_stdio():
    """The windowed frozen child still speaks JSON through inherited pipe HANDLEs."""
    if os.name != "nt":
        return
    import ctypes
    import msvcrt
    kernel = ctypes.WinDLL("kernel32", use_last_error=True)
    kernel.GetStdHandle.restype = ctypes.c_void_p
    for name, code, flag, mode in (("stdin", -10, os.O_RDONLY, "r"),
                                  ("stdout", -11, os.O_WRONLY, "w"),
                                  ("stderr", -12, os.O_WRONLY, "w")):
        if getattr(sys, name) is None:
            handle = kernel.GetStdHandle(code)
            if handle and handle != ctypes.c_void_p(-1).value:
                descriptor = msvcrt.open_osfhandle(handle, flag | os.O_BINARY)
                setattr(sys, name, os.fdopen(descriptor, mode, encoding="utf-8", buffering=1))
    for name in ("stdin", "stdout", "stderr"):
        stream = getattr(sys, name)
        if stream is not None and hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8")


class ProcessLock:
    def __init__(self, path: Path):
        self.path = path
        self.file = None

    def __enter__(self):
        self.path.parent.mkdir(parents=True, exist_ok=True)
        self.file = self.path.open("a+b")
        self.file.seek(0)
        if self.path.stat().st_size == 0:
            self.file.write(b"0")
            self.file.flush()
        self.file.seek(0)
        try:
            if os.name == "nt":
                import msvcrt
                msvcrt.locking(self.file.fileno(), msvcrt.LK_NBLCK, 1)
            else:
                import fcntl
                fcntl.flock(self.file, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError:
            self.file.close()
            self.file = None
            raise RuntimeError("此数据目录已有 Studio 实例/生成进程运行")
        return self

    def __exit__(self, *exc):
        if self.file:
            self.file.seek(0)
            if os.name == "nt":
                import msvcrt
                msvcrt.locking(self.file.fileno(), msvcrt.LK_UNLCK, 1)
            else:
                import fcntl
                fcntl.flock(self.file, fcntl.LOCK_UN)
            self.file.close()
            self.file = None


def lock_available(path: Path) -> bool:
    try:
        with ProcessLock(path):
            return True
    except RuntimeError:
        return False


class ParentWatch:
    """An OS handle tracks the actual GUI parent, including PID reuse on Windows."""
    def __init__(self, pid: int | None):
        self.pid, self.handle = pid, None
        if pid is not None and os.name == "nt":
            import ctypes
            self.kernel = ctypes.WinDLL("kernel32", use_last_error=True)
            self.kernel.OpenProcess.restype = ctypes.c_void_p
            self.kernel.WaitForSingleObject.argtypes = [ctypes.c_void_p, ctypes.c_uint32]
            self.kernel.CloseHandle.argtypes = [ctypes.c_void_p]
            self.handle = self.kernel.OpenProcess(0x100000, False, pid)

    def alive(self):
        if self.pid is None:
            return True
        if os.name == "nt":
            return bool(self.handle) and self.kernel.WaitForSingleObject(self.handle, 0) == 0x102
        try:
            os.kill(self.pid, 0)
            return True
        except ProcessLookupError:
            return False

    def close(self):
        if self.handle:
            self.kernel.CloseHandle(self.handle)
            self.handle = None
