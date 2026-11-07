from pathlib import Path
import json
import re
import sys

import fitz
from PIL import Image, ImageOps, ImageDraw

root = Path(__file__).resolve().parents[1] / ".local/visuals"
receipt = json.loads((root / "cards.pdf.selection.json").read_text(encoding="utf-8"))
order = receipt["order"]
results = []
thumbnails = []
for name, count in (("cards.pdf", 6), ("cards-word.pdf", 6), ("words-excel.pdf", 2)):
    with fitz.open(root / name) as pdf:
        assert len(pdf) == count, (name, len(pdf))
        all_text = "".join(p.get_text() for p in pdf)
        assert "信标" in all_text and "苹果" in all_text and "探索" in all_text
        if name.startswith("cards"):
            front = "".join(pdf[i].get_text() for i in range(3))
            back = "".join(pdf[i].get_text() for i in range(3, 6))
            assert "苹果" not in front
            assert re.findall(r"A[0-9]{4}", front) == [key for key in order for _ in range(2)]
            assert re.findall(r"A[0-9]{4}", back) == [key for key in order for _ in range(2)]
        for index, page in enumerate(pdf):
            out = root / f"{Path(name).stem}-page-{index + 1}.png"
            page.get_pixmap(matrix=fitz.Matrix(1.1, 1.1)).save(out)
            im = Image.open(out).convert("RGB")
            im.thumbnail((330, 450))
            frame = Image.new("RGB", (350, 485), "#DCE8EE")
            frame.paste(im, ((350 - im.width) // 2, 25))
            ImageDraw.Draw(frame).text((10, 5), f"{name} / {index + 1}", fill="black")
            thumbnails.append(frame)
        results.append(dict(file=name, pages=len(pdf), textAndOrder="PASS"))
columns = 4
contact = Image.new("RGB", (columns * 350, ((len(thumbnails) + columns - 1) // columns) * 485), "white")
for i, frame in enumerate(thumbnails):
    contact.paste(frame, ((i % columns) * 350, (i // columns) * 485))
contact.save(root / "contact-sheet.png")
(root / "RESULT.json").write_text(json.dumps(dict(status="PASS", checks=results), ensure_ascii=False, indent=2), encoding="utf-8")
print(json.dumps(results))
