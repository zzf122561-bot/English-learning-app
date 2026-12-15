# App 集成状态

## 2026-12-15 双端性能更新

| 当前交付 | 来源 | 结果 |
|---|---|---|
| [Android 2.1.0 test.002](releases/app/v2.1.0/test.002/RELEASE.md) | `604a227` | 已签名，模拟器完成升级、播放、选词和查词回放，[用户手机待验收](releases/app/v2.1.0/test.002/ACCEPTANCE.md) |
| [Studio 0.1.0 test.004](releases/studio/v0.1.0/test.004/RELEASE.md) | `20a4d16` | Windows x64 目录版已归档，成功验证 118 段学习包 |
| [Windows Setup.002](releases/studio/v0.1.0/setup.002/RELEASE.md) | `7dabfc9` | [安装器、PDF 教程和交接入口](../handoff/README.md)，私人安装包只在本机交付 |

手机正式基线仍为 2.0.0。此轮变更仅提交本地 Git，未打正式标签或同步远端。两端文档协议、选词文件和现有数据库均不需要迁移。

### 工程与本机空间

- [工程导航](../PROJECT.md) 说明模块归属，[总控索引](README.md) 集中指向现行规则、交付和历史。共享主题归入唯一宿主，手机与电脑各自的运行文件不混入管理文档。四个功能分支的来源在 [登记表](THREAD_REGISTRY.md)。
- 宿主单元测试、Android 测试源码编译等指定任务不需要私人签名配置。发布构建继续校验签名和词典。此次构建的四个词典源文件与已准备的资源哈希一致，跳过复制。
- 清理前先保存新归档并验证可用。对照原始收据和永久归档的逐文件清单，通过 [Studio 构建清理脚本](tools/reclaim-studio-build.ps1) 清理 test.002、003、004 的可重建目录。分别有 8,267、8,267、8,266 个程序文件一致。首轮遇到 pyimod04_pywin32.pyc 时尚未删除文件，后续只接受四个具体的 PyInstaller 模块缓存名，未知文件仍会中止操作。
- [重建专用模拟器](tools/start-qa-emulator.ps1) 并回放后，通过 [临时设备清理脚本](tools/reclaim-qa-emulator.ps1) 退役两套临时设备，保留配置和测试结果。正式交付 EXE 已核对哈希，编译目录的重复 EXE 和已卸载的隔离验证安装器已清掉。
- 旧构建和缓存 2,761,287,393 字节，旧模拟器磁盘实际占用约 2,781,747,394 字节，共约 **5.16 GiB**。本轮新建后又回收的临时文件另约 **5.63 GiB**。模拟器用 Windows GetCompressedFileSizeW 统计稀疏文件，常规构建用清单字节数。新保留的目录归档、安装器与 APK 约 1.79 GiB，不把全盘空间变化计作项目净收益。
- 机器回执在 `_manager/local/studio-cleanup-*.json`、`_manager/local/qa-emulator/reclaimed.json` 和 `_manager/local/studio-installer-validation/setup002-perf/temporary-exes-removed.json`。历史发布、签名、用户文件、共享词库、词典、模型及仍在使用的开发环境均保留。

## 2026-12-12 Android 2.1.0 界面与记忆卡

三个模块已合入主线，宿主使用同一签名从 `c5e68fa` 构建了 2.1.0（11）test.001。Windows Studio 原有的选词导出可直接用于手机复习。验证、安装包和设备验收进度见 [候选发布记录](releases/app/v2.1.0/test.001/RELEASE.md)。

## 2026-11-21 Windows 离线安装包已交付

Windows saber Studio 0.1.0 可通过 EXE 自选目录安装。安装后的两段离线生成、学习包导出和卸载保留词库已在本机验证。用户入口见 [handoff](../handoff/README.md)，程序来源、文件身份和验证记录见 [setup.001](releases/studio/v0.1.0/setup.001/RELEASE.md)。

## 2026-11-16 主线与手机2.0.0正式标签已同步GitHub

手机saber2.0.0已由用户手机自测概括确认通过，将原test.001同一APK提升正式版，标签app-v2.0.0指向干净构建来源4691ae1；完整身份、自动证据及用户验收边界只维护于 [发布记录](releases/app/v2.0.0/test.001/RELEASE.md)。在整包验证与41844c6检查点之后，根工作区244份旧生成源码/宿主/构建资产按用户“替换后再删”退出，边界检查继续通过。旧Qwen独立工作树/对话的用户验收门槛已解除，尚未执行最后退役。

