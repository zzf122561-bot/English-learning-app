# 当前状态

## 2026-12-15 · Studio 0.1.0 test.004 性能增量 · 已集成，安装版见 [Setup.002](../_manager/releases/studio/v0.1.0/setup.002/RELEASE.md)

以 6bc7 工作树当次源码为旧版，先保存基线再修改。Qt 按可见单元格取值，按稳定 ID 保留行选择、跨筛选勾选和滚动位置。生成进度只更新变化行、文章计数及对应段落链接。短文和生词输入停止 250 ms 后后台查询，可取消过时的只读查询，回车立即执行。SQLite 通过同一连接的 data_version 判断变化，窗口活动/空闲间隔为 1.2/10 秒，后台生成空闲等待从 0.3 秒退至 2.4 秒。学习包逐段流式校验 SHA、WAV 格式和帧数，保留 DOCX 校验、大小与空间保护和原子发布。spec 和开发默认模型共用 default_model_path，开发优先 SABER_KOKORO_DIR，缺省沿用旧目录，冻结默认随包，显式设置和排队快照继续优先。数据库结构、公共契约和依赖版本沿用原版。

Windows 锁定环境、离屏 Qt、隔离合成数据。各项预热 1 次，采样 20 次，中位与 P95（第 19 个有序样本）单位为毫秒。进度、空闲、文章和搜索使用 12 篇各 118 段，进度每轮发布一段，计时只含界面刷新。词表计时从已有结果交给界面开始。操作数统计每轮业务 SELECT，另有监视连接上的 PRAGMA。原始记录为本模块 .local/perf-before/results.json、.local/perf-before-visible/results.json、.local/perf-final/results.json，脚本为 .local/perf_studio.py。

| 负载 | 旧中位 / P95 | 新中位 / P95 | 每轮操作变化 |
| --- | ---: | ---: | --- |
| 单段进度 | 111.262 / 155.194 | 11.868 / 13.719 | SELECT 20→3，整篇重绘 2→0，原 477 次 setItem 改为变化行通知 |
| 空闲检查 | 2.741 / 4.234 | 0.015 / 0.019 | SELECT 1→0，保留一次版本读取 |
| 文章列表 | 96.092 / 112.426 | 11.572 / 17.768 | SELECT 16→2，整篇重绘 1→0 |
| 连续输入 6 次至结果显示 | 584.039 / 978.990 | 269.584 / 272.567 | 含 250 ms 等待，查询轮数 6→1，SELECT 96→2 |
| 可见词表 100 行 | 3585.411 / 4076.103 | 22.294 / 28.765 | setItem 700→0，按需绘制 |
| 校验两段合计 8 MiB PCM | 59.592 / 76.119 | 50.434 / 78.867 | 临时 WAV 2→0，P95 增加 2.748 ms |

旧版 1,412 和 10,000 行可见表耗时过长，中止后改为上表同负载的 100 行比较。新版 1,412 行中位 / P95 为 18.824 / 23.138 ms，10,000 行为 17.849 / 23.343 ms。词库仍按原协议分页获取完整筛选结果供勾选和导出，表格按需读取显示字段。

锁定 Python 执行 pytest 定向用例，去重 37 项通过。证据位于 .local/validation/perf-{gui,gui-final,articles,export,stream-final,native}.xml。覆盖 118 段增量与滚动、取消搜索和旧结果隔离、断点恢复、暂停重试、出错保护、奇数填充与压缩 WAV、损坏包、记忆卡与明细实际导出、模型位置、中文和超长发音资源路径。spec 语法检查通过。

真实离线 worker 使用固定 Kokoro、中文含空格的发音资源及数据目录，合成公共测试短文两段，各 1 次，87,600 和 103,800 帧。实际导出 422,197 字节学习包并再次独立校验通过，见 .local/perf-offline/RESULT.json。首次隔离目录嵌套过深，在复制 DOCX 工作副本时碰到 Windows 路径长度限制，缩短隔离数据根目录后通过。任意超长用户数据路径仍有限制。安装器与冻结运行验收由总控负责。

