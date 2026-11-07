import copy
import json
import subprocess
import sys
from pathlib import Path

import fitz
import pytest
from docx import Document
from openpyxl import load_workbook

from studio.contracts import StudioError, dumps, loads
from studio.exports import (CardOptions, export_cards_docx, export_cards_pdf, export_csv,
                            export_xlsx, ordered_snapshot)
from studio.processes import command
from studio.settings import SKILL_SCRIPT, VOCAB_DB
from studio.vocabulary import PROTOCOL, Vocabulary


def test_fake_subprocess_pagination_and_filter(vocab_fixture):
    value = loads(vocab_fixture.read_bytes())
    value["pageSize"] = 3
    vocab_fixture.write_text(dumps(value), encoding="utf-8")
    vocab = Vocabulary(vocab_fixture)
    assert len(vocab.records()) == 13
    assert len(vocab.records(usage="used")) == 7
    assert [r["id"] for r in vocab.records(ids=["A0002", "A0001"], query="apple")] == ["A0001"]
    with pytest.raises(StudioError, match="UNKNOWN_ID"):
        vocab.records(ids=["A9999"])
    records, detail = vocab.snapshot(["A0003", "A0001"])
    assert [r["id"] for r in records] == ["A0003", "A0001"]
    assert len(detail) == 2


def test_source_process_entrypoints_are_frozen_safe(monkeypatch):
    import studio.processes as processes
    monkeypatch.setattr(sys, "frozen", True, raising=False)
    assert processes.command("--skill-gateway") == [sys.executable, "--skill-gateway"]
    assert processes.command("--worker", "--data-dir", "C:/path with space/中文")[-1] == "C:/path with space/中文"


def test_adapter_real_external_script_isolated_only(tmp_path):
    """Only Studio's runpy/subprocess connection; the Skill's own test suite is not re-run."""
    if not SKILL_SCRIPT.exists():
        pytest.skip("外部脚本不在本机")
    import runpy
    subject = runpy.run_path(str(SKILL_SCRIPT), run_name="studio_test_setup")
    path = tmp_path / "external-skill-isolated.sqlite3"
    subject["create_test_database"](path)
    vocab = Vocabulary(test_db=path)
    assert vocab.capabilities()["schemaVersion"] == 2
    result = vocab.write("upsert", {"words": [{"word": "apple", "chinese": "苹果"}], "sourceRef": "studio-adapter-only"})
    assert result["records"][0]["id"] == "A0001"
    vocab.write("update_meaning", {"id": "A0001", "chinese": "苹果（接线测试）", "sourceRef": "studio-adapter-only"})
    rows, detail = vocab.snapshot(["A0001"])
    assert rows[0]["chinese"] == "苹果（接线测试）" and detail == []
    assert path.resolve() != VOCAB_DB.resolve()


def test_missing_isolated_database_is_not_created(tmp_path):
    missing = tmp_path / "does-not-exist.sqlite3"
    with pytest.raises(StudioError, match="未创建替代库"):
        Vocabulary(test_db=missing).capabilities()
    assert not missing.exists()


def test_gateway_refuses_nonlocal_test_database():
    with pytest.raises(StudioError):
        Vocabulary(test_db=Path("C:/not-allowed.sqlite3"))


def test_random_order_and_card_answers_match(vocab_fixture, tmp_path):
    rows = Vocabulary(vocab_fixture).records()
    options = CardOptions(per_page=5, randomize=True, seed=118, hide_chinese=True)
    pdf, docx = tmp_path / "cards.pdf", tmp_path / "cards.docx"
    actual_pdf = export_cards_pdf(rows, pdf, options)
    actual_docx = export_cards_docx(rows, docx, options)
    assert actual_pdf == actual_docx
    assert actual_pdf == ordered_snapshot(rows, options)
    assert [r["id"] for r in actual_pdf] != [r["id"] for r in rows]
    receipt = loads(Path(str(pdf) + ".selection.json").read_bytes())
    assert receipt["order"] == [r["id"] for r in actual_pdf]
    assert receipt["cardOptions"]["seed"] == 118
    with fitz.open(pdf) as document:
        assert len(document) == 6
        front = "".join(document[i].get_text() for i in range(3))
        answers = "".join(document[i].get_text() for i in range(3, 6))
        assert "苹果" not in front
        assert "苹果" in answers and "探索" in answers
        assert "默写" in front
        for i, row in enumerate(actual_pdf):
            assert row["id"] in answers
        document[0].get_pixmap(matrix=fitz.Matrix(1, 1)).save(tmp_path / "pdf-front.png")
        document[3].get_pixmap(matrix=fitz.Matrix(1, 1)).save(tmp_path / "pdf-answers.png")
    source = Document(docx)
    assert len(source.tables) == 6
    assert source.tables[0].rows[1].cells[1].text == ""
    assert "苹果" not in "".join(c.text for t in source.tables[:3] for r in t.rows for c in r.cells)
    assert "苹果" in "".join(c.text for t in source.tables[3:] for r in t.rows for c in r.cells)
    for table in source.tables:
        assert len(table.columns) == 3
        assert table.autofit is False


def test_card_long_meaning_rejected_instead_of_clipped(vocab_fixture, tmp_path):
    row = Vocabulary(vocab_fixture).records()[0]
    row["chinese"] = "很长的中文释义" * 400
    with pytest.raises(StudioError, match="无法放入"):
        export_cards_pdf([row], tmp_path / "too-long.pdf", CardOptions(per_page=20, font_size=24))
    assert not (tmp_path / "too-long.pdf").exists()


def test_xlsx_and_csv_snapshots(vocab_fixture, tmp_path):
    rows, detail = Vocabulary(vocab_fixture).snapshot(["A0001", "A0003"])
    rows[0]["chinese"] = "=HYPERLINK(恶意)"
    path = tmp_path / "words.xlsx"
    export_xlsx(rows, detail, path)
    wb = load_workbook(path)
    assert wb.sheetnames == ["词条总表", "逐篇使用明细"]
    sheet = wb["词条总表"]
    assert sheet["C2"].data_type == "s" and sheet["C2"].value.startswith("=")
    assert sheet.freeze_panes == "A2"
    assert sheet.auto_filter.ref == "A1:E3"
    assert sheet.column_dimensions["C"].width == 40
    assert wb["逐篇使用明细"].max_row == 3
    assert not any(cell.data_type == "f" for ws in wb for row in ws for cell in row)
    wb.close()
    csv = tmp_path / "words.csv"
    export_csv(rows, detail, csv)
    text = csv.read_text(encoding="utf-8-sig")
    assert "'=HYPERLINK" in text
    assert "信标" in text
    assert (tmp_path / "words-逐篇使用明细.csv").exists()


def test_cli_complete_export(vocab_fixture, tmp_path):
    dest = tmp_path / "cli-cards.pdf"
    proc = subprocess.run(command("--data-dir", str(tmp_path / "cli-data"),
                                  "--isolated-vocabulary", str(vocab_fixture), "export-cards", str(dest),
                                  "--ids", "A0003", "A0001", "--random", "--seed", "70"), capture_output=True, timeout=30)
    assert proc.returncode == 0, proc.stderr
    assert loads(proc.stdout)["exported"] == 2
    assert dest.exists()
