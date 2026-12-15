import os
import time
from threading import Event

os.environ.setdefault("QT_QPA_PLATFORM", "offscreen")

import pytest
from PySide6.QtCore import Qt
from PySide6.QtTest import QTest
from PySide6.QtWidgets import QApplication

from studio.gui import StudioWindow
from studio.contracts import dumps
from studio.worker import process_one
from tests.test_core import Tone


@pytest.fixture(scope="module")
def app():
    return QApplication.instance() or QApplication([])


def drain(app, window, timeout=60):
    deadline = time.monotonic() + timeout
    while window.works and time.monotonic() < deadline:
        app.processEvents()
        QTest.qWait(20)
    assert not window.works, "GUI async work timed out"
    app.processEvents()


def finish(window):
    window.timer.stop()
    window.worker.close()
    window.tray.hide()
    window.stop_playback()
    window.hide()
    window.deleteLater()


def test_four_pages_query_cards_and_review(app, tmp_path, vocab_fixture, source_docx):
    window = StudioWindow(tmp_path / "gui-data", vocab_fixture, start_worker=False)
    window.show()
    app.processEvents()
    try:
        assert window.pages.count() == 4
        identity, _ = window.library.import_docx(source_docx)
        window.identity = identity
        window.refresh_articles()
        assert "apple" in window.preview.toPlainText()
        assert window.paragraph.count() == 3
        window.nav.setCurrentRow(1)
        drain(app, window)
        assert window.word_table.model().rowCount() == 13
        cell = window.word_table.visualRect(window.word_table.model().index(0, 0)).center()
        QTest.mouseClick(window.word_table.viewport(), Qt.MouseButton.LeftButton, pos=cell)
        assert "A0001" in window.checked
        QTest.mouseClick(window.word_table.viewport(), Qt.MouseButton.LeftButton, pos=cell)
        assert "A0001" not in window.checked
        window.check_visible()
        assert len(window.checked) == 13
        window.book_tabs.setCurrentIndex(1)
        window.card_hide_zh.setChecked(True)
        assert "默写留白" in window.card_preview.toPlainText()
        window.review_mode.setCurrentIndex(1)
        window.begin_review()
        drain(app, window)
        window.reveal_review()
        assert window.score_buttons[0].isEnabled()
        QTest.mouseClick(window.score_buttons[0], Qt.MouseButton.LeftButton)
        drain(app, window)
        assert len(window.library.review_states()) == 1
        window.resize(1380, 900)
        window.grab().save(str(tmp_path / "gui-cards.png"))
        for index in (0, 2, 3):
            window.nav.setCurrentRow(index)
            app.processEvents()
            window.grab().save(str(tmp_path / f"gui-page-{index}.png"))
        window.interval_input.setText("1/3/8/20")
        window.save_preferences()
        assert window.settings["intervals"] == [1, 3, 8, 20]
    finally:
        finish(window)


def test_gui_task_controls_and_no_fake_audio(app, tmp_path, vocab_fixture, source_docx):
    window = StudioWindow(tmp_path / "gui-tasks", vocab_fixture, start_worker=False)
    try:
        identity, _ = window.library.import_docx(source_docx)
        window.identity = identity
        window.refresh_articles()
        window.generate_all()
        window.nav.setCurrentRow(2)
        window.job_table.selectRow(0)
        window.control_job("pause")
        assert window.library.claim() is None
        window.control_job("resume")
        task = window.library.claim()
        process_one(window.library, task, Tone())
        window.tick()
        assert "1/2" in window.job_table.model().index(0, 2).data()
        assert "音频可用" in window.preview.toPlainText()
        window.library.control(window.current_job(), "cancel")
        window.paragraph.setCurrentIndex(1)
        window.play_selected()
        assert window.player.source().toLocalFile().endswith(".wav")
        assert len(window.playlist) == 1
    finally:
        finish(window)


