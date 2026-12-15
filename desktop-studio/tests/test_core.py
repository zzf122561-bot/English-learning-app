import copy
import datetime as dt
import json
import struct
import wave
import zipfile

import pytest
from docx import Document

from studio.contracts import (StudioError, article_id, clean_english, dumps, loads,
                              normalize_document, paragraph_id, spoken_sha, validate_document)
from studio.package import export_package, validate_package, wav_frames
from studio.storage import Library, review_matches
from studio.story import parse_docx, write_docx
from studio.worker import process_one


class Tone:
    def synthesize(self, text, config, path):
        import math
        with wave.open(str(path), "wb") as f:
            f.setparams((1, 2, 24000, 0, "NONE", ""))
            f.writeframes(b"".join(struct.pack("<h", int(2000 * math.sin(i / 12))) for i in range(2400)))


class Fail:
    def synthesize(self, text, config, path):
        path.write_bytes(b"partial")
        raise RuntimeError("synthetic engine failure")


def test_cross_platform_identity(identity_fixture):
    doc = identity_fixture["document"]
    assert article_id(doc) == identity_fixture["articleId"]
    for p, expected in zip(doc["paragraphs"], identity_fixture["paragraphs"], strict=True):
        assert paragraph_id(p) == expected["paragraphId"]
        assert clean_english(p) == expected["cleanEnglish"]
        assert spoken_sha(p) == expected["spokenTextSha256"]
    changed = copy.deepcopy(doc)
    changed["title"] = "A new title"
    assert article_id(changed) == article_id(doc)
    changed["paragraphs"][0]["english"] += "!"
    assert article_id(changed) != article_id(doc)
    assert "3.14" in clean_english(doc["paragraphs"][0])


@pytest.mark.parametrize("change", ["surrogate", "duplicate", "overlap", "offset", "version"])
def test_invalid_document(identity_fixture, change):
    d = copy.deepcopy(identity_fixture["document"])
    if change == "surrogate":
        d["paragraphs"][1]["targets"][0]["englishStart"] = 1
    elif change == "duplicate":
        d["paragraphs"][1]["targets"][0]["key"] = "A0001"
    elif change == "overlap":
        d["paragraphs"][0]["targets"] *= 2
    elif change == "offset":
        d["paragraphs"][0]["targets"][0]["englishEnd"] = 10000
    else:
        d["format"] = "v2"
    with pytest.raises(StudioError):
        validate_document(d)


def test_normalization_recalculates_offset(identity_fixture):
    doc = copy.deepcopy(identity_fixture["document"])
    p = doc["paragraphs"][0]
    p["english"] = "e\u0301 " + p["english"]
    for t in p["targets"]:
        t["englishStart"] += 3
        t["englishEnd"] += 3
    norm = normalize_document(doc)
    assert norm["paragraphs"][0]["targets"][0]["englishStart"] == 5
    assert clean_english(norm["paragraphs"][0]).startswith("é An apple")


@pytest.mark.parametrize("raw", ['{"a":1,"a":2}', '{"x":NaN}', '{"x":Infinity}'])
def test_strict_json(raw):
    with pytest.raises(StudioError):
        loads(raw)


@pytest.mark.parametrize("raw", [b'\xef\xbb\xbf{}', '{}'.encode('utf-16')])
def test_json_utf8_without_bom(raw):
    with pytest.raises(StudioError):
        loads(raw)


def test_soft_break_preserved_in_docx(tmp_path, identity_fixture):
    doc = copy.deepcopy(identity_fixture["document"])
    doc["paragraphs"][0]["english"] += "\nOrdinary line 2026."
    path = tmp_path / "soft-break.docx"
    write_docx(doc, path)
    parsed = parse_docx(path)
    assert parsed == doc
    assert clean_english(parsed["paragraphs"][0]).endswith("\nOrdinary line 2026.")


def test_docx_roundtrip(source_docx, identity_fixture, tmp_path):
    assert parse_docx(source_docx) == identity_fixture["document"]
    second = tmp_path / "second.docx"
    write_docx(parse_docx(source_docx), second)
    assert parse_docx(second) == parse_docx(source_docx)


