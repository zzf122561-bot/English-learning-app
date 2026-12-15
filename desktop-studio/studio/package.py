from __future__ import annotations

import hashlib
import contextlib
import os
import shutil
import struct
import uuid
import zipfile
from pathlib import Path

from .contracts import StudioError, article_id, dumps, loads, paragraph_id, spoken_sha, validate_document
from .settings import validate_generation
from .story import parse_docx

MIB = 1024**2
MAX_TOTAL = 2048 * MIB


@contextlib.contextmanager
def staging_folder(root: Path):
    root = root.resolve()
    root.mkdir(parents=True, exist_ok=True)
    folder = root / ("package-" + uuid.uuid4().hex)
    folder.mkdir()
    try:
        yield folder
    finally:
        # The UUID is generated here, never supplied by a ZIP member.
        if folder.parent == root and folder.is_dir():
            shutil.rmtree(folder)


def file_sha(path: Path) -> str:
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def wav_frames(path: Path) -> int:
    with path.open("rb") as stream:
        return _wav_frames(stream, path.stat().st_size)


def _wav_frames(f, size, digest=None) -> int:
    """File checks can seek. ZIP checks consume and hash even unknown chunks and padding."""
    if size > 256 * MIB or size < 44:
        raise StudioError("WAV 为空或超过 256 MiB")

    def read(length):
        block = f.read(length)
        if len(block) != length:
            raise StudioError("WAV chunk 截断")
        if digest is not None:
            digest.update(block)
        return block

    def skip(length):
        if digest is None:
            f.seek(length, 1)
        else:
            while length:
                length -= len(read(min(length, MIB)))

    head = read(12)
    if head[:4] != b"RIFF" or head[8:] != b"WAVE" or struct.unpack("<I", head[4:8])[0] + 8 != size:
        raise StudioError("WAV RIFF 标头或大小无效")
    fmt, data = None, None
    while f.tell() < size:
        header = read(8)
        kind, length = struct.unpack("<4sI", header)
        if f.tell() + length + (length % 2) > size:
            raise StudioError("WAV chunk 越界")
        if kind == b"fmt ":
            if fmt is not None or length < 16:
                raise StudioError("WAV fmt 重复或过短")
            raw = read(16)
            fmt = struct.unpack("<HHIIHH", raw)
            skip(length - 16)
        else:
            if kind == b"data":
                if data is not None:
                    raise StudioError("WAV 重复 data chunk")
                data = length
            skip(length)
        skip(length % 2)
    if fmt != (1, 1, 24000, 48000, 2, 16) or data is None or data <= 0 or data % 2:
        raise StudioError("音频必须是 24kHz / 单声道 / PCM16，且含完整非空帧")
    return data // 2


def export_package(library, identity: str, destination: Path) -> dict:
    destination = Path(destination)
    doc = library.document(identity)
    original = library.path(f"articles/{identity}/original.docx")
    if parse_docx(original) != doc:
        raise StudioError("保留 DOCX 与结构化正文不一致，拒绝导出学习包")
    audio = library.audio(identity)
    if set(audio) != set(range(len(doc["paragraphs"]))):
        raise StudioError("尚有段落没有成功音频；每段完成后才能导出完整学习包")
    files = [("original.docx", original)]
    config, paragraphs = None, []
    for p in doc["paragraphs"]:
        record = audio[p["index"]]
        current = loads(record["config"])
        validate_generation(current)
        current = {k: v for k, v in current.items() if k != "modelPath"}
        if config is not None and config != current:
            raise StudioError("各段生成配置不同，请按相同设置生成全文后导出")
        config = current
        if record["spoken_sha"] != spoken_sha(p):
            raise StudioError("音频绑定的英文与当前段落不一致")
        path = library.path(record["relative_path"])
        frames = wav_frames(path)
        if frames != record["frames"]:
            raise StudioError("音频帧数与成功记录不一致")
        name = f'audio/{p["index"] + 1:06d}.wav'
        files.append((name, path))
        paragraphs.append(dict(index=p["index"], paragraphId=paragraph_id(p), spokenTextSha256=spoken_sha(p),
                               audioPath=name, frames=frames))
    document_raw = dumps(doc).encode("utf-8")
    if len(document_raw) > 16 * MIB:
        raise StudioError("结构化文档超过 16 MiB")
    entries = [dict(path="document.json", bytes=len(document_raw), sha256=hashlib.sha256(document_raw).hexdigest())]
    entries += [dict(path=name, bytes=path.stat().st_size, sha256=file_sha(path)) for name, path in files]
    manifest = dict(format="saber-study-package-v1", schemaVersion=1, articleId=identity,
                    document="document.json", originalDocx="original.docx", generation=config,
                    paragraphs=paragraphs, files=entries)
    manifest_raw = dumps(manifest).encode("utf-8")
    total = sum(r["bytes"] for r in entries) + len(manifest_raw)
    if total > MAX_TOTAL or len(manifest_raw) > 4 * MIB or len(entries) + 1 > 4099:
        raise StudioError("学习包超过 v1 大小/文件数限制")
    destination.parent.mkdir(parents=True, exist_ok=True)
    if shutil.disk_usage(destination.parent).free < total + 64 * MIB:
        raise StudioError("导出空间不足；需要预计包大小另加 64 MiB")
    temp = destination.with_name(destination.name + "." + uuid.uuid4().hex + ".part")
    try:
        with zipfile.ZipFile(temp, "w", compression=zipfile.ZIP_STORED, allowZip64=True) as z:
            z.writestr("manifest.json", manifest_raw)
            z.writestr("document.json", document_raw)
            for name, path in files:
                z.write(path, name)
        validate_package(temp, library.root / "tmp")
        if temp.stat().st_size > MAX_TOTAL:
            raise StudioError("学习包 ZIP 原始大小超过 2 GiB")
        os.replace(temp, destination)
    finally:
        temp.unlink(missing_ok=True)
    return manifest


