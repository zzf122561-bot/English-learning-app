# Studio 0.1.0 持久开发简报

回复 ENG-APP管理员 `01a024cb-1fba-7b23-a357-67eb2ad592b4`。用户直接批准本任务开发与主动汇报，新增记忆卡/复习已加入总控计划。模型和推理强度遵循根 AGENTS.md。完成、失败、阻塞只需一次有内容报告；包括改动路径、测试/证据/局限、接口数据变化及待总控动作，然后停止等待。平台禁止发送时写本目录 MANAGER_OUTBOX.md，不绕过。

## 精确范围

可改：仅自己 worktree 的 desktop-studio（源代码、测试、依赖锁、UI、PyInstaller spec、使用说明）；可读根 AGENTS.md、PROJECT.md，以及自己 worktree 中 `study-contracts` 整个公共契约目录（总控明确授权）、`_manager/DUAL_END_PLAN.md`、`_manager/REPORTING_PROTOCOL.md`。

额外只读根仓库 `D:/Codex_Project/Codex_EnglishApp/` 中以下文件（不得扩读同目录其他文件）：
- `_manager/probes/pc-tts/audition.py`
- `_manager/probes/pc-tts/kokoro-requirements.txt`
- `_manager/probes/pc-tts/download_models.py`
- `_manager/probes/pc-tts/README.md`
- `_manager/local/pc-tts-audition/models/kokoro/` 内固定模型/音色/config/sources（整个模型目录只读）。
- `_manager/local/pc-tts-audition/kokoro-env/Scripts/python.exe` 仅执行/检查依赖，不修改原试听环境；创建自己的 .local/venv。
- `short-story-generator/fixtures/story-docx-v1/20261014/` 内合成 fixtures 只读。
- `short-story-generator/（A0001-A1412）20260822.docx` 用户授权长文只读（若不存在报告精确路径）。
- `D:/CodexData/skills/english-vocabulary-story/SKILL.md` 和 `references/story-docx-v1.md` 如存在，只读理解规范；不得读取真实词库或自行测试生产写入。

可使用 powershell-safe-invocation、frontend-design、docx/PDF/电子表格相关技能的精确 SKILL.md 与必需工具，服务于本模块实际实现/导出验证；禁止读取全局 memories。可查官方 PySide6/PyInstaller/Kokoro 文档。测试输出写自己的 .local，模型路径只读复用，不再下载重复权重。

## 实现与交接

先完成协议/数据/任务核心，再接完整 PySide6 GUI，不停在架构空壳。按 DUAL_END_PLAN 实现包含本轮新增的任意勾选/筛选/随机卡片（英文—留白—中文，PDF/DOCX）、答案页、可调间隔复习；新建默认阶段 1/2/4/7/15/30，规则可解释，日期跨天可测，不承诺科学最优。四页中生词本内部提供卡片/复习子视图。

共享词库严格走 VOCABULARY_API_V1；该接口由 Skill 对话同时开发，先按协议用隔离 fake/测试库验证，不把等待当作整模块阻塞。冻结程序的 --skill-gateway 子进程运行精确外部脚本；确保 python-docx 等依赖被打包可供脚本使用，找不到脚本/数据库时给明确提示，不复制或自动建库。Studio 自己的 library.sqlite3 不含另一套词号分配。

Kokoro 按原试听路径/依赖锁使用本地 config/weight/voice，核对已登记哈希；espeakng-loader 配置 phonemizer fallback，缺 fallback 应报错，不能静默漏词。worker 采用独立进程复用已加载模型，串行持久段任务；异常/退出重启恢复，原子替换最新成功音频。GUI 不阻塞，暂停状态与失败区分，关闭询问托盘或退出（退出可恢复）。配套无 GUI 测试入口能验证完整 DOCX→包→导出/队列恢复。

中文 UI 保持清楚：文章/段落预览、进度、任务操作、试听、词库筛选/多选/导出、设置与路径错误状态都要接真实逻辑。本轮正式运行数据不写生产 DB；测试词库在 .local。实际导出至少渲染检查合成 PDF/DOCX/XLSX 中文、三栏留白/分页和答案对应。

所有测试与证据限本模块新增链路；不重审 Qwen/词典。提交后总控负责 PyInstaller 正式目录构建与独立环境启动/离线生成验证。交接具体启动命令、依赖锁、CLI测试/结果、打包入口、测试样例及未覆盖设备/运行层级。达到 ready_for_integration 后停止；不执行 Git/正式发版。

## 2026-11-08 冻结目录的模型资源补充

总控准备正式目录构建时确认：冻结程序须脱离开发仓库仍可生成，不能默认依赖 `_manager/local/pc-tts-audition` 的路径。本次只补打包资源定位，不改引擎/效果/队列：

