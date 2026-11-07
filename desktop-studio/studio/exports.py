"""Snapshot-based vocabulary exports. The blank card column has a fixed physical width."""
from __future__ import annotations

import copy
import csv
import datetime as dt
import io
import math
import os
import random
import uuid
from dataclasses import asdict, dataclass
from pathlib import Path
from xml.sax.saxutils import escape

from .contracts import StudioError, dumps


@dataclass
class CardOptions:
    paper: str = "A4"
    font_size: int = 12
    per_page: int = 8
    blank_percent: int = 36
    show_ids: bool = True
    hide_english: bool = False
    hide_chinese: bool = False
    answers: bool = True
    randomize: bool = False
    seed: int = 42

    def validate(self):
        if self.paper not in ("A4", "Letter") or not 8 <= self.font_size <= 24 or not 2 <= self.per_page <= 20 or not 15 <= self.blank_percent <= 60:
            raise StudioError("卡片纸张/字号/每页数量/留白宽度超出范围")
        if self.hide_chinese and self.hide_english:
            raise StudioError("英文和中文不能同时隐藏")


def ordered_snapshot(records: list[dict], options: CardOptions) -> list[dict]:
    options.validate()
    if not records or len({r["id"] for r in records}) != len(records):
        raise StudioError("请先选择不重复的词条")
    rows = copy.deepcopy(records)
    rows.sort(key=lambda r: int(r["id"][1:]))
    if options.randomize:
        random.Random(options.seed).shuffle(rows)
    return rows


def atomic_write(destination: Path, write):
    destination = Path(destination)
    destination.parent.mkdir(parents=True, exist_ok=True)
    temp = destination.with_name(destination.name + "." + uuid.uuid4().hex + ".part")
    try:
        write(temp)
        os.replace(temp, destination)
    finally:
        temp.unlink(missing_ok=True)


def export_receipt(destination: Path, rows, options=None, usage=None):
    receipt = dict(format="saber-export-selection-v1", exportedAt=dt.datetime.now().astimezone().isoformat(),
                   order=[r["id"] for r in rows], records=rows)
    if options:
        receipt["cardOptions"] = asdict(options)
    if usage is not None:
        receipt["usageDetails"] = usage
    atomic_write(Path(str(destination) + ".selection.json"), lambda p: p.write_text(dumps(receipt), encoding="utf-8"))


def _font():
    from reportlab.pdfbase import pdfmetrics
    from reportlab.pdfbase.ttfonts import TTFont
    name = "StudioChinese"
    if name not in pdfmetrics.getRegisteredFontNames():
        fonts_dir = Path(os.environ.get("WINDIR", "C:/Windows")) / "Fonts"
        for file in ("msyh.ttc", "simsun.ttc", "simhei.ttf"):
            path = fonts_dir / file
            if path.exists():
                try:
                    pdfmetrics.registerFont(TTFont(name, str(path), subfontIndex=0))
                    break
                except Exception:
                    continue
        else:
            raise StudioError("找不到可嵌入的中文字体（微软雅黑/宋体/黑体）；请安装字体后导出")
    return name


def _card_layout(rows, options: CardOptions, reserved_height=132):
    from reportlab.lib.pagesizes import A4, letter
    from reportlab.lib.styles import ParagraphStyle
    from reportlab.platypus import Paragraph
    from reportlab.pdfbase import pdfmetrics
    font = _font()
    page = A4 if options.paper == "A4" else letter
    width, height = page
    usable = width - 72
    blank = usable * options.blank_percent / 100
    side = (usable - blank) / 2
    row_height = (height - reserved_height) / options.per_page
    style = ParagraphStyle("card", fontName=font, fontSize=options.font_size,
                           leading=options.font_size * 1.45, wordWrap="CJK", textColor="#233D50")
    face = pdfmetrics.getFont(font).face
    for row in rows:
        for text in (row["word"], row["chinese"]):
            missing = [c for c in text if not c.isspace() and ord(c) not in face.charToGlyph]
            if missing:
                raise StudioError(f"中文字体不含字符 {missing[0]!r}；未导出缺字卡片")
            _, required = Paragraph(escape(text), style).wrap(side - 22, 10000)
            if required + (options.font_size * 1.5 if options.show_ids else 0) + 16 > row_height:
                raise StudioError(f'{row["id"]} 的内容无法放入当前卡片；请减少每页数量或减小字号')
    return page, [side, blank, side], row_height, style