def validate_package(source: Path, temp_root: Path) -> dict:
    """Standalone, bounded verifier used by the CLI and before publication."""
    source = Path(source)
    temp_root.mkdir(parents=True, exist_ok=True)
    if source.stat().st_size > MAX_TOTAL:
        raise StudioError("ZIP 原始大小超过 2 GiB")
    with staging_folder(temp_root) as folder:
        stage = Path(folder)
        try:
            with zipfile.ZipFile(source) as z:
                infos = z.infolist()
                names = [i.filename for i in infos]
                if len(names) > 4099 or len({n.casefold() for n in names}) != len(names):
                    raise StudioError("ZIP 条目过多或重复/大小写碰撞")
                declared_total = sum(i.file_size for i in infos)
                if declared_total > MAX_TOTAL or shutil.disk_usage(stage).free < declared_total + 64 * MIB:
                    raise StudioError("ZIP 展开大小超限或磁盘空间不足")
                actual_total = 0
                hashes, sizes, audio_frames, metadata = {}, {}, {}, {}
                for info in infos:
                    name = info.filename
                    allowed = name in ("manifest.json", "document.json", "original.docx") or __import__("re").fullmatch(r"audio/[0-9]{6}\.wav", name)
                    if (not allowed or info.flag_bits & 1 or info.is_dir() or "\\" in name
                            or ((info.external_attr >> 16) & 0o170000) == 0o120000):
                        raise StudioError(f"ZIP 非法条目：{name}")
                    limit = {"manifest.json": 4 * MIB, "document.json": 16 * MIB, "original.docx": 32 * MIB}.get(name, 256 * MIB)
                    if info.file_size > limit:
                        raise StudioError("ZIP 条目大小超限")
                    h = hashlib.sha256()
                    with z.open(info) as inp:
                        if name.startswith("audio/"):
                            audio_frames[name] = _wav_frames(inp, info.file_size, h)
                            count = inp.tell()
                            if inp.read(1):
                                raise StudioError("WAV 尾部存在多余数据")
                        elif name.endswith(".json"):
                            raw = inp.read(limit + 1)
                            count = len(raw)
                            h.update(raw)
                            metadata[name] = raw
                        else:
                            count = 0
                            with (stage / name).open("wb") as out:
                                while block := inp.read(MIB):
                                    count += len(block)
                                    if count > limit:
                                        raise StudioError("ZIP 实际展开预算超限")
                                    h.update(block)
                                    out.write(block)
                    actual_total += count
                    if count != info.file_size or actual_total > MAX_TOTAL:
                        raise StudioError("ZIP 实际展开大小无效")
                    hashes[name], sizes[name] = h.hexdigest(), count
            if not {"manifest.json", "document.json", "original.docx"}.issubset(names):
                raise StudioError("学习包缺少固定文件")
            manifest = loads(metadata.pop("manifest.json"))
            if (manifest.get("format") != "saber-study-package-v1" or type(manifest.get("schemaVersion")) is not int
                    or manifest["schemaVersion"] != 1 or manifest.get("document") != "document.json" or manifest.get("originalDocx") != "original.docx"):
                raise StudioError("学习包版本或固定路径不受支持")
            validate_generation(manifest["generation"])
            entries = manifest.get("files")
            if not isinstance(entries, list) or len(entries) != len(names) - 1:
                raise StudioError("学习包清单文件数不匹配")
            seen = set()
            for entry in entries:
                name = entry.get("path")
                if name == "manifest.json" or name in seen or name not in sizes:
                    raise StudioError("清单重复、自引用或缺文件")
                seen.add(name)
                if type(entry.get("bytes")) is not int or entry["bytes"] != sizes[name] or entry.get("sha256") != hashes[name]:
                    raise StudioError(f"学习包文件大小/哈希不匹配：{name}")
            if seen != set(names) - {"manifest.json"}:
                raise StudioError("ZIP 包含清单未列文件")
            doc = loads(metadata.pop("document.json"))
            validate_document(doc)
            if article_id(doc) != manifest.get("articleId"):
                raise StudioError("学习包文章身份不匹配")
            if parse_docx(stage / "original.docx") != doc:
                raise StudioError("原始 DOCX 与结构化文档不一致")
            rows = manifest.get("paragraphs")
            if not isinstance(rows, list) or len(rows) != len(doc["paragraphs"]) or len(names) != len(rows) + 3:
                raise StudioError("学习包段落/音频数不一致")
            for p, row in zip(doc["paragraphs"], rows, strict=True):
                name = f'audio/{p["index"] + 1:06d}.wav'
                if (row.get("index") != p["index"] or type(row.get("index")) is not int
                        or row.get("audioPath") != name or row.get("paragraphId") != paragraph_id(p)
                        or row.get("spokenTextSha256") != spoken_sha(p)
                        or type(row.get("frames")) is not int or row["frames"] != audio_frames[name]):
                    raise StudioError(f'第 {p["index"] + 1} 段音频/身份无效')
            return manifest
        except (zipfile.BadZipFile, KeyError, TypeError, OSError) as exc:
            raise StudioError(f"学习包结构/文件损坏：{exc}") from exc
