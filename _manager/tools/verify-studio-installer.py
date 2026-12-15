"""Manager-owned install/upgrade/uninstall checks, confined to a fresh test root.

The full installer is tested at a path with spaces and Chinese characters. A
small build of the same installer script tests first-time shared provisioning
and data preservation using a separate compile-time root and AppId.
"""
from __future__ import annotations
import argparse
import re
import hashlib
import json
import os
from pathlib import Path
import shutil
import sqlite3
import subprocess
import sys
import time
import winreg

ROOT = Path(__file__).resolve().parents[2]
APP_ID = 'saber.Studio.Windows.Personal'
FIXTURE_ID = APP_ID + '.InstallerFixture'


def sha(p: Path) -> str:
    with p.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()


def verify_installed_files(program: Path, manifest: list[dict]) -> int:
    # Inno Setup can install a path that exceeds the Python host's MAX_PATH.
    # Use extended paths only for local, absolute file reads, never for launch.
    root = program.resolve(strict=True)
    if os.name == 'nt' and root.drive.endswith(':'):
        root = Path('\\\\?\\' + str(root))
    for entry in manifest:
        relative = Path(entry['path'])
        if relative.anchor or '..' in relative.parts:
            raise ValueError('Unexpected archive path: ' + entry['path'])
        target = root / relative
        if not target.is_file() or target.stat().st_size != entry['bytes'] or sha(target) != entry['sha256']:
            raise RuntimeError('Installed program differs from archive: ' + entry['path'])
    return len(manifest)


def run(args, log: Path, *, timeout=300, input_bytes=None):
    with log.open('wb') as out:
        result = subprocess.run([str(a) for a in args], input=input_bytes,
                                stdout=out, stderr=subprocess.STDOUT,
                                creationflags=subprocess.CREATE_NO_WINDOW,
                                timeout=timeout)
    if result.returncode:
        raise RuntimeError(f'Exit {result.returncode}; see {log}')


def no_existing_registration(app_id):
    path = 'Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\' + app_id + '_is1'
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, path):
            raise RuntimeError(f'Refusing to disturb an existing installation: {app_id}')
    except FileNotFoundError:
        pass


def install(exe, directory, log):
    run([exe, '/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART', '/SP-',
         '/NOICONS', '/TASKS=', f'/DIR={directory}', f'/LOG={log}'],
        log.with_suffix('.process.log'))


