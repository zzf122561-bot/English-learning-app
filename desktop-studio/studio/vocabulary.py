"""All vocabulary operations go through the external Skill; no sqlite dependency here."""
from __future__ import annotations

import io
import runpy
import subprocess
import sys
import tempfile
import time
import uuid
from pathlib import Path

from .contracts import StudioError, dumps, loads
from .processes import command, hidden_kwargs
from .settings import SKILL_SCRIPT, VOCAB_DB

PROTOCOL = "saber-vocabulary-api-v1"
LIMIT = 16 * 1024**2
OPERATIONS = {"capabilities", "query", "articles", "usage_details", "upsert", "update_meaning", "validate_targets"}


def request_valid(request):
    if not isinstance(request, dict) or request.get("protocol") != PROTOCOL or request.get("operation") not in OPERATIONS:
        raise StudioError("词库请求协议或操作不受支持")
    if not isinstance(request.get("requestId"), str) or not isinstance(request.get("payload"), dict):
        raise StudioError("词库请求缺少 requestId/payload")


def skill_gateway(test_db: Path | None = None) -> int:
    """Entrypoint in our interpreter, including in PyInstaller; NEVER copy the external script."""
    request_id = ""
    try:
        raw = sys.stdin.buffer.read(LIMIT + 1)
        if len(raw) > LIMIT:
            raise StudioError("词库请求超过 16 MiB")
        request = loads(raw)
        request_valid(request)
        request_id = request["requestId"]
        if not SKILL_SCRIPT.is_file():
            raise StudioError(f"找不到共享词库接口脚本：{SKILL_SCRIPT}；请由 Skill 维护者安装，程序不会自动创建")
        database = test_db.resolve() if test_db else VOCAB_DB
        if test_db and (".local" not in database.parts or database == VOCAB_DB.resolve()):
            raise StudioError("隔离 Skill 接线验证只允许自身 .local 下的既有测试库")
        if not database.is_file():
            raise StudioError(f"找不到{'隔离测试库' if test_db else '唯一共享词库'}：{database}；未创建替代库")
        sys.stdin = io.TextIOWrapper(io.BytesIO(raw), encoding="utf-8")
        sys.argv = [str(SKILL_SCRIPT), "studio-api"]
        if test_db:
            sys.argv += ["--db", str(database)]
        # Dependencies for runpy are explicitly included by the spec (docx/lxml included).
        sys.path.insert(0, str(SKILL_SCRIPT.parent))
        runpy.run_path(str(SKILL_SCRIPT), run_name="__main__")
        return 0
    except SystemExit as exc:
        return int(exc.code or 0)
    except Exception as exc:
        response = dict(protocol=PROTOCOL, requestId=request_id, ok=False,
                        error=dict(code="GATEWAY_UNAVAILABLE", message=str(exc)))
        print(dumps(response), flush=True)
        return 2


