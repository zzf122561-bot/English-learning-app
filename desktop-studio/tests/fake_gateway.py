"""Contract test double using synthetic JSON, never a vocabulary.sqlite3 replacement."""
import copy
import json
import sys
from pathlib import Path

from studio.contracts import dumps, loads
from studio.processes import ProcessLock
from studio.vocabulary import LIMIT, OPERATIONS, PROTOCOL, request_valid


def create_fixture(path: Path, count=13):
    rows = []
    for i in range(1, count + 1):
        rows.append(dict(id=f"A{i:04d}", word=["apple", "explore", "beacon", "orbit"][min(i - 1, 3)] if i < 5 else f"synthetic{i}",
                         chinese=["苹果", "探索", "信标", "轨道"][min(i - 1, 3)] if i < 5 else f"合成释义{i}（中文测试）",
                         usageCount=1 if i % 2 else 0,
                         articles=[dict(id="skill-event-1", title="合成文章", date="2026-11-08")] if i % 2 else []))
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(dumps(dict(records=rows, history=[])), encoding="utf-8")


def gateway(path: Path):
    request_id = ""
    try:
        if ".local" not in path.resolve().parts or not path.is_file():
            raise ValueError("Synthetic fixture must already exist under .local")
        raw = sys.stdin.buffer.read(LIMIT + 1)
        if len(raw) > LIMIT:
            raise ValueError("request too large")
        request = loads(raw)
        request_valid(request)
        request_id = request["requestId"]
        operation, payload = request["operation"], request["payload"]
        with ProcessLock(path.with_suffix(".lock")):
            fixture = loads(path.read_bytes())
            all_rows = fixture["records"]
            by_id = {r["id"]: r for r in all_rows}
            ids = payload.get("ids")
            if ids is not None and not set(ids).issubset(by_id):
                raise ValueError("UNKNOWN_ID")
            rows = [r for r in all_rows if ids is None or r["id"] in ids]
            if operation == "capabilities":
                data = dict(databasePath=str(path), schemaVersion=2, operations=sorted(OPERATIONS), writable=True)
            elif operation == "query":
                text = payload.get("query", "").casefold()
                if text:
                    rows = [r for r in rows if text in (r["id"] + r["word"] + r["chinese"]).casefold()]
                usage = payload.get("usage", "all")
                if usage != "all":
                    rows = [r for r in rows if bool(r["usageCount"]) == (usage == "used")]
                if payload.get("articleId"):
                    rows = [r for r in rows if any(a["id"] == payload["articleId"] for a in r["articles"])]
                offset, limit = payload.get("offset", 0), payload.get("limit", 10000)
                # pageSize lets a small fixture exercise multi-page clients.
                limit = min(limit, fixture.get("pageSize", 10000))
                data = dict(total=len(rows), records=rows[offset:offset + limit])
            elif operation == "articles":
                data = dict(articles=[dict(id="skill-event-1", title="合成文章", date="2026-11-08")])
            elif operation == "usage_details":
                data = dict(rows=[dict(id=r["id"], word=r["word"], chinese=r["chinese"], articleId=a["id"], articleTitle=a["title"], date=a["date"])
                                 for r in rows for a in r["articles"] if not payload.get("articleId") or a["id"] == payload["articleId"]])
            elif operation == "validate_targets":
                conflicts = []
                for t in payload["targets"]:
                    record = by_id.get(t["id"])
                    reason = "unknown" if record is None else "word_conflict" if record["word"].casefold() != t["word"].casefold() else "meaning_diff" if record["chinese"] != t["chinese"] else ""
                    if reason:
                        conflicts.append(dict(id=t["id"], reason=reason))
                data = dict(valid=not conflicts, conflicts=conflicts)
            elif operation == "update_meaning":
                row = by_id[payload["id"]]
                fixture["history"].append(copy.deepcopy(row))
                row["chinese"] = payload["chinese"]
                data = dict(record=row)
            elif operation == "upsert":
                result = []
                from studio.story import WORD
                for word in payload["words"]:
                    if not WORD.fullmatch(word["word"]) or not word["chinese"].strip():
                        raise ValueError("single-word only")
                    found = next((r for r in all_rows if r["word"].casefold() == word["word"].casefold()), None)
                    if found is None:
                        # Synthetic fixture only. The actual product has no ID allocator.
                        found = dict(id=f"A{max(int(r['id'][1:]) for r in all_rows) + 1:04d}", word=word["word"], chinese=word["chinese"], usageCount=0, articles=[])
                        all_rows.append(found)
                    result.append(found)
                data = dict(records=result)
            else:
                raise ValueError("unknown operation")
            if operation in ("upsert", "update_meaning"):
                temp = path.with_suffix(".json.part")
                temp.write_text(dumps(fixture), encoding="utf-8")
                temp.replace(path)
        print(dumps(dict(protocol=PROTOCOL, requestId=request_id, ok=True, data=data)))
        return 0
    except Exception as exc:
        print(dumps(dict(protocol=PROTOCOL, requestId=request_id, ok=False, error=dict(code="SYNTHETIC_ERROR", message=str(exc)))))
        return 2