@pytest.mark.parametrize("breakage", ["bold", "prefix", "title", "empty", "table", "list", "mismatch"])
def test_strict_docx_rejection(source_docx, breakage):
    doc = Document(source_docx)
    if breakage == "bold":
        next(r for r in doc.paragraphs[1].runs if r.bold).bold = False
    elif breakage == "prefix":
        doc.paragraphs[2].runs[0].text = "译文："
    elif breakage == "title":
        doc.core_properties.title = "different"
    elif breakage == "empty":
        doc.add_paragraph()
    elif breakage == "table":
        doc.add_table(rows=1, cols=1)
    elif breakage == "list":
        from docx.oxml import OxmlElement
        doc.paragraphs[1]._p.get_or_add_pPr().append(OxmlElement("w:numPr"))
    else:
        next(r for r in doc.paragraphs[2].runs if r.bold).text = "A9999. 苹果"
    doc.save(source_docx)
    with pytest.raises(StudioError):
        parse_docx(source_docx)


def test_approved_synthetic_fixture():
    from pathlib import Path
    folder = Path("D:/Codex_Project/Codex_EnglishApp/short-story-generator/fixtures/story-docx-v1/20261014")
    path = folder / "（A0001-A0004）20261014.docx"
    if not path.exists():
        pytest.skip("授权合成 fixture 不在本机")
    expected = json.loads(path.with_suffix(".expected.json").read_text(encoding="utf-8"))
    parsed = parse_docx(path)
    assert [clean_english(p) for p in parsed["paragraphs"]] == expected["english_paragraphs_without_ids"]
    assert parsed["paragraphs"][1]["targets"][0]["chineseStart"] > parsed["paragraphs"][1]["targets"][1]["chineseStart"]


def test_job_recovery_and_failed_replace(library, source_docx, config):
    identity, created = library.import_docx(source_docx)
    assert created
    assert library.import_docx(source_docx) == (identity, False)
    job = library.enqueue(identity, config)
    config["speed"] = 1.5
    first = library.claim()
    assert first["config"]["speed"] == 1.0
    process_one(library, first, Tone())
    second = library.claim()
    assert second["paragraph_index"] == 1
    # System interruption leaves the completed paragraph intact.
    library.recover()
    second = library.claim()
    assert second["paragraph_index"] == 1
    process_one(library, second, Tone())
    before = library.audio(identity)[0]
    path = library.path(before["relative_path"])
    old_bytes = path.read_bytes()
    redo = library.enqueue(identity, first["config"], [0])
    with pytest.raises(RuntimeError):
        process_one(library, library.claim(), Fail())
    assert path.read_bytes() == old_bytes
    assert library.audio(identity)[0] == before
    assert library.jobs()[0]["state"] == "failed"
    library.control(redo, "retry")
    process_one(library, library.claim(), Tone())
    assert library.audio(identity)[0]["relative_path"] != before["relative_path"]
    assert not path.exists()
    assert all(j["state"] == "completed" for j in library.jobs())


def test_paused_tasks_remain_paused(library, source_docx, config):
    identity, _ = library.import_docx(source_docx)
    job = library.enqueue(identity, config)
    task = library.claim()
    library.control(job, "pause")
    process_one(library, task, Tone())
    library.recover()
    assert library.claim() is None
    assert library.jobs()[0]["state"] == "paused"
    library.control(job, "resume")
    assert library.claim()["paragraph_index"] == 1


def test_pause_during_crash(library, source_docx, config):
    identity, _ = library.import_docx(source_docx)
    job = library.enqueue(identity, config)
    library.claim()
    library.control(job, "pause")
    library.recover()
    assert library.claim() is None
    library.control(job, "resume")
    assert library.claim()["paragraph_index"] == 0


