from __future__ import annotations

import argparse
import os
import sys
import tempfile
from pathlib import Path


def main():
    from studio.processes import restore_stdio
    restore_stdio()
    if "--skill-gateway" in sys.argv:
        from studio.vocabulary import skill_gateway
        database = Path(sys.argv[sys.argv.index("--skill-test-db") + 1]) if "--skill-test-db" in sys.argv else None
        return skill_gateway(database)
    if "--isolated-gateway" in sys.argv:
        if getattr(sys, "frozen", False):
            raise RuntimeError("正式构建不包含隔离测试词库")
        from tests.fake_gateway import gateway
        return gateway(Path(sys.argv[sys.argv.index("--isolated-gateway") + 1]))

    from studio.contracts import StudioError, dumps
    from studio.settings import default_data_dir, generation_config, load_settings
    from studio.storage import Library
    parser = argparse.ArgumentParser(description="saber Studio 0.1.0")
    parser.add_argument("--data-dir", type=Path, default=default_data_dir())
    parser.add_argument("--isolated-vocabulary", type=Path, help="开发测试专用 .local JSON fixture；不在冻结版启用")
    parser.add_argument("--worker", action="store_true")
    parser.add_argument("--parent-pid", type=int, help=argparse.SUPPRESS)
    parser.add_argument("--skill-test-db", type=Path, help="仅外部 Skill 接线验证，必须为 .local 中已建立的隔离库")
    parser.add_argument("--once", action="store_true", help="处理现有队列后退出")
    commands = parser.add_subparsers(dest="operation")
    p = commands.add_parser("import-docx")
    p.add_argument("source", type=Path)
    p = commands.add_parser("inspect-docx")
    p.add_argument("source", type=Path)
    commands.add_parser("list")
    p = commands.add_parser("queue")
    p.add_argument("article_id")
    p.add_argument("--paragraph", type=int, help="单段序号，从 1 开始；不填则全文")
    p = commands.add_parser("job")
    p.add_argument("job_id")
    p.add_argument("action", choices=["pause", "resume", "retry", "cancel"])
    p = commands.add_parser("export-package")
    p.add_argument("article_id")
    p.add_argument("destination", type=Path)
    p = commands.add_parser("validate-package")
    p.add_argument("source", type=Path)
    p = commands.add_parser("export-cards")
    p.add_argument("destination", type=Path)
    p.add_argument("--ids", nargs="*")
    p.add_argument("--query", default="")
    p.add_argument("--seed", type=int, default=42)
    p.add_argument("--random", action="store_true")
    p.add_argument("--hide-chinese", action="store_true")
    p.add_argument("--per-page", type=int, default=8)
    p = commands.add_parser("export-table")
    p.add_argument("destination", type=Path)
    p.add_argument("--ids", nargs="*")
    args = parser.parse_args()
    if args.isolated_vocabulary and (getattr(sys, "frozen", False) or ".local" not in args.data_dir.resolve().parts):
        raise StudioError("隔离测试接口仅允许开发版与 .local 数据目录")
    args.data_dir.mkdir(parents=True, exist_ok=True)
    tmp = args.data_dir.resolve() / "tmp"
    tmp.mkdir(parents=True, exist_ok=True)
    tempfile.tempdir = str(tmp)
    for name in ("TEMP", "TMP", "TMPDIR"):
        os.environ[name] = str(tmp)
    if args.worker:
        from studio.worker import run_worker
        return run_worker(args.data_dir, args.once, args.parent_pid)
    if args.operation:
        library = Library(args.data_dir)
        result = None
        if args.operation == "import-docx":
            identity, created = library.import_docx(args.source)
            result = dict(articleId=identity, created=created)
        elif args.operation == "inspect-docx":
            from studio.story import parse_docx
            from studio.contracts import article_id, clean_english
            doc = parse_docx(args.source)
            result = dict(articleId=article_id(doc), title=doc["title"], paragraphs=len(doc["paragraphs"]),
                          targets=sum(len(p["targets"]) for p in doc["paragraphs"]),
                          cleanEnglish=[clean_english(p) for p in doc["paragraphs"]])
        elif args.operation == "list":
            result = dict(articles=[{k: r[k] for k in ("id", "title", "source_name", "imported_at")} for r in library.articles()], jobs=library.jobs())
        elif args.operation == "queue":
            indexes = [args.paragraph - 1] if args.paragraph is not None else None
            result = dict(jobId=library.enqueue(args.article_id, generation_config(load_settings(args.data_dir)), indexes))
        elif args.operation == "job":
            library.control(args.job_id, args.action)
            result = dict(jobId=args.job_id, action=args.action)
        elif args.operation == "export-package":
            from studio.package import export_package
            result = export_package(library, args.article_id, args.destination)
        elif args.operation == "validate-package":
            from studio.package import validate_package
            result = validate_package(args.source, tmp)
        else:
            from studio.vocabulary import Vocabulary
            from studio.exports import CardOptions, export_cards_docx, export_cards_pdf, export_csv, export_xlsx
            vocab = Vocabulary(args.isolated_vocabulary, args.skill_test_db)
            filters = {"ids": args.ids} if args.ids is not None else {}
            if args.operation == "export-cards":
                filters["query"] = args.query
            rows = vocab.records(**filters)
            records, details = vocab.snapshot([r["id"] for r in rows])
            if args.operation == "export-cards":
                opts = CardOptions(seed=args.seed, randomize=args.random, hide_chinese=args.hide_chinese, per_page=args.per_page)
                extension = args.destination.suffix.lower()
                if extension not in (".pdf", ".docx"):
                    raise StudioError("记忆卡输出必须为 .pdf 或 .docx")
                function = export_cards_pdf if extension == ".pdf" else export_cards_docx
                actual = function(records, args.destination, opts)
                result = dict(exported=len(actual), order=[r["id"] for r in actual], seed=opts.seed)
            else:
                if args.destination.suffix.lower() not in (".xlsx", ".csv"):
                    raise StudioError("明细输出必须为 .xlsx 或 .csv")
                function = export_xlsx if args.destination.suffix.lower() == ".xlsx" else export_csv
                function(records, details, args.destination)
                result = dict(exported=len(records))
        print(dumps(result))
        return 0
    from PySide6.QtWidgets import QApplication, QMessageBox
    from studio.gui import StudioWindow
    from studio.processes import ProcessLock
    app = QApplication(sys.argv[:1])
    app.setApplicationName("saber Studio")
    app.setOrganizationName("saber")
    app.setQuitOnLastWindowClosed(False)
    try:
        with ProcessLock(args.data_dir / "gui.lock"):
            window = StudioWindow(args.data_dir, args.isolated_vocabulary, test_db=args.skill_test_db)
            window.show()
            return app.exec()
    except Exception as exc:
        QMessageBox.critical(None, "无法启动 saber Studio", str(exc))
        return 2


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except Exception as exc:
        if sys.stderr is not None:
            print(str(exc), file=sys.stderr)
        raise SystemExit(2)