def uninstall(directory, log):
    exe = directory / 'unins000.exe'
    if not exe.is_file():
        raise RuntimeError('Installed uninstaller is missing')
    run([exe, '/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART', f'/LOG={log}'],
        log.with_suffix('.process.log'))
    # Inno's uninstaller can finish cleanup in its temporary child process.
    for _ in range(20):
        if not (directory / 'SaberStudio.exe').exists():
            break
        time.sleep(.5)
    if (directory / 'SaberStudio.exe').exists():
        raise RuntimeError('Uninstaller has not removed installed program')


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--installer', type=Path, required=True)
    p.add_argument('--compiler', type=Path, required=True)
    p.add_argument('--payload', type=Path, required=True)
    p.add_argument('--root', type=Path, required=True)
    phase = p.add_mutually_exclusive_group()
    phase.add_argument('--shared-only', action='store_true', help='Test only shared bootstrap/preservation with the isolated fixture installer')
    phase.add_argument('--program-only', action='store_true', help='Test the full installed program; reuse separately recorded shared-fixture evidence')
    p.add_argument('--program-manifest', type=Path)
    args = p.parse_args()
    test_root = args.root.resolve()
    allowed = (ROOT / '_manager/local').resolve()
    if not test_root.is_relative_to(allowed) or test_root == allowed or test_root.exists():
        raise ValueError('Use a new directory strictly below _manager/local')
    payload = json.loads((args.payload / 'saber-installation.json').read_text(encoding='utf-8'))
    match = re.fullmatch(r'setup\.([0-9]{3})', payload['installerRevision'])
    if not match:
        raise ValueError('Invalid installer revision')
    label = match.group(1)
    defines = [f'/DSetupLabel={label}', f'/DSetupNumber={int(label)}']
    # Do not run the regular installer on top of an existing per-user installation.
    check_id = APP_ID
    side_by_side = False
    if not args.shared_only:
        try:
            no_existing_registration(APP_ID)
        except RuntimeError:
            check_id = APP_ID + '.RuntimeFixture'
            no_existing_registration(check_id)
            side_by_side = True
    no_existing_registration(FIXTURE_ID)
    test_root.mkdir(parents=True)
    protected = [Path('D:/CodexData/skills-data/english-vocabulary-story/vocabulary.sqlite3'),
                 Path('D:/CodexData/skills/english-vocabulary-story/scripts/vocab_story.py'),
                 Path('D:/CodexData/skills/english-vocabulary-story/SKILL.md')]
    before = {str(path): sha(path) for path in protected}
    program = test_root / '自选位置 with spaces' / 'saber Studio'
    result = {'status': 'in_progress', 'installerSha256': sha(args.installer),
              'installedDirectory': str(program), 'scope': 'shared-fixture-only' if args.shared_only else 'installed-program-only' if args.program_only else 'full',
              'protectedBefore': before}
    result_path = test_root / 'RESULT.json'

    def checkpoint():
        result_path.write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding='utf-8')

    checkpoint()
    try:
        if not args.shared_only:
            receipt = json.loads((args.payload / 'saber-installation.json').read_text(encoding='utf-8'))
            manifest_path = args.program_manifest or (Path(receipt['programRoot']).parent / 'FILE_HASHES.json')
            if sha(manifest_path) != receipt['programFileManifestSha256']:
                raise ValueError('The program manifest must match the installer preparation receipt')
            candidate = args.installer.resolve()
            result['testedDistributionBinary'] = not side_by_side
            if side_by_side:
                # Same script, program and docs. Only the test AppId and output name differ.
                folder = test_root / 'isolated-compiler'
                folder.mkdir()
                run([args.compiler, '/Q', *defines, f'/DPayloadRoot={args.payload.resolve()}',
                     f"/DProgramRoot={receipt['programRoot']}", f'/DInstallerAppId={check_id}',
                     '/DOutputName=runtime-test', f'/DOutputRoot={folder}', ROOT / '_manager/installer/SaberStudio.iss'],
                    test_root / 'isolated-compile.log', timeout=900)
                candidate = folder / 'runtime-test.exe'
            result['testedInstallerSha256'] = sha(candidate)
            checkpoint()
            install(candidate, program, test_root / 'full-install.log')
            manifest = json.loads(manifest_path.read_text(encoding='utf-8-sig'))
            result['installedFilesMatched'] = verify_installed_files(program, manifest)
            installed_docs = {}
            for source in sorted((args.payload / 'docs').rglob('*')):
                if source.is_file():
                    relative = source.relative_to(args.payload / 'docs')
                    digest = sha(program / 'docs' / relative)
                    if digest != sha(source):
                        raise RuntimeError(f'Installed documentation differs: {relative}')
                    installed_docs[relative.as_posix()] = digest
            result['installedDocumentation'] = installed_docs
            result['guideInstalled'] = 'saber-Studio-Windows-使用教程.pdf' in installed_docs
            if not result['guideInstalled']:
                raise RuntimeError('The PDF tutorial is missing from the installer payload')
            checkpoint()
            # Existing gate exercises the NEW installed path with no developer Python
            # on child PATH: shared API, GUI liveness, real generation, and package.
            runtime_log = test_root / 'installed-runtime.log'
            run([sys.executable, ROOT / 'desktop-studio/tools/verify_frozen.py', program / 'SaberStudio.exe'],
                runtime_log, timeout=300)
            result['installedRuntime'] = 'PASS; see installed-runtime.log and referenced RESULT.json'
            checkpoint()
            uninstall(program, test_root / 'full-uninstall.log')
            result['programUninstalled'] = True
            checkpoint()

        if args.program_only:
            no_existing_registration(check_id)
            if {str(path): sha(path) for path in protected} != before:
                raise RuntimeError('Production shared data changed; investigate before delivery')
            result.update(status='PASS', productionSharedFilesUnchanged=True,
                          testUninstallRegistrationsRemoved=True,
                          wizardInteraction='separate native UI observation required')
            print(json.dumps(result, ensure_ascii=True))
            return

        fixture_payload = test_root / 'fixture-payload'
        fixture_payload.mkdir()
        for dirname in ('skill', 'seed'):
            shutil.copytree(args.payload / dirname, fixture_payload / dirname)
        (fixture_payload / 'docs').mkdir()
        (fixture_payload / 'docs/fixture.txt').write_text('Isolated installer fixture', encoding='utf-8')
        for filename in ('INSTALL-NOTES.txt', 'saber-installation.json'):
            shutil.copy2(args.payload / filename, fixture_payload / filename)
        stub = fixture_payload / 'SaberStudio.exe'
        stub.write_bytes(b'INSTALLER FIXTURE ONLY - not an executable\r\n')
        (fixture_payload / 'program-files.iss').write_text(
            f'Source: "{stub}"; DestDir: "{{app}}"; Flags: ignoreversion\n', encoding='utf-8-sig')
        shared = test_root / 'isolated shared'
        fixture_out = test_root / 'fixture-compiler'
        fixture_out.mkdir()
        run([args.compiler, '/Q', *defines, f'/DPayloadRoot={fixture_payload}',
             f'/DProgramRoot={fixture_payload}', f'/DSharedRoot={shared}',
             f'/DInstallerAppId={FIXTURE_ID}', '/DOutputName=installer-fixture',
             f'/DOutputRoot={fixture_out}', ROOT / '_manager/installer/SaberStudio.iss'],
            test_root / 'fixture-compile.log')
        fixture_exe = fixture_out / 'installer-fixture.exe'
        fixture_program = test_root / 'fixture program'
        install(fixture_exe, fixture_program, test_root / 'bootstrap-install.log')
        restored = shared / 'skills-data/english-vocabulary-story/vocabulary.sqlite3'
        skill_script = shared / 'skills/english-vocabulary-story/scripts/vocab_story.py'
        if sha(restored) != sha(args.payload / 'seed/vocabulary.sqlite3'):
            raise RuntimeError('Restored snapshot differs')
        if sha(skill_script) != sha(args.payload / 'skill/scripts/vocab_story.py'):
            raise RuntimeError('Restored external Skill differs')
        result['firstTimeSharedProvisioning'] = 'PASS (isolated compile-time root)'
        # Simulate later local maintenance. Reinstall must not replace either file.
        with sqlite3.connect(restored) as connection:
            connection.execute('CREATE TABLE installer_validation_marker(value TEXT)')
            connection.execute("INSERT INTO installer_validation_marker VALUES ('keep')")
        with skill_script.open('a', encoding='utf-8') as file:
            file.write('\n# Isolated installer preservation test\n')
        newer = (sha(restored), sha(skill_script))
        install(fixture_exe, fixture_program, test_root / 'reinstall.log')
        if (sha(restored), sha(skill_script)) != newer:
            raise RuntimeError('Reinstall replaced shared maintenance/data')
        result['reinstallPreservesNewerSharedData'] = True
        uninstall(fixture_program, test_root / 'fixture-uninstall.log')
        if (sha(restored), sha(skill_script)) != newer:
            raise RuntimeError('Uninstall removed or changed shared data')
        result['uninstallPreservesBootstrappedSharedData'] = True
        if not args.shared_only:
            no_existing_registration(check_id)
        no_existing_registration(FIXTURE_ID)
        if {str(path): sha(path) for path in protected} != before:
            raise RuntimeError('Production shared data changed; investigate before delivery')
        result['productionSharedFilesUnchanged'] = True
        result['testUninstallRegistrationsRemoved'] = True
        result['status'] = 'PASS'
        result['wizardInteraction'] = 'separate native UI observation required'
    except Exception as error:
        result['status'] = 'FAIL'
        result['error'] = str(error)
        raise
    finally:
        checkpoint()
    print(json.dumps(result, ensure_ascii=True))


if __name__ == '__main__':
    main()
