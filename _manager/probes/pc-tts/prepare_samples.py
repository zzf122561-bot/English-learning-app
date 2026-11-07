"""Prepare local-only comparison inputs. Never puts user story text in Git."""
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
LOCAL = ROOT / '_manager/local/pc-tts-audition'
source = ROOT / '_manager/probes/tts-device/app/src/main/assets/probe-sample.txt'
texts = [
    ('01-story', '原有短文第一段，沿用已去编号样例', source.read_text(encoding='utf-8-sig').strip()),
    ('02-dialogue', '合成对话样例，检查停顿与语调',
     '"Are we going the right way?" Mira asked. Leon stopped beside the old bridge and studied the map. '
     '"I think so," he replied, "but we should check before it gets dark." '
     'For a moment, neither of them spoke. Then a distant bell rang, and they both turned toward the sound.'),
    ('03-numbers', '合成说明样例，检查长句、数字与连续朗读',
     'The museum opened in 1998, but its oldest map was drawn more than two hundred years earlier. '
     'At nine thirty on Tuesday morning, the researchers met in a small room on the second floor. '
     'Each ticket cost twelve dollars and fifty cents. Before beginning their work, they checked the temperature, '
     'compared their notes, and carefully examined the faded writing along the edge of the map. '
     'Nothing looked unusual at first, although one tiny detail would soon change their understanding of the whole journey.'),
]
samples = [{'id': key, 'label': label, 'text': text,
            'sha256': hashlib.sha256(text.encode()).hexdigest(),
            'words': len(text.split())} for key, label, text in texts]
LOCAL.mkdir(parents=True, exist_ok=True)
dest = LOCAL / 'samples.json'
if dest.exists() and json.loads(dest.read_text(encoding='utf-8')) != samples:
    raise RuntimeError('Refusing to replace different audition inputs.')
dest.write_text(json.dumps(samples, ensure_ascii=False, indent=2), encoding='utf-8')
print(json.dumps([{'id': s['id'], 'words': s['words'], 'sha256': s['sha256']} for s in samples]))
