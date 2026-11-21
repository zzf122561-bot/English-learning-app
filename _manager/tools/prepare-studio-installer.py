"""Prepare local-only installer inputs without changing application or shared data."""
from __future__ import annotations
import argparse
import hashlib
import json
import shutil
import sqlite3
import subprocess
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / '_manager/artifacts/studio/v0.1.0/test.003'
RELEASE = ROOT / '_manager/releases/studio/v0.1.0' / ARCHIVE.name / 'ARTIFACT.json'
SKILL = Path('D:/CodexData/skills/english-vocabulary-story')
DATABASE = Path('D:/CodexData/skills-data/english-vocabulary-story/vocabulary.sqlite3')
SKILL_FILES = ('SKILL.md', 'agents/openai.yaml', 'scripts/vocab_story.py',
               'scripts/self_test.py', 'scripts/studio_api_test.py',
               'scripts/build_contract_fixture.py')


def sha(path: Path) -> str:
    with path.open('rb') as source:
        return hashlib.file_digest(source, 'sha256').hexdigest()


def prepare(destination: Path, program: Path, manifest_path: Path, program_commit: str) -> dict:
    private_root = (ROOT / '_manager/local').resolve()
    if destination == private_root or not destination.is_relative_to(private_root):
        raise ValueError('Prepare private installer inputs in a new directory below _manager/local')
    if destination.exists():
        raise ValueError('Preserving an existing payload directory; choose a new build ID')
    subprocess.check_call(['git', '-C', str(ROOT), 'cat-file', '-e', program_commit + '^{commit}'])
    manifest = json.loads(manifest_path.read_text(encoding='utf-8-sig'))
    for entry in manifest:
        if not (program / entry['path']).resolve().is_relative_to(program):
            raise ValueError('Invalid program manifest path')
    actual = {p.relative_to(program).as_posix()
              for p in program.rglob('*') if p.is_file()}
    expected = {entry['path'] for entry in manifest}
    # A user-created shortcut beside the archived exe is not a release component.
    # Never recursively package unknown additions to an otherwise fixed archive.
    extras = actual - expected
    if expected - actual or any('/' in p or not p.lower().endswith('.lnk') for p in extras):
        raise ValueError('Archived program file list differs from its release manifest')
    for entry in manifest:
        path = program / entry['path']
        if path.stat().st_size != entry['bytes'] or sha(path) != entry['sha256']:
            raise ValueError(f"Archived program integrity failure: {entry['path']}")
    destination.mkdir(parents=True)
    program_entries = []
    for entry in manifest:
        path = program / entry['path']
        parent = str(Path(entry['path']).parent).replace('/', '\\')
        dest = '{app}' if parent == '.' else '{app}\\' + parent
        # ISCC reads only the immutable release manifest's exact files.
        program_entries.append('Source: "' + str(path).replace('"', '""') +
                               '"; DestDir: "' + dest.replace('"', '""') +
                               '"; Flags: ignoreversion')
    (destination / 'program-files.iss').write_text('\n'.join(program_entries) + '\n', encoding='utf-8-sig')
    (destination / 'skill').mkdir()
    source_hashes = {}
    for name in SKILL_FILES:
        src = SKILL / name
        target = destination / 'skill' / name
        target.parent.mkdir(parents=True, exist_ok=True)
        before = sha(src)
        shutil.copy2(src, target)
        if sha(target) != before or sha(src) != before:
            raise ValueError(f'Skill changed while preparing snapshot: {name}')
        source_hashes[name] = before
    (destination / 'seed').mkdir()
    seed = destination / 'seed/vocabulary.sqlite3'
    # SQLite's backup API takes a consistent snapshot, including committed WAL data.
    # mode=ro ensures this preparation cannot initialize or modify the live database.
    with sqlite3.connect(DATABASE.as_uri() + '?mode=ro', uri=True) as source:
        with sqlite3.connect(seed) as target:
            source.backup(target)
    with sqlite3.connect(seed.as_uri() + '?mode=ro', uri=True) as copy:
        if copy.execute('PRAGMA integrity_check').fetchone()[0] != 'ok':
            raise ValueError('Vocabulary backup integrity check failed')
        tables = {r[0] for r in copy.execute("SELECT name FROM sqlite_master WHERE type='table'")}
        if not {'words', 'story_documents', 'story_word_usage', 'generation_events', 'generation_word_usage', 'word_history'} <= tables:
            raise ValueError('Snapshot lacks required vocabulary/history tables')
        counts = {t: copy.execute('SELECT count(*) FROM ' + t).fetchone()[0]
                  for t in ('words', 'story_documents', 'story_word_usage', 'generation_events', 'generation_word_usage', 'word_history')}
    docs = destination / 'docs'
    docs.mkdir()
    for name in ('saber-Studio-Windows-使用教程.pdf', 'saber-Studio-Windows-使用教程.md',
                 '英语语境短文生成器-交接说明.md'):
        shutil.copy2(ROOT / 'handoff' / name, docs / name)
    shutil.copytree(ROOT / 'handoff/assets', docs / 'assets')
    receipt = {
        'installerRevision': 'setup.001', 'appVersion': '0.1.0',
        'programSourceCommit': program_commit,
        'programRoot': str(program),
        'programFileManifestSha256': sha(manifest_path),
        'programFilesVerified': len(manifest),
        'ignoredArchiveShortcuts': sorted(extras),
        'managerSourceCommit': subprocess.check_output(['git', '-C', str(ROOT), 'rev-parse', 'HEAD'], text=True).strip(),
        'preparedUtc': datetime.now(timezone.utc).isoformat(),
        'sharedSkillFiles': source_hashes, 'seedSha256': sha(seed), 'seedCounts': counts,
        'sharedPolicy': 'fixed canonical paths; bootstrap missing only; preserve existing and on uninstall',
        'privateInstaller': True,
    }
    (destination / 'saber-installation.json').write_text(json.dumps(receipt, ensure_ascii=False, indent=2), encoding='utf-8')
    (destination / 'INSTALL-NOTES.txt').write_text(
        'saber Studio 0.1.0 · 离线安装包 001\n\n'
        '下一页可以选择程序安装位置。包含界面、Python运行库、Kokoro模型、Heart音色和使用教程；不需要另装Python或在线下载模型。\n\n'
        '共享Skill与词库继续固定在 D:\\CodexData 下，因此当前版本需要可写的D盘。选择程序安装目录不会移动共享数据。\n\n'
        '本个人安装包含制作当天的词库一致性快照。已有词库/Skill会保留；仅缺失时首次恢复。快照不会覆盖现有词条、编号与使用历史。请勿公开分发此个人安装包。\n\n'
        '文章、音频、任务和复习记录仍保存在当前用户的本地工作数据目录。卸载只删除安装的程序文件和快捷方式，保留工作数据和共享资源。\n\n'
        '安装前请退出正在运行的Studio。首次安装后，在设置页点击“检查模型”和“检查共享词库接口”。旧任务若保存了旧模型绝对路径，保留旧程序目录直到任务结束，或按教程处理。\n',
        encoding='utf-8-sig')
    return receipt


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('destination', type=Path)
    parser.add_argument('--program-root', type=Path, default=ARCHIVE / 'SaberStudio')
    parser.add_argument('--program-manifest', type=Path, default=ARCHIVE / 'FILE_HASHES.json')
    parser.add_argument('--program-source-commit')
    args = parser.parse_args()
    if args.program_source_commit is None:
        if (args.program_root.resolve() != (ARCHIVE / 'SaberStudio').resolve() or
                args.program_manifest.resolve() != (ARCHIVE / 'FILE_HASHES.json').resolve()):
            parser.error('--program-source-commit is required with a custom program archive')
        args.program_source_commit = json.loads(RELEASE.read_text(encoding='utf-8-sig'))['sourceCommit']
    result = prepare(args.destination.resolve(), args.program_root.resolve(),
                     args.program_manifest.resolve(), args.program_source_commit)
    print(json.dumps(result, ensure_ascii=True))