def test_retry_cannot_duplicate_newer_article_job(library, source_docx, config):
    identity, _ = library.import_docx(source_docx)
    first = library.enqueue(identity, config)
    task = library.claim()
    library.fail(task, "synthetic failure")
    second = library.enqueue(identity, config)
    with pytest.raises(StudioError, match="其他待完成"):
        library.control(first, "retry")
    library.control(second, "cancel")
    library.control(first, "retry")
    assert library.claim()["job_id"] == first


def test_cancel_running_retains_old(library, source_docx, config):
    identity, _ = library.import_docx(source_docx)
    job = library.enqueue(identity, config)
    task = library.claim()
    library.control(job, "cancel")
    process_one(library, task, Tone())
    assert library.audio(identity) == {}
    assert library.jobs()[0]["state"] == "cancelled"


def test_deletion_does_not_touch_import_source(library, source_docx, config):
    identity, _ = library.import_docx(source_docx)
    job = library.enqueue(identity, config)
    with pytest.raises(StudioError):
        library.delete_article(identity)
    library.control(job, "cancel")
    library.delete_article(identity)
    assert source_docx.exists()
    assert library.articles() == []
    with pytest.raises(StudioError):
        library.path("../not-owned")


def test_schema_unknown_does_not_destroy(library):
    with library.connection() as con:
        con.execute("PRAGMA user_version=999")
    with pytest.raises(StudioError):
        Library(library.root)
    with library.connection() as con:
        assert con.execute("PRAGMA user_version").fetchone()[0] == 999


def test_review_calendar_midnight_and_reset(library):
    days = [1, 2, 4, 7, 15, 30]
    moment = dt.datetime(2026, 11, 7, 23, 59, 59, tzinfo=dt.timezone(dt.timedelta(hours=8)))
    a = library.review("A0001", "remember", days, moment)
    assert a["due_date"] == "2026-11-08" and a["stage"] == 0
    assert review_matches("A0001", library.review_states(), "due", dt.date(2026, 11, 8))
    assert not review_matches("A0001", library.review_states(), "due", dt.date(2026, 11, 7))
    assert library.review("A0001", "remember", days, moment)["stage"] == 1
    assert library.review("A0001", "fuzzy", days, moment)["due_date"] == "2026-11-08"
    forgotten = library.review("A0001", "forget", days, moment)
    assert forgotten["stage"] == 0 and forgotten["lapses"] == 1
    assert review_matches("A0001", library.review_states(), "difficult")
    library.review("A0001", "reset", days, moment)
    assert review_matches("A0001", library.review_states(), "new")
    with library.connection() as con:
        assert con.execute("SELECT COUNT(*) FROM review_log").fetchone()[0] == 5
        assert "word" not in {r[1] for r in con.execute("PRAGMA table_info(review_state)")}


def test_intervals_change_and_clamp(library):
    for i in range(10):
        result = library.review("A0001", "remember", [1, 2, 4])
    assert result["stage"] == 2
    assert library.review("A0001", "remember", [3])["stage"] == 0
    with pytest.raises(StudioError):
        library.review("A0001", "remember", [2, 1])


def complete(library, source_docx, config):
    identity, _ = library.import_docx(source_docx)
    library.enqueue(identity, config)
    while task := library.claim():
        process_one(library, task, Tone())
    return identity


def test_complete_package(library, source_docx, config, tmp_path):
    identity = complete(library, source_docx, config)
    path = tmp_path / "synthetic.saber.zip"
    manifest = export_package(library, identity, path)
    assert validate_package(path, tmp_path / "stage") == manifest
    assert "modelPath" not in manifest["generation"]
    assert len(manifest["paragraphs"]) == 2


