import os
import time

os.environ.setdefault("QT_QPA_PLATFORM", "offscreen")

import pytest
from PySide6.QtCore import Qt
from PySide6.QtTest import QTest
from PySide6.QtWidgets import QApplication

from studio.gui import StudioWindow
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
        assert window.word_table.rowCount() == 13
        cell = window.word_table.visualItemRect(window.word_table.item(0, 0)).center()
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
        assert "1/2" in window.job_table.item(0, 2).text()
        assert "音频可用" in window.preview.toPlainText()
        window.library.control(window.current_job(), "cancel")
        window.paragraph.setCurrentIndex(1)
        window.play_selected()
        assert window.player.source().toLocalFile().endswith(".wav")
        assert len(window.playlist) == 1
    finally:
        finish(window)
