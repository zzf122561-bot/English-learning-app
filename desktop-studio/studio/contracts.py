"""Python implementation of study-contracts/STUDY_PACKAGE_V1.md (no vocabulary IDs allocated)."""
from __future__ import annotations

import copy
import hashlib
import json
import re
import struct
import unicodedata


class StudioError(ValueError):
    """An actionable, user-visible validation error."""


def loads(raw: bytes | str):
    if isinstance(raw, bytes):
        if raw.startswith(b"\xef\xbb\xbf"):
            raise StudioError("JSON 必须是无 BOM 的 UTF-8")
        try:
            raw = raw.decode("utf-8")
        except UnicodeError as exc:
            raise StudioError("JSON 必须使用 UTF-8") from exc
    def pairs(values):
        result = {}
        for key, value in values:
            if key in result:
                raise StudioError(f"JSON 重复字段：{key}")
            result[key] = value
        return result

    def bad_number(value):
        raise StudioError(f"JSON 不允许非有限数：{value}")

    try:
        return json.loads(raw, object_pairs_hook=pairs, parse_constant=bad_number)
    except (UnicodeError, json.JSONDecodeError) as exc:
        raise StudioError(f"JSON 格式错误：{exc}") from exc


def dumps(value) -> str:
    return json.dumps(value, ensure_ascii=False, allow_nan=False, separators=(",", ":"))


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def normalize(text: str) -> str:
    return unicodedata.normalize("NFC", text.replace("\r\n", "\n").replace("\r", "\n"))


def u16len(text: str) -> int:
    return len(text.encode("utf-16-le")) // 2


def u16slice(text: str, start: int, end: int) -> str:
    if type(start) is not int or type(end) is not int or not 0 <= start <= end <= u16len(text):
        raise StudioError("UTF-16 目标范围越界")
    try:
        return text.encode("utf-16-le")[start * 2:end * 2].decode("utf-16-le")
    except UnicodeError as exc:
        raise StudioError("UTF-16 目标范围切开了代理对") from exc


def normalize_document(source: dict) -> dict:
    doc = copy.deepcopy(source)
    doc["title"] = normalize(doc["title"])
    for p in doc["paragraphs"]:
        for lang in ("english", "chinese"):
            text = p[lang]
            for t in p["targets"]:
                for suffix in ("Start", "End"):
                    t[lang + suffix] = u16len(normalize(u16slice(text, 0, t[lang + suffix])))
                t[lang] = normalize(t[lang])
            p[lang] = normalize(text)
    validate_document(doc)
    return doc


def validate_document(doc: dict):
    if not isinstance(doc, dict) or doc.get("format") != "story-document-v1":
        raise StudioError("不支持的文档格式")
    title = doc.get("title")
    if not isinstance(title, str) or not title.strip() or title != normalize(title):
        raise StudioError("文档标题为空或未规范化")
    paragraphs = doc.get("paragraphs")
    if not isinstance(paragraphs, list) or not 1 <= len(paragraphs) <= 4096:
        raise StudioError("文档自然段必须为 1–4096 段")
    seen = set()
    for i, p in enumerate(paragraphs):
        if type(p.get("index")) is not int or p["index"] != i:
            raise StudioError(f"第 {i + 1} 段：段落序号不连续")
        for lang in ("english", "chinese"):
            text = p.get(lang)
            if not isinstance(text, str) or not text.strip() or normalize(text) != text:
                raise StudioError(f"第 {i + 1} 段：{lang} 为空或未规范化")
        targets = p.get("targets")
        if not isinstance(targets, list):
            raise StudioError(f"第 {i + 1} 段：targets 必须为数组")
        ends = {"english": 0, "chinese": 0}
        for t in targets:
            key = t.get("key")
            if not isinstance(key, str) or not re.fullmatch(r"A[0-9]{4,}", key) or key in seen:
                raise StudioError(f"第 {i + 1} 段：无效或重复目标编号 {key}")
            seen.add(key)
            for lang in ("english", "chinese"):
                value = t.get(lang)
                if not isinstance(value, str) or not value.strip():
                    raise StudioError(f"第 {i + 1} 段：{key} 缺少 {lang}")
                start, end = t.get(lang + "Start"), t.get(lang + "End")
                if u16slice(p[lang], start, end) != f"{key}. {value}":
                    raise StudioError(f"第 {i + 1} 段：{key} 的 {lang} 范围与文字不一致")
                if lang == "english":
                    if start < ends[lang]:
                        raise StudioError(f"第 {i + 1} 段：英文目标交叠或未按位置排序")
                    ends[lang] = end
        for t in sorted(targets, key=lambda t: t["chineseStart"]):
            if t["chineseStart"] < ends["chinese"]:
                raise StudioError(f"第 {i + 1} 段：中文目标交叠")
            ends["chinese"] = t["chineseEnd"]


def clean_english(p: dict) -> str:
    parts, cursor = [], 0
    for t in p["targets"]:
        if u16slice(p["english"], t["englishStart"], t["englishEnd"]) != f'{t["key"]}. {t["english"]}':
            raise StudioError("英文目标位置无效，拒绝生成")
        parts += [u16slice(p["english"], cursor, t["englishStart"]), t["english"]]
        cursor = t["englishEnd"]
    return "".join(parts) + u16slice(p["english"], cursor, u16len(p["english"]))


def fields(p: dict) -> list[str]:
    result = [str(p["index"]), p["english"], p["chinese"], str(len(p["targets"]))]
    for t in p["targets"]:
        result += [str(t[k]) for k in ("key", "english", "chinese", "englishStart", "englishEnd", "chineseStart", "chineseEnd")]
    return result


def packed_hash(values: list[str]) -> str:
    h = hashlib.sha256()
    for value in values:
        data = value.encode("utf-8")
        h.update(struct.pack(">I", len(data)))
        h.update(data)
    return h.hexdigest()


def paragraph_id(p: dict) -> str:
    return packed_hash(["paragraph-identity-v1"] + fields(p))


def article_id(doc: dict) -> str:
    validate_document(doc)
    return packed_hash(["story-identity-v1", str(len(doc["paragraphs"]))] + [x for p in doc["paragraphs"] for x in fields(p)])


def spoken_sha(p: dict) -> str:
    return sha(clean_english(p).encode("utf-8"))
