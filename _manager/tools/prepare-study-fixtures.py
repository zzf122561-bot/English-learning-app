"""Create synthetic protocol vectors; never reads private documents or word DB."""
import hashlib
import json
import struct
import unicodedata
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]

def norm(text):
    return unicodedata.normalize("NFC", text.replace("\r\n", "\n").replace("\r", "\n"))

def units(text):
    return len(text.encode("utf-16-le")) // 2

def fields(p):
    result = [str(p["index"]), p["english"], p["chinese"], str(len(p["targets"]))]
    for t in p["targets"]:
        result += [str(t[k]) for k in ("key", "english", "chinese", "englishStart", "englishEnd", "chineseStart", "chineseEnd")]
    return result

def packed_hash(values):
    digest = hashlib.sha256()
    for value in values:
        data = value.encode("utf-8")
        digest.update(struct.pack(">I", len(data)))
        digest.update(data)
    return digest.hexdigest()

def paragraph(index, en, zh, words):
    en, zh = norm(en), norm(zh)
    targets = []
    clean = en
    for key, word, chinese in words:
        word, chinese = norm(word), norm(chinese)
        marked_en, marked_zh = f"{key}. {word}", f"{key}. {chinese}"
        start_en, start_zh = en.index(marked_en), zh.index(marked_zh)
        targets.append(dict(key=key, english=word, chinese=chinese,
            englishStart=units(en[:start_en]), englishEnd=units(en[:start_en + len(marked_en)]),
            chineseStart=units(zh[:start_zh]), chineseEnd=units(zh[:start_zh + len(marked_zh)])))
        clean = clean.replace(marked_en, word, 1)
    return dict(index=index, english=en, chinese=zh, targets=targets), clean

def main():
    values = [
        paragraph(0, "An A0001. apple costs 3.14 in 2026.", "一个A0001. 苹果在2026年卖3.14。", [("A0001", "apple", "苹果")]),
        paragraph(1, "😀 We A0002. explore the cafe\u0301 with Model X100.", "😀 我们带着X100型号设备A0002. 探索咖啡馆。", [("A0002", "explore", "探索")]),
    ]
    document = dict(format="story-document-v1", title="Synthetic Study", paragraphs=[p for p, _ in values])
    vector = dict(document=document, articleId=packed_hash(["story-identity-v1", str(len(values))] + [v for p, _ in values for v in fields(p)]), paragraphs=[dict(index=p["index"], paragraphId=packed_hash(["paragraph-identity-v1"] + fields(p)), cleanEnglish=clean, spokenTextSha256=hashlib.sha256(clean.encode()).hexdigest()) for p, clean in values])
    destination = ROOT / "study-contracts/fixtures/identity-v1.json"
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text(json.dumps(vector, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(vector, ensure_ascii=True, indent=2))

if __name__ == "__main__":
    main()
