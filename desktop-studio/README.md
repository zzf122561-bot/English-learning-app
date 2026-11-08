# saber Studio 0.1.0

Windows x64 本地短文与语音工作台。四个入口为短文库、生词本、生成任务、设置；总控已交付0.1.0 test.001目录候选，程序在根仓库 `_manager/artifacts/studio/v0.1.0/test.001/SaberStudio/SaberStudio.exe`。本机独立生成、118段恢复、完整包互通及用户四页确认见 [发布记录](../_manager/releases/studio/v0.1.0/test.001/RELEASE.md)，模块证据见 [STATUS.md](STATUS.md)。正式构建仍由总控执行。

## 日常使用

1. 在短文库导入外部生成器产出的 `story-docx-v1` DOCX。标题、成对自然段、完整加粗目标、UTF-16 范围不合规时，界面定位到 Word 段落并停止导入。普通数字和软换行原样保留。原文件不被改动；工作副本按正文身份去重。
2. 冻结发行目录默认使用随包固定 Kokoro 模型，开发版只读使用已授权试听目录；设置页可显式覆盖路径。默认 Heart / 1.0 / CPU 2；检查模型只校验已登记文件，不下载。生成全文或选择一段重做，任务按自然段串行执行，每段成功即可试听。
3. 任务页可暂停、继续、重试、取消。暂停完成当前段后停下；退出会中断当前段，重开恢复未完成段。切页、最小化或托盘不取消。失败保留旧成功音频；替换只在新 WAV 完整校验后生效。若 GUI 异常退出，旧 worker 完成当前段后退出，重开等待其锁释放再恢复。
4. 所有段都有相同配置的成功音频后，导出 `.saber.zip`。包包括原 DOCX、结构化正文、逐段 24kHz / 单声道 / PCM16 WAV 和校验清单。单段改用不同语速后，需按同一设置生成全文才能导出完整包。
5. 生词本通过外部 Skill 查询或新增单词、修改释义。按编号/词/释义、使用状态、词库文章、本地文章和学习状态筛选；任意勾选跨筛选保留。词号和英文不可在修改释义时改写。
6. 记忆卡支持已勾选、当前筛选、全部；编号排序或可复现随机顺序。可调中间留白、纸张、字号、每页数量，隐藏英文或中文，附独立答案页。PDF 可打印、DOCX 可编辑；Excel/UTF-8 CSV 保留词条总表与逐篇使用明细。每次导出同时保存 `.selection.json`，记录字段快照、实际顺序和随机种子。过长内容会提示调整布局，不截掉文字。
7. 今日复习可选择到期、未学习、易错。默认间隔 `1/2/4/7/15/30` 天：记住前进一阶段，最高阶段重复；模糊保留阶段、明天到期；忘记回首阶段、明天到期并计入易错。修改间隔保留既有到期日，下次评分使用新值。重置学习进度保留评分日志。它是复习辅助，不预测遗忘。

删除工作副本或音频只操作 Studio 数据目录；原始导入文件、共享词库和使用历史保留。操作冲突时先取消文章任务。

## 数据和外部资源

- 默认用户数据：`%LOCALAPPDATA%/saber/Studio/`，可用 `--data-dir` 指定独立目录。
- `library.sqlite3` schema 1：文章、冻结配置的任务/段状态、音频指针、稳定词 ID 的复习状态/日志。没有单词表或词号分配器；不支持的自有库版本拒绝打开。
- 唯一共享词库：`D:/CodexData/skills-data/english-vocabulary-story/vocabulary.sqlite3`。
- 唯一外部命令：`D:/CodexData/skills/english-vocabulary-story/scripts/vocab_story.py studio-api`。冻结程序通过自身 `--skill-gateway` 子进程和 `runpy` 执行该精确脚本，包含其 Python 依赖；缺脚本、缺库、schema 非 2、协议不符时停止，不建替代库。外部生成器保持独立，不复制进程序。
- 模型 config/weight/Heart 的固定哈希登记在 `studio/settings.py`；revision 为 `f3ff3571791e39611d31c381e3a41a3af07b4987`。冻结版默认 `sys._MEIPASS/models/kokoro`，随 onedir 目录移动；用户显式设置与已排队任务的绝对路径快照保持原含义，不悄悄迁移。worker 只读模型，禁用网络连接；espeak-ng fallback 不可用时失败，不静默漏词。
- `.local`、依赖环境、缓存、数据库、用户 DOCX、音频、包、截图、模型权重均不进入 Git。模型只进入 Git 忽略的发行构建产物。测试 double 只在开发版明确的 `.local` JSON fixture 中运行；冻结版禁止此入口。`--skill-test-db` 仅允许 `.local` 中已存在的隔离测试库，传给外部命令的 `--db` 放在 `studio-api` 后。

公共协议采用授权的 `study-contracts/STUDY_PACKAGE_V1.md`；词库最新交接以总控根仓库的 `study-contracts/VOCABULARY_API_V1.md` 为准。本模块未修改任何公共协议。