总控2026-11-08追加：源码已提交至c7dee0b，干净构建的Studio0.1.0 test.001已归档；冻结实际两段生成/完整包通过，用户确认四个主页面正常显示和切换。118段长文恢复及完整包JVM互通已通过，当前候选及完整证据只在 `_manager/releases/studio/v0.1.0/test.001/RELEASE.md` 维护（功能任务如需读取须按总控精确授权）。以下保留模块交接时的证据与当时待办，不代表总控工作尚未开始。功能任务停止等待。

2026-11-08：Studio 0.1.0 源码候选 **ready_for_integration**。基于总控交接初始化提交 `0917d1f942864090799bdc2dd859a68ccb207122`，功能对话未执行 Git。范围仅本 worktree 的 `desktop-studio`；入口与使用命令见 README，授权见 MANAGER_LINK。未修改公共协议、根 App、版本、签名或其他功能。

## 已完成

PySide6 四页实际接线：严格 DOCX 导入/预览/搜索/重导出/删除工作副本，英文自然段 Kokoro 持久队列和崩溃恢复、单段重做与试听列表，完整学习包导出与校验，受控共享词库增查改/文章和状态筛选、多选，PDF/DOCX 三栏记忆卡和可复现随机/答案页，CSV/XLSX 词条及逐篇使用明细，可调日历间隔复习。后台独立进程复用模型，暂停与失败分开，旧成功音频原子替换。程序和用户数据分离。

## 本轮证据（只覆盖新增 Studio 链路）

- 模块检查共 **61 项通过（复用未受影响的同版结果，修复后仅补受影响项）**：`.local/validation/20261108-004002.xml` 中 56 项通过；当次新增勾选切换用例发现 enum/int 处理问题，已修复，对应 `.local/validation/gui-selection-fix.xml` 1/1 通过；新增窗口化 stdin/stdout/stderr pipe 验证 `.local/validation/windowed-stdio.xml` 1/1 通过；最后仅补冻结/开发默认模型路径、用户配置优先级和旧快照保持的 `.local/validation/model-resource-paths.xml` 3/3 通过。前次 55/55 记录亦保留，但不重复计数。覆盖共同 UTF-16/NFC/SHA 样例、普通数字/软换行、严格错误、暂停/失败/取消/恢复/替换、包结构/哈希/WAV/空间、跨天/间隔/重置、分页/快照/导出及 Qt 操作。
- 外部 Skill 接线：由本程序子进程 `--skill-gateway --skill-test-db ...` 执行真实精确外部脚本，capabilities/upsert/query/update_meaning/snapshot 在本模块 `.local` 隔离 schema 2 库通过；未读取或写入生产库。Skill 自有 11 组新接口与 6 组旧回归沿用总控交接，未重跑。
- 真实 Kokoro：`.local/runtime-20261108-normal/RESULT.json` 和同目录日志、`synthetic.saber.zip`、`synthetic-resumed.saber.zip`。固定 Heart / 1.0 / CPU2，worker 禁网；两段合成 fixture 生成并验证完整包，22.390 秒为含进程/模型启动的本次墙钟时间。第一段已提交、第二段运行时终止进程，恢复后 attempts 为 `[1,2]`，首段音频不变。
- 授权长文：精确原路径存在，原文件只读。完整解析 118 段/1412 目标（含软换行）；仅最长英文第 59 段（599 字符）生成，音频 32.025 秒，本次墙钟 29.719 秒。**未生成/验收全篇长文音频**，没有逐字听验或语音识别结论。
- 原生 Windows Qt：`.local/native-gui/RESULT.json`、`page-*.png`、`vocabulary-*.png`，四页与三个生词子视图运行并操作；查询、逐项勾选、任务控制、复习评分另由 Qt 用例覆盖。这是自动运行证据，不等同用户验收。
- 合成导出版面：`.local/visuals/RESULT.json`、`contact-sheet.png` 及单页 PNG。原生 PDF 6 页、Word 实际导出 PDF 6 页、Excel 两表实际导出 PDF 2 页；核对中文、三栏留白、无内容截断、随机顺序、独立答案对应；DOCX 固定列宽/不可拆行，XLSX 冻结行/筛选/列宽/文本类型另经结构检查。发现并修正了 Word 初版分页超出和无头 Qt 字体发现问题。
- 构建准备：`requirements.lock` 112 项、`SaberStudio.spec`、`tools/setup-build.ps1`、`build.ps1`、`verify_frozen.py` 已备。按总控根仓库 `desktop-studio/MANAGER_LINK.md` 的 2026-11-08 追加授权，spec 只读收集已登记模型与来源许可，冻结默认 `sys._MEIPASS/models/kokoro`，开发默认原固定资源；用户显式路径和已排队快照不改。所有依赖 metadata/随附许可和 THIRD_PARTY_NOTICES 随目录保留。只补路径测试，没有重跑已有 UI/导出/引擎/队列。spec 语法通过，正式构建脚本未执行，未生成桌面发布目录或 APK。
- 总控首次执行安装环境时因全局 PyTorch extra-index / uv first-index 解析失败（`.local/setup-build.log`）。按定向授权已移除 lock 和生成器的全局 extra-index，setup 改用 `uv pip sync --torch-backend cpu`；与原两份依赖来源逐行集合比较，全部 112 个固定依赖行不变，PowerShell 脚本语法通过。未使用 unsafe 策略或降级，没有重跑产品测试；实际干净安装和冻结构建待总控重试。

