"""Build the local Windows user guide from its single Markdown source.

Requires Python 3.10+, ReportLab, Pillow, and pypdf. The optional --render-dir
also uses pypdfium2 to create page previews for visual review. No application,
vocabulary, or user data is opened by this script.
"""
from __future__ import annotations

import argparse
import hashlib
import html
import json
import re
from pathlib import Path

from PIL import Image as PILImage, ImageDraw
from pypdf import PdfReader
from reportlab.lib import colors
from reportlab.lib.pagesizes import A4
from reportlab.lib.styles import ParagraphStyle
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
from reportlab.platypus import (
    BaseDocTemplate, Flowable, Frame, HRFlowable, Image, KeepTogether,
    PageBreak, PageTemplate, Paragraph, Spacer, Table, TableStyle,
)
from reportlab.platypus.tableofcontents import TableOfContents

ROOT = Path(__file__).resolve().parents[2]
NAVY = colors.HexColor("#17364A")
TEAL = colors.HexColor("#197E86")
INK = colors.HexColor("#263D4B")
MUTED = colors.HexColor("#607888")
LINE = colors.HexColor("#D5E2E8")
PALE = colors.HexColor("#EDF5F7")
W, H = A4
MARGIN = 43
CONTENT_W = W - MARGIN * 2


def register_fonts() -> None:
    font_dir = Path("C:/Windows/Fonts")
    pdfmetrics.registerFont(TTFont("Guide", str(font_dir / "msyh.ttc"), subfontIndex=0))
    pdfmetrics.registerFont(TTFont("GuideBold", str(font_dir / "msyhbd.ttc"), subfontIndex=0))
    pdfmetrics.registerFontFamily("Guide", normal="Guide", bold="GuideBold",
                                italic="Guide", boldItalic="GuideBold")


def styles() -> dict[str, ParagraphStyle]:
    base = dict(fontName="Guide", fontSize=10.5, leading=16.8,
                textColor=INK, wordWrap="CJK", splitLongWords=True,
                allowWidows=0, allowOrphans=0, spaceAfter=7)
    normal = ParagraphStyle("Body", **base)
    return {
        "body": normal,
        "title": ParagraphStyle("Title", parent=normal, fontName="GuideBold",
                                fontSize=20, leading=28, spaceAfter=10,
                                keepWithNext=True, textColor=NAVY),
        "subhead": ParagraphStyle("Subhead", parent=normal, fontName="GuideBold",
                                  fontSize=12, leading=18, spaceBefore=7,
                                  spaceAfter=5, keepWithNext=True, textColor=TEAL),
        "caption": ParagraphStyle("Caption", parent=normal, fontSize=8.4,
                                  leading=12.5, textColor=MUTED, spaceAfter=9),
        "item": ParagraphStyle("Item", parent=normal, leftIndent=18,
                               firstLineIndent=-18, spaceAfter=6),
        "quote": ParagraphStyle("Quote", parent=normal, fontSize=9.5, leading=15,
                                spaceAfter=0, textColor=NAVY),
        "code": ParagraphStyle("Path", parent=normal, fontSize=9, leading=14,
                               spaceAfter=0, textColor=NAVY),
        "cell": ParagraphStyle("Cell", parent=normal, fontSize=9.5, leading=14.5,
                               spaceAfter=0, allowWidows=1, allowOrphans=1),
        "th": ParagraphStyle("TableHeading", parent=normal, fontName="GuideBold",
                             fontSize=9.5, leading=14.5, textColor=colors.white,
                             spaceAfter=0),
        "toc": ParagraphStyle("Contents", parent=normal, fontSize=11, leading=22,
                              leftIndent=0, firstLineIndent=0, rightIndent=28,
                              spaceAfter=2),
    }


def inline(text: str) -> str:
    """The manual uses bold and inline code; escape everything else."""
    parts = re.split(r"(`[^`]+`|\*\*.+?\*\*)", text)
    out = []
    for part in parts:
        if part.startswith("`") and part.endswith("`"):
            out.append(f'<font color="#197E86">{html.escape(part[1:-1])}</font>')
        elif part.startswith("**") and part.endswith("**"):
            out.append(f"<b>{html.escape(part[2:-2])}</b>")
        else:
            out.append(html.escape(part))
    return "".join(out)


