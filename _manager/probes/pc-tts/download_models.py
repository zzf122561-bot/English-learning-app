"""Download only fixed public model artifacts. No authentication or user text."""
import argparse
import hashlib
import json
import subprocess
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
LOCAL = ROOT / '_manager/local/pc-tts-audition'
K_REV = 'f3ff3571791e39611d31c381e3a41a3af07b4987'
P_REV = 'a7056f505a4a8ca72d8b5fb1440071d6f1a35739'
TOKEN_REV = '00eac05ed3d16bdc3f6b5d598874019c34a89214'
plans = {
    'kokoro': [('hexgrad/Kokoro-82M', K_REV, remote, local) for remote, local in [
        ('config.json', 'config.json'), ('kokoro-v1_0.pth', 'model.pth'),
        ('voices/af_heart.pt', 'af_heart.pt'), ('README.md', 'MODEL_CARD.md')]],
    'pocket': [('kyutai/pocket-tts-without-voice-cloning', rev, remote, local) for rev, remote, local in [
        (P_REV, 'languages/english/model.safetensors', 'model.safetensors'),
        (TOKEN_REV, 'languages/english/tokenizer.json', 'tokenizer.json'),
        (P_REV, 'languages/english/embeddings/alba.safetensors', 'alba.safetensors'),
        (P_REV, 'README.md', 'MODEL_CARD.md')]],
}

def sha256(path):
    with path.open('rb') as handle:
        return hashlib.file_digest(handle, 'sha256').hexdigest()

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('engine', choices=plans)
    args = parser.parse_args()
    dest = LOCAL / 'models' / args.engine
    dest.mkdir(parents=True, exist_ok=True)
    manifest_path = dest / 'sources.json'
    old = json.loads(manifest_path.read_text()) if manifest_path.exists() else []
    saved = []
    for repo, rev, remote, name in plans[args.engine]:
        url = f'https://huggingface.co/{repo}/resolve/{rev}/{remote}'
        target = dest / name
        previous = next((r for r in old if r['file'] == name and r['url'] == url), None)
        if target.exists() and (not previous or sha256(target) != previous['sha256']):
            raise RuntimeError(f'Unverified existing model file: {name}')
        started = time.perf_counter()
        if not target.exists():
            print(f'Downloading {args.engine}/{name}', flush=True)
            temp = target.with_suffix(target.suffix + '.part')
            subprocess.run(['curl.exe', '--fail', '--location', '--silent', '--show-error',
                            '--connect-timeout', '25', '--max-time', '900', '--retry', '2',
                            url, '--output', str(temp)], check=True)
            temp.rename(target)
        saved.append({'file': name, 'repository': repo, 'revision': rev, 'url': url,
                      'bytes': target.stat().st_size, 'sha256': sha256(target),
                      'download_seconds': round(time.perf_counter()-started, 3)})
        manifest_path.write_text(json.dumps(saved, indent=2), encoding='utf-8')
        print(json.dumps(saved[-1]), flush=True)
