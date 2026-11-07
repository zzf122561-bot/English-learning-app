"""Create shareable synthetic-only artifacts for layout QA."""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from studio.exports import CardOptions, export_cards_docx, export_cards_pdf, export_xlsx, export_csv
from studio.vocabulary import Vocabulary
from tests.fake_gateway import create_fixture

folder = ROOT / ".local/visuals"
folder.mkdir(parents=True, exist_ok=True)
fixture = folder / "synthetic-words.json"
create_fixture(fixture)
rows, details = Vocabulary(fixture).snapshot([f"A{i:04d}" for i in range(1, 14)])
options = CardOptions(per_page=5, hide_chinese=True, randomize=True, seed=118)
export_cards_pdf(rows, folder / "cards.pdf", options)
export_cards_docx(rows, folder / "cards.docx", options)
export_xlsx(rows, details, folder / "words.xlsx")
export_csv(rows, details, folder / "words.csv")
print(str(folder))