class Workflow(Flowable):
    def __init__(self):
        super().__init__()
        self.width = CONTENT_W
        self.height = 121

    def draw(self):
        c = self.canv
        gap = 21
        card_w = (self.width - gap * 2) / 3
        cards = [("01", "生成器", "写短文 · 维护词号"),
                 ("02", "saber Studio", "生成音频 · 导出学习包"),
                 ("03", "手机 saber", "阅读 · 查词 · 播放")]
        for i, (number, title, subtitle) in enumerate(cards):
            x = i * (card_w + gap)
            c.setFillColor(PALE)
            c.roundRect(x, 8, card_w, 105, 8, fill=1, stroke=0)
            c.setFillColor(TEAL)
            c.setFont("GuideBold", 10)
            c.drawString(x + 13, 89, number)
            c.setFillColor(NAVY)
            c.setFont("GuideBold", 14)
            c.drawString(x + 13, 62, title)
            c.setFillColor(MUTED)
            c.setFont("Guide", 8.5)
            c.drawString(x + 13, 37, subtitle)
            if i < 2:
                c.setStrokeColor(TEAL)
                c.setLineWidth(1.3)
                ax = x + card_w + 5
                c.line(ax, 60, ax + 11, 60)
                c.line(ax + 7, 64, ax + 11, 60)
                c.line(ax + 7, 56, ax + 11, 60)


class GuideDoc(BaseDocTemplate):
    def __init__(self, output: Path, **kwargs):
        super().__init__(str(output), pagesize=A4, leftMargin=MARGIN,
                         rightMargin=MARGIN, topMargin=67, bottomMargin=49,
                         title="saber Studio Windows 管理客户端详细使用教程",
                         author="saber 项目总控", subject="Studio 0.1.0 Setup.002 / saber 2.0.0 and 2.1.0",
                         pageCompression=1, **kwargs)
        frame = Frame(MARGIN, 49, CONTENT_W, H - 116, leftPadding=0,
                      rightPadding=0, topPadding=0, bottomPadding=0, id="content")
        self.addPageTemplates(PageTemplate(id="guide", frames=[frame],
                                          onPage=self.decorate))

    def decorate(self, c, doc):
        c.saveState()
        if doc.page == 1:
            c.setFillColor(NAVY)
            c.rect(0, H - 232, W, 232, fill=1, stroke=0)
            c.setFillColor(colors.HexColor("#67D3CC"))
            c.setFont("GuideBold", 10)
            c.drawString(MARGIN, H - 51, "WINDOWS  /  USER GUIDE")
            c.setFillColor(colors.white)
            c.setFont("GuideBold", 35)
            c.drawString(MARGIN, H - 113, "saber Studio")
            c.setFont("Guide", 18)
            c.drawString(MARGIN, H - 153, "Windows 管理客户端")
            c.setFillColor(colors.HexColor("#B6D5E2"))
            c.setFont("Guide", 11)
            c.drawString(MARGIN, H - 182, "详细使用教程")
        else:
            c.setFont("GuideBold", 9)
            c.setFillColor(TEAL)
            c.drawString(MARGIN, H - 33, "saber Studio")
            c.setFont("Guide", 8)
            c.setFillColor(MUTED)
            c.drawRightString(W - MARGIN, H - 33, "WINDOWS 详细使用教程")
            c.setStrokeColor(LINE)
            c.setLineWidth(.6)
            c.line(MARGIN, H - 44, W - MARGIN, H - 44)
        c.setStrokeColor(LINE)
        c.setLineWidth(.6)
        c.line(MARGIN, 35, W - MARGIN, 35)
        c.setFillColor(MUTED)
        c.setFont("Guide", 7.5)
        c.drawString(MARGIN, 21, "Studio 0.1.0  /  Setup.002  ·  2026-12-15")
        c.setFont("GuideBold", 8)
        c.drawRightString(W - MARGIN, 21, f"{doc.page:02d}")
        c.restoreState()

    def afterFlowable(self, flowable):
        if getattr(flowable, "guide_bookmark", None):
            key = flowable.guide_bookmark
            title = flowable.getPlainText()
            self.canv.bookmarkPage(key)
            self.canv.addOutlineEntry(title, key, level=0)
            self.notify("TOCEntry", (0, title, self.page, key))


