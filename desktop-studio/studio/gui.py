from __future__ import annotations

import datetime as dt
import html
import os
import sqlite3
import subprocess
import time
from pathlib import Path
from threading import Event

from PySide6.QtCore import QEvent, QObject, QRect, QSize, QSignalBlocker, QRunnable, QThreadPool, QTimer, Qt, QUrl, Signal
from PySide6.QtGui import QAction, QColor, QFont, QFontDatabase, QIcon, QPainter, QPen, QPixmap, QTextCursor
from PySide6.QtMultimedia import QAudioOutput, QMediaPlayer
from PySide6.QtWidgets import (
    QApplication, QCheckBox, QComboBox, QDialog, QDialogButtonBox,
    QDoubleSpinBox, QFileDialog, QFormLayout, QGridLayout, QHBoxLayout,
    QLabel, QLineEdit, QListWidget, QListWidgetItem, QMainWindow, QMenu, QMessageBox,
    QPushButton, QSpinBox, QSplitter, QStackedWidget, QSystemTrayIcon,
    QStyledItemDelegate, QStyleOptionViewItem, QTabWidget, QTextBrowser, QTextEdit, QVBoxLayout, QWidget,
)

from . import __version__
from .contracts import StudioError, clean_english, u16slice, u16len
from .exports import CardOptions, export_cards_docx, export_cards_pdf, export_csv, export_xlsx
from .package import export_package
from .processes import command, hidden_kwargs, lock_available
from .settings import SKILL_SCRIPT, VOCAB_DB, generation_config, load_settings, save_settings
from .storage import Library, review_matches
from .story import WORD, write_docx
from .tables import DataTable, JobRows, TaskRows, WordRows
from .vocabulary import Vocabulary

STYLE = """
QWidget { font-family:'Microsoft YaHei'; font-size:10pt; color:#233D50; }
QMainWindow, QWidget#main { background:#EDF3F7; }
QWidget#rail { background:#17384C; }
QLabel#brand { color:#F2F8FC; font-family:'Segoe UI Semibold'; font-size:27pt; }
QLabel#railNote { color:#B8D2E2; font-size:9pt; }
QListWidget#navigation { background:transparent; border:0; color:#CDE2EE; font-size:12pt; outline:0; }
QListWidget#navigation::item { padding:15px 14px; margin:3px 0; border-radius:6px; }
QListWidget#navigation::item:selected { background:#315C74; color:white; }
QLabel#pageTitle { font-size:23pt; font-weight:600; color:#17384C; }
QLabel#hint { color:#506C7E; font-size:9pt; }
QLabel#status { color:#315D72; padding:7px; background:#DCEBF2; border-radius:4px; }
QPushButton { background:#FFFFFF; border:1px solid #BACDD9; padding:7px 13px; border-radius:5px; }
QPushButton:hover { background:#E5F1F8; border-color:#4A819C; }
QPushButton:pressed { background:#D0E4EF; }
QPushButton:disabled { color:#8C9CA5; background:#E9EFF3; border-color:#D4DFE5; }
QPushButton#primary { background:#1F6686; color:white; border:1px solid #1F6686; font-weight:600; }
QPushButton#primary:hover { background:#18516C; }
QPushButton#primary:disabled { color:#8C9CA5; background:#E9EFF3; border-color:#D4DFE5; }
QLineEdit, QComboBox, QSpinBox, QDoubleSpinBox, QTextEdit { background:white; border:1px solid #BACDD9; border-radius:4px; padding:6px; }
QLineEdit:focus, QTextEdit:focus, QPushButton:focus { border:2px solid #288CB2; }
QTextBrowser, QTableView, QListWidget#articles { background:white; border:1px solid #C4D5DF; border-radius:6px; }
QTableView { gridline-color:#DFE8EE; selection-background-color:#D4EAF5; selection-color:#17384C; }
QHeaderView::section { background:#E1EBF1; color:#36566A; border:0; border-bottom:1px solid #C4D5DF; padding:9px; font-weight:600; }
QTabWidget::pane { border:1px solid #C4D5DF; background:#F7FAFC; border-radius:5px; }
QTabBar::tab { background:#DCE8EF; padding:10px 20px; margin-right:3px; }
QTabBar::tab:selected { background:#F7FAFC; color:#1F6686; font-weight:600; }
QLabel#reviewWord { font-family:'Georgia'; font-size:32pt; color:#17384C; }
QLabel#reviewMeaning { font-size:21pt; color:#237B7A; }
"""
STATES = {"queued": "等待生成", "running": "正在生成", "paused": "已暂停", "failed": "失败，等待重试",
          "completed": "已完成", "cancelled": "已取消", "pending": "待生成"}


class Result(QObject):
    done = Signal(object, object)


class CheckDelegate(QStyledItemDelegate):
    """Visible checkboxes independent of the Windows theme; click anywhere in the check column."""
    def paint(self, painter, option, index):
        opt = QStyleOptionViewItem(option)
        self.initStyleOption(opt, index)
        opt.features &= ~QStyleOptionViewItem.ViewItemFeature.HasCheckIndicator
        super().paint(painter, opt, index)
        painter.save()
        painter.setRenderHint(QPainter.RenderHint.Antialiasing)
        rect = QRect(option.rect.center().x() - 7, option.rect.center().y() - 7, 14, 14)
        checked = index.data(Qt.ItemDataRole.CheckStateRole) in (Qt.CheckState.Checked, Qt.CheckState.Checked.value)
        painter.setPen(QPen(QColor("#698B9F"), 1))
        painter.setBrush(QColor("#1F6686" if checked else "#FFFFFF"))
        painter.drawRoundedRect(rect, 2, 2)
        if checked:
            painter.setPen(QPen(QColor("#FFFFFF"), 2))
            painter.drawLine(rect.left() + 3, rect.top() + 7, rect.left() + 6, rect.top() + 10)
            painter.drawLine(rect.left() + 6, rect.top() + 10, rect.left() + 11, rect.top() + 4)
        painter.restore()

    def editorEvent(self, event, model, option, index):
        if ((event.type() == QEvent.Type.MouseButtonRelease and event.button() == Qt.MouseButton.LeftButton)
                or (event.type() == QEvent.Type.KeyPress and event.key() == Qt.Key.Key_Space)):
            checked = index.data(Qt.ItemDataRole.CheckStateRole) in (Qt.CheckState.Checked, Qt.CheckState.Checked.value)
            state = Qt.CheckState.Unchecked.value if checked else Qt.CheckState.Checked.value
            return model.setData(index, state, Qt.ItemDataRole.CheckStateRole)
        return False


