"""Forward-only Studio data schema: articles, immutable audio revisions, durable jobs, review state."""
from __future__ import annotations

import contextlib
import datetime as dt
import os
import shutil
import sqlite3
import uuid
from pathlib import Path

from .contracts import StudioError, article_id, clean_english, dumps, loads, spoken_sha
from .settings import intervals, validate_generation
from .story import parse_docx

SCHEMA = """
CREATE TABLE articles (
 id TEXT PRIMARY KEY, title TEXT NOT NULL, document TEXT NOT NULL,
 source_name TEXT NOT NULL, imported_at TEXT NOT NULL
);
CREATE TABLE jobs (
 id TEXT PRIMARY KEY, article_id TEXT NOT NULL REFERENCES articles(id) ON DELETE CASCADE,
 config TEXT NOT NULL, state TEXT NOT NULL, created_at TEXT NOT NULL, error TEXT NOT NULL DEFAULT ''
);
CREATE TABLE tasks (
 job_id TEXT NOT NULL REFERENCES jobs(id) ON DELETE CASCADE, paragraph_index INTEGER NOT NULL,
 spoken_text TEXT NOT NULL, spoken_sha TEXT NOT NULL, state TEXT NOT NULL,
 attempts INTEGER NOT NULL DEFAULT 0, error TEXT NOT NULL DEFAULT '',
 PRIMARY KEY(job_id,paragraph_index)
);
CREATE TABLE audio (
 article_id TEXT NOT NULL REFERENCES articles(id) ON DELETE CASCADE, paragraph_index INTEGER NOT NULL,
 relative_path TEXT NOT NULL, config TEXT NOT NULL, spoken_sha TEXT NOT NULL, frames INTEGER NOT NULL,
 PRIMARY KEY(article_id,paragraph_index)
);
CREATE TABLE review_state (
 word_id TEXT PRIMARY KEY, stage INTEGER NOT NULL, due_date TEXT NOT NULL,
 reviewed_at TEXT NOT NULL, lapses INTEGER NOT NULL DEFAULT 0, last_result TEXT NOT NULL
);
CREATE TABLE review_log (
 id INTEGER PRIMARY KEY, word_id TEXT NOT NULL, reviewed_at TEXT NOT NULL, result TEXT NOT NULL,
 old_stage INTEGER NOT NULL, new_stage INTEGER NOT NULL, due_date TEXT NOT NULL
);
CREATE INDEX tasks_state ON tasks(state);
CREATE INDEX jobs_article ON jobs(article_id);
PRAGMA user_version=1;
"""


def now() -> str:
    return dt.datetime.now().astimezone().isoformat(timespec="microseconds")