Studio0.1.0 test.001已从干净c7dee0b构建归档，独立程序实际两段生成/完整包通过；用户已确认四个主页面正常显示与切换。118段中断恢复及完整包JVM互通均已通过，所有产物身份、打包失败修正与分层证据只维护于 [电脑发布记录](releases/studio/v0.1.0/test.001/RELEASE.md)。功能对话停止等待，当前仍为候选。

2026-11-08 用户手机自测通过；当日GitHub尝试因TLS错误停止。2026-11-16用户明确重新授权主线和app-v2.0.0后，两项均成功：远端main=c4f39f2，标签指向原APK来源4691ae1。完整授权/SHA/上传范围及跨任务通知审批例外只维护于 [GITHUB_SYNC_LOG.md](GITHUB_SYNC_LOG.md)。现有两个程序及118段学习包保持原样，未重复构建或上传私有产物；电脑端其余业务验收不因手机通过而自动提升。

以下为已接收的实施过程记录，涉及“等待/待编译”等措辞表示当时状态，当前结果以上方和对应发布记录为准。

2026-11-08 媒体模块0.1.0已交付，提交d1ca2d0并合并6a07c67；54项JVM/Android源码编译/纯媒体AAR证据直接沿用feature-03-media/STATUS.md。根宿主实际接线与新增音频删除重试队列共24项JVM通过（1m22s，91任务；App androidTest=NO-SOURCE），边界1 Application/4 Library/generationRuntime=0。首次集成暴露AGP9.3资产排除DSL不兼容，已使用实际API的androidResources与模型目录门禁修正后通过。删除事件补充已提交333f767并合并，新增6项测试/Android编译证据沿用，宿主已接回调；实际Studio包互通另加定向测试，未把合成包证据当作真实两端完成。启动恢复由宿主ViewModel显式调用recoverStudyPackages并串行清理，不与Compose Host重复执行。

共享Skill的Studio API已从约定的Git外MANAGER_OUTBOX接收（跨对话发送被平台拒绝，未重试绕过）。7操作就绪，11组新接口与6组既有隔离回归/runpy证据沿用；生产库只读前后不变，未提交Skill/DB到App Git。Studio仍需完成自身冻结进程接线。总控宿主范围DTO已脱离旧语音类型，保留原校验并继续用于播放槽；新增升级清理及原校验共20项JVM通过（test-host-jvm.ps1），不等同Android设备验证。

功能1 v0.8.0 已交付并由总控提交49970c3、无冲突合并0dd5ba1。10项新增JVM、Android源码编译、AAR/原三表schema不变证据直接沿用其STATUS与完整汇报，未重复核验。公开wordMemoryDocuments/StudyDocumentGateway与导包回调满足固定契约；Room2→3仅身份映射，重复导入复用原word-memory ID。现等待媒体/Studio交付以补宿主/实际包集成；Room设备运行未完成。两份旧ModelProbe测试APK也已删除，ARTIFACT/旧JSON追加availability，提交604fb22。

2026-11-08 追加：用户明确授权直接清理废弃文件，不再逐项确认。已执行精确清理脚本，12处旧生成缓存/重复模型/Pocket专用资源与9份未提升正式版的旧测试APK删除完成，身份清单在 `_manager/local/retired-generation-cleanup.json`，各发布记录已追加删除状态；保留v0.2.0与正式v0.3.0、Kokoro、私人资料与签名。一次沙箱原生缓存删除受权限限制，正常权限续做成功，未绕过平台拒绝。新宿主增量保留导航/阅读结构接入媒体，旧生成依赖移除；边界1 Application/4 Library/generationRuntime=0，四个管理脚本语法通过。产品编译待功能交付，不把这些结果当作整包通过。项目记忆替换请求已按支持入口写入 `C:/Users/zzf86/.codex/memories/extensions/ad_hoc/notes/20261108-saber-dual-end-route.md`，未直接改全局记忆。