def test_progress_updates_only_changed_rows_and_keeps_position(app, tmp_path, vocab_fixture, identity_fixture):
    window = StudioWindow(tmp_path / "progress", vocab_fixture, start_worker=False)
    window.show()
    try:
        doc = identity_fixture["document"]
        doc["paragraphs"] = [dict(doc["paragraphs"][0], index=i) for i in range(118)]
        with window.library.connection() as db:
            db.execute("INSERT INTO articles VALUES(?,?,?,?,?)", ("a", doc["title"], dumps(doc), "fixture", "2026"))
        window.refresh_articles()
        window.generate_all()
        assert window.timer.interval() == 1200
        window.paragraph.setCurrentIndex(56)
        app.processEvents()
        scroll = window.preview.verticalScrollBar()
        scroll.setValue(scroll.maximum() // 2)
        old_scroll = scroll.value()
        assert old_scroll > 0
        window.nav.setCurrentRow(2)
        window.task_table.selectRow(70)
        app.processEvents()
        task_scroll = window.task_table.verticalScrollBar().value()
        changes = []
        window.task_model.dataChanged.connect(lambda start, *_: changes.append(start.row()))
        window.render_article = lambda: pytest.fail("progress must not replace the preview")
        process_one(window.library, window.library.claim(), Tone())
        window.tick()
        assert changes == [0]
        assert window.paragraph.currentIndex() == 56
        assert window.task_table.currentIndex().row() == 70
        assert window.task_table.verticalScrollBar().value() == task_scroll
        assert scroll.value() == old_scroll
        assert window.preview.toPlainText().count("音频可用") == 1
        assert window.audio_blocks[0].begin().fragment().charFormat().anchorHref() == "paragraph:0"
        window.control_job("pause")
        window.tick()
        assert window.timer.interval() == 10000
        window.library.jobs = lambda: pytest.fail("no full queries while idle")
        window.tick()
    finally:
        finish(window)


def test_cancel_search_and_restore_word_selection(app, tmp_path, vocab_fixture, monkeypatch):
    window = StudioWindow(tmp_path / "search", vocab_fixture, start_worker=False)
    window.show()
    calls = []
    started = Event()
    cancelled_old = Event()

    def lookup(*, cancelled, query, **filters):
        calls.append(query)
        if query == "old":
            started.set()
            if cancelled.wait(5):
                cancelled_old.set()
            raise RuntimeError("expired query")
        return [dict(id=f"A{i:04d}", word=str(i), chinese="词", usageCount=1, articles=[])
                for i in range(1, 1413)]

    monkeypatch.setattr(window.vocab, "records", lookup)
    try:
        window.word_query.setText("old")
        window.query_words()
        assert started.wait(2)
        for word in ("a", "ap", "apple"):
            window.word_query.setText(word)
        assert cancelled_old.wait(2)
        QTest.qWait(100)
        assert calls == ["old"]
        QTest.qWait(200)
        drain(app, window)
        assert calls == ["old", "apple"]
        assert "expired query" not in window.status.text()
        window.nav.setCurrentRow(1)
        app.processEvents()
        window.word_table.selectRow(1300)
        window.check_visible()
        assert len(window.checked) == 1412
        before = window.word_table.verticalScrollBar().value()
        assert before > 0
        window.query_words()
        drain(app, window)
        assert window.selected_word()["id"] == "A1301"
        assert window.word_table.verticalScrollBar().value() == before
        assert window.word_model.index(1300, 0).data(Qt.ItemDataRole.CheckStateRole) == Qt.CheckState.Checked
    finally:
        finish(window)


def test_article_search_coalesces_and_discards_stale_results(app, tmp_path, vocab_fixture, source_docx, monkeypatch):
    window = StudioWindow(tmp_path / "articles", vocab_fixture, start_worker=False)
    try:
        identity, _ = window.library.import_docx(source_docx)
        window.refresh_articles()
        original = window.library.article_summaries
        calls = []
        started = Event()

        def search(query, cancelled):
            calls.append(query)
            if query == "old":
                started.set()
                cancelled.wait(3)
                return []
            return original(query, cancelled)

        monkeypatch.setattr(window.library, "article_summaries", search)
        window.story_search.setText("old")
        window.search_articles()
        assert started.wait(2)
        for value in ("a", "ap", "APPLe"):
            window.story_search.setText(value)
        QTest.qWait(320)
        drain(app, window)
        assert calls == ["old", "APPLe"]
        assert window.identity == identity
        assert window.article_list.count() == 1
        window.story_search.setText("no-such-document")
        window.search_articles()
        drain(app, window)
        assert window.article_list.count() == window.paragraph.count() == 0
        assert window.local_article.count() == 2
    finally:
        finish(window)
