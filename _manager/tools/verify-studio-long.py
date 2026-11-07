"""Manager-only frozen Studio long-document gate. Never edits the source DOCX or vocabulary."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import sqlite3
import subprocess
import time


def digest(path: Path) -> str:
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("executable", type=Path)
    parser.add_argument("--run-id", default="v0_1_0-test001")
    args = parser.parse_args()
    repo = Path(__file__).resolve().parents[2]
    if not args.run_id.replace("-", "").replace("_", "").isalnum():
        raise ValueError("Invalid run ID")
    executable = args.executable.resolve(strict=True)
    root = repo / "desktop-studio/.local" / ("manager-long-" + args.run_id)
    if root.exists():
        raise FileExistsError("Preserving previous run; select a new run ID")
    root.mkdir(parents=True)
    source = repo / "short-story-generator/（A0001-A1412）20260822.docx"
    source_hash = digest(source)
    data = root / "data"
    env = os.environ.copy()
    for name in ("PYTHONPATH", "PYTHONHOME", "VIRTUAL_ENV", "CONDA_PREFIX"):
        env.pop(name, None)
    env["PYTHONNOUSERSITE"] = "1"
    env["PATH"] = str(Path(os.environ.get("WINDIR", "C:/Windows")) / "System32")
    for name in ("TEMP", "TMP", "TMPDIR"):
        env[name] = str(root)
    flags = subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0

    def invoke(*arguments, timeout=180):
        result = subprocess.run([str(executable), "--data-dir", str(data), *map(str, arguments)],
                                stdin=subprocess.DEVNULL, capture_output=True, cwd=root, env=env,
                                timeout=timeout, creationflags=flags)
        with (root / "commands.stderr.log").open("ab") as log:
            log.write(result.stderr)
        if result.returncode:
            raise RuntimeError("Frozen command failed; see private diagnostics")
        return json.loads(result.stdout)

    def task_rows(job_id):
        with sqlite3.connect((data / "library.sqlite3").as_uri() + "?mode=ro", uri=True) as connection:
            return connection.execute("SELECT paragraph_index,state,attempts FROM tasks WHERE job_id=? ORDER BY paragraph_index", (job_id,)).fetchall()

    def audio_snapshot(article_id, indexes):
        with sqlite3.connect((data / "library.sqlite3").as_uri() + "?mode=ro", uri=True) as connection:
            rows = connection.execute("SELECT paragraph_index,relative_path FROM audio WHERE article_id=?", (article_id,)).fetchall()
        return {index: digest(data / relative) for index, relative in rows if index in indexes}

    def launch_worker(log_name):
        output = (root / log_name).open("wb")
        process = subprocess.Popen([str(executable), "--data-dir", str(data), "--worker", "--once"],
                                   stdin=subprocess.DEVNULL, stdout=output, stderr=output,
                                   cwd=root, env=env, creationflags=flags)
        return process, output

    result = {"status": "RUNNING", "executableSha256": digest(executable), "sourceDocxSha256": source_hash,
              "developerPythonExcludedFromChildPath": True, "deviceAcceptance": "not_performed",
              "auditoryAcceptance": "not_performed"}
    result_path = root / "RESULT.json"
    def record():
        result_path.write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")

    process = output = None
    started = time.monotonic()
    try:
        inspection = invoke("inspect-docx", source)
        assert inspection["paragraphs"] == 118 and inspection["targets"] == 1412
        result.update(paragraphs=inspection["paragraphs"], targets=inspection["targets"])
        del inspection  # Do not write private story text to evidence.
        identity = invoke("import-docx", source)["articleId"]
        job_id = invoke("queue", identity)["jobId"]
        result.update(articleId=identity, jobId=job_id)
        record()
        process, output = launch_worker("worker-before-interruption.log")
        interrupted = False
        before = {}
        previous_count = -1
        while True:
            rows = task_rows(job_id)
            completed = [row[0] for row in rows if row[1] == "completed"]
            if len(completed) != previous_count:
                previous_count = len(completed)
                result.update(completed=previous_count, wallSeconds=round(time.monotonic() - started, 3))
                record()
                print(json.dumps({"completed": previous_count, "total": len(rows), "resumed": interrupted}), flush=True)
            if not interrupted and len(completed) >= 43 and any(row[1] == "running" for row in rows):
                process.terminate()
                process.wait(timeout=20)
                output.close()
                stable_rows = task_rows(job_id)
                stable_completed = [row[0] for row in stable_rows if row[1] == "completed"]
                before = audio_snapshot(identity, stable_completed)
                assert len(before) == len(stable_completed) >= 43
                result.update(interruptedAfterCompleted=len(before), interruptedTaskStates=[row[1] for row in stable_rows])
                record()
                process, output = launch_worker("worker-after-interruption.log")
                interrupted = True
            if process.poll() is not None:
                if process.returncode:
                    raise RuntimeError("Frozen worker failed; retained successful paragraphs and private logs")
                break
            if time.monotonic() - started > 10800:
                raise TimeoutError("Long run exceeded three-hour gate")
            time.sleep(2)
        output.close()
        rows = task_rows(job_id)
        assert len(rows) == 118 and all(row[1] == "completed" for row in rows)
        assert interrupted and audio_snapshot(identity, set(before)) == before
        assert all(row[2] == 1 for row in rows if row[0] in before)
        destination = root / "A0001-A1412-complete.saber.zip"
        manifest = invoke("export-package", identity, destination, timeout=300)
        validated = invoke("validate-package", destination, timeout=300)
        assert manifest == validated and len(manifest["paragraphs"]) == 118
        assert digest(source) == source_hash
        result.update(status="PASS", completed=118, preservedCompletedAudio=True,
                      allCompletedAttempts=[row[2] for row in rows],
                      packagePath=str(destination), packageBytes=destination.stat().st_size,
                      packageSha256=digest(destination), audioSeconds=round(sum(p["frames"] for p in manifest["paragraphs"]) / 24000, 3),
                      wallSeconds=round(time.monotonic() - started, 3), sourceDocxUnchanged=True)
        record()
        print(json.dumps({"status": "PASS", "evidence": str(result_path), "paragraphs": 118,
                          "wallSeconds": result["wallSeconds"], "audioSeconds": result["audioSeconds"]}), flush=True)
    except BaseException as error:
        result.update(status="FAIL", failureType=type(error).__name__, wallSeconds=round(time.monotonic() - started, 3))
        record()
        raise
    finally:
        if process is not None and process.poll() is None:
            process.terminate()
            process.wait(timeout=20)
        if output is not None:
            output.close()


if __name__ == "__main__":
    main()
