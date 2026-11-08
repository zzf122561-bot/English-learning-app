"""Run only new frozen-window/worker gates, using an existing isolated Skill fixture."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import time


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('executable', type=Path)
    parser.add_argument('--fixture', required=True, type=Path)
    parser.add_argument('--test-db', required=True, type=Path)
    parser.add_argument('--run-id', required=True)
    args = parser.parse_args()
    if not args.run_id.replace('-', '').isalnum():
        raise ValueError('Invalid run ID')
    executable = args.executable.resolve(strict=True)
    fixture = args.fixture.resolve(strict=True)
    database = args.test_db.resolve(strict=True)
    if '.local' not in database.parts:
        raise ValueError('Only an existing isolated vocabulary fixture is permitted')
    repo = Path(__file__).resolve().parents[2]
    root = repo / 'desktop-studio/.local' / ('frozen-runtime-' + args.run_id)
    root.mkdir(parents=True, exist_ok=False)
    data = root / 'data'
    env = os.environ.copy()
    for key in ('PYTHONPATH', 'PYTHONHOME', 'VIRTUAL_ENV', 'CONDA_PREFIX'):
        env.pop(key, None)
    env['PYTHONNOUSERSITE'] = '1'
    env['PATH'] = str(Path(env.get('WINDIR', 'C:/Windows')) / 'System32')
    flags = subprocess.CREATE_NO_WINDOW
    evidence = {'status': 'RUNNING', 'developerPythonExcludedFromChildPath': True,
                'guiInteraction': 'pending_visible_check', 'exports': 'inherited_previous_same_source_gate'}

    def record():
        (root / 'RESULT.json').write_text(json.dumps(evidence, indent=2), encoding='utf-8')

    def call(label, *arguments):
        started = time.monotonic()
        child = subprocess.run([str(executable), '--data-dir', str(data), *map(str, arguments)],
                               cwd=root, env=env, capture_output=True, stdin=subprocess.DEVNULL,
                               timeout=600, creationflags=flags)
        (root / (label + '.stderr.log')).write_bytes(child.stderr)
        evidence[label] = {'exitCode': child.returncode, 'wallSeconds': round(time.monotonic()-started, 3)}
        record()
        if child.returncode:
            raise RuntimeError('Frozen ' + label + ' failed; see private diagnostics')
        # The worker emits one progress JSON object per completed paragraph.
        # Its successful output is JSONL, unlike a single command result.
        if label == 'worker':
            (root / 'worker.stdout.jsonl').write_bytes(child.stdout)
            return {}
        return json.loads(child.stdout) if child.stdout.strip() else {}

    try:
        identity = call('import-setup', 'import-docx', fixture)['articleId']
        with (root / 'gui.log').open('wb') as log:
            child = subprocess.Popen([str(executable), '--data-dir', str(data), '--skill-test-db', str(database)],
                                     cwd=root, env=env, stdout=log, stderr=log, creationflags=flags)
            try:
                time.sleep(5)
                if child.poll() is not None:
                    raise RuntimeError('Frozen GUI exited early')
                evidence['guiProcessAlive'] = True
            finally:
                if child.poll() is None:
                    child.terminate()
                    child.wait(timeout=15)
        call('queue-setup', 'queue', identity)
        call('worker', '--worker', '--once')
        package = root / 'synthetic.saber.zip'
        manifest = call('export-package', 'export-package', identity, package)
        validated = call('validate-package', 'validate-package', package)
        if manifest != validated or len(manifest['paragraphs']) != 2:
            raise RuntimeError('Unexpected fixture package')
        with package.open('rb') as stream:
            digest = hashlib.file_digest(stream, 'sha256').hexdigest()
        evidence.update(status='PASS', offlineGeneration=True, packageSha256=digest,
                        packageBytes=package.stat().st_size, paragraphs=2,
                        audioSeconds=sum(p['frames'] for p in manifest['paragraphs']) / 24000)
        record()
        print(json.dumps({'status': 'PASS', 'evidence': str(root / 'RESULT.json')}), flush=True)
    except BaseException as error:
        evidence.update(status='FAIL', failureType=type(error).__name__)
        record()
        raise


if __name__ == '__main__':
    main()