def callout(text: str, style, *, code=False) -> Table:
    content = html.escape(text).replace("\n", "<br/>") if code else inline(text)
    t = Table([[Paragraph(content, style)]], colWidths=[CONTENT_W])
    t.setStyle(TableStyle([
        ("BACKGROUND", (0, 0), (-1, -1), PALE),
        ("LINEBEFORE", (0, 0), (0, -1), 2.5, TEAL),
        ("LEFTPADDING", (0, 0), (-1, -1), 12),
        ("RIGHTPADDING", (0, 0), (-1, -1), 12),
        ("TOPPADDING", (0, 0), (-1, -1), 9),
        ("BOTTOMPADDING", (0, 0), (-1, -1), 9),
    ]))
    t.spaceAfter = 9
    return t


def md_table(lines: list[str], st) -> Table:
    raw = [[part.strip() for part in line.strip().strip("|").split("|")]
           for line in lines]
    raw = [row for row in raw if not all(re.fullmatch(r":?-+:?", cell) for cell in row)]
    count = len(raw[0])
    if any(len(row) != count for row in raw):
        raise ValueError("Inconsistent Markdown table columns")
    data = [[Paragraph(inline(cell), st["th"] if i == 0 else st["cell"])
             for cell in row] for i, row in enumerate(raw)]
    widths = [CONTENT_W * .30, CONTENT_W * .70] if count == 2 else [CONTENT_W / count] * count
    t = Table(data, colWidths=widths, repeatRows=1, hAlign="LEFT")
    t.setStyle(TableStyle([
        ("BACKGROUND", (0, 0), (-1, 0), NAVY),
        ("ROWBACKGROUNDS", (0, 1), (-1, -1), [colors.white, PALE]),
        ("VALIGN", (0, 0), (-1, -1), "TOP"),
        ("LEFTPADDING", (0, 0), (-1, -1), 9),
        ("RIGHTPADDING", (0, 0), (-1, -1), 9),
        ("TOPPADDING", (0, 0), (-1, -1), 7),
        ("BOTTOMPADDING", (0, 0), (-1, -1), 7),
        ("LINEBELOW", (0, 0), (-1, -1), .4, LINE),
    ]))
    t.spaceAfter = 10
    return t


def parse_manual(source: Path, st) -> list:
    lines = source.read_text(encoding="utf-8-sig").splitlines()
    story = []
    i = 0
    cover = True
    while i < len(lines):
        s = lines[i].strip()
        if not s:
            i += 1
            continue
        if s == "<!-- page -->":
            story.append(PageBreak())
            cover = False
        elif s == "# saber Studio" and cover:
            # Hero type is drawn in the page template, while all prose stays in MD.
            story.append(Spacer(1, 187))
        elif s == "Windows 管理客户端 · 详细使用教程" and cover:
            pass
        elif s == ":::workflow":
            story.extend([Spacer(1, 9), Workflow(), Spacer(1, 10)])
        elif s == ":::toc":
            toc = TableOfContents()
            toc.levelStyles = [st["toc"]]
            toc.dotsMinLevel = 0
            story.extend([toc, Spacer(1, 18)])
        elif s.startswith("# "):
            p = Paragraph(inline(s[2:]), st["title"])
            match = re.match(r"# (\d{2}) ", s)
            if match:
                p.guide_bookmark = f"chapter-{match.group(1)}"
            story.extend([p, HRFlowable(width="100%", thickness=1.5, color=TEAL,
                                        spaceAfter=12)])
        elif s.startswith("## "):
            story.append(Paragraph(inline(s[3:]), st["subhead"]))
        elif s.startswith("```"):
            code = []
            i += 1
            while i < len(lines) and not lines[i].startswith("```"):
                code.append(lines[i])
                i += 1
            story.append(callout("\n".join(code), st["code"], code=True))
        elif s.startswith("|"):
            table_lines = []
            while i < len(lines) and lines[i].strip().startswith("|"):
                table_lines.append(lines[i])
                i += 1
            story.append(md_table(table_lines, st))
            continue
        elif re.fullmatch(r"!\[.*?\]\(.+\)", s):
            match = re.fullmatch(r"!\[(.*?)\]\((.+)\)", s)
            img_path = source.parent / match.group(2)
            with PILImage.open(img_path) as im:
                width, height = im.size
            img = Image(str(img_path), width=CONTENT_W, height=CONTENT_W * height / width)
            img.hAlign = "CENTER"
            img.spaceAfter = 7
            # Keep an image and its explanatory caption together.
            next_i = i + 1
            while next_i < len(lines) and not lines[next_i].strip():
                next_i += 1
            if next_i < len(lines) and lines[next_i].startswith("图："):
                story.append(KeepTogether([img, Paragraph(inline(lines[next_i]), st["caption"])]))
                i = next_i
            else:
                story.append(img)
        elif s.startswith("> "):
            story.append(callout(s[2:], st["quote"]))
        elif s.startswith("- "):
            story.append(Paragraph('<font color="#197E86">•</font>  ' + inline(s[2:]), st["item"]))
        elif re.match(r"\d+\. ", s):
            num, content = s.split(". ", 1)
            story.append(Paragraph(f'<b><font color="#197E86">{num}.</font></b>  ' + inline(content), st["item"]))
        else:
            story.append(Paragraph(inline(s), st["body"]))
        i += 1
    return story