def test_streamed_wav_hash_includes_odd_padding_and_trailing_chunks(library, source_docx, config, tmp_path):
    identity = complete(library, source_docx, config)
    path = library.path(library.audio(identity)[0]["relative_path"])
    wav = path.read_bytes()
    extra = b"JUNK" + struct.pack("<I", 3) + b"abc\x00"
    body = wav[8:12] + extra + wav[12:] + extra
    path.write_bytes(b"RIFF" + struct.pack("<I", len(body)) + body)
    dest = tmp_path / "odd.zip"
    manifest = export_package(library, identity, dest)
    compressed = tmp_path / "deflated.zip"
    with zipfile.ZipFile(dest) as source, zipfile.ZipFile(compressed, "w", zipfile.ZIP_DEFLATED) as target:
        for name in source.namelist():
            target.writestr(name, source.read(name))
    assert validate_package(compressed, tmp_path / "check") == manifest
    damaged = tmp_path / "damaged-padding.zip"
    with zipfile.ZipFile(dest) as source, zipfile.ZipFile(damaged, "w") as target:
        for name in source.namelist():
            raw = source.read(name)
            if name == "audio/000001.wav":
                raw = raw[:-1] + b"!"
            target.writestr(name, raw)
    with pytest.raises(StudioError, match="哈希"):
        validate_package(damaged, tmp_path / "check")


def test_incomplete_or_mixed_package(library, source_docx, config, tmp_path):
    identity, _ = library.import_docx(source_docx)
    with pytest.raises(StudioError):
        export_package(library, identity, tmp_path / "incomplete.zip")
    library.enqueue(identity, config)
    while task := library.claim():
        process_one(library, task, Tone())
    config["speed"] = 1.2
    library.enqueue(identity, config, [1])
    process_one(library, library.claim(), Tone())
    with pytest.raises(StudioError, match="配置不同"):
        export_package(library, identity, tmp_path / "mixed.zip")


def test_export_space_failure_keeps_previous_file(library, source_docx, config, tmp_path, monkeypatch):
    identity = complete(library, source_docx, config)
    path = tmp_path / "existing.zip"
    path.write_bytes(b"previous-success")
    from collections import namedtuple
    usage = namedtuple("usage", "total used free")
    monkeypatch.setattr("studio.package.shutil.disk_usage", lambda p: usage(100, 99, 1))
    with pytest.raises(StudioError, match="空间不足"):
        export_package(library, identity, path)
    assert path.read_bytes() == b"previous-success"


@pytest.mark.parametrize("channels,rate,width", [(2, 24000, 2), (1, 16000, 2), (1, 24000, 1)])
def test_wrong_wav_format_is_rejected(tmp_path, channels, rate, width):
    path = tmp_path / "wrong.wav"
    with wave.open(str(path), "wb") as f:
        f.setparams((channels, width, rate, 0, "NONE", ""))
        f.writeframes(bytes(100 * channels * width))
    with pytest.raises(StudioError):
        wav_frames(path)


@pytest.mark.parametrize("damage", ["duplicate", "hash", "extra", "missing", "wav", "docx", "json"])
def test_corrupt_package_rejected(library, source_docx, config, tmp_path, damage):
    identity = complete(library, source_docx, config)
    source = tmp_path / "good.zip"
    export_package(library, identity, source)
    with zipfile.ZipFile(source) as z:
        content = {n: z.read(n) for n in z.namelist()}
    if damage == "hash":
        content["document.json"] += b" "
    elif damage == "extra":
        content["../escape"] = b"bad"
    elif damage == "missing":
        del content["audio/000001.wav"]
    elif damage in ("wav", "docx"):
        name = "audio/000001.wav" if damage == "wav" else "original.docx"
        content[name] = b"invalid"
        m = loads(content["manifest.json"])
        import hashlib
        for r in m["files"]:
            if r["path"] == name:
                r.update(bytes=len(content[name]), sha256=hashlib.sha256(content[name]).hexdigest())
        content["manifest.json"] = dumps(m).encode()
    elif damage == "json":
        content["manifest.json"] = b'{"format":"saber-study-package-v1","format":"other"}'
    damaged = tmp_path / "damaged.zip"
    with zipfile.ZipFile(damaged, "w") as z:
        for name, raw in content.items():
            z.writestr(name, raw)
        if damage == "duplicate":
            z.writestr("DOCUMENT.JSON", content["document.json"])
    with pytest.raises(StudioError):
        validate_package(damaged, tmp_path / "check")
    assert not list((tmp_path / "check").iterdir())