def export_cards_pdf(records: list[dict], destination: Path, options: CardOptions):
    from reportlab.pdfgen.canvas import Canvas
    from reportlab.platypus import Paragraph
    rows = ordered_snapshot(records, options)
    page_size, widths, row_height, style = _card_layout(rows, options)
    width, height = page_size
    pages_per_section = math.ceil(len(rows) / options.per_page)
    total_pages = pages_per_section * (2 if options.answers else 1)

    def write(path):
        canvas = Canvas(str(path), pagesize=page_size)
        canvas.setTitle("saber 生词记忆卡")
        page_index = 0
        for answers in ([False, True] if options.answers else [False]):
            for offset in range(0, len(rows), options.per_page):
                page_index += 1
                canvas.setFont(style.fontName, 15)
                canvas.setFillColorRGB(0.12, 0.30, 0.39)
                canvas.drawString(36, height - 39, "生词记忆卡 · 答案" if answers else "生词记忆卡")
                canvas.setFont(style.fontName, 8)
                order_label = f"随机种子 {options.seed}" if options.randomize else "编号顺序"
                canvas.drawRightString(width - 36, height - 37, f"{order_label}   {page_index}/{total_pages}")
                y = height - 69
                canvas.setFont(style.fontName, 9)
                for label, x in (("英文", 43), ("默写 / 回忆", 43 + widths[0]), ("中文释义", 43 + widths[0] + widths[1])):
                    canvas.drawString(x, y, label)
                y -= 13
                for index, row in enumerate(rows[offset:offset + options.per_page], offset + 1):
                    bottom = y - row_height
                    canvas.setStrokeColorRGB(0.76, 0.82, 0.85)
                    canvas.setLineWidth(0.5)
                    x = 36
                    for col_width in widths:
                        canvas.rect(x, bottom, col_width, row_height, fill=0, stroke=1)
                        x += col_width
                    for lang, x, hidden in (("word", 36, options.hide_english),
                                            ("chinese", 36 + widths[0] + widths[1], options.hide_chinese)):
                        top = y - 9
                        if options.show_ids:
                            canvas.setFont(style.fontName, 8)
                            canvas.setFillColorRGB(0.35, 0.44, 0.49)
                            canvas.drawString(x + 10, top - 8, f'{index}. {row["id"]}')
                            top -= options.font_size * 1.5
                        if answers or not hidden:
                            para = Paragraph(escape(row[lang]), style)
                            _, ph = para.wrap(widths[0] - 22, row_height)
                            para.drawOn(canvas, x + 10, top - ph)
                    y = bottom
                canvas.setFont(style.fontName, 8)
                canvas.drawString(36, 25, "saber Studio · 留白用于回忆和手写；答案按实际卡片顺序排列")
                canvas.showPage()
        canvas.save()

    atomic_write(destination, write)
    export_receipt(destination, rows, options)
    return rows


def export_cards_docx(records: list[dict], destination: Path, options: CardOptions):
    from docx import Document
    from docx.enum.table import WD_CELL_VERTICAL_ALIGNMENT, WD_TABLE_ALIGNMENT, WD_ROW_HEIGHT_RULE
    from docx.oxml import OxmlElement
    from docx.oxml.ns import qn
    from docx.shared import Pt
    rows = ordered_snapshot(records, options)
    # Word's title, table header, end-of-table paragraph and footer need more space than the PDF canvas.
    page_size, widths, row_height, _ = _card_layout(rows, options, reserved_height=210)

    def write(path):
        doc = Document()
        section = doc.sections[0]
        section.page_width, section.page_height = map(Pt, page_size)
        section.left_margin = section.right_margin = Pt(36)
        section.top_margin = section.bottom_margin = Pt(30)
        style = doc.styles["Normal"]
        style.font.name, style.font.size = "Arial", Pt(options.font_size)
        style.element.rPr.rFonts.set(qn("w:eastAsia"), "Microsoft YaHei")
        style.paragraph_format.space_after = Pt(0)
        style.paragraph_format.line_spacing = 1.2
        for answers in ([False, True] if options.answers else [False]):
            for offset in range(0, len(rows), options.per_page):
                if offset or answers:
                    doc.add_page_break()
                title = doc.add_paragraph()
                title.add_run("生词记忆卡 · 答案" if answers else "生词记忆卡").bold = True
                title.paragraph_format.space_after = Pt(5)
                note = doc.add_paragraph(f'第 {offset + 1}–{min(offset + options.per_page, len(rows))} 张  ·  ' +
                                         (f"随机种子 {options.seed}" if options.randomize else "编号顺序"))
                note.paragraph_format.space_after = Pt(8)
                table = doc.add_table(rows=1, cols=3)
                table.alignment = WD_TABLE_ALIGNMENT.CENTER
                table.autofit = False
                table.style = "Table Grid"
                for col, size in zip(table.columns, widths, strict=True):
                    col.width = Pt(size)
                for cell, text, size in zip(table.rows[0].cells, ("英文", "默写 / 回忆", "中文释义"), widths, strict=True):
                    cell.width = Pt(size)
                    cell.text = text
                for index, row in enumerate(rows[offset:offset + options.per_page], offset + 1):
                    tr = table.add_row()
                    tr.height, tr.height_rule = Pt(row_height), WD_ROW_HEIGHT_RULE.EXACTLY
                    tr._tr.get_or_add_trPr().append(OxmlElement("w:cantSplit"))
                    for col, (cell, size) in enumerate(zip(tr.cells, widths, strict=True)):
                        cell.width = Pt(size)
                        cell.vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.CENTER
                        if col == 1:
                            continue
                        p = cell.paragraphs[0]
                        if options.show_ids:
                            p.add_run(f'{index}. {row["id"]}').font.size = Pt(8)
                            p = cell.add_paragraph()
                        hidden = options.hide_english if col == 0 else options.hide_chinese
                        if answers or not hidden:
                            p.add_run(row["word"] if col == 0 else row["chinese"])
        footer = section.footer.paragraphs[0]
        footer.add_run("saber Studio · 答案与卡片顺序相同").font.size = Pt(8)
        doc.save(path)

    atomic_write(destination, write)
    export_receipt(destination, rows, options)
    return rows


