import os
import subprocess
import sys

from studio.processes import ParentWatch, ProcessLock, command, lock_available


def test_idle_worker_backs_off_and_checks_parent(library, monkeypatch):
    from studio import worker

    delays = []
    monkeypatch.setattr(worker, "offline", lambda _: None)
    monkeypatch.setattr(worker.time, "sleep", delays.append)
    monkeypatch.setattr(ParentWatch, "alive", lambda self: len(delays) < 6)
    assert worker.run_worker(library.root) == 0
    assert delays == [0.3, 0.6, 1.2, 2.4, 2.4, 2.4]


def test_process_lock_and_parent_handle(tmp_path):
    path = tmp_path / "worker.lock"
    assert lock_available(path)
    with ProcessLock(path):
        assert not lock_available(path)
    assert lock_available(path)
    watch = ParentWatch(os.getpid())
    assert watch.alive()
    watch.close()


def test_dead_gui_parent_leaves_job_recoverable(library, source_docx, config):
    identity, _ = library.import_docx(source_docx)
    job = library.enqueue(identity, config)
    proc = subprocess.run(command("--data-dir", str(library.root), "--worker", "--parent-pid", "999999999"), capture_output=True, timeout=20)
    assert proc.returncode == 0, proc.stderr
    assert library.task_rows(job)[0]["state"] == "pending"
    assert library.jobs()[0]["state"] == "queued"


def test_windowed_stdio_restore_over_inherited_pipes():
    script = '''import sys, json
from studio.processes import restore_stdio
sys.stdin = sys.stdout = sys.stderr = None
restore_stdio()
request = json.loads(sys.stdin.read())
print(json.dumps({"ok": True, "echo": request["text"]}, ensure_ascii=False), flush=True)
print("诊断", file=sys.stderr, flush=True)
'''
    proc = subprocess.run([sys.executable, "-c", script], input='{"text":"中文 pipe 验证"}'.encode("utf-8"),
                          capture_output=True, timeout=15)
    from studio.contracts import loads
    assert proc.returncode == 0, proc.stderr
    assert loads(proc.stdout) == {"ok": True, "echo": "中文 pipe 验证"}
    assert proc.stderr.decode("utf-8").strip() == "诊断"