class Vocabulary:
    def __init__(self, isolated_fixture: Path | None = None, test_db: Path | None = None):
        self.isolated_fixture = isolated_fixture.resolve() if isolated_fixture else None
        self.test_db = test_db.resolve() if test_db else None
        if self.test_db and (".local" not in self.test_db.parts or self.test_db == VOCAB_DB.resolve()):
            raise StudioError("隔离 Skill 数据库仅允许 .local 路径")
        if self.test_db and self.isolated_fixture:
            raise StudioError("不能同时启用两种隔离词库")
        if self.isolated_fixture and ".local" not in self.isolated_fixture.parts:
            raise StudioError("隔离词库 fixture 必须位于 .local 测试目录")

    def call(self, operation: str, payload: dict | None = None, *, cancelled=None):
        request = dict(protocol=PROTOCOL, operation=operation, requestId=uuid.uuid4().hex, payload=payload or {})
        request_valid(request)
        raw = dumps(request).encode("utf-8")
        if len(raw) > LIMIT:
            raise StudioError("词库请求超过 16 MiB")
        args = command("--skill-gateway")
        if self.test_db:
            args += ["--skill-test-db", str(self.test_db)]
        if self.isolated_fixture:
            args = command("--isolated-gateway", str(self.isolated_fixture))
        # Disk spools cap returned data and avoid pipe deadlock with a verbose external tool.
        with tempfile.TemporaryFile() as out, tempfile.TemporaryFile() as err:
            try:
                if cancelled is None:
                    proc = subprocess.run(args, input=raw, stdout=out, stderr=err, timeout=60, **hidden_kwargs())
                else:
                    if operation not in ("query", "capabilities"):
                        raise StudioError("仅允许取消只读查询")
                    if cancelled.is_set():
                        raise StudioError("查询已取消")
                    # A spooled request keeps cancellation responsive even if the child
                    # has not started reading a large filter yet.
                    with tempfile.TemporaryFile() as request_file:
                        request_file.write(raw)
                        request_file.seek(0)
                        with subprocess.Popen(args, stdin=request_file, stdout=out, stderr=err, **hidden_kwargs()) as proc:
                            deadline = time.monotonic() + 60
                            while proc.poll() is None:
                                if cancelled.wait(0.05):
                                    proc.kill()
                                    raise StudioError("查询已取消")
                                if time.monotonic() >= deadline:
                                    proc.kill()
                                    raise subprocess.TimeoutExpired(args, 60)
            except subprocess.TimeoutExpired as exc:
                raise StudioError("共享词库接口 60 秒未响应；未自动重试写操作，请查询后再操作") from exc
            out.seek(0)
            response_raw = out.read(LIMIT + 1)
            if len(response_raw) > LIMIT:
                raise StudioError("词库响应超过 16 MiB")
            try:
                response = loads(response_raw)
            except StudioError as exc:
                raise StudioError("共享词库没有返回有效 JSON；请检查接口版本，数据未在 Studio 内改写") from exc
        if (not isinstance(response, dict) or response.get("protocol") != PROTOCOL
                or response.get("requestId") != request["requestId"] or type(response.get("ok")) is not bool):
            raise StudioError("词库响应协议/requestId 不一致")
        if not response["ok"]:
            error = response.get("error", {})
            raise StudioError(f'{error.get("code", "SKILL_ERROR")}：{error.get("message", "词库操作失败")}')
        if proc.returncode != 0:
            raise StudioError("词库进程异常退出，即使返回成功也拒绝接受；请查询确认写入状态")
        return response.get("data")

    def capabilities(self, writable=False, *, cancelled=None):
        caps = self.call("capabilities", cancelled=cancelled)
        path = caps.get("databasePath", "") if isinstance(caps, dict) else ""
        if not self.isolated_fixture and Path(path).resolve() != (self.test_db or VOCAB_DB).resolve():
            raise StudioError("词库返回的路径不是唯一生产词库，拒绝继续")
        if caps.get("schemaVersion") != 2 or not OPERATIONS.issubset(set(caps.get("operations", []))):
            raise StudioError("词库 schema/能力版本不匹配，停止读写")
        if writable and caps.get("writable") is not True:
            raise StudioError("共享词库当前不可写")
        return caps

    def records(self, *, cancelled=None, **filters) -> list[dict]:
        self.capabilities(cancelled=cancelled)
        records, offset, total = [], 0, None
        while True:
            data = self.call("query", {**filters, "limit": 10000, "offset": offset}, cancelled=cancelled)
            rows = data.get("records") if isinstance(data, dict) else None
            count = data.get("total") if isinstance(data, dict) else None
            if not isinstance(rows, list) or type(count) is not int or count < 0 or count > 1000000:
                raise StudioError("词库分页响应无效或超过 100 万条保护上限")
            if total is not None and total != count:
                raise StudioError("读取期间词库总数改变，请刷新后重试导出")
            total = count
            records.extend(rows)
            offset += len(rows)
            if offset == total:
                break
            if not rows or offset > total:
                raise StudioError("词库分页不完整，已停止，未声称读取全部")
        ids = [r.get("id") for r in records]
        if len(set(ids)) != len(ids):
            raise StudioError("词库分页包含重复编号，请刷新")
        for r in records:
            if (not all(isinstance(r.get(k), str) and r[k] for k in ("id", "word", "chinese"))
                    or type(r.get("usageCount")) is not int or r["usageCount"] < 0 or not isinstance(r.get("articles"), list)):
                raise StudioError("词库记录字段不完整")
        # IDs combined with query/usage/article are an intersection; an unfiltered ID lookup must be complete.
        if "ids" in filters and not any(filters.get(k) for k in ("query", "articleId")) and filters.get("usage", "all") == "all" and set(ids) != set(filters["ids"]):
            raise StudioError("所选编号有不存在的记录，未静默丢弃")
        return records

    def write(self, operation: str, payload: dict):
        self.capabilities(writable=True)
        if operation not in ("upsert", "update_meaning"):
            raise StudioError("不支持的词库写操作")
        return self.call(operation, payload)

    def validate_targets(self, document: dict):
        self.capabilities()
        targets = [dict(id=t["key"], word=t["english"], chinese=t["chinese"])
                   for p in document["paragraphs"] for t in p["targets"]]
        return self.call("validate_targets", {"targets": targets})

    def snapshot(self, ids: list[str]):
        import copy
        rows = self.records(ids=ids)
        by_id = {r["id"]: r for r in rows}
        rows = [copy.deepcopy(by_id[i]) for i in ids]
        detail = self.call("usage_details", {"ids": ids})
        details = detail.get("rows") if isinstance(detail, dict) else None
        if not isinstance(details, list) or any(r.get("id") not in by_id for r in details):
            raise StudioError("使用明细响应与所选词号不一致")
        return rows, copy.deepcopy(details)