## 开发启动与无界面链路

在本目录执行（PowerShell 7）：

```powershell
& '.local/venv/Scripts/python.exe' run_studio.py --data-dir '.local/manual'
& '.local/venv/Scripts/python.exe' run_studio.py --data-dir '.local/manual' import-docx 'SOURCE.docx'
& '.local/venv/Scripts/python.exe' run_studio.py --data-dir '.local/manual' list
& '.local/venv/Scripts/python.exe' run_studio.py --data-dir '.local/manual' queue 'ARTICLE_ID'
& '.local/venv/Scripts/python.exe' run_studio.py --data-dir '.local/manual' --worker --once
& '.local/venv/Scripts/python.exe' run_studio.py --data-dir '.local/manual' export-package 'ARTICLE_ID' '.local/output.saber.zip'
& '.local/venv/Scripts/python.exe' run_studio.py --data-dir '.local/manual' validate-package '.local/output.saber.zip'
```

`inspect-docx`、`job JOB_ID pause/resume/retry/cancel`、`export-cards`、`export-table` 提供对应测试入口，参数见 `--help`。开发验证环境 `.local/venv` 使用自身 GUI/导出依赖，并通过本地 `.pth` **只读复用**已授权试听环境的 Kokoro 依赖；这不代表脱离开发机验证。正式构建使用下面的全新环境。

## 总控构建与独立运行门槛

`requirements.lock` 锁定原试听依赖和本模块新增 GUI/导出/测试依赖，共 112 项。spec 从已授权固定资源目录校验并收集 config、weight、Heart、sources.json、原始 MODEL_CARD.md，放入只读 `models/kokoro` 资源目录；不重新下载，也不把模型复制入受跟踪源码。Skill 脚本和唯一词库不打包。

```powershell
pwsh -NoProfile -File tools/setup-build.ps1
pwsh -NoProfile -File tools/build.ps1
# 将实际输出路径代入；该门槛会启动冻结子进程、隔离词库接口和真实离线生成。
& '.local/build-venv/Scripts/python.exe' tools/verify_frozen.py '.local/build-output/BUILD_ID/SaberStudio/SaberStudio.exe'
```

构建入口 `SaberStudio.spec` 为 Windows onedir/windowed，显式收集外部脚本所需 docx/lxml、Kokoro/Misaki、英文 spaCy 模型、espeak-ng 与固定模型资源。保留所有安装依赖的 metadata 及其中 license/notice 目录，并随包附 `licenses/THIRD_PARTY_NOTICES.md`；Kokoro Apache 全文位于其 dist-info/licenses。窗口化子进程通过继承 pipe HANDLE 恢复 UTF-8 stdin/stdout/stderr；源码级 pipe 与默认资源路径验证已完成，真实 bootloader、随包模型与全部原生依赖仍以总控构建结果为准。`verify_frozen.py --skip-tts` 仅为部分 smoke，不满足离线生成门槛。

Analysis 使用受限的构建进程 PATH 和原生文件来源检查，避免继承的 Codex/Poppler/libheif DLL 混入 Qt 依赖；该环境仅在 Analysis 期间生效，随后恢复。另显式收集 phonemizer 所需 `language_tags/data/json` 全部静态表。依赖收集策略变动后使用新 BuildId/缓存目录，不沿用旧 Analysis 缓存。诊断与增量证据见 STATUS。

spaCy/Thinc 的外部注册器通过实际安装 metadata 的 `spacy_*` / `thinc_*` entry points 收集，包含其指向模块；同链 curated transformer/tokenizer 的运行子模块、扩展和数据一起收集，排除上游测试/玩具模型。保留 metadata 和打包模块是两个必要环节，入口收集采用 [PyInstaller collect_entry_point](https://pyinstaller.org/en/v6.16.0/hooks.html#PyInstaller.utils.hooks.collect_entry_point)。不增加模型或改变锁定版本。

总控还需在不依赖开发 Python/PATH 的目录中检查可见窗口、实际交互、音频输出和外部资源路径，再进行两端学习包接线及用户验收。打包时保留依赖随附许可证；本模块未执行正式构建、Git 或发布。

实现参考 [Qt QMediaPlayer 文档](https://doc.qt.io/qtforpython-6/PySide6/QtMultimedia/QMediaPlayer.html)、[PyInstaller hooks 文档](https://pyinstaller.org/en/stable/hooks.html) 与 [Kokoro 官方代码](https://github.com/hexgrad/kokoro)。

## 验证工具

`tools/test.ps1` 运行模块测试并写 `.local/validation`。`tools/validate_runtime.py` 验证真实 Kokoro 两段→完整包、真实进程中断恢复、授权长文全篇解析及最长段生成；不跑全篇长文音频。`prepare_visuals.py`、`render_office.ps1`、`check_visuals.py` 生成和核对合成导出件；Office COM 只打开本模块 `.local` 文件。`capture_gui.py` 在 Windows Qt 原生平台运行合成四页 smoke 并截图。已完成结果及适用边界只维护于 STATUS。