- PyInstaller spec 从本简报已经授权的固定模型目录读取已登记的 config/model/Heart 权重和来源许可说明，打入发行目录的只读模型资源位置；权重只进入 Git 忽略的构建产物，不复制入受跟踪源码。
- 冻结版没有用户设置覆盖时默认使用发行目录内模型（可采用 `sys._MEIPASS/models/kokoro`），开发版继续使用现有固定资源路径。用户显式设置路径与任务已有冻结快照仍保持含义，不悄悄更改已排队任务。
- Skill 脚本和唯一词库继续使用已批准的外部固定路径，不打包另一份。模型、依赖许可必须随目录保留。
- 最小测试验证默认冻结/开发路径选择与用户配置优先级；不要重复原模块测试。你只调整本模块的 spec/配置/必要测试并交接，总控执行正式构建与真实冻结运行。可额外只读本根文件精确路径以接收此补充；其他权限不变。

同日总控首次执行 setup-build 失败，证据在你本模块 `.local/setup-build.log`：requirements.lock 全局 extra-index 把普通 certifi 限定到 PyTorch 镜像，uv first-index 找不到锁定版本。请仅调整依赖来源/搭建脚本：删除全局 PyTorch extra-index，使用已安装uv支持的 `uv pip sync --torch-backend cpu`，普通依赖保持PyPI、Torch固定CPU来源，全部已锁定版本不变。官方依据 https://docs.astral.sh/uv/guides/integration/pytorch/ ，本机 `uv pip sync --help` 已核对支持cpu。不要使用unsafe-best-match或随意降级；可做解析/小范围验证，不重跑产品功能。总控再执行干净环境安装/冻结构建。

## 2026-11-08 冻结窗口 Qt 加载修复

总控已从干净提交 24eb07edd844cd6a4805c96b13bf84d107ec1df6 成功构建目录，因长路径失败改用较短根输出；原失败证据保留。冻结门禁在 `.local/frozen-smoke-09cb50aa/gui.log` 报 `DLL load failed while importing QtWidgets: 找不到指定的程序。`，外部 Skill capabilities/upsert/query 和 DOCX 导入已通过，GUI 提前退出，尚未做冻结生成。

本次仅定位并修复冻结 PySide6/Qt 依赖收集或加载冲突，不重审队列/文档/导出/解析器。可读你自己的 desktop-studio/.local/build-venv、build-cache、frozen-smoke-09cb50aa；额外只读根 `_manager/local/studio-build/24eb07e-t1/SaberStudio/` 整个候选目录和 `_manager/local/studio-build-24eb07e-t1.log`、`_manager/tools/build-studio.ps1`。可在自己模块 `.local` 用隔离副本做最小 DLL/导入诊断；不得修改总控候选或绕过平台执行审核。只有确认新调用链需要才调整 spec/依赖定位/必要测试，不随意升级或降级锁定依赖。总控同时单独验证冻结 worker，你不重复执行其任务。

回复仍为 ENG-APP管理员 `01a024cb-1fba-7b23-a357-67eb2ad592b4`，报告具体根因、最小改动、验证边界和重打包要求，随后停止；不执行 Git、不发布目录或 APK。

同次冻结组件验证补充：四种导出 PDF/DOCX/CSV/XLSX 均实际成功，证据为 `.local/frozen-smoke-09cb50aa/COMPONENT_RESULT.json`。worker 因缺失 `_internal/language_tags/data/json/index.json` 将首段记为 failed，第二段 pending；完整包导出正确拒绝。允许本次同时补 phonemizer/language_tags 必需静态数据收集，以及由真实冻结运行暴露的相邻依赖缺口。依然不改生成算法/业务逻辑、不重复已通过导出；总控修复后只补窗口/生成/完整包门禁。可读该隔离库仅 jobs/tasks 的状态/错误，不能扩读生产库。

同日后续：d5efdd4/b525b00 已由总控提交集成，新缓存 b525b00-t1 正式构建成功，冻结 GUI 不再提前退出（5秒存活）；worker 已通过 language_tags 并进入模型加载，但失败为 `No module named 'spacy_curated_transformers'`，完整包再次正确拒绝。仅扩展当前冻结依赖任务：检查 spaCy/Thinc 的 metadata entry points 动态注册与其同链依赖的 hidden imports/data，补齐已有112锁定依赖中实际需要的内容，不新增模型、不改业务、不改锁定版本。请一次检查这条动态注册链，避免只补一个名字后又遗漏同组注册器；不泛扫无关代码。额外只读根 `desktop-studio/.local/frozen-runtime-b525b00-t1/RESULT.json`、`worker.stderr.log` 和该目录 `data/library.sqlite3` 的 jobs/tasks 状态错误；可只读新候选 `_manager/local/studio-build/b525b00-t1/SaberStudio/`。报告最小修复/测试后等待总控，不自行正式打包。此前导出/Skill与Qt修复证据继续沿用。

