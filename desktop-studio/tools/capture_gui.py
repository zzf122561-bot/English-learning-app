"""Native Windows Qt smoke; synthetic data only. No platform automation or user documents."""
from pathlib import Path
import json
import sys
import time

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from PySide6.QtWidgets import QApplication
from PySide6.QtTest import QTest
from studio.gui import StudioWindow
from studio.story import write_docx
from tests.fake_gateway import create_fixture

folder = ROOT / ".local/native-gui"
folder.mkdir(parents=True, exist_ok=True)
fixture = folder / "synthetic-vocabulary.json"
create_fixture(fixture)
document = json.loads((ROOT.parent / "study-contracts/fixtures/identity-v1.json").read_text(encoding="utf-8"))["document"]
source = folder / "synthetic.docx"
write_docx(document, source)
app = QApplication([])
window = StudioWindow(folder / "data", fixture, start_worker=False)
identity, _ = window.library.import_docx(source)
window.identity = identity
window.refresh_articles()
window.resize(1440, 950)
window.show()
app.processEvents()
for page in range(4):
    window.nav.setCurrentRow(page)
    deadline = time.monotonic() + 30
    while window.works and time.monotonic() < deadline:
        app.processEvents()
        QTest.qWait(20)
    if window.works:
        raise TimeoutError("GUI query timeout")
    if page == 1:
        assert len(window.records) == 13, window.status.text()
        window.check_visible()
        for tab in range(3):
            window.book_tabs.setCurrentIndex(tab)
            if tab == 2:
                window.review_mode.setCurrentIndex(1)
                window.begin_review()
                while window.works:
                    app.processEvents()
                    QTest.qWait(20)
                assert len(window.review_queue) == 13, window.status.text()
            app.processEvents()
            window.grab().save(str(folder / f"vocabulary-{tab}.png"))
    app.processEvents()
    window.grab().save(str(folder / f"page-{page}.png"))
window.timer.stop()
window.tray.hide()
window.worker.close()
window.hide()
(folder / "RESULT.json").write_text(json.dumps(dict(status="PASS", platform=app.platformName(), pages=4, vocabularyTabs=3, acceptance="automatic Qt smoke only")), encoding="utf-8")
print(str(folder))