## 2026-11-08 冻结候选的定向依赖修正

总控已从干净 `24eb07edd844cd6a4805c96b13bf84d107ec1df6` 构建短路径候选，安装阶段阻塞已跨过。继承总控证据：冻结 Skill capabilities/upsert/query、DOCX 导入以及 PDF/DOCX/CSV/XLSX 四种导出通过；QtWidgets 导入失败，worker 因 `language_tags/data/json/index.json` 缺失将首段标为 failed，完整包正确拒绝。原证据保留在 `.local/frozen-smoke-09cb50aa/` 和总控登记构建日志。本轮只修下面两条新增依赖链，不重跑这些既有业务。

- **Qt 根因已复现**：旧 COLLECT 将继承 PATH 中 Codex 自带 Poppler 的 ICU 78.3 `icuuc.dll` 收到 `_internal`。Qt 6.10 需要的 20 个非版本化 ICU 转码导出在该 DLL 中缺失；候选 Qt/PySide6 文件与锁定环境一致。完整 PE 导出表诊断 `.local/qt-loading/pe-imports.json`；隔离 DLL A/B `.local/qt-loading/load-ab.json`：带该外来 ICU 时 WinError 127，不带时 Qt6Core/Gui/Widgets 三个 DLL 全部加载。绑定层 `.local/qt-loading/import-and-resolution.json` 再复现完全相同的 QtWidgets ImportError，使用本地隔离 Qt DLL + 系统 ICU 后成功导入 QtWidgets/Qt 6.10.0。
- **最小构建修复**：spec 的 Analysis 在 `build_support/freezing.py` 提供的临时 PATH 中运行，只搜索 Windows、基础 Python 和锁定环境，结束后恢复；检查收集的原生文件来源，拒绝回收非这些目录的外来 DLL 或旧污染缓存。实际调用已安装 PyInstaller resolver 证明 ICU 从 Poppler 改到 System32，MSVC 从 libheif 改到 System32，Python OpenSSL 可从基础 Python DLLs 定位。没有修改应用加载/生成算法或锁定依赖版本。
- **静态数据**：spec 显式收集 `language_tags/data/json/*.json`，共 14 份，含 index/registry；缺必需映射时构建即报错。新测试将实际收集计划复制到自身 `.local` 隔离目录，核对准确冻结相对路径并解析 JSON。
- **本轮限定验证**：`tests/test_freezing.py` 4/4 通过，`.local/validation/frozen-dependency-policy.xml`；新 spec 语法通过。既有 61 项、真实引擎/队列、界面/导出证据沿用，没有复跑冻结 worker。总控候选全程只读，本模块 `.local` 只保存最小隔离 DLL 副本；未执行 Git 或正式构建。

状态为 **ready_for_integration（依赖修正待总控用新缓存重打包门禁）**。旧候选不能因隔离导入成功而提高验收级别；总控需新 BuildId 与新 Analysis/cache，接入修改后仅补实际冻结窗口、worker/完整包。原导出和 Skill/DOCX 证据继续有效；依赖来源检查若发现旧缓存，应重建缓存而非放行外来 DLL。

### 同日 spaCy/Thinc 动态注册增量