用户选择 Kokoro 并批准 [DUAL_END_PLAN.md](DUAL_END_PLAN.md)，追加电脑生词本记忆卡（任意勾选/筛选/随机、PDF/DOCX）及可调间隔复习。目标 saber Studio 0.1.0 与手机 saber 2.0.0/code10。新两对话已按 GPT-6.1 Sol / Max 创建并补齐独立工作区0917d1f；功能1与Skill接口同步开发。协议/模块初始化已本地提交0917d1f，未推GitHub。待交接/集成/实际运行与用户验收，未标记产品完成。

新公共契约4项JVM测试通过（46s，15任务），涵盖Python共同指纹向量、UTF16/NFC范围、去编号数字保护、身份变化和非法范围拒绝。沙箱首次Gradle原生DLL加载失败，正常权限执行通过；只验证新增契约，未复跑旧功能。日志 `_manager/local/study-contracts-init-test.log`。

重构前恢复点：`_manager/backups/dual-end-20261107/pre-refactor.bundle`（SHA-256 `8c0917be8b383d71603f5d97ba0680fb345fd9eb8ff6ac9c5d8e02fd50ac6e57`），保留全部引用；SQLite在线backup一致性快照 `vocabulary.sqlite3` 与同目录JSON清单，integrity=ok。当前1412词/1篇旧文章/1412条旧使用记录，历史/新事件表均保留，无生产写入。备份与私有数据均Git忽略。旧测试APK/worktree/对话最终清理待新候选用户验收，不提前删除。

## 2026-11-07 电脑离线语音试听完成，待用户选择

用户反馈手机生成语音仍难用，未给出精确安装版本；该反馈不自动改写其他历史版本的验收结论。用户已同意先做电脑端 Kokoro/Pocket TTS 同三段试听。两套各三段已在本机 CPU 离线生成，试听页面、WAV、实测耗时和 ZIP 完成；唯一结果正文见 [电脑试听记录](probes/pc-tts/README.md)。本轮只新增总控实验脚本和记录，未修改 App、版本、模型基线或手机数据；音质待用户听验，外部逐段音频包导入尚未实现。代码/依赖锁本地 Git 保存，私有文本/权重/音频保持忽略，未推送 GitHub。

## 2026-11-07 saber1.4.0本机交付完成，待用户设备验收

当前交付：[saber1.4.0 test.001](releases/app/v1.4.0/test.001/RELEASE.md)与[独立ModelProbe0.5.0 test.001](releases/tts-probe/v0.5.0/test.001/RELEASE.md)，均来自干净3271e2f。功能1 0.7.0、词典0.3.0、语音0.5.0已合入，双宿主Release构建、签名连续性、资产/权限/服务及ZIP/ELF 16KiB检查通过并永久归档。完整产物身份与自动/设备边界只在发布记录维护。没有新手机运行、提速或视觉验收结论，未创建正式标签。交付后用户明确要求推送GitHub，主线已同步到`main=3a23ae5`；唯一回执见[GITHUB_SYNC_LOG.md](GITHUB_SYNC_LOG.md)末节。

需求正文见 [V1_4_0_PLAN.md](V1_4_0_PLAN.md)。以下保留实施过程中的接收、编译和纠错记录，其中“准备/等待”只表示各条记录当时状态，当前交付以上方发布记录为准。

