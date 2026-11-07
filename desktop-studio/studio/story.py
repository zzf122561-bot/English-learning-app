"""Strict story-docx-v1 reader/writer. All import failures identify a Word paragraph."""
from __future__ import annotations

import re
import zipfile
from pathlib import Path

from docx import Document
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Pt

from .contracts import StudioError, normalize, u16len, u16slice, validate_document

PREFIX = "【中文译文】"
MARKER = re.compile(r"(A[0-9]{4,})\. (.+)", re.DOTALL)
WORD = re.compile(r"[A-Za-z]+(?:['’\-][A-Za-z]+)*\Z")


def preflight(path: Path):
    if path.stat().st_size > 32 * 1024**2:
        raise StudioError("DOCX 超过 32 MiB 上限")
    try:
        with zipfile.ZipFile(path) as z:
            names = set()
            total = 0
            for info in z.infolist():
                name = info.filename
                if name.casefold() in names or name.startswith("/") or "\\" in name or ".." in name.split("/"):
                    raise StudioError("DOCX 包含重复或不安全条目")
                names.add(name.casefold())
                if info.flag_bits & 1 or (info.external_attr >> 16) & 0o170000 == 0o120000:
                    raise StudioError("DOCX 不允许加密或链接条目")
                total += info.file_size
                if total > 256 * 1024**2 or info.file_size > 64 * 1024**2:
                    raise StudioError("DOCX 展开内容超出安全上限")
            # Stream actual bytes as well as checking ZIP declarations.
            actual = 0
            for info in z.infolist():
                with z.open(info) as f:
                    while block := f.read(1024**2):
                        actual += len(block)
                        if actual > 256 * 1024**2:
                            raise StudioError("DOCX 实际展开内容超限")
    except zipfile.BadZipFile as exc:
        raise StudioError("DOCX 压缩内容损坏") from exc


def parse_docx(path: str | Path) -> dict:
    path = Path(path)
    preflight(path)
    try:
        source = Document(path)
    except Exception as exc:
        raise StudioError(f"无法打开 DOCX：{exc}") from exc
    body = source.element.body
    forbidden = ("tbl", "txbxContent", "drawing", "pict", "altChunk", "ins", "del", "hyperlink", "fldSimple")
    for tag in forbidden:
        if body.xpath(f".//w:{tag}"):
            raise StudioError(f"DOCX 包含不支持的 {tag} 结构；请用 story-docx-v1 生成器导出")
    paragraphs = source.paragraphs
    if len(paragraphs) < 3 or len(paragraphs) % 2 != 1:
        raise StudioError("Word 段落 1：需要标题及成对英文/中文自然段，不接受空白补段")
    if (len(paragraphs) - 1) // 2 > 4096:
        raise StudioError("DOCX 自然段超过 4096 段")
    for n, p in enumerate(paragraphs, 1):
        if p._p.xpath("./w:pPr/w:numPr"):
            raise StudioError(f"Word 段落 {n}：不接受列表结构")
        if not p.text.strip():
            raise StudioError(f"Word 段落 {n}：空段不符合格式")
    title_p = paragraphs[0]
    if len(title_p.runs) != 1 or title_p.runs[0].bold is not True:
        raise StudioError("Word 段落 1：标题必须为一个完整加粗 run")
    title = normalize(title_p.text)
    if normalize(source.core_properties.title or "") != title:
        raise StudioError("Word 段落 1：正文标题与文档属性标题不一致")
    result = {"format": "story-document-v1", "title": title, "paragraphs": []}
    seen = set()
    for pair_index in range((len(paragraphs) - 1) // 2):
        parsed = {}
        for lang, p_index in (("english", 1 + pair_index * 2), ("chinese", 2 + pair_index * 2)):
            p = paragraphs[p_index]
            line = p_index + 1
            text = normalize(p.text)
            if lang == "chinese":
                if not text.startswith(PREFIX):
                    raise StudioError(f"Word 段落 {line}：中文段落缺少 {PREFIX}")
                text = text[len(PREFIX):]
            elif text.startswith(PREFIX):
                raise StudioError(f"Word 段落 {line}：应为英文段落")
            if not text.strip():
                raise StudioError(f"Word 段落 {line}：正文为空")
            offset, targets = 0, {}
            for r in p.runs:
                run_text = normalize(r.text)
                if r.bold is True:
                    match = MARKER.fullmatch(run_text)
                    if not match:
                        raise StudioError(f"Word 段落 {line}：加粗 run 必须恰为 A0001. 目标")
                    key, word = match.groups()
                    if key in targets or not word.strip() or (lang == "english" and not WORD.fullmatch(word)):
                        raise StudioError(f"Word 段落 {line}：目标 {key} 重复或不是单词")
                    # Normalize the complete prefix to handle combining marks at run boundaries.
                    start = u16len(normalize(p.text[:offset]))
                    if lang == "chinese":
                        start -= u16len(PREFIX)
                    targets[key] = (word, start, start + u16len(run_text))
                elif re.search(r"A[0-9]{4,}\.", run_text):
                    raise StudioError(f"Word 段落 {line}：编号目标必须完整位于一个加粗 run")
                offset += len(r.text)
            parsed[lang] = (text, targets, line)
        en, ens, enline = parsed["english"]
        zh, zhs, zhline = parsed["chinese"]
        if ens.keys() != zhs.keys():
            raise StudioError(f"Word 段落 {enline}/{zhline}：英中目标编号不对应")
        targets = []
        for key, (word, start, end) in ens.items():
            if key in seen:
                raise StudioError(f"Word 段落 {enline}：全文重复目标 {key}")
            seen.add(key)
            meaning, zstart, zend = zhs[key]
            targets.append(dict(key=key, english=word, chinese=meaning, englishStart=start,
                                englishEnd=end, chineseStart=zstart, chineseEnd=zend))
        result["paragraphs"].append(dict(index=pair_index, english=en, chinese=zh, targets=targets))
    validate_document(result)
    return result


def write_docx(document: dict, path: str | Path):
    """Re-export a work copy; no Skill call and no vocabulary usage write."""
    validate_document(document)
    doc = Document()
    doc.core_properties.title = document["title"]
    normal = doc.styles["Normal"]
    normal.font.name, normal.font.size = "Arial", Pt(11)
    normal.element.rPr.rFonts.set(qn("w:eastAsia"), "Microsoft YaHei")
    doc.add_paragraph().add_run(document["title"]).bold = True
    for p in document["paragraphs"]:
        for lang in ("english", "chinese"):
            paragraph = doc.add_paragraph()
            if lang == "chinese":
                paragraph.add_run(PREFIX)
            cursor = 0
            for t in sorted(p["targets"], key=lambda t: t[lang + "Start"]):
                start, end = t[lang + "Start"], t[lang + "End"]
                paragraph.add_run(u16slice(p[lang], cursor, start)).bold = False
                paragraph.add_run(u16slice(p[lang], start, end)).bold = True
                cursor = end
            paragraph.add_run(u16slice(p[lang], cursor, u16len(p[lang]))).bold = False
    doc.save(path)