继承总控结果：`b525b00-t1` 新缓存构建成功，冻结 Qt 窗口 5 秒存活门禁通过；worker 已通过 language_tags 并进入模型加载，下一处缺失为 `No module named 'spacy_curated_transformers'`，完整包继续正确拒绝。来源为总控根仓库 `desktop-studio/.local/frozen-runtime-b525b00-t1/RESULT.json` 和定向简报；冻结窗口仍未被提升为用户交互验收。

原 spec 复制了所有 metadata，但标准 spaCy hook 只收集 spaCy 包自身，不能覆盖 metadata 指向的外部动态注册器。本轮新增 `build_support/spacy_registry.py`，按锁定环境实际 `spacy_*`/`thinc_*` 分组使用 PyInstaller `collect_entry_point` 收集模块和 metadata；同链 `spacy_curated_transformers`、`curated_transformers`、`curated_tokenizers` 收集 runtime 子模块、Cython 扩展和数据，排除其上游测试/玩具模型。spec 接入该计划；没有改变注册规则、生成算法、版本或 112 项锁定依赖，也没有新模型。

本轮只运行 `tests/test_spacy_registry_freezing.py`：**2/2 通过**，`.local/validation/spacy-registry-freezing.xml`。检查整个已安装注册组的模块覆盖、三个 tokenizer 扩展与非测试数据；网络连接被禁止时逐个加载全部入口，并验证 spaCy factory/architecture 与 Thinc layer/model_loader 的实际注册查找。完整计划与逐入口结果为 `.local/spacy-registries/collection.json`、`entrypoint-loads.json`，spec 语法通过。一个既有 torch.jit 弃用提示不影响通过；未运行模型推理、冻结 worker、Qt/Skill/导出或旧业务测试。

**待总控**接收该增量，用新干净提交、新缓存重建，只补冻结 worker 与完整包门禁；此前 Qt 存活、导出、Skill/DOCX 及源模块证据继续沿用。入口在开发解释器内解析成功不代表新冻结产物已通过，冻结运行仍由总控执行。

### 同日 TorchScript 源文件访问增量

总控报告 `f9c4ef0-t1` 新冻结包已加载注册器，下一处错误为 TorchScript 无法读取 `curated_transformers.models.output.PyTorchTransformerOutput` 的 `.py` 源码。前轮 helper 的 `include_py_files=False` 只保留可导入模块，未保留该动态编译链所需的磁盘源码。

本轮仅把 `build_support/spacy_registry.py` 中三个既有 curated runtime 包的 `include_py_files` 改为 True，继续排除上游 tests/玩具模型。既有 spec 通过该 helper 的 data 结果收集原始 `.py`，无需改变 TorchScript、worker 输出、模型或生成语义。112 个锁定版本不变。

仅新增并运行 `tests/test_torchscript_source_mapping.py`：**1/1 通过**，`.local/validation/torchscript-source-mapping.xml`。实际收集计划覆盖 `spacy_curated_transformers` 27、`curated_transformers` 25、`curated_tokenizers` 1，共 **53 个 runtime .py**；冻结相对路径、全部原始字节和 Python 语法核对通过，必需 output.py 含目标类定义。完整映射为 `.local/spacy-source-access/mapping.json`。没有运行 worker/推理或复跑原注册器、Qt、Skill、导出与旧业务。

继承总控同日诊断消息：其短路径副本只补入上述三个同版包的 53 个 runtime `.py` 后，两段任务均 completed、attempts `[1,1]`，未出现新的生产运行错误；总控修正自身 JSONL 读取后续做完整包导出。这是诊断副本结果，最终干净重建及完整包门禁仍由总控执行，当前不提升正式候选/用户验收级别。本增量为 ready_for_integration，交接后等待。

## 安装位置兼容修复

总控归档的 `c7dee0b` Studio 0.1.0 test.001 作为现行基线。安装到中文及空格目录后，原生 espeak-ng 无法用 Windows 窄字符文件接口读取 phonemizer 传入的 UTF-8 绝对数据路径，回退到 DLL 编译时路径并报 `phontab` 缺失。已确认安装目录中的 DLL、`phontab` 和英文词典与锁定测试环境对应文件字节一致。在隔离进程中复现了相同的 `phontab` 错误，单独含空格的路径可以直接初始化。