def render_previews(pdf_path: Path, target: Path) -> None:
    import pypdfium2 as pdfium

    target.mkdir(parents=True, exist_ok=True)
    thumbnails = []
    with pdfium.PdfDocument(pdf_path) as pdf:
        for index in range(len(pdf)):
            page = pdf[index]
            bitmap = page.render(scale=1.45)
            im = bitmap.to_pil().convert("RGB")
            im.save(target / f"page-{index + 1:02d}.png")
            im.thumbnail((280, 396))
            thumbnails.append(im.copy())
            bitmap.close()
            page.close()
    for offset in range(0, len(thumbnails), 9):
        group = thumbnails[offset:offset + 9]
        sheet = PILImage.new("RGB", (900, 1308), "#dce5e9")
        draw = ImageDraw.Draw(sheet)
        for j, thumb in enumerate(group):
            x, y = (j % 3) * 300 + 10, (j // 3) * 436 + 26
            sheet.paste(thumb, (x, y))
            draw.text((x, y - 17), f"Page {offset + j + 1:02d}", fill="#17364a")
        sheet.save(target / f"contact-{offset // 9 + 1:02d}.png")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=ROOT / "handoff/saber-Studio-Windows-使用教程.md")
    parser.add_argument("--output", type=Path, default=ROOT / "handoff/saber-Studio-Windows-使用教程.pdf")
    parser.add_argument("--render-dir", type=Path)
    args = parser.parse_args()
    register_fonts()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    doc = GuideDoc(args.output)
    doc.multiBuild(parse_manual(args.source, styles()))
    pdf = PdfReader(args.output)
    page_texts = [page.extract_text() or "" for page in pdf.pages]
    all_text = "\n".join(page_texts)
    for heading in re.findall(r"^# (\d{2} .+)$", args.source.read_text(encoding="utf-8"), re.M):
        if heading not in all_text:
            raise ValueError(f"Missing chapter in PDF: {heading}")
    if any(len(text.strip()) < 60 for text in page_texts):
        raise ValueError("Unexpected empty or almost-empty page")
    if len(pdf.outline) != 16:
        raise ValueError("Expected 16 chapter bookmarks")
    if args.render_dir:
        render_previews(args.output, args.render_dir)
    print(json.dumps({
        "pdf": str(args.output), "pages": len(pdf.pages),
        "bytes": args.output.stat().st_size,
        "sha256": hashlib.sha256(args.output.read_bytes()).hexdigest(),
        "bookmarks": len(pdf.outline), "text_characters": [len(t) for t in page_texts],
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()