下一冻结差异：f9c4ef0-t1 已干净构建，注册模块可加载，但 worker 报 `Can't get source for <class 'curated_transformers.models.output.PyTorchTransformerOutput'>. TorchScript requires source access...`。当前 `collect_all(...include_py_files=False)` 没有保留此动态编译所需的源码。请只修这个注册链的 source-access 收集（如有需要包含相邻 runtime .py），不禁用 TorchScript/不改模型或生成语义。总控会先在自己的短路径诊断副本中添加锁定环境相同 runtime 源码并跑真实worker定位后续缺口，你不重复跑worker；交接最小 spec/helper 修复与静态映射证据即可。允许只读根 `desktop-studio/.local/frozen-runtime-f9c4ef0-t1/RESULT.json`、`worker.stderr.log` 与隔离jobs/tasks错误；报告后等待总控最终干净构建。

## 总控集成完成（2026-11-08）

源码已提交c7dee0b，归档0.1.0 test.001，118段恢复/完整包与手机JVM互通通过；用户确认四个主页面。允许本功能只读根仓库 `_manager/releases/studio/v0.1.0/test.001/RELEASE.md` 和同目录 `ARTIFACT.json` 两个文件作为后续版本上下文。旧诊断/构建副本已被验证后的归档替代并清理，勿再依赖其路径。没有新开发任务，不复测、不再发送纯确认回执，等待用户或总控明确下发后续增量。

## 2026-11-17 安装位置兼容修复（本次增量）

用户要求带可选择安装目录的离线 EXE 安装包。总控复用 c7dee0b 归档安装到中文/空格目录后，8267 个文件与原归档全部相同，Skill 接口、DOCX 和 GUI 存活通过，但首次真实 worker 退出：`Error processing file 'D:/a/espeakng-loader/espeakng-loader/espeak-ng/_dynamic/share/espeak-ng-data\\phontab': No such file or directory.` 原英文路径归档生成证据仍有效。请仅定位并修复 espeak-ng native 数据目录在中文/空格/较长安装位置下的资源定位；不得仅限制用户只能选英文目录，不改模型、音效、任务、数据库或其他功能。

仍在登记 worktree `C:/Users/zzf86/.codex/worktrees/6bc7/Codex_EnglishApp` 的 desktop-studio 内实现/测试，不 Git、不正式打包。可只读根仓库本 MANAGER_LINK.md（本段优先于工作树旧简报）、`desktop-studio/studio/worker.py`、`desktop-studio/SaberStudio.spec`、`desktop-studio/tools/verify_frozen.py`、`desktop-studio/.local/frozen-smoke-8c2bc303/child-diagnostics.log`，以及 `_manager/local/studio-installer-validation/setup001-a/自选位置 with spaces/saber Studio/_internal/espeakng_loader/` 和同安装目录 `_internal/phonemizer/backend/espeak/` 的 native/脚本资源。可使用自己锁定构建环境；如需总控复现，汇报精确命令。不要重复已有功能测试，仅覆盖新路径适配与 native 初始化，真实冻结完整生成由总控验证。不得读取或修改生产词库。

回复 ENG-APP管理员 `01a024cb-1fba-7b23-a357-67eb2ad592b4`，列根因、修改路径、相关测试、是否需重新冻结及限制，完成后停止等待。用户既有项目管理授权允许总控派发及功能主动汇报；若平台不允许发送，写本模块 MANAGER_OUTBOX.md 并停止，不换工具绕过。

### 2026-11-21 冻结安装后的 Kokoro 英文回退初始化

`489cc01` 的 7 项组件测试通过，新冻结从 `5f8ba2e` 构建。总控把 setup001-b 实际安装至中文目录，8,267 项程序文件均匹配。安装程序的 Skill、DOCX、GUI 存活通过，worker 回合结束后导出失败。仅隔离测试库的首段错误为“缺少 espeak-ng 生僻词发音回退”，次段仍 pending。已确认锁定的 `misaki/espeak.py` 在模块导入时会重新设置 DLL 和数据路径，`kokoro/pipeline.py` 会捕获真实构造异常并把 fallback 设为 None。请定位真实异常，验证导入顺序和英文 fallback 的完整参数（含标点、重音和 tie）。不得靠跳过生僻词或忽略失败来交付。

开发范围为自己登记 worktree 的 `desktop-studio`；模型 `gpt-6.2-sol`、推理 `high`。新增只读授权为主仓库 `_manager/local/studio-installer-validation/setup001-b/installed-runtime.log`、`desktop-studio/.local/frozen-smoke-a40f6ccc/child-diagnostics.log`，以及该次测试安装的 `自选位置 with spaces/saber Studio/_internal/` 内 `misaki`、`kokoro`、`espeakng_loader`、`phonemizer` 四个依赖和已登记的 `models/kokoro`。可在自己 .local 内复制必要测试资源。用锁定环境、实际 Kokoro/Misaki 生产入口和中文资源路径做真实短句合成，确认包含生僻词且输出有效 PCM，并检查适配后的路径仍通过实际构造。若根因只与冻结环境有关，给总控精确的诊断或采集方式。既有已通过的 7 项只补受影响差异；正式冻结/签名/安装归总控。交接代码范围、真实异常、定向验证和限制至总控 `01a024cb-1fba-7b23-a357-67eb2ad592b4` 后待命。