`studio/pronunciation.py` 和 `studio/worker.py` 在独立 worker 中处理资源定位。短 ASCII 路径直接使用已安装资源，中文路径通过 Unicode API 访问资源目录并把相对目录名交给 espeak-ng。超长路径使用宽路径 API 读取来源，在 worker 自有 `tmp/saber-espeak` 暂存同版数据，恢复后只回收明确标记的暂存副本。退出时恢复当前目录和相关环境变量。必需发音文件缺失时在原生初始化前报告。较长路径的暂存仍受 worker 临时根可用路径长度约束，原生资源测试覆盖了超过 260 字符的安装路径。

定向测试 **7/7 通过**。仅含空格和中文加空格的两个原生用例沿用 `.local/validation/espeak-install-path-native.xml` 中的结果。三个超长路径用例和非 Studio 暂存目录保护在 `.local/validation/espeak-install-path-staging-ownership.xml` 通过，含临时目录自身含中文和强制退出遗留的暂存副本。缺失 `phontab` 用例见 `.local/validation/espeak-install-path-missing-data.xml`。各原生用例的英文音标一致。总控用包含此修复的新冻结构建验证安装后完整生成及学习包，现有英文路径、导入和 GUI 证据继续沿用。

### 2026-11-21 Kokoro 英文回退初始化

用 setup001-b 中文安装目录中的发音资源复现了 `RuntimeError: language "en-us" is not supported by the espeak backend`。Kokoro 首次导入 Misaki 时，Misaki 把已适配的 DLL 和数据目录重设为安装目录的绝对路径，导致英文语音枚举失败。KPipeline 捕获这个异常后把回退设为 `None`。旧顺序的路径和 traceback 见 `.local/misaki-old-order-probe.log`。

Studio 现在先完成 Misaki 导入，再设置自己的原生发音路径。导入期间使用经过验证的目录，处理 Misaki 默认查找不支持的超长路径。KPipeline 初始化时启用该模块的异常日志，供 worker 在回退构造失败时记录具体原因。

三个中文路径定向用例通过，覆盖 `en-us` 的标点保留、重音和 `^` 连音标记，证据见 `.local/validation/misaki-fallback-path.xml`。离线开发进程用 setup001-b 的模型及发音资源运行生产 `KokoroEngine`，观察到 Misaki 在合成时把 `Hatzegopteryx` 交给 espeak-ng 并取得音标。WAV 经生产校验器和独立 PCM 读取通过，单声道 24 kHz、16 bit、88,800 帧、3.700 秒，峰值 11,110。探针与结果在 `.local/probe_kokoro_english_fallback.py` 和 `.local/kokoro-english-fallback-check/RESULT.json`。总控接续重新冻结和安装后的完整学习包验证。

## 数据与边界

新增自有 `library.sqlite3` schema 1，显式初始化，已有未知版本拒绝打开；只含文章/任务/音频指针、稳定词 ID 的复习状态与评分日志，没有可分配词号的词库。仅测试数据落本模块 `.local`。外部词库 schema 2 按 capabilities/已授权协议检查，错路径/缺库/版本不符停止读写。外部 Skill/数据库不复制进程序包；固定模型仅由 spec 收集进忽略的构建产物，不复制进跟踪源码。无公共契约变更，无基线行为删改。

首次普通沙箱真实生成因 espeak-ng fallback 不可用而按规则失败，记录在 `.local/runtime-20261108/`。经执行工具正常权限审批后相同链路通过，未移除检查、未绕过平台拒绝、未下载模型。原开发环境仅只读复用已授权试听依赖；不将此证据当作冻结目录独立启动证明。

## 待总控

接收模块差异并执行本地 Git 集成；在干净构建环境按 README 执行正式 PyInstaller onedir 构建、冻结 exe 的外部 Skill/离线生成/导出及可见窗口验证（含脱离开发 Python/PATH）。再做手机真实学习包导入/重复更新和播放接线、设备验证与用户听感/业务验收。模块自动测试不替代这些层级。测试二进制/数据库/私有长文/音频/.local 不进入 Git。

已按 MANAGER_LINK 向总控报告后，功能对话停止等待后续授权。