WORD_HEADERS = ("编号", "英文", "中文释义", "使用次数", "关联文章")
USAGE_HEADERS = ("编号", "英文", "中文释义", "文章 ID（词库）", "文章标题", "使用日期")


def _word_values(row):
    return [row["id"], row["word"], row["chinese"], row["usageCount"],
            "；".join(f'{a.get("title", "")} [{a.get("id", "")}]' for a in row["articles"])]


def _usage_values(row):
    return [row.get(k, "") for k in ("id", "word", "chinese", "articleId", "articleTitle", "date")]


def export_xlsx(records, details, destination: Path):
    from openpyxl import Workbook
    from openpyxl.styles import Alignment, Font, PatternFill
    from openpyxl.utils import get_column_letter
    rows = copy.deepcopy(records)
    if not rows:
        raise StudioError("没有可导出的词条")

    def write(path):
        wb = Workbook()
        wb.remove(wb.active)
        for title, headers, values, widths in (
            ("词条总表", WORD_HEADERS, [_word_values(r) for r in rows], [14, 25, 40, 14, 60]),
            ("逐篇使用明细", USAGE_HEADERS, [_usage_values(r) for r in details], [14, 25, 40, 28, 45, 24]),
        ):
            ws = wb.create_sheet(title)
            ws.append(headers)
            for value in values:
                ws.append(value)
            ws.freeze_panes = "A2"
            ws.auto_filter.ref = ws.dimensions
            for i, size in enumerate(widths, 1):
                ws.column_dimensions[get_column_letter(i)].width = size
            for row in ws:
                for cell in row:
                    if isinstance(cell.value, str):
                        cell.data_type = "s"  # Never turn untrusted meanings into Excel formulas.
                    cell.font = Font(name="Arial", size=11)
                    cell.alignment = Alignment(vertical="top", wrap_text=True)
            for cell in ws[1]:
                cell.font = Font(name="Arial", size=11, bold=True, color="FFFFFF")
                cell.fill = PatternFill("solid", fgColor="264D63")
            ws.row_dimensions[1].height = 24
            ws.print_title_rows = "1:1"
        wb.save(path)
        wb.close()

    atomic_write(destination, write)
    export_receipt(destination, rows, usage=details)


def export_csv(records, details, destination: Path):
    if not records:
        raise StudioError("没有可导出的词条")

    def write_csv(path, headers, values):
        with path.open("w", encoding="utf-8-sig", newline="") as f:
            writer = csv.writer(f)
            writer.writerow(headers)
            for row in values:
                # Excel opens CSV as formulas unless the initial trigger is escaped.
                writer.writerow(["'" + v if isinstance(v, str) and v.lstrip().startswith(("=", "+", "-", "@")) else v for v in row])

    atomic_write(destination, lambda p: write_csv(p, WORD_HEADERS, [_word_values(r) for r in records]))
    usage_path = destination.with_name(destination.stem + "-逐篇使用明细.csv")
    atomic_write(usage_path, lambda p: write_csv(p, USAGE_HEADERS, [_usage_values(r) for r in details]))
    export_receipt(destination, records, usage=details)