- 总控根主题/底部导航：提交f40146c，使用既有JDK/SDK和进程级hosts执行 `gradle --no-daemon --no-configuration-cache --max-workers=2 :app:compileDebugKotlin` 成功（1m42s，32任务/4执行/28缓存），导航状态和RuntimeHost归属不变。此编译发生在新功能1合入前；新模块交齐后补整包集成验证，不重复模块旧回归。
- 功能1 0.7.0：功能提交99a9547、合并f5dde44。书架/阅读分区、操作换行及继承根主题已接收；公共签名与数据无变化。2项新布局JVM、Android测试源码编译、AAR及无APK证据沿用模块STATUS，不复跑；既有39项与builder fixture证据保持原适用范围。合并只解决STATUS历史信息冲突，无源码/配置冲突，因此不单独重复架构扫描。实际宿主播放按钮、沉浸页配合与320/360dp/大字/长标题视觉和触摸仍待整包及设备验证。
- 词典0.3.0：功能提交6402e84、合并bb21814。查询/管理布局与宿主主题继承已接收，7项入口契约JVM、15项Android测试源码/AAR证据沿用模块STATUS；不复跑旧63项或读取私人词典。只新增BOM管理的UI测试/debug依赖，无release依赖、公共签名或Room变化。合并只解决README/CHANGELOG/STATUS历史状态冲突，旧自动验证表保留；无源码冲突。因build.gradle.kts变化补 `verify-boundaries.ps1`，1 Application / 3 Library通过。
- 语音0.5.0：功能提交b01f3f1、合并4344e08，无源码冲突；STATUS合并保留0.2–0.4历史。受影响39项JVM、Android源码、AAR/Lint/ELF/notice及原生OFF语法证据直接沿用SOURCE_MANIFEST第15节，不重跑旧66项。公共入口/请求DTO、运行依赖、Manifest、SQLite未变；仅新增Android UI测试依赖。可展开同Session播放器、seek/倍速/切自然段、CPU临时缓冲复用及4/6/8冷暖诊断已接收；未开启GPU/NPU或新指令集，不宣称手机加速。OFF仅语法检查、未完整链接/设备对照。vendor补丁上下文空格是合法补丁内容，不修剪；新增单文件LF Git属性并核对规范字节SHA，避免Windows换行改变已登记引擎身份。
- 双宿主准备：主题移动到总控`_manager/ui`同一源码目录，两个Application各自编译复用，不新增功能依赖。独立宿主沿用包名/签名、升code2并加入系统安全区，打包脚本继承已批准的后台服务权限与服务属性核对、启动hosts和签名连续性；原测试APK永久保留。新宿主Release/签名/实际资产校验待本轮执行。
- 整包新增接线纠错：干净a11f07e首次Release构建在宿主`SaberTheme`未解析处失败（3m33s）；AGP9内置Kotlin不支持通过`AndroidSourceSet.java`添加额外Kotlin目录，两个宿主改用`AndroidSourceSet.kotlin`，依据[官方迁移说明](https://developer.android.com/build/migrate-to-built-in-kotlin)。失败日志保留在`_manager/local/build-saber-1.4.0-test001.log`；只补两个宿主构建，不重复已通过的模块测试。
- 新宿主接线缺口：词典明确由宿主处理系统栏，但原根Scaffold为零insets，QUICK也无外层保护。总控在RuntimeHost之后、两种页面分支之外统一使用 `safeDrawingPadding`，向子模块消费系统/键盘留白；旧语音safeDrawingPadding和功能1Scaffold继续尊重已消费部分。无导航状态/返回契约变化。处理依据为 [Android inset consumption](https://developer.android.com/develop/ui/compose/system/insets-ui#inset-consumption)。针对这个新增宿主接线，运行同一 `:app:compileDebugKotlin` 命令通过（2m47s，32任务/7执行/25缓存），覆盖功能1 0.7.0、词典0.3.0和原语音0.4.0；未重复模块测试、未生成APK。实际Android16/键盘/旋转/双重留白仍待设备，语音0.5.0尚未交付。

## 2026-10-14 saber1.3.0本机交付完成，待用户设备验收

- 当前交付：[saber1.3.0 test.001](releases/app/v1.3.0/test.001/RELEASE.md)，干净来源eb6b5fb，code8；签名/权限/服务/资产/16KiB与18项宿主测试通过，独立测试宿主兼容编译通过。全部产物身份和测试层级仅在发布记录维护。共享Skill迁移及真实builder合成fixture→parser/cleaner已完成，无GitHub推送，无正式标签；用户手机后台、锁屏、恢复及播放仍待验收。离线盯进度任务在本机交付完成后停止，不因等手机反复唤醒。

以下为本轮实施过程记录，待办状态均以本节当前交付为准。

- 总控接收语音0.4.0完整交付及350分钟预算修正：模块c45be63、合并8192603；66项定向JVM（65通过/1环境跳过）与新增2项预算测试、Android源码/AAR/Lint证据沿用SOURCE_MANIFEST第14节，不重跑。合并只解决STATUS历史段。功能1实际builder定向测试bb5691e/合并64f7d5f已通过1项（非skip），保留2026/3.14且不改原文；不重复39项。Skill迁移已接收，三任务完成后等待设备反馈。
- 首次根App集成构建8192603成功（2m57s），18项宿主测试全通过、1 Application/3 Library边界通过。打包前检查确认Media3 1.11.1 exoplayer/common Manifest自动带入ACCESS_NETWORK_STATE，明确加入权限清单；aapt2新版打印false/0x00002001，归档脚本按实测格式兼容而不放宽服务取值。将从包含测试交接与该脚本修正的最终干净提交增量构建，尚未归档交付。
- 已读取生成器授权MANAGER_OUTBOX接收共享Skill迁移：1412词及既有使用历史保留、唯一活动词库、显式schema1→2、并发/幂等门禁和隔离测试通过。报告原跨任务发送被平台拒绝的事实保留，不重试绕过；详细证据仅引用 `short-story-generator/MANAGER_OUTBOX.md`（Git外）。剩余合成DOCX→App parser/cleaner缺口已在功能1原简报授权两个精确fixture路径；没有词库/成品进入Git或APK。

- 语音依赖网络阻塞已由总控排除：Media3官方稳定1.11.1未更换，进程级JAVA_TOOL_OPTIONS使实际构建JVM启动时读取既有hosts；debugRuntimeClasspath实际解析87制品（8个Media3）成功，26s。精确授权/复现和失败证据边界只维护于语音BRIEFING同日节，已续派模块编译；不等同模块代码/AAR或手机验收。根App正式构建也须以相同进程级启动参数传hosts，不能仅依赖GRADLE_OPTS。

- 功能1 v0.6.0已接收：模块提交519c487，合并d16d416；变更范围及精确playbackControl签名与批准契约一致。39项JVM/Android测试源码编译/AAR证据沿用其STATUS，不重复审查或复跑。合并只解决STATUS历史记录冲突，无代码/构建配置冲突；既有边界结果适用，不单独重跑。当前未注入语音PlayButton，宿主旧调用仍兼容；等待语音交付后完成新接线，生成器合成成品到位后只补parser→cleaner缺口。无1.3.0 APK或新增设备验收。

用户概括反馈“基本上语音功能都是正常的”，未提供安装版本/逐项证据，不追溯改写test.001失败或宣布所有验收完成。已批准1.3.0/code8直接播放入口、后台生成/播放、逐段持久恢复与共享短文Skill；本轮唯一正文见 [V1_3_0_PLAN.md](features/feature-03-speech/V1_3_0_PLAN.md)。功能1目标0.6.0、语音0.4.0、Skill独立迁移，三份持久简报已通过跨对话消息成功下发，等待主动交接；尚无本轮代码交付/APK/设备验收。下表为既有集成与发布基线，不代表新功能完成。

文档整理日期：2026-09-23。以下沿用已接收的交接、构建及用户反馈；该轮合并文档未执行新的测试、构建或远端查询。

| 项目 | 当前状态 |
|---|---|
| 总控 Git | 根仓库 `master` 由总控管理，已配置 `origin`；功能任务使用独立 worktree，无提交、标签权限 |
| 当前用户验收基线 | App v0.3.0 / versionCode 4 / 功能1 v0.3.0 / 功能2 v0.1.1；正式标签 `app-v0.3.0`，同一 test.002 二进制提升正式版；该历史版本接受 `F02-LINK-001`、`F02-AUDIO-001` 并暂缓修复，后续候选已由用户重新授权处理 |
| 功能1 | v0.6.0已提交519c487并合并d16d416，39项JVM/Android源码/AAR证据沿用；直接播放槽就绪、待语音公共控件接线和生成器fixture。DB/原文不变，无新设备验收 |
| 功能2 | v0.2.1已增量审查、独立复测并合并：63 tests/0 failures，3个androidTest源码共10项编译，AAR 468,724 bytes；Oxford9真实快捷定位为`onclick/className`，受控词典内部默认放行 |
| 根 App 壳 | saber1.3.0/code8 test.001已从eb6b5fb构建签名归档；18项宿主测试/产物检查通过，待新增后台/入口设备验收。旧候选及失败历史保留 |
| 共享语音 | 0.4.0提交c45be63/合并8192603；证据沿用SOURCE_MANIFEST第14节及预算修正；新后台/播放/恢复未手机验收 |
| 内置词典 | 四个 MDX/MDD 构建前校验登记 SHA-256；生成 schemaVersion 1 清单，Git 忽略且不修改用户原文件 |
| 长期签名 | 已复制到 Git 外总控位置，证书指纹与 v0.2.0 一致 |
| v0.2.1 测试 APK | `test.001` 已从提交 `d18054e` 完整重建、签名并归档；仅标记自动构建通过 |
| v0.3.0 APK | `test.001` 用户实机不通过并永久保留；同一`test.002`二进制已获用户验收并提升正式版，不重新构建 |
| v1.0.0 APK | `test.001`用户实机不通过并永久保留；`test.002`已从干净提交`5719bb3`构建、签名和永久归档，等待用户覆盖安装验收 |
| 跨对话治理 | 独立 worktree 和固定格式汇报已跑通；首次全局 memory 误读已审计、修订规则并二次确认通过 |
| GitHub同步 | 最近接收的同步任务成功回报：`main=ce9bf2554bcfd2f339f60fa0161b3cf59c5eef5a`、`codex/1=207e308bb3d3106648eb82550698e1eb98d2baff`、`codex/feature-02-dictionary=de23797a29fa2c0c3927ce376bca6c4f8c3a65d5`；五个历史标签此前已同步。此处为已接收报告，非实时远端查询；后续治理提交仅在本地保存，推送按需授权 |
| 设备实机验证 | 2026-08-26用户确认v1.0.0 test.001词典内部链接仍不可用；其余本候选验收项未在本次反馈中确认；总控无设备 |

## 状态与证据边界

- 2026-10-08已交付[test.002修复候选](releases/app/v1.2.0/test.002/RELEASE.md)：自动集成/签名/完整资产检查通过，状态`awaiting_targeted_device_validation`；先短句、001再多段，失败则保留同次报告不扩大耗时。没有新设备证据，不正式提升、不声明怪音或性能已解决；所有修改只本地Git。

- 2026-10-08接收语音0.3.1候选：3023608提交、d4cda40合并；无源码冲突，STATUS冲突保留历史后解决。两轮50个不同模块JVM、Android源码/AAR/Lint及JNI静态证据按SOURCE_MANIFEST第13节沿用，不重复复跑。新原生诊断/队列预算/有限恢复与功能1去编号输入将组成1.2.0 test.002（仍code7）；只补宿主干净输入映射和新APK编译/打包。模型不变，真实怪音、001链与提速未验收，不把修复候选当已可用。

- 2026-10-07接收功能1 0.5.1交接：源码原因已确认是将带编号englishText直接送语音；使用target元数据建立独立干净文本后再分句。模块18测试/Android源码/AAR证据沿用，不重复复测；只检查新公共语义与新增Compose测试依赖（非release依赖），并因构建配置变化补架构检查，结果1 Application/3 Library通过。合并仅STATUS历史段冲突，无源码冲突。新契约摘要已写入语音原授权简报并转达，真正生成/播放失效仍在修复，不单独打包或提高验收级别。

- 2026-10-07新增用户反馈：最近交付的saber候选核心语音不可用（确切安装版本截图待补），1.2.0 test.001登记为`user_rejected_speech / repair_in_progress`，不能正式提升。唯一反馈正文见该候选ACCEPTANCE.md；布局基本可接受，不重做UI。语音任务负责截断/异常WAV/全文链路与可测提速，功能1负责001段选择链路和送语音前去学习编号；总控负责接口与根App连接，不以旧自动证据否定实机失败。

- 2026-10-06交付[saber 1.2.0 test.001](releases/app/v1.2.0/test.001/RELEASE.md)，当前`awaiting_user_device_validation`。完整验证与哈希只在该发布记录/ARTIFACT维护；尚无本候选设备执行/正式确认。语音与功能1停止等待反馈，无GitHub推送。

- 2026-10-06：已接收语音完整交接，45通过/1跳过与8项收尾测试按各自范围沿用，不把过滤执行后的8项XML当成首批全量结果。两个合并仅STATUS历史段冲突，无源码冲突。主App以稳定documentId和内容/选区摘要映射公共请求，不把正文存入Bundle；不再调用独立SpeechFeature或打开文章朗读覆盖页。只补宿主映射测试、集成编译与产物检查。

- 2026-10-05功能1 v0.5.0已接收、提交567b6b6并合并770e904。槽签名与简报一致，沿用11项受影响测试、Android测试源码编译和AAR交接，未重复运行旧测试。合并仅STATUS历史记录冲突，没有源码冲突。最大180dp槽约束已持久写入语音简报并通知语音任务；当时语音0.3.0尚未交接，当前进度见上方。

- 2026-10-05用户调整交互与音频保留规则：原阅读页内生成/播放，语音Tab仅模型/声音设置，已生成项目可删、同范围只保留最新成功版。执行范围见已有功能1/语音简报顶部修订，拟App1.2.0/code7；同时改名`saber`并加入Saber图标。当前处于派工/资源验证阶段，不把1.1.0 test.001标为本次改版通过，也不覆盖旧APK。

- 2026-10-03完成正式内嵌候选：三范围、音色/个性化要求、播放倍速及历史/缓存的模块证据按交接沿用；新增主App集成构建、8项宿主测试、1 Application/3 Library边界、签名及全部包内资产检查通过。交付[1.1.0 test.001](releases/app/v1.1.0/test.001/RELEASE.md)，本次目标处于`awaiting_user_device_validation`，不冒称实机通过或正式发布。
- 独立宿主与新共享模块兼容编译：2026-10-03在根工程使用既有JDK/SDK/hosts环境执行Gradle `-p _manager/probes/tts-device --no-daemon --no-configuration-cache --max-workers=2 :app:compileDebugKotlin`，BUILD SUCCESSFUL in 53s，14 tasks（9 executed / 5 up-to-date）。只编译新连接，不生成/覆盖旧独立APK；原测试App继续保留。

### 历史阶段记录（以下“等待开发/构建”为当时状态，已由上述交付取代）

- 宿主返回增量（2026-10-03）：关闭文章朗读按requestId校验，旧页面延迟回调不能清除新请求；重复关闭安全。新增1项测试后，ReadingRoute真实源的8项JVM测试全部通过；本轮精确源哈希证据为`_manager/local/reading-route-test/1d32bc54f5694f688d8cf303872699df/RESULT.json`，取代下述7项对当前源的覆盖，历史结果仍保留。不扩大为Compose/设备验证。

- 总控集成准备（2026-10-03）：已写三入口、文章朗读ViewModel路由（避免把整篇文章放进saved-state Bundle）及三种范围映射。7项宿主纯JVM测试已用既有Kotlin2.4.10/JUnit4.13.2直接编译真实ReadingRoute.kt与ReadingRouteTest.kt执行通过（7/0），精确源哈希在`_manager/local/reading-route-test/4f3cd647a0b24d0fb6acb10feaf2b874/RESULT.json`；不覆盖Compose或Android导航。功能1契约交付已合并，语音新接口仍在开发，尚不能整包编译。正式模型新副本已复制并校验，GGUF不压缩；打包脚本维护干净提交来源收据、长期签名连续性与完整APK资产/原生库校验。脚本语法检查及1 Application/3 Library架构边界通过。没有构建或交付1.1.0 APK。

- 2026-10-03正式语音内嵌目标已由用户明确批准，独立测试App同时保留。语音任务报告一次手机合成与“完整且清晰，没有明显漏读或重复”的用户确认；详细证据见其SOURCE_MANIFEST第9节，不代表新版本已验收。现向原语音任务下发[正式语音简报](features/feature-03-speech/BRIEFING.md)，向功能1下发[文章朗读回调简报](features/feature-01/SPEECH_BRIEFING.md)。目标候选App1.1.0/code6，等待两模块增量交接及总控宿主集成；尚未构建此候选。

- 2026-10-03独立本地模型验证test.001已签名归档（来源f098fda）；首期Qwen3-TTS英语朗读，公共基础支持后续独立引擎/任务适配。APK与手机步骤见 [测试宿主入口](probes/tts-device/README.md)，仅自动构建/打包验证通过，等待用户设备执行；不改变正式App版本、功能基线或设备验收状态。

- 2026-08-24 用户概括确认 App v0.3.0 test.002 除词条内容链接及内部发音外其余正常，未提供设备型号、Android 版本、逐项截图或日志；该结论仅适用于当时版本，不自动提升 App 1.0.0 的验收状态。
- 两套私有词典由总控在构建时校验并生成 Git 忽略的资产，文件登记与清单契约统一见 [BUILTIN_ASSETS.md](features/feature-02/BUILTIN_ASSETS.md)。
- 发布与每份 APK 的正式记录以 [发布索引](releases/app/INDEX.md) 为入口；功能行为基线以各功能的 `FEATURE_BASELINE.md` 为准，模块自动验证状态在各自 `STATUS.md` 维护。
