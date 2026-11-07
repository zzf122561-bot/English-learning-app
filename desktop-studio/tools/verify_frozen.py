"""Manager's post-build gate, NOT run by the feature task. All writes stay in our .local.

Use the build environment Python to drive a frozen executable with a clean child environment.
This does not copy the external Skill or model into the product.
"""
import argparse
import json
import os
from pathlib import Path
import runpy
import subprocess
import sys
import time
import uuid

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from studio.contracts import dumps, loads
from studio.package import validate_package
from studio.settings import SKILL_SCRIPT
from studio.story import write_docx
from studio.vocabulary import PROTOCOL


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("executable", type=Path)
    parser.add_argument("--skip-tts", action="store_true", help="Partial smoke only; does not satisfy the offline generation gate")
    args = parser.parse_args()
    executable = args.executable.resolve()
    if not executable.is_file():
        raise ValueError("Frozen executable not found")
    root = ROOT / ".local" / ("frozen-smoke-" + uuid.uuid4().hex[:8])
    root.mkdir(parents=True)
    database = root / "isolated-vocabulary.sqlite3"
    subject = runpy.run_path(str(SKILL_SCRIPT), run_name="isolated_studio_setup")
    subject["create_test_database"](database)
    env = os.environ.copy()
    for key in ("PYTHONPATH", "PYTHONHOME", "VIRTUAL_ENV", "CONDA_PREFIX"):
        env.pop(key, None)
    env["PYTHONNOUSERSITE"] = "1"
    env["PATH"] = str(Path(os.environ.get("WINDIR", "C:/Windows")) / "System32")
    for key in ("TEMP", "TMP", "TMPDIR"):
        env[key] = str(root)

    def invoke(*arguments, request=None, timeout=300):
        body = dumps(request).encode("utf-8") if request is not None else None
        result = subprocess.run([str(executable), *map(str, arguments)], input=body, capture_output=True,
                                cwd=root, env=env, timeout=timeout, creationflags=subprocess.CREATE_NO_WINDOW)
        with (root / "child-diagnostics.log").open("ab") as log:
            log.write(result.stderr)
        if result.returncode:
            raise RuntimeError(f"Frozen child failed ({result.returncode}); see {root / 'child-diagnostics.log'}")
        return result.stdout

    def api(operation, payload):
        request = dict(protocol=PROTOCOL, requestId=uuid.uuid4().hex, operation=operation, payload=payload)
        response = loads(invoke("--skill-gateway", "--skill-test-db", database, request=request))
        assert response["requestId"] == request["requestId"] and response["ok"] is True
        return response["data"]

    assert api("capabilities", {})["schemaVersion"] == 2
    assert api("upsert", {"words": [{"word": "apple", "chinese": "苹果"}], "sourceRef": "frozen-studio-only"})["records"][0]["id"] == "A0001"
    assert api("query", {"ids": ["A0001"]})["records"][0]["word"] == "apple"
    document = loads((ROOT.parent / "study-contracts/fixtures/identity-v1.json").read_bytes())["document"]
    original = root / "synthetic.docx"
    write_docx(document, original)
    data = root / "data"
    identity = loads(invoke("--data-dir", data, "import-docx", original))["articleId"]
    # Process liveness is a smoke only; the manager still checks the visible native window.
    with (root / "gui.log").open("wb") as log:
        gui = subprocess.Popen([str(executable), "--data-dir", str(data), "--skill-test-db", str(database)],
                               cwd=root, env=env, stdout=log, stderr=log, creationflags=subprocess.CREATE_NO_WINDOW)
        try:
            time.sleep(5)
            assert gui.poll() is None, "Frozen GUI exited early"
        finally:
            if gui.poll() is None:
                gui.terminate()
                gui.wait(timeout=15)
    if not args.skip_tts:
        loads(invoke("--data-dir", data, "queue", identity))
        invoke("--data-dir", data, "--worker", "--once")
        package = root / "synthetic.saber.zip"
        loads(invoke("--data-dir", data, "export-package", identity, package))
        validate_package(package, root / "validation")
    (root / "RESULT.json").write_text(dumps(dict(status="PASS", externalSkillRunpy=True,
         guiProcessAlive=True, guiInteraction="manager_check_required", offlineGeneration=not args.skip_tts,
         developerPythonExcludedFromChildPath=True)), encoding="utf-8")
    print(str(root))


if __name__ == "__main__":
    main()