class Library:
    def __init__(self, root: str | Path):
        self.root = Path(root).resolve()
        self.root.mkdir(parents=True, exist_ok=True)
        self.db = self.root / "library.sqlite3"
        with self.connection() as con:
            version = con.execute("PRAGMA user_version").fetchone()[0]
            if version == 0:
                if con.execute("SELECT name FROM sqlite_master WHERE type='table'").fetchall():
                    raise StudioError("Studio 数据库版本缺失，拒绝覆盖已有数据")
                con.executescript("BEGIN IMMEDIATE;" + SCHEMA + "COMMIT;")
            elif version != 1:
                raise StudioError(f"Studio 数据库版本 {version} 不受支持，未修改数据")

    @contextlib.contextmanager
    def connection(self):
        con = sqlite3.connect(self.db, timeout=15)
        con.row_factory = sqlite3.Row
        con.execute("PRAGMA foreign_keys=ON")
        con.execute("PRAGMA journal_mode=WAL")
        try:
            with con:
                yield con
        finally:
            con.close()

    def path(self, relative: str) -> Path:
        path = (self.root / relative).resolve()
        if not path.is_relative_to(self.root) or path == self.root:
            raise StudioError("数据路径越界，已停止")
        return path

    def import_docx(self, source: str | Path) -> tuple[str, bool]:
        source = Path(source)
        doc = parse_docx(source)
        identity = article_id(doc)
        folder = self.path(f"articles/{identity}")
        with self.connection() as con:
            con.execute("BEGIN IMMEDIATE")
            if con.execute("SELECT 1 FROM articles WHERE id=?", (identity,)).fetchone():
                return identity, False
            folder.mkdir(parents=True, exist_ok=True)
            temp = folder / (uuid.uuid4().hex + ".docx.part")
            try:
                shutil.copyfile(source, temp)
                # Ensure the copied source was not changed between parsing and copy.
                if parse_docx(temp) != doc:
                    raise StudioError("导入期间 DOCX 内容发生变化，请重试")
                os.replace(temp, folder / "original.docx")
                con.execute("INSERT INTO articles VALUES(?,?,?,?,?)",
                            (identity, doc["title"], dumps(doc), source.name, now()))
            finally:
                temp.unlink(missing_ok=True)
        return identity, True

    def articles(self, query="") -> list[dict]:
        with self.connection() as con:
            rows = con.execute("SELECT * FROM articles ORDER BY imported_at DESC,id").fetchall()
            return [dict(r) for r in rows if not query or query.casefold() in (r["title"] + r["document"]).casefold()]

    def article_summaries(self, query="", cancelled=None):
        needle = query.casefold()
        sql = """SELECT a.id, a.title, json_array_length(a.document, '$.paragraphs') AS total,
                 (SELECT COUNT(*) FROM audio WHERE article_id=a.id) AS available
                 FROM articles a"""
        with self.connection() as con:
            if needle:
                # Keep the original Unicode casefold semantics, including matches in word IDs.
                con.create_function("matches", 2, lambda title, doc: needle in (title + doc).casefold())
                sql += " WHERE matches(a.title,a.document)"
            if cancelled:
                con.set_progress_handler(cancelled.is_set, 100)
            return [dict(row) for row in con.execute(sql + " ORDER BY a.imported_at DESC,a.id")]

    def audio_indexes(self, identity):
        with self.connection() as con:
            return {r[0] for r in con.execute("SELECT paragraph_index FROM audio WHERE article_id=?", (identity,))}

    def document(self, identity: str) -> dict:
        with self.connection() as con:
            r = con.execute("SELECT document FROM articles WHERE id=?", (identity,)).fetchone()
        if r is None:
            raise StudioError("文章不存在或已删除")
        return loads(r[0])

    def delete_article(self, identity: str):
        with self.connection() as con:
            con.execute("BEGIN IMMEDIATE")
            if con.execute("SELECT 1 FROM jobs WHERE article_id=? AND state IN ('queued','running','paused')", (identity,)).fetchone():
                raise StudioError("请先取消这篇文章的生成任务，再删除工作副本")
            con.execute("DELETE FROM articles WHERE id=?", (identity,))
        for name in (f"articles/{identity}", f"audio/{identity}"):
            path = self.path(name)
            if path.is_dir():
                shutil.rmtree(path)

    def delete_audio(self, identity: str):
        with self.connection() as con:
            con.execute("BEGIN IMMEDIATE")
            if con.execute("SELECT 1 FROM jobs WHERE article_id=? AND state IN ('queued','running','paused')", (identity,)).fetchone():
                raise StudioError("请先取消生成任务，再删除音频")
            con.execute("DELETE FROM audio WHERE article_id=?", (identity,))
        folder = self.path(f"audio/{identity}")
        if folder.is_dir():
            shutil.rmtree(folder)

    def enqueue(self, identity: str, config: dict, indexes: list[int] | None = None) -> str:
        validate_generation(config)
        doc = self.document(identity)
        if indexes is None:
            indexes = list(range(len(doc["paragraphs"])))
        if not indexes or len(set(indexes)) != len(indexes) or any(type(i) is not int or not 0 <= i < len(doc["paragraphs"]) for i in indexes):
            raise StudioError("生成段落选择无效")
        job_id = uuid.uuid4().hex
        with self.connection() as con:
            con.execute("BEGIN IMMEDIATE")
            if con.execute("SELECT 1 FROM jobs WHERE article_id=? AND state IN ('queued','running','paused')", (identity,)).fetchone():
                raise StudioError("这篇文章已有待完成任务，请继续、重试或取消它")
            con.execute("INSERT INTO jobs(id,article_id,config,state,created_at) VALUES(?,?,?,'queued',?)",
                        (job_id, identity, dumps(config), now()))
            for index in sorted(indexes):
                p = doc["paragraphs"][index]
                con.execute("INSERT INTO tasks(job_id,paragraph_index,spoken_text,spoken_sha,state) VALUES(?,?,?,?,'pending')",
                            (job_id, index, clean_english(p), spoken_sha(p)))
        return job_id

    def jobs(self) -> list[dict]:
        with self.connection() as con:
            return [dict(r) for r in con.execute("""SELECT j.*,a.title,COUNT(t.job_id) AS total,
              COUNT(*) FILTER (WHERE t.state='completed') AS completed
              FROM jobs j JOIN articles a ON a.id=j.article_id LEFT JOIN tasks t ON t.job_id=j.id
              GROUP BY j.id ORDER BY j.created_at DESC,j.id""")]

    def has_work(self):
        with self.connection() as con:
            return con.execute("SELECT 1 FROM jobs WHERE state IN ('queued','running') LIMIT 1").fetchone() is not None

    def task_progress(self, job_id):
        with self.connection() as con:
            return [dict(r) for r in con.execute("""SELECT paragraph_index,state,attempts,error
                FROM tasks WHERE job_id=? ORDER BY paragraph_index""", (job_id,))]

    def task_rows(self, job_id: str) -> list[dict]:
        with self.connection() as con:
            return [dict(r) for r in con.execute("SELECT * FROM tasks WHERE job_id=? ORDER BY paragraph_index", (job_id,))]

    def control(self, job_id: str, action: str):
        with self.connection() as con:
            con.execute("BEGIN IMMEDIATE")
            row = con.execute("SELECT state,article_id FROM jobs WHERE id=?", (job_id,)).fetchone()
            if not row:
                raise StudioError("生成任务不存在")
            state = row[0]
            if action == "pause" and state in ("running", "queued"):
                con.execute("UPDATE jobs SET state='paused' WHERE id=?", (job_id,))
            elif action in ("resume", "retry") and state in ("paused", "failed"):
                if con.execute("SELECT 1 FROM jobs WHERE article_id=? AND id!=? AND state IN ('queued','running','paused')", (row["article_id"], job_id)).fetchone():
                    raise StudioError("这篇文章已有其他待完成任务，请先处理它")
                con.execute("UPDATE tasks SET state='pending',error='' WHERE job_id=? AND state='failed'", (job_id,))
                con.execute("UPDATE jobs SET state='queued',error='' WHERE id=?", (job_id,))
            elif action == "cancel" and state in ("running", "queued", "paused", "failed"):
                con.execute("UPDATE jobs SET state='cancelled' WHERE id=?", (job_id,))
                con.execute("UPDATE tasks SET state='cancelled' WHERE job_id=? AND state!='completed'", (job_id,))
            else:
                raise StudioError(f"当前状态 {state} 不能执行 {action}")

    def recover(self):
        """Only call after acquiring the OS worker lock; intentional pauses survive restart."""
        with self.connection() as con:
            con.execute("UPDATE tasks SET state='pending',error='' WHERE state='running' AND job_id IN (SELECT id FROM jobs WHERE state!='cancelled')")
            con.execute("UPDATE jobs SET state='queued' WHERE state='running'")

    def claim(self) -> dict | None:
        with self.connection() as con:
            con.execute("BEGIN IMMEDIATE")
            row = con.execute("""SELECT t.*,j.article_id,j.config FROM tasks t JOIN jobs j ON j.id=t.job_id
                WHERE j.state IN ('queued','running') AND t.state='pending'
                ORDER BY j.created_at,j.id,t.paragraph_index LIMIT 1""").fetchone()
            if not row:
                return None
            con.execute("UPDATE jobs SET state='running' WHERE id=?", (row["job_id"],))
            con.execute("UPDATE tasks SET state='running',attempts=attempts+1 WHERE job_id=? AND paragraph_index=?", (row["job_id"], row["paragraph_index"]))
            result = dict(row)
            result["config"] = loads(result["config"])
            return result

    def publish(self, task: dict, relative: str, frames: int):
        old = None
        with self.connection() as con:
            con.execute("BEGIN IMMEDIATE")
            state = con.execute("SELECT state FROM jobs WHERE id=?", (task["job_id"],)).fetchone()
            if not state or state[0] == "cancelled":
                self.path(relative).unlink(missing_ok=True)
                return
            old = con.execute("SELECT relative_path FROM audio WHERE article_id=? AND paragraph_index=?",
                              (task["article_id"], task["paragraph_index"])).fetchone()
            con.execute("INSERT OR REPLACE INTO audio VALUES(?,?,?,?,?,?)",
                        (task["article_id"], task["paragraph_index"], relative, dumps(task["config"]), task["spoken_sha"], frames))
            con.execute("UPDATE tasks SET state='completed',error='' WHERE job_id=? AND paragraph_index=?", (task["job_id"], task["paragraph_index"]))
            remaining = con.execute("SELECT COUNT(*) FROM tasks WHERE job_id=? AND state!='completed'", (task["job_id"],)).fetchone()[0]
            if not remaining:
                con.execute("UPDATE jobs SET state='completed',error='' WHERE id=?", (task["job_id"],))
        # A media player can still hold the old file on Windows. Leave it until safe collection.
        if old and old[0] != relative:
            try:
                self.path(old[0]).unlink(missing_ok=True)
            except OSError:
                pass

    def fail(self, task: dict, error: str):
        with self.connection() as con:
            if con.execute("SELECT state FROM jobs WHERE id=?", (task["job_id"],)).fetchone()[0] == "cancelled":
                return
            con.execute("UPDATE tasks SET state='failed',error=? WHERE job_id=? AND paragraph_index=?", (error, task["job_id"], task["paragraph_index"]))
            con.execute("UPDATE jobs SET state='failed',error=? WHERE id=?", (error, task["job_id"]))

    def audio(self, identity: str) -> dict[int, dict]:
        with self.connection() as con:
            return {r["paragraph_index"]: dict(r) for r in con.execute("SELECT * FROM audio WHERE article_id=? ORDER BY paragraph_index", (identity,))}

    def collect_audio(self):
        with self.connection() as con:
            keep = {r[0] for r in con.execute("SELECT relative_path FROM audio")}
        base = self.root / "audio"
        if base.exists():
            for path in base.rglob("*"):
                if path.is_file() and path.relative_to(self.root).as_posix() not in keep:
                    try:
                        path.unlink()
                    except OSError:
                        pass

    def review_states(self) -> dict[str, dict]:
        with self.connection() as con:
            return {r["word_id"]: dict(r) for r in con.execute("SELECT * FROM review_state")}

    def review(self, word_id: str, result: str, days: list[int], moment: dt.datetime | None = None):
        import re
        if not re.fullmatch(r"A[0-9]{4,}", word_id):
            raise StudioError("复习需要有效的共享稳定词 ID")
        days = intervals(days)
        moment = moment or dt.datetime.now().astimezone()
        if result not in ("remember", "fuzzy", "forget", "reset"):
            raise StudioError("无效复习结果")
        with self.connection() as con:
            con.execute("BEGIN IMMEDIATE")
            old = con.execute("SELECT * FROM review_state WHERE word_id=?", (word_id,)).fetchone()
            previous = old["stage"] if old else -1
            stage = min(previous + 1, len(days) - 1) if result == "remember" else max(0, min(previous, len(days) - 1))
            lapses = (old["lapses"] if old else 0) + (result == "forget")
            if result == "forget":
                stage = 0
            due = moment.date() + dt.timedelta(days=days[stage] if result == "remember" else 1)
            if result == "reset":
                con.execute("DELETE FROM review_state WHERE word_id=?", (word_id,))
                stage, due = -1, moment.date()
            else:
                con.execute("INSERT OR REPLACE INTO review_state VALUES(?,?,?,?,?,?)",
                            (word_id, stage, due.isoformat(), moment.isoformat(), lapses, result))
            con.execute("INSERT INTO review_log(word_id,reviewed_at,result,old_stage,new_stage,due_date) VALUES(?,?,?,?,?,?)",
                        (word_id, moment.isoformat(), result, previous, stage, due.isoformat()))
        return dict(stage=stage, due_date=due.isoformat(), lapses=lapses)


def review_matches(word_id: str, state: dict[str, dict], mode: str, today: dt.date | None = None) -> bool:
    today = today or dt.date.today()
    value = state.get(word_id)
    if mode == "new":
        return value is None
    if mode == "due":
        return value is not None and value["due_date"] <= today.isoformat()
    if mode == "difficult":
        return value is not None and (value["lapses"] > 0 or value["last_result"] in ("fuzzy", "forget"))
    return True
