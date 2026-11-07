"""Render a self-contained, private audition page; no CDN, server, or uploads."""
import argparse
import html
import json
from pathlib import Path
import zipfile

ROOT = Path(__file__).resolve().parents[3]

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--run', default='2026-11-07-audition001')
    args = parser.parse_args()
    base = ROOT / '_manager/artifacts/pc-tts' / args.run
    reports = {name: json.loads((base / name / 'RESULT.json').read_text(encoding='utf-8'))
               for name in ('kokoro', 'pocket')}
    inputs = json.loads((base / 'kokoro/inputs.json').read_text(encoding='utf-8'))
    cards = []
    summary = []
    for name, report in reports.items():
        elapsed = sum(r['generation_seconds'] for r in report['results'])
        duration = sum(r['audio_seconds'] for r in report['results'])
        summary.append(f'<div class="metric"><b>{name.title()} · {html.escape(report["voice"])}</b>'
                       f'<strong>{elapsed:.1f} 秒</strong><span>生成 {duration:.1f} 秒音频 · '
                       f'约 {duration/elapsed:.2f} 倍实时速度</span>'
                       f'<small>模型加载另计 {report["load_seconds"]:.1f} 秒；CPU {report["threads"]} 线程</small></div>')
    for sample in inputs:
        players = []
        for name, report in reports.items():
            result = next(r for r in report['results'] if r['id'] == sample['id'])
            players.append(f'<div class="player"><b>{name.title()} · {html.escape(report["voice"])}</b>'
                           f'<p>生成 {result["generation_seconds"]:.1f} 秒 · 音频 {result["audio_seconds"]:.1f} 秒</p>'
                           f'<audio controls preload="metadata" src="{name}/{sample["id"]}.wav"></audio>'
                           f'<a href="{name}/{sample["id"]}.wav" download>保存 WAV</a></div>')
        cards.append(f'<section><h2>{html.escape(sample["label"])}</h2><p class="text">{html.escape(sample["text"])}</p>'
                     f'<div class="players">{"".join(players)}</div></section>')
    document = '''<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>saber · 电脑语音试听</title><style>
:root{color-scheme:light}*{box-sizing:border-box}body{margin:0;background:#f3f2ed;color:#222b31;font:16px/1.6 system-ui,sans-serif}
main{max-width:1100px;margin:auto;padding:40px 24px 80px}header{margin-bottom:30px}.eyebrow{color:#516756;letter-spacing:.15em;font-size:13px;font-weight:700}h1{font-size:36px;margin:8px 0}h2{font-size:21px;margin:0 0 16px}.hint{color:#566269;max-width:800px}
.summary,.players{display:grid;grid-template-columns:1fr 1fr;gap:20px}.metric,section{background:#fff;border:1px solid #dce0da;border-radius:18px;padding:24px}.metric strong{display:block;font-size:32px;color:#42614e}.metric span,.metric small{display:block}.metric small{color:#68716c;margin-top:8px}
section{margin-top:24px}.text{font-family:Georgia,serif;font-size:19px;line-height:1.8;color:#33413a}.player{padding:18px;background:#f6f7f3;border-radius:12px}.player p{font-size:14px;color:#58645d;margin:6px 0 12px}audio{width:100%}a{color:#345c47;font-size:14px}.toolbar{display:flex;gap:15px;align-items:center;flex-wrap:wrap;margin-top:24px}select,button{padding:8px 12px;border:1px solid #b6c4b9;background:#fff;border-radius:8px;font:inherit}
footer{margin-top:28px;color:#647068;font-size:14px}@media(max-width:680px){.summary,.players{grid-template-columns:1fr}main{padding:24px 16px}h1{font-size:28px}}
</style><main><header><div class="eyebrow">SABER / LOCAL VOICE AUDITION</div><h1>先听声音，再选引擎</h1>
<p class="hint">两套模型在同一台电脑上串行、离线生成同样的三段英文。先比较第一段的词语清晰度，再听对话停顿和数字。速度是本次实测，声音自然度由你试听判断。</p></header>
<div class="summary">SUMMARY</div><div class="toolbar"><label>试听倍速 <select id="rate"><option value="0.85">0.85×</option><option selected value="1">1.0×</option><option value="1.15">1.15×</option><option value="1.25">1.25×</option></select></label><button id="stop">暂停全部</button>
<a href="kokoro/all-three.wav">Kokoro 三段连听</a><a href="pocket/all-three.wav">Pocket 三段连听</a></div>CARDS
<footer>音频均为本机生成的 24 kHz 单声道 WAV。第一段来自既有授权样例，另两段为合成测试文本。所有正文、音频与下载权重仅保存在本机；本次没有改动 Android App。首次生成与后续两段的耗时包含在各段结果中，下载和初始化时间不计入生成耗时。</footer></main>
<script>const players=[...document.querySelectorAll('audio')];players.forEach(p=>p.addEventListener('play',()=>players.forEach(q=>{if(q!==p)q.pause()})));document.querySelector('#rate').addEventListener('change',e=>players.forEach(p=>p.playbackRate=Number(e.target.value)));document.querySelector('#stop').addEventListener('click',()=>players.forEach(p=>p.pause()));</script></html>'''
    page = base / '试听对比.html'
    page.write_text(document.replace('SUMMARY', ''.join(summary)).replace('CARDS', ''.join(cards)), encoding='utf-8')
    archive = base.parent / (args.run + '.zip')
    if archive.exists():
        raise RuntimeError('Refusing to overwrite audition ZIP')
    with zipfile.ZipFile(archive, 'x', compression=zipfile.ZIP_DEFLATED) as bundle:
        for path in sorted(base.rglob('*')):
            if path.is_file():
                bundle.write(path, path.relative_to(base))
    print(json.dumps({'page': str(page), 'zip': str(archive)}, ensure_ascii=False))

if __name__ == '__main__':
    main()