class Work(QRunnable):
    def __init__(self, function, callback):
        super().__init__()
        self.function, self.signal = function, Result()
        self.signal.done.connect(callback)

    def run(self):
        try:
            value = self.function()
        except Exception as exc:
            self.signal.done.emit(None, str(exc))
        else:
            self.signal.done.emit(value, None)


def button(text, slot, primary=False):
    b = QPushButton(text)
    if primary:
        b.setObjectName("primary")
    b.clicked.connect(slot)
    return b


def hint(text):
    label = QLabel(text)
    label.setWordWrap(True)
    label.setObjectName("hint")
    return label


def combo(items):
    value = QComboBox()
    for label, data in items:
        value.addItem(label, data)
    return value


def spin(low, high, default):
    value = QSpinBox()
    value.setRange(low, high)
    value.setValue(default)
    return value


class BackgroundWorker:
    def __init__(self, library):
        self.library, self.process, self.log = library, None, None
        self.starts = []
        self.error = ""

    def ensure(self):
        if self.process is not None and self.process.poll() is None:
            return
        if not self.library.has_work():
            return
        # A worker from a GUI that crashed finishes its current paragraph, then exits.
        # Wait for its OS lock instead of launching duplicate workers or reporting a false crash loop.
        if not lock_available(self.library.root / "worker.lock"):
            return
        current = time.monotonic()
        self.starts = [x for x in self.starts if current - x < 30]
        if len(self.starts) >= 3:
            self.error = "生成进程连续退出，请查看数据目录的 worker.log；修复后点击继续/重试"
            return
        if self.log:
            self.log.close()
        self.log = (self.library.root / "worker.log").open("ab")
        self.process = subprocess.Popen(command("--worker", "--data-dir", str(self.library.root), "--parent-pid", str(os.getpid())),
                                        stdout=self.log, stderr=self.log, stdin=subprocess.DEVNULL, **hidden_kwargs())
        self.starts.append(current)
        self.error = ""

    def close(self):
        if self.process and self.process.poll() is None:
            self.process.terminate()
            try:
                self.process.wait(timeout=3)
            except subprocess.TimeoutExpired:
                self.process.kill()
                self.process.wait(timeout=3)
        if self.log:
            self.log.close()


class StudioWindow(QMainWindow):
    def __init__(self, root: Path, isolated_fixture: Path | None = None, start_worker=True, test_db: Path | None = None):
        super().__init__()
        self.library = Library(root)
        self.settings = load_settings(self.library.root)
        self.vocab = Vocabulary(isolated_fixture, test_db)
        self.worker = BackgroundWorker(self.library)
        self.start_worker = start_worker
        # The offscreen Windows platform has no font enumeration. Register system fonts
        # explicitly for reproducible QA as well as machines with limited font discovery.
        font_root = Path(os.environ.get("WINDIR", "C:/Windows")) / "Fonts"
        for font_file in ("msyh.ttc", "segoeui.ttf", "georgia.ttf"):
            path = font_root / font_file
            if path.is_file():
                QFontDatabase.addApplicationFont(str(path))
        self.pool = QThreadPool(self)
        self.pool.setMaxThreadCount(3)
        self.works = set()
        self.records, self.checked, self.review_queue = [], set(), []
        self.review_position = 0
        self.story_cancel, self.word_cancel = Event(), Event()
        self.article_items = {}
        self.task_job = None
        self.monitor = sqlite3.connect(self.library.db)
        self.destroyed.connect(self.monitor.close)
        self.data_version = self.monitor.execute("PRAGMA data_version").fetchone()[0]
        self.identity, self.doc, self.displayed_id = None, None, None
        self.playlist, self.play_position = [], 0
        self.audio_output = QAudioOutput(self)
        self.player = QMediaPlayer(self)
        self.player.setAudioOutput(self.audio_output)
        self.player.mediaStatusChanged.connect(self.media_status)
        self.player.errorOccurred.connect(lambda *args: self.message("音频无法播放：" + self.player.errorString(), True))
        self.setWindowTitle(f"saber Studio {__version__}" + (" · 隔离测试词库" if isolated_fixture or test_db else ""))
        area = QApplication.primaryScreen().availableGeometry()
        self.resize(min(1380, area.width() - 40), min(900, area.height() - 60))
        self.setMinimumSize(1080, 700)
        self.setStyleSheet(STYLE)
        self.icon = self.make_icon()
        self.setWindowIcon(self.icon)
        self.build()
        self.setup_tray()
        self.refresh_articles()
        self.timer = QTimer(self)
        self.timer.timeout.connect(self.tick)
        self.refresh_jobs()
        self.progress = {j["id"]: j["completed"] for j in self.job_model.rows}
        if self.data_version != self.monitor.execute("PRAGMA data_version").fetchone()[0]:
            # A previous worker can finish a paragraph while the window is opening.
            self.progress.clear()
        self.timer.start()
        self.message("可导入 story-docx-v1 短文；生词本通过设置页中的共享接口连接。")

    @staticmethod
    def make_icon():
        pix = QPixmap(64, 64)
        pix.fill(QColor("#17384C"))
        p = QPainter(pix)
        p.setPen(QColor("#CBEAFA"))
        p.setFont(QFont("Georgia", 40))
        p.drawText(pix.rect(), Qt.AlignmentFlag.AlignCenter, "s")
        p.end()
        return QIcon(pix)

    def build(self):
        central = QWidget()
        central.setObjectName("main")
        self.setCentralWidget(central)
        row = QHBoxLayout(central)
        row.setContentsMargins(0, 0, 0, 0)
        rail = QWidget()
        rail.setObjectName("rail")
        rail.setFixedWidth(194)
        r = QVBoxLayout(rail)
        r.setContentsMargins(18, 28, 18, 20)
        brand = QLabel("saber")
        brand.setObjectName("brand")
        r.addWidget(brand)
        note = QLabel("STUDIO / 个人学习工作台")
        note.setObjectName("railNote")
        r.addWidget(note)
        r.addSpacing(27)
        self.nav = QListWidget()
        self.nav.setObjectName("navigation")
        self.nav.addItems(["短文库", "生词本", "生成任务", "设置"])
        r.addWidget(self.nav)
        foot = QLabel("短文 → 声音 → 学习包\n本地生成 · 离线学习\n\n0.1.0")
        foot.setObjectName("railNote")
        foot.setWordWrap(True)
        r.addWidget(foot)
        row.addWidget(rail)
        content = QWidget()
        layout = QVBoxLayout(content)
        layout.setContentsMargins(26, 24, 26, 15)
        self.heading = QLabel()
        self.heading.setObjectName("pageTitle")
        layout.addWidget(self.heading)
        self.pages = QStackedWidget()
        layout.addWidget(self.pages, 1)
        self.status = QLabel()
        self.status.setTextFormat(Qt.TextFormat.PlainText)
        self.status.setObjectName("status")
        self.status.setWordWrap(True)
        layout.addWidget(self.status)
        row.addWidget(content, 1)
        for page in (self.library_page(), self.vocabulary_page(), self.tasks_page(), self.settings_page()):
            self.pages.addWidget(page)
        self.nav.currentRowChanged.connect(self.navigate)
        self.nav.setCurrentRow(0)

    def navigate(self, index):
        self.pages.setCurrentIndex(index)
        self.heading.setText(["短文库", "生词本", "生成任务", "设置"][index])
        if index == 1 and not self.records:
            self.query_words()
        if index == 2:
            self.refresh_jobs()

    def message(self, text, error=False):
        self.status.setText(text)
        self.status.setStyleSheet("color:#9B342D;background:#F7E5E2;padding:7px;" if error else "")

    def async_work(self, title, fn, success=None, cancelled=None):
        if title:
            self.message(title)
        def done(value, error):
            self.works.discard(work)
            if cancelled and cancelled.is_set():
                return
            if error:
                self.message(error, True)
            else:
                if title:
                    self.message("已完成：" + title)
                if success:
                    success(value)
        work = Work(fn, done)
        self.works.add(work)
        self.pool.start(work)

    def library_page(self):
        page = QWidget()
        layout = QVBoxLayout(page)
        layout.setContentsMargins(0, 12, 0, 0)
        tools = QHBoxLayout()
        tools.addWidget(button("导入 DOCX", self.import_file, True))
        self.story_search = QLineEdit()
        self.story_search.setPlaceholderText("搜索标题、正文或词号")
        self.story_timer = QTimer(self, singleShot=True, interval=250)
        self.story_timer.setTimerType(Qt.TimerType.PreciseTimer)
        self.story_timer.timeout.connect(self.search_articles)
        self.story_search.textChanged.connect(self.schedule_story_search)
        self.story_search.returnPressed.connect(self.search_articles)
        tools.addWidget(self.story_search, 1)
        layout.addLayout(tools)
        layout.addWidget(hint("保留原文件，在独立工作副本中管理短文与逐段音频。完成全文后可导出手机学习包。"))
        splitter = QSplitter()
        self.article_list = QListWidget()
        self.article_list.setObjectName("articles")
        self.article_list.currentItemChanged.connect(self.open_article)
        splitter.addWidget(self.article_list)
        right = QWidget()
        rl = QVBoxLayout(right)
        rl.setContentsMargins(12, 0, 0, 0)
        controls = QHBoxLayout()
        self.paragraph = QComboBox()
        self.paragraph.addItem("全文", None)
        controls.addWidget(self.paragraph, 1)
        controls.addWidget(button("试听", self.play_selected))
        controls.addWidget(button("暂停 / 继续播放", self.pause_playback))
        controls.addWidget(button("停止", self.stop_playback))
        rl.addLayout(controls)
        self.preview = QTextBrowser()
        self.preview.setOpenExternalLinks(False)
        self.preview.anchorClicked.connect(self.select_paragraph)
        rl.addWidget(self.preview, 1)
        actions = QGridLayout()
        for i, (label, fn, primary) in enumerate([
            ("生成全文", self.generate_all, True), ("重做所选段", self.redo_paragraph, False),
            ("导出学习包", self.export_study, True), ("导出 DOCX", self.export_story, False),
            ("校验词库目标", self.validate_targets, False), ("删除音频", self.remove_audio, False),
            ("删除工作副本", self.remove_article, False),
        ]):
            actions.addWidget(button(label, fn, primary), i // 4, i % 4)
        rl.addLayout(actions)
        splitter.addWidget(right)
        splitter.setSizes([280, 760])
        layout.addWidget(splitter, 1)
        return page

    def schedule_story_search(self):
        self.story_cancel.set()
        self.story_timer.start()

    def search_articles(self):
        self.story_timer.stop()
        self.story_cancel.set()
        self.story_cancel = token = Event()
        query = self.story_search.text()
        version = self.monitor.execute("PRAGMA data_version").fetchone()[0]

        def received(rows):
            if version != self.monitor.execute("PRAGMA data_version").fetchone()[0]:
                self.search_articles()
                return
            self.display_articles(rows)

        self.async_work("", lambda: self.library.article_summaries(query, token), received, cancelled=token)

    def refresh_articles(self, *unused):
        self.story_timer.stop()
        self.story_cancel.set()
        rows = self.library.article_summaries()
        old = self.local_article.currentData()
        self.local_article.blockSignals(True)
        self.local_article.clear()
        self.local_article.addItem("所有本地文章", None)
        for row in rows:
            self.local_article.addItem(row["title"], row["id"])
        self.local_article.setCurrentIndex(max(0, self.local_article.findData(old)))
        self.local_article.blockSignals(False)
        if self.story_search.text():
            self.search_articles()
        else:
            self.display_articles(rows)

    @staticmethod
    def article_label(row, available):
        return f'{row["title"]}\n{row["total"]} 段  ·  音频 {available}/{row["total"]}'

    def display_articles(self, rows):
        scroll = self.article_list.verticalScrollBar().value()
        self.article_list.blockSignals(True)
        self.article_list.clear()
        self.article_items.clear()
        for row in rows:
            item = QListWidgetItem(self.article_label(row, row["available"]))
            item.setData(Qt.ItemDataRole.UserRole, row["id"])
            item.setSizeHint(QSize(200, 72))
            self.article_list.addItem(item)
            self.article_items[row["id"]] = item, row
        selected = self.article_items.get(self.identity)
        item = selected[0] if selected else self.article_list.item(0)
        if item:
            self.article_list.setCurrentItem(item)
        if selected:
            self.article_list.verticalScrollBar().setValue(scroll)
        self.article_list.blockSignals(False)
        if not item:
            self.identity, self.doc = None, None
            self.paragraph.clear()
            self.preview.setHtml("<h2>导入第一篇短文</h2><p>选择生成器导出的 story-docx-v1 DOCX。</p>")
        elif self.doc is None or self.displayed_id != item.data(Qt.ItemDataRole.UserRole):
            self.open_article(item)
        else:
            self.update_audio(self.identity)

    def update_audio(self, identity):
        if identity not in self.article_items:
            return
        item, row = self.article_items[identity]
        available = self.library.audio_indexes(identity)
        if row["available"] != len(available):
            row["available"] = len(available)
            item.setText(self.article_label(row, len(available)))
        if identity != self.identity or not self.doc:
            return
        changed = self.available ^ available
        if not changed:
            return
        scroll = self.preview.verticalScrollBar()
        position = scroll.value()
        for index in changed:
            block = self.audio_blocks.get(index)
            if block is None or not block.isValid():
                self.render_article()
                break
            cursor = QTextCursor(block)
            cursor.movePosition(QTextCursor.MoveOperation.EndOfBlock, QTextCursor.MoveMode.KeepAnchor)
            cursor.insertText(self.audio_label(index, available), cursor.charFormat())
        self.available = available
        scroll.setValue(position)

    @staticmethod
    def audio_label(index, available):
        return f"第 {index + 1} 段 · " + ("音频可用" if index in available else "待生成")

    def open_article(self, item, previous=None):
        if not item:
            return
        new_id = item.data(Qt.ItemDataRole.UserRole)
        old_index = self.paragraph.currentData() if new_id == self.displayed_id else None
        self.displayed_id = new_id
        self.identity = new_id
        self.doc = self.library.document(self.identity)
        self.paragraph.clear()
        self.paragraph.addItem("全文", None)
        for p in self.doc["paragraphs"]:
            self.paragraph.addItem(f'第 {p["index"] + 1} 段', p["index"])
        if old_index is not None:
            self.paragraph.setCurrentIndex(max(0, self.paragraph.findData(old_index)))
        self.render_article()

    @staticmethod
    def marked(p, lang):
        parts, cursor = [], 0
        for t in sorted(p["targets"], key=lambda t: t[lang + "Start"]):
            start, end = t[lang + "Start"], t[lang + "End"]
            parts += [html.escape(u16slice(p[lang], cursor, start)),
                      '<b style="color:#197579">' + html.escape(u16slice(p[lang], start, end)) + "</b>"]
            cursor = end
        return "".join(parts) + html.escape(u16slice(p[lang], cursor, u16len(p[lang])))

    def render_article(self):
        if not self.doc:
            return
        self.available = self.library.audio_indexes(self.identity)
        body = '<html><body style="margin:22px;color:#233D50"><h2>' + html.escape(self.doc["title"]) + "</h2>"
        for p in self.doc["paragraphs"]:
            i = p["index"]
            body += f'<p><a href="paragraph:{i}" style="color:#527C94;font-size:10pt">{self.audio_label(i, self.available)}</a></p>'
            body += '<p style="font-family:Georgia;font-size:15pt;line-height:155%">' + self.marked(p, "english") + "</p>"
            body += '<p style="font-size:11pt;color:#506F7E;line-height:150%">' + self.marked(p, "chinese") + "</p><hr>"
        self.preview.setHtml(body + "</body></html>")
        self.audio_blocks = {}
        block = self.preview.document().begin()
        while block.isValid():
            fragment = block.begin()
            if not fragment.atEnd():
                href = fragment.fragment().charFormat().anchorHref()
                if href.startswith("paragraph:"):
                    self.audio_blocks[int(href.split(":")[1])] = block
            block = block.next()

    def select_paragraph(self, url):
        if url.scheme() == "paragraph":
            self.paragraph.setCurrentIndex(int(url.path()) + 1)

    def import_file(self):
        file, _ = QFileDialog.getOpenFileName(self, "导入短文", "", "Word 文档 (*.docx)")
        if file:
            self.async_work("导入并校验 DOCX", lambda: self.library.import_docx(file), self.imported)

    def imported(self, value):
        self.identity = value[0]
        self.refresh_articles()
        self.message("已导入工作副本。" if value[1] else "正文已存在，保留原工作副本与音频。")

    def need_article(self):
        if not self.identity:
            self.message("请先导入或选择一篇短文。", True)
            return False
        return True

    def generate_all(self):
        self.enqueue(None)

    def redo_paragraph(self):
        index = self.paragraph.currentData()
        if index is None:
            self.message("请先从段落菜单选择要重做的单段。", True)
        else:
            self.enqueue([index])

    def enqueue(self, indexes):
        if self.need_article():
            try:
                self.library.enqueue(self.identity, generation_config(self.settings), indexes)
                self.worker.starts.clear()
                self.worker.ensure() if self.start_worker else None
                self.refresh_jobs()
                self.message("已加入逐段任务；可以继续阅读，或到生成任务页查看。")
            except Exception as exc:
                self.message(str(exc), True)

    def choose_save(self, title, extension, label):
        file, _ = QFileDialog.getSaveFileName(self, title, label + extension, f"{title} (*{extension})")
        if file and not file.lower().endswith(extension):
            file += extension
        return Path(file) if file else None

    def export_study(self):
        if not self.need_article():
            return
        dest = self.choose_save("导出完整学习包", ".saber.zip", "学习包")
        if dest:
            identity = self.identity
            self.async_work("导出并校验完整学习包", lambda: export_package(self.library, identity, dest))

    def export_story(self):
        if not self.need_article():
            return
        dest = self.choose_save("导出短文", ".docx", "短文工作副本")
        if dest:
            from .exports import atomic_write
            document = self.doc
            self.async_work("导出 DOCX（不写词库使用历史）", lambda: atomic_write(dest, lambda p: write_docx(document, p)))

    def validate_targets(self):
        if self.need_article():
            doc = self.doc
            self.async_work("校验共享词库目标", lambda: self.vocab.validate_targets(doc),
                            lambda r: self.message("词库目标一致。" if r.get("valid") else "目标冲突 / 释义差异：" + str(r.get("conflicts")), not r.get("valid")))

    def remove_audio(self):
        if self.need_article() and QMessageBox.question(self, "删除工作音频", "删除这篇文章在 Studio 中的音频？可重新生成。") == QMessageBox.StandardButton.Yes:
            identity = self.identity
            self.stop_playback()
            self.async_work("删除工作音频", lambda: self.library.delete_audio(identity), lambda _: self.refresh_articles())

    def remove_article(self):
        if self.need_article() and QMessageBox.question(self, "删除工作副本", "删除 Studio 工作副本与音频？原始导入文件和共享词库历史保留。") == QMessageBox.StandardButton.Yes:
            identity = self.identity
            self.stop_playback()
            self.async_work("删除工作副本", lambda: self.library.delete_article(identity), lambda _: self.refresh_articles())

    def play_selected(self):
        if not self.need_article():
            return
        audio = self.library.audio(self.identity)
        index = self.paragraph.currentData()
        indexes = [index] if index is not None else list(range(len(self.doc["paragraphs"])))
        paths = [self.library.path(audio[i]["relative_path"]) for i in indexes if i in audio]
        if not paths:
            self.message("所选范围还没有成功音频，请先生成。", True)
            return
        self.playlist, self.play_position = paths, 0
        self.player.setSource(QUrl.fromLocalFile(str(paths[0])))
        self.player.play()
        self.message(f"播放 {len(paths)} 段已有音频" + ("；未完成段暂跳过。" if len(paths) < len(indexes) else "。"))

    def media_status(self, status):
        if status == QMediaPlayer.MediaStatus.EndOfMedia and self.play_position + 1 < len(self.playlist):
            self.play_position += 1
            self.player.setSource(QUrl.fromLocalFile(str(self.playlist[self.play_position])))
            self.player.play()

    def pause_playback(self):
        if self.player.playbackState() == QMediaPlayer.PlaybackState.PlayingState:
            self.player.pause()
        elif not self.player.source().isEmpty():
            self.player.play()

    def stop_playback(self):
        self.playlist = []
        self.player.stop()
        self.player.setSource(QUrl())

    def vocabulary_page(self):
        page = QWidget()
        layout = QVBoxLayout(page)
        layout.setContentsMargins(0, 12, 0, 0)
        filters = QGridLayout()
        self.word_query = QLineEdit()
        self.word_query.setPlaceholderText("编号 / 英文 / 中文释义")
        self.word_timer = QTimer(self, singleShot=True, interval=250)
        self.word_timer.setTimerType(Qt.TimerType.PreciseTimer)
        self.word_timer.timeout.connect(self.query_words)
        self.word_query.textChanged.connect(self.schedule_word_search)
        self.word_query.returnPressed.connect(self.query_words)
        self.usage = combo([("全部使用状态", "all"), ("已使用", "used"), ("未使用", "unused")])
        self.review_filter = combo([("全部学习状态", "all"), ("今日到期", "due"), ("未学习", "new"), ("易错", "difficult")])
        self.shared_article = combo([("所有词库文章", None)])
        self.local_article = combo([("所有本地文章", None)])
        filters.addWidget(self.word_query, 0, 0, 1, 2)
        filters.addWidget(self.usage, 0, 2)
        filters.addWidget(self.review_filter, 0, 3)
        filters.addWidget(button("查询 / 刷新", self.query_words, True), 0, 4)
        filters.addWidget(self.shared_article, 1, 0, 1, 2)
        filters.addWidget(self.local_article, 1, 2, 1, 2)
        filters.addWidget(button("刷新文章筛选", self.query_articles), 1, 4)
        layout.addLayout(filters)
        self.vocab_status = hint("共享词库尚未连接；不可用时不会创建替代库。")
        layout.addWidget(self.vocab_status)
        self.book_tabs = QTabWidget()
        words = QWidget()
        wl = QVBoxLayout(words)
        actions = QHBoxLayout()
        for text, slot in (("新增单词", self.add_words), ("修改释义", self.edit_meaning),
                           ("勾选筛选结果", self.check_visible), ("清空勾选", self.clear_checks),
                           ("重置所选进度", self.reset_progress)):
            actions.addWidget(button(text, slot))
        actions.addStretch()
        wl.addLayout(actions)
        self.word_model = WordRows(self.checked, self)
        self.word_table = DataTable(self.word_model, [58, 95, 145, 205, 65, 178, 110])
        self.word_table.setItemDelegateForColumn(0, CheckDelegate(self.word_table))
        self.word_model.checkedChanged.connect(self.check_changed)
        self.word_table.doubleClicked.connect(lambda _: self.edit_meaning())
        wl.addWidget(self.word_table, 1)
        self.book_tabs.addTab(words, "词条与明细")
        self.book_tabs.addTab(self.cards_page(), "记忆卡与导出")
        self.book_tabs.addTab(self.review_page(), "今日复习")
        layout.addWidget(self.book_tabs, 1)
        for c in (self.usage, self.review_filter, self.shared_article, self.local_article):
            c.currentIndexChanged.connect(self.query_words)
        return page

    def schedule_word_search(self):
        self.word_cancel.set()
        self.word_timer.start()

    def query_words(self, *unused):
        self.word_timer.stop()
        self.word_cancel.set()
        self.word_cancel = token = Event()
        filters = dict(query=self.word_query.text(), usage=self.usage.currentData())
        if self.shared_article.currentData():
            filters["articleId"] = self.shared_article.currentData()
        identity, mode = self.local_article.currentData(), self.review_filter.currentData()

        def fetch():
            if identity:
                doc = self.library.document(identity)
                filters["ids"] = [t["key"] for p in doc["paragraphs"] for t in p["targets"]]
            rows = self.vocab.records(cancelled=token, **filters)
            states = self.library.review_states()
            if mode != "all":
                today = dt.date.today()
                rows = [r for r in rows if review_matches(r["id"], states, mode, today)]
            return rows, states

        def received(result):
            self.records, states = result
            self.fill_words(states)
            self.vocab_status.setText(f"已连接{'隔离测试词库' if self.vocab.isolated_fixture or self.vocab.test_db else '唯一共享词库'} · 当前筛选 {len(self.records)} 条 · 已勾选 {len(self.checked)} 条")
        self.async_work("查询共享词库", fetch, received, cancelled=token)

    def query_articles(self):
        def fetch():
            self.vocab.capabilities()
            return self.vocab.call("articles")
        def received(value):
            self.shared_article.blockSignals(True)
            self.shared_article.clear()
            self.shared_article.addItem("所有词库文章", None)
            for a in value["articles"]:
                self.shared_article.addItem(f'{a["title"]} · {a["date"]}', a["id"])
            self.shared_article.blockSignals(False)
            self.query_words()
        self.async_work("读取词库文章目录", fetch, received)

    def fill_words(self, states=None):
        self.word_model.states = self.library.review_states() if states is None else states
        if self.word_model.rows is self.records:
            self.word_model.refresh_column(6)
        else:
            self.word_table.replace_rows(self.records)
        self.update_card_preview()

    def check_changed(self):
        self.vocab_status.setText(f"当前筛选 {len(self.records)} 条 · 已勾选 {len(self.checked)} 条（跨筛选保留）")
        self.update_card_preview()

    def check_visible(self):
        self.checked.update(r["id"] for r in self.records)
        self.word_model.refresh_column(0)
        self.check_changed()

    def clear_checks(self):
        self.checked.clear()
        self.word_model.refresh_column(0)
        self.check_changed()

    def selected_word(self):
        row = self.word_table.currentIndex().row()
        if not 0 <= row < len(self.records):
            self.message("请在词条表中选择一行。", True)
            return None
        return self.records[row]

    def add_words(self):
        dialog = QDialog(self)
        dialog.setWindowTitle("新增单词到共享词库")
        dialog.resize(570, 370)
        layout = QVBoxLayout(dialog)
        layout.addWidget(hint("每行填写：英文单词 + Tab + 中文释义。只接受单词；编号由共享词库分配或复用。"))
        text = QTextEdit()
        text.setPlaceholderText("beacon\t信标\nexplore\t探索")
        layout.addWidget(text)
        buttons = QDialogButtonBox(QDialogButtonBox.StandardButton.Save | QDialogButtonBox.StandardButton.Cancel)
        buttons.accepted.connect(dialog.accept)
        buttons.rejected.connect(dialog.reject)
        layout.addWidget(buttons)
        if dialog.exec() != QDialog.DialogCode.Accepted:
            return
        try:
            words = []
            for line in text.toPlainText().splitlines():
                if not line.strip():
                    continue
                parts = line.split("\t", 1)
                if len(parts) != 2 or not WORD.fullmatch(parts[0].strip()) or not parts[1].strip():
                    raise StudioError("每行需一个英文单词、Tab 和非空中文释义")
                words.append(dict(word=parts[0].strip(), chinese=parts[1].strip()))
            if not words:
                raise StudioError("尚未填写单词")
            self.async_work("向共享词库新增 / 复用单词", lambda: self.vocab.write("upsert", {"words": words, "sourceRef": "saber-studio-0.1.0"}), lambda _: self.query_words())
        except StudioError as exc:
            self.message(str(exc), True)

    def edit_meaning(self):
        row = self.selected_word()
        if row is None:
            return
        from PySide6.QtWidgets import QInputDialog
        text, ok = QInputDialog.getMultiLineText(self, "修改中文释义", f'{row["id"]} · {row["word"]}（编号与英文固定）', row["chinese"])
        if ok and text.strip():
            payload = dict(id=row["id"], chinese=text.strip(), sourceRef="saber-studio-0.1.0")
            self.async_work("修改释义并保留共享历史", lambda: self.vocab.write("update_meaning", payload), lambda _: self.query_words())

    def cards_page(self):
        page = QWidget()
        layout = QVBoxLayout(page)
        grid = QGridLayout()
        self.export_scope = combo([("已勾选词条", "checked"), ("当前筛选结果", "filtered"), ("全部词条", "all")])
        self.card_paper = combo([("A4", "A4"), ("Letter", "Letter")])
        self.card_font, self.card_count = spin(8, 24, 12), spin(2, 20, 8)
        self.card_blank = spin(15, 60, 36)
        self.card_blank.setSuffix(" %")
        self.card_order = combo([("按编号", False), ("随机打乱", True)])
        self.card_seed = spin(0, 2147483647, 42)
        for i, (label, value) in enumerate([
            ("导出范围", self.export_scope), ("纸张", self.card_paper), ("字号", self.card_font),
            ("每页张数", self.card_count), ("中间留白", self.card_blank), ("顺序", self.card_order), ("随机种子", self.card_seed),
        ]):
            grid.addWidget(QLabel(label), i // 4 * 2, i % 4)
            grid.addWidget(value, i // 4 * 2 + 1, i % 4)
        layout.addLayout(grid)
        opts = QHBoxLayout()
        self.card_ids, self.card_hide_en, self.card_hide_zh, self.card_answers = [QCheckBox(t) for t in ("显示词号", "隐藏英文", "隐藏中文", "附独立答案页")]
        self.card_ids.setChecked(True)
        self.card_answers.setChecked(True)
        for c in (self.card_ids, self.card_hide_en, self.card_hide_zh, self.card_answers):
            opts.addWidget(c)
            c.toggled.connect(self.update_card_preview)
        layout.addLayout(opts)
        self.card_preview = QTextBrowser()
        layout.addWidget(self.card_preview, 1)
        layout.addWidget(hint("三栏留白使用固定版面。导出同时保存 .selection.json，记录字段快照、实际顺序和随机种子。"))
        exports = QHBoxLayout()
        for label, kind in (("导出 PDF 记忆卡", "pdf"), ("导出可编辑 DOCX", "docx"), ("导出 Excel 明细", "xlsx"), ("导出 CSV 明细", "csv")):
            exports.addWidget(button(label, lambda checked=False, k=kind: self.export_vocabulary(k), kind == "pdf"))
        layout.addLayout(exports)
        for c in (self.export_scope, self.card_paper, self.card_order):
            c.currentIndexChanged.connect(self.update_card_preview)
        for c in (self.card_font, self.card_blank, self.card_count, self.card_seed):
            c.valueChanged.connect(self.update_card_preview)
        return page

    def card_options(self):
        return CardOptions(paper=self.card_paper.currentData(), font_size=self.card_font.value(), per_page=self.card_count.value(),
                           blank_percent=self.card_blank.value(), show_ids=self.card_ids.isChecked(),
                           hide_english=self.card_hide_en.isChecked(), hide_chinese=self.card_hide_zh.isChecked(),
                           answers=self.card_answers.isChecked(), randomize=self.card_order.currentData(), seed=self.card_seed.value())

    def update_card_preview(self, *unused):
        if not hasattr(self, "card_preview"):
            return
        from .exports import ordered_snapshot
        try:
            rows = [r for r in self.records if r["id"] in self.checked] if self.export_scope.currentData() == "checked" else self.records
            opts = self.card_options()
            rows = ordered_snapshot(rows, opts)[:5] if rows else []
            blank = opts.blank_percent
            side = (100 - blank) / 2
            body = '<h3>版式预览</h3><p>英文 / 默写留白 / 中文释义</p><table width="100%" border="1" cellspacing="0" cellpadding="12">'
            for row in rows:
                en = "" if opts.hide_english else html.escape(row["word"])
                zh = "" if opts.hide_chinese else html.escape(row["chinese"])
                key = html.escape(row["id"]) + "<br>" if opts.show_ids else ""
                body += f'<tr><td width="{side}%">{key}{en}</td><td width="{blank}%"></td><td width="{side}%">{key}{zh}</td></tr>'
            self.card_preview.setHtml(body + "</table><p>实际导出会重新固定所选字段快照；预览最多显示当前结果中的 5 张。</p>")
        except StudioError as exc:
            self.card_preview.setPlainText(str(exc))

    def export_vocabulary(self, kind):
        scope = self.export_scope.currentData()
        ids = sorted(self.checked, key=lambda v: int(v[1:])) if scope == "checked" else [r["id"] for r in self.records]
        if scope != "all" and not ids:
            self.message("导出范围没有词条，请勾选或查询。", True)
            return
        dest = self.choose_save("导出生词", "." + kind, "生词记忆卡" if kind in ("pdf", "docx") else "生词明细")
        if not dest:
            return
        opts = self.card_options()
        def export():
            chosen = [r["id"] for r in self.vocab.records()] if scope == "all" else ids
            rows, details = self.vocab.snapshot(chosen)
            if kind == "pdf":
                export_cards_pdf(rows, dest, opts)
            elif kind == "docx":
                export_cards_docx(rows, dest, opts)
            elif kind == "xlsx":
                export_xlsx(rows, details, dest)
            else:
                export_csv(rows, details, dest)
            return len(rows)
        self.async_work("固定词库快照并导出", export, lambda n: self.message(f"已导出 {n} 条：{dest}"))

    def review_page(self):
        page = QWidget()
        layout = QVBoxLayout(page)
        row = QHBoxLayout()
        self.review_mode = combo([("今日到期", "due"), ("未学习", "new"), ("易错", "difficult")])
        row.addWidget(self.review_mode)
        row.addWidget(button("开始 / 刷新复习", self.begin_review, True))
        row.addStretch()
        layout.addLayout(row)
        self.review_status = hint("先选择复习范围，然后回忆释义。")
        layout.addWidget(self.review_status)
        layout.addStretch()
        self.review_word = QLabel("准备好了吗？")
        self.review_word.setTextFormat(Qt.TextFormat.PlainText)
        self.review_word.setObjectName("reviewWord")
        self.review_word.setAlignment(Qt.AlignmentFlag.AlignCenter)
        layout.addWidget(self.review_word)
        self.review_meaning = QLabel("点击开始复习")
        self.review_meaning.setTextFormat(Qt.TextFormat.PlainText)
        self.review_meaning.setObjectName("reviewMeaning")
        self.review_meaning.setAlignment(Qt.AlignmentFlag.AlignCenter)
        self.review_meaning.setWordWrap(True)
        layout.addWidget(self.review_meaning)
        layout.addWidget(button("显示释义", self.reveal_review))
        layout.addStretch()
        scores = QHBoxLayout()
        self.score_buttons = []
        for label, result in (("记住", "remember"), ("模糊", "fuzzy"), ("忘记", "forget")):
            b = button(label, lambda checked=False, r=result: self.rate_review(r), result == "remember")
            b.setEnabled(False)
            scores.addWidget(b)
            self.score_buttons.append(b)
        layout.addLayout(scores)
        self.review_rules = hint("")
        self.update_rules()
        layout.addWidget(self.review_rules)
        return page

    def update_rules(self):
        self.review_rules.setText("间隔（天）：" + " / ".join(map(str, self.settings["intervals"])) +
                                  "。记住：前进一阶段；最高阶段重复。模糊：保留阶段、明天再看。忘记：回到首阶段、明天再看并计入易错。"
                                  "调整间隔不改变已定到期日，下次评分使用新间隔。这是复习辅助，不预测遗忘。")

    def begin_review(self):
        mode = self.review_mode.currentData()
        def fetch():
            rows = self.vocab.records()
            states = self.library.review_states()
            return [r for r in rows if review_matches(r["id"], states, mode)]
        def received(rows):
            self.review_queue, self.review_position = rows, 0
            self.show_review()
        self.async_work("读取共享词库复习范围", fetch, received)

    def show_review(self):
        for b in self.score_buttons:
            b.setEnabled(False)
        if self.review_position >= len(self.review_queue):
            self.review_word.setText("本轮复习完成")
            self.review_meaning.setText("可换一个范围继续，或导出记忆卡。")
            self.review_status.setText(f"本轮 {len(self.review_queue)} 条")
            return
        row = self.review_queue[self.review_position]
        self.review_word.setText(row["word"])
        self.review_meaning.setText("先回忆，再显示释义")
        self.review_status.setText(f'{row["id"]} · {self.review_position + 1}/{len(self.review_queue)}')

    def reveal_review(self):
        if self.review_position < len(self.review_queue):
            self.review_meaning.setText(self.review_queue[self.review_position]["chinese"])
            for b in self.score_buttons:
                b.setEnabled(True)

    def rate_review(self, result):
        if self.review_position >= len(self.review_queue):
            return
        row = self.review_queue[self.review_position]
        for b in self.score_buttons:
            b.setEnabled(False)
        days = list(self.settings["intervals"])
        def save():
            self.vocab.records(ids=[row["id"]])  # Shared library unavailable: do not silently rate stale cards.
            return self.library.review(row["id"], result, days)
        def saved(value):
            self.review_position += 1
            self.show_review()
            self.fill_words()
            self.message(f'已记录；下次复习 {value["due_date"]}')
        self.async_work("记录复习结果", save, saved)

    def reset_progress(self):
        ids = list(self.checked)
        if not ids:
            self.message("先勾选要重置进度的词条。", True)
            return
        if QMessageBox.question(self, "重置学习进度", f"将 {len(ids)} 个词条恢复为未学习？评分历史仍保留。") != QMessageBox.StandardButton.Yes:
            return
        def reset():
            self.vocab.records(ids=ids)
            for key in ids:
                self.library.review(key, "reset", self.settings["intervals"])
        self.async_work("重置所选学习进度", reset, lambda _: self.fill_words())

    def tasks_page(self):
        page = QWidget()
        layout = QVBoxLayout(page)
        layout.setContentsMargins(0, 12, 0, 0)
        layout.addWidget(hint("逐段串行生成；每段成功后即可试听。暂停会完成当前段后停下，退出会中断当前段并在重开后恢复。失败保留旧音频。"))
        tools = QHBoxLayout()
        for label, action in (("暂停任务", "pause"), ("继续 / 重试", "resume"), ("取消任务", "cancel")):
            tools.addWidget(button(label, lambda checked=False, a=action: self.control_job(a), action == "resume"))
        tools.addWidget(button("刷新", self.refresh_jobs))
        tools.addStretch()
        layout.addLayout(tools)
        self.job_model = JobRows(STATES, self)
        self.job_table = DataTable(self.job_model, [240, 100, 95, 190, 180])
        self.job_table.selectionModel().currentRowChanged.connect(self.show_tasks)
        layout.addWidget(self.job_table, 1)
        self.task_model = TaskRows(STATES, self)
        self.task_table = DataTable(self.task_model, [85, 115, 95])
        layout.addWidget(self.task_table, 1)
        return page

    def refresh_jobs(self):
        rows = self.library.jobs()
        self.active = any(job["state"] in ("queued", "running") for job in rows)
        self.timer.setInterval(1200 if self.active else 10000)
        with QSignalBlocker(self.job_table.selectionModel()):
            self.job_table.update_progress(rows, 2)
            if rows and not self.job_table.currentIndex().isValid():
                self.job_table.selectRow(0)
        self.show_tasks()

    def current_job(self):
        current = self.job_table.currentIndex()
        if current.isValid():
            return self.job_model.rows[current.row()]["id"]
        return None

    def show_tasks(self):
        key = self.current_job()
        rows = self.library.task_progress(key) if key else []
        if key == self.task_job:
            self.task_table.update_progress(rows, 3)
        else:
            self.task_job = key
            self.task_model.replace(rows)

    def control_job(self, action):
        key = self.current_job()
        if not key:
            self.message("请先选择一个生成任务。", True)
            return
        try:
            self.library.control(key, action)
            self.worker.starts.clear()
            self.worker.ensure() if self.start_worker else None
            self.refresh_jobs()
            self.message("已更新任务状态。")
        except Exception as exc:
            self.message(str(exc), True)

    def settings_page(self):
        page = QWidget()
        layout = QVBoxLayout(page)
        layout.setContentsMargins(0, 14, 0, 0)
        form = QFormLayout()
        form.setVerticalSpacing(18)
        self.model_path = QLineEdit(self.settings["modelPath"])
        model_row = QHBoxLayout()
        model_row.addWidget(self.model_path, 1)
        model_row.addWidget(button("选择目录", self.choose_model))
        form.addRow("Kokoro 模型目录", model_row)
        form.addRow("模型 / 音色", QLabel("Kokoro 0.9.4 · 固定版本 · Heart (af_heart)"))
        self.speed = QDoubleSpinBox()
        self.speed.setRange(0.5, 2.0)
        self.speed.setSingleStep(0.05)
        self.speed.setValue(self.settings["speed"])
        self.threads = spin(1, 8, self.settings["cpuThreads"])
        form.addRow("生成语速", self.speed)
        form.addRow("CPU 线程", self.threads)
        self.interval_input = QLineEdit("/".join(map(str, self.settings["intervals"])))
        form.addRow("复习间隔（天）", self.interval_input)
        form.addRow("工作数据目录", QLabel(str(self.library.root)))
        for label, path in (("共享词库", VOCAB_DB), ("外部 Skill 接口", SKILL_SCRIPT)):
            line = QLabel(str(path))
            line.setWordWrap(True)
            form.addRow(label, line)
        layout.addLayout(form)
        layout.addWidget(hint("默认 Heart / 1.0 / CPU 2。新任务会固定当前配置；修改设置不改动已有任务。模型只读校验，不自动下载。"
                              "复习间隔用 / 或逗号分隔，按递增天数填写。程序、短文生成器和共享词库各自独立。"))
        row = QHBoxLayout()
        row.addWidget(button("保存设置", self.save_preferences, True))
        row.addWidget(button("检查模型", self.check_model))
        row.addWidget(button("检查共享词库接口", self.check_vocab))
        row.addStretch()
        layout.addLayout(row)
        self.path_status = QTextBrowser()
        self.path_status.setPlainText("检查结果将在这里显示。接口缺失或版本不符时停止写入，不自动建库。")
        layout.addWidget(self.path_status, 1)
        return page

    def choose_model(self):
        path = QFileDialog.getExistingDirectory(self, "选择固定 Kokoro 模型目录", self.model_path.text())
        if path:
            self.model_path.setText(path)

    def save_preferences(self):
        import re
        try:
            values = [int(x.strip()) for x in re.split(r"[/,，]", self.interval_input.text())]
            value = dict(modelPath=self.model_path.text(), speed=self.speed.value(), cpuThreads=self.threads.value(), intervals=values)
            save_settings(self.library.root, value)
            self.settings = value
            self.update_rules()
            self.message("设置已保存；现有任务与到期日保持原记录。")
        except Exception as exc:
            self.message(str(exc), True)

    def check_model(self):
        from .worker import verify_model
        path = Path(self.model_path.text())
        self.async_work("校验固定模型文件哈希", lambda: verify_model(path), lambda _: self.path_status.setPlainText("固定 Kokoro config / weight / Heart 音色哈希均匹配。实际生成会在独立进程中检查发音回退。"))

    def check_vocab(self):
        self.async_work("检查共享词库能力与路径", lambda: self.vocab.capabilities(),
                        lambda value: self.path_status.setPlainText("共享词库接口可用\n" + str(value)))

    def setup_tray(self):
        self.tray = QSystemTrayIcon(self.icon, self)
        self.tray.setToolTip("saber Studio · 后台生成")
        menu = QMenu(self)
        action = QAction("打开工作台", self)
        action.triggered.connect(self.show_from_tray)
        menu.addAction(action)
        action = QAction("退出并保留任务", self)
        action.triggered.connect(self.close)
        menu.addAction(action)
        self.tray.setContextMenu(menu)
        self.tray.activated.connect(lambda reason: self.show_from_tray() if reason == QSystemTrayIcon.ActivationReason.DoubleClick else None)
        self.tray.show()

    def show_from_tray(self):
        self.showNormal()
        self.raise_()
        self.activateWindow()

    def tick(self):
        try:
            version = self.monitor.execute("PRAGMA data_version").fetchone()[0]
            if version != self.data_version:
                self.refresh_jobs()
                progress = {j["id"]: j["completed"] for j in self.job_model.rows}
                changed = {j["article_id"] for j in self.job_model.rows
                           if self.progress.get(j["id"], 0) != j["completed"]}
                for identity in changed:
                    self.update_audio(identity)
                self.progress = progress
                self.data_version = version
            if self.start_worker and self.active:
                self.worker.ensure()
            if self.worker.error:
                self.message(self.worker.error, True)
        except Exception as exc:
            self.message(str(exc), True)

    def closeEvent(self, event):
        if self.works:
            QMessageBox.information(self, "正在处理", "请等待当前导入、导出或词库操作完成后再退出。")
            event.ignore()
            return
        box = QMessageBox(self)
        box.setWindowTitle("关闭 saber Studio")
        box.setText("最小化到托盘可继续生成。退出会保存任务，下次启动从未完成段恢复。")
        tray = box.addButton("最小化到托盘", QMessageBox.ButtonRole.ActionRole)
        leave = box.addButton("退出并保留任务", QMessageBox.ButtonRole.AcceptRole)
        box.addButton("取消", QMessageBox.ButtonRole.RejectRole)
        tray.setEnabled(QSystemTrayIcon.isSystemTrayAvailable())
        box.exec()
        if box.clickedButton() == tray:
            self.hide()
            event.ignore()
        elif box.clickedButton() == leave:
            self.timer.stop()
            self.story_timer.stop()
            self.word_timer.stop()
            self.stop_playback()
            self.worker.close()
            self.tray.hide()
            event.accept()
            QApplication.instance().quit()
        else:
            event.ignore()
