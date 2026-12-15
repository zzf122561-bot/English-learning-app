# 功能 1 当前状态（Android Library）

功能1 v0.9.1 已集成到 [Android 2.1.0 test.002](../_manager/releases/app/v2.1.0/test.002/RELEASE.md)，待用户真机验收。

## 2026-12-15 · v0.9.1 阅读与记忆卡性能

阅读页分开观察段落与目标表，后台按段落 ID、英文正文和目标内容及位置复用朗读结果。译文与默写变化会读取当前笔记本的段落行并对比内容，复用原目标与朗读列表。位置写入只涉及笔记本表。练习页仅观察会话和当前队列项。选词页才加载来源和间隔，全部模式跳过进度查询，其余筛选每批至多查询 800 个相关身份。筛选、手选匹配、乱序和搜索在后台执行。连续输入按 200 ms 防抖，条件变化会取消旧搜索。

### 优化前后测量

本工作区先运行 v0.9.0 原实现，再用相同合成负载测 v0.9.1。每组预热 15 次后计 61 次，取第 31 和第 58 个有序样本。表内时间为毫秒，依次列中位数和 P95。

| 路径 | v0.9.0 | v0.9.1 | 每次操作量（旧 → 新） |
|---|---:|---:|---|
| JVM 118 段，交替改一段显隐和默写 | 1.9966 / 3.8873 | 0.1804 / 0.4154 | 重新准备 118 → 0 段，重建目标标记 1412 → 0 |
| SQLite 评分进度，1412 张 | 1.6304 / 2.1574 | 0.0068 / 0.0086 | 读取 1413 → 1 行 |
| SQLite 评分进度，10000 张 | 13.8688 / 17.1180 | 0.0072 / 0.0236 | 读取 10001 → 1 行 |
| JVM 到期筛选，1412 张 | 0.7963 / 2.4694 | 0.2987 / 1.6550 | 均检查 1512 个来源条目，去重后 706 张到期 |
| JVM 到期筛选，10000 张 | 2.1667 / 3.8507 | 0.9366 / 1.9728 | 均检查 10100 个来源条目，去重后 5000 张到期 |
| JVM 连输四字符，1412 张 | 2.0801 / 10.0531 | 0.6137 / 1.2717 | 匹配检查 5648 → 1412 张次 |
| JVM 连输四字符，10000 张 | 3.4750 / 5.4000 | 0.4466 / 0.7956 | 匹配检查 40000 → 10000 张次 |

JVM 计时覆盖内存中的正文处理、已有进度映射上的筛选、连续输入 t / ti / tid / tide 对应的扫描工作量。新版只计最后一次扫描，200 ms 等待和取消另有行为测试。Windows Python SQLite 使用导出 schema，在内存库做单键查、事务更新，再按旧订阅额外取回全表。新版仅做单键查和事务更新。另以序列化再加载数据库验证两种规模的末卡、已翻面和已评分位置，跨日查询分别覆盖 2 和 13 批。实测范围不含 Android 系统调度、Room 通知、页面绘制及设备端到端延迟。

### 定向验证

```powershell
& 'feature-01-word-memory\tools\test-module.ps1' -Tasks @(':feature-01-word-memory:testDebugUnitTest', '--tests', 'com.xuesui.englishapp.cards.CardReviewTest', '--tests', 'com.xuesui.englishapp.cards.StudyWorkloadTest', '--tests', 'com.xuesui.englishapp.study.ReadingTextPreparationTest', '--tests', 'com.xuesui.englishapp.study.InlineReadingContentTest', '--tests', 'com.xuesui.englishapp.study.EnglishReadingSelectionTest', ':feature-01-word-memory:compileDebugAndroidTestKotlin', '--offline')
```

- JVM 27 项通过，失败、错误、跳过均为 0。结果位于 `build/test-results/testDebugUnitTest/TEST-*.xml`。新增 `StudyWorkloadTest` 覆盖两个规模、正文和目标变动失效、跨日去重、待执行和执行中的搜索取消。生成的 CardDao 不再观察 progress 表。
- Android 仪器测试源码编译通过，包含更新后的 `CardPersistenceTest`。未执行设备仪器测试。待集成验证切页恢复、快速输入和大文章交互流畅度。原笔记本 Room 3、记忆卡 Room 1、公共入口均沿用，本轮只执行离线测试和源码编译。

## 2026-12-12 · v0.9.0 记忆卡与阅读

宿主在「记忆卡」目的地调用无参 `com.xuesui.englishapp.feature.WordCardsFeature()`。阅读、学习包和删除回调继续使用原入口。完整选词、复习和存储契约见 `PUBLIC_CONTRACT.md`。

- 最终离线定向测试通过 27 项，失败、错误、跳过均为 0。其中记忆卡评分、日期、筛选和防重复动作 6 项，选词流式解析和顺序 5 项，长按及点选查词 14 项，阅读布局策略 2 项。结果在 `build/test-results/testDebugUnitTest/TEST-*.xml`。
- 另在 Windows 临时 SQLite 文件上使用新库导出的 schema 和 KSP 生成的 DAO SQL，实测关闭重开后恢复翻面、方向和队列，评分中途回滚，评分后重开与重复导入保留到期日、易错次数和间隔，以及下一张和完成时的卡片定位。此项验证覆盖桌面 SQLite 存储层。
- `compileDebugAndroidTestKotlin` 编译通过，包括新的 `CardPersistenceTest`（真实 Room 两次重开、并发评分、同号异词、旧默写保留）和 `CardReviewUiTest`（显式翻面、评分、完成）。本轮未在模拟器或手机执行仪器测试。SAF 选择真实 Studio 导出、升级旧文章、切换宿主标签、读屏、窄屏及系统减弱动效仍待整包验证。
- `assembleDebug` 成功，`build/outputs/aar/feature-01-word-memory-debug.aar` 为 576420 字节，SHA-256 `4F08EA7656957F6F4920CBF075B412CD0A5FCAE53FCD8517AEF77EA36B71CD7B`，模块 APK 数量为 0。
- 原 `word-memory.db` 保持 Room 3，新增文章目标只读 DAO。独立 `word-cards.db` 从 Room 1 建库，schema 在 `schemas/com.xuesui.englishapp.cards.CardDatabase/1.json`。模块增加 Gson 2.11.0 用于严格流式 JSON 解析。

```powershell
& 'feature-01-word-memory\tools\test-module.ps1' -Tasks @(':feature-01-word-memory:testDebugUnitTest', '--tests', 'com.xuesui.englishapp.cards.*', '--tests', 'com.xuesui.englishapp.ui.WordMemoryLayoutTest', '--tests', 'com.xuesui.englishapp.study.LatinWordLookupTest', ':feature-01-word-memory:compileDebugAndroidTestKotlin', ':feature-01-word-memory:assembleDebug', '--offline')
```

## 2026-11-08 删除事件定向补充

- `WordMemoryFeature` 末尾追加默认空的 `onDocumentDeleted(documentId, articleId?)`。事务提交后才通知一次；取消确认、数据库失败和已经不存在的记录不通知。旧内容无法形成有效身份时以 null 通知，仍可正常删除。完整宿主语义见 `PUBLIC_CONTRACT.md`。
- 身份计算复用已验证的 `StudyDocumentMapping`/`StudyIdentity`，与删除同在本模块事务内完成；不读取媒体，不改变 schema/迁移，Room 仍为 3。
- 确认后的事务与通知交接由 ViewModel 完成并使用 NonCancellable，独立于列表行是否消失。界面分别提示数据库删除失败、或文章已删但宿主通知失败；后者不重删、不自动重复回调。
- 定向命令：

```powershell
& 'feature-01-word-memory\tools\test-module.ps1' -Tasks @(':feature-01-word-memory:testDebugUnitTest', '--tests', 'com.xuesui.englishapp.study.NotebookDeletionTest', ':feature-01-word-memory:compileDebugAndroidTestKotlin', ':feature-01-word-memory:assembleDebug')
```

- 结果：6 tests / 0 failures / 0 errors / 0 skipped；只执行新增删除通知 JVM 测试，覆盖事务函数成功返回后单次通知、删除失败、无有效身份、已不存在、确认后作用域取消、宿主通知抛错。没有重跑旧桥接/parser/迁移测试。
- 新增 `NotebookDeletionRepositoryTest` 的实际事务/重复文章共享身份/无效旧身份/删除失败测试，以及 `NotebookDeletionUiTest` 的取消确认/确认后列表行消失测试，全部 Android 测试源码编译成功；当前无设备，未执行这些仪器测试，不记为真实数据库或触摸验收。
- 新 AAR：`build/outputs/aar/feature-01-word-memory-debug.aar`，340869 bytes，SHA-256 `C4796779A7C4AC50592DAEB6081A2F53759D3064896804BBBF10525FB8F0299B`；APK 数量 0。
- 总控待办：接入新回调并立即持久登记清理请求，查询 articleId 其余笔记本引用后决定媒体删除，失败保留待重试记录。事件为进程内提交后通知，不声明跨进程崩溃原子交接；宿主的持久清理/恢复和真机验证仍待集成。完成本次报告后等待。

## v0.8.0 当前状态与证据

- 已提供 `com.xuesui.englishapp.feature.wordMemoryDocuments(context)`，通过公共 `StudyDocumentGateway` 完成查询、DTO 读取和事务性幂等导入；精确接口、旧文章补算/重复处理及错误边界统一见 `PUBLIC_CONTRACT.md`。
- Room 2→3 显式迁移只增加 `notebook_article_ids` 映射；已生成 `schemas/com.xuesui.englishapp.data.WordMemoryDatabase/3.json`。对比导出 schema，三个原用户表定义完全相同。旧无 hash 文章在查询/导包事务内从原记录补算，不重写原内容和学习状态。
- 书架增加可空 `onImportStudyPackage` 回调，学习包与 Word 导入按钮分开；阅读页保留现有布局/播放槽，移除手机生成菜单、生成范围选择和生成提示。音频缺失/包校验/播放器交由媒体模块。
- 本轮修改严格限定在本功能模块；新增 `api(project(":study-contracts"))`，测试把公共 `identity-v1.json` 作为真实资源输入，没有复制 fixture。

实际执行的定向验证：

```powershell
& 'feature-01-word-memory\tools\test-module.ps1' -Tasks @(':feature-01-word-memory:testDebugUnitTest', '--tests', 'com.xuesui.englishapp.bridge.StudyDocumentMappingTest', '--tests', 'com.xuesui.englishapp.study.ReadingTextPreparationTest.selectionNoticeDoesNotOfferPhoneGeneration', ':feature-01-word-memory:compileDebugAndroidTestKotlin', ':feature-01-word-memory:assembleDebug')
& 'feature-01-word-memory\tools\test-module.ps1' -Tasks @(':feature-01-word-memory:testDebugUnitTest', '--tests', 'com.xuesui.englishapp.bridge.StudyDocumentMappingTest.storedEntitiesMatchSharedFixtureAndKeepTheirLearningFieldsUntouched', ':feature-01-word-memory:compileDebugAndroidTestKotlin')
& 'feature-01-word-memory\tools\test-module.ps1' -Tasks @(':feature-01-word-memory:compileDebugAndroidTestKotlin')
```

- 首轮 8 项桥接测试＋1 项受影响的去生成提示测试，全部通过；随后新增存储实体转换测试，单独执行 1 项通过。合计 10 项不同 JVM 测试通过，0 失败/错误/跳过。覆盖共同 fixture 的 article/paragraph/spoken SHA、非 BMP UTF-16、NFC/换行重算、正常数字、中文目标乱序、旧编号兼容、标题/文件名不影响身份、正文变化、非法范围与代理对拒绝。
- 全部 Android 测试源码编译成功，包括新增 gateway 的重复导入/状态保护、旧无 hash/重复文章、并发、内容新版、非法导入、中途存储失败回滚、重启测试；新增 2→3/1→3 迁移测试；新增导包按钮与更新后的纯播放/无生成 UI 测试。没有设备，以上仪器测试未执行，不记为数据库运行或触摸通过。
- 初次文档桥接 AAR（49970c3 阶段）：`build/outputs/aar/feature-01-word-memory-debug.aar`，322581 bytes，SHA-256 `C448094FDBB863B352D49FF8F0ACDDFDF3EC9D9860C1646C495004DC3B1C8B33`。该路径现为上述删除事件补充的新 AAR，初次历史值仅供追溯；功能目录 APK 数量为 0。
- 测试脚本统一携带 `--configure-on-demand --no-daemon --no-configuration-cache --max-workers=2`，只读总控授权的主工作区 hosts，经 `JAVA_TOOL_OPTIONS` 传给测试进程并在 finally 恢复进程环境。
- 首次沙箱启动 Gradle 无法加载 `native-platform.dll`，未进入编译；同一命令经平台批准在沙箱外执行成功。其后无产品测试失败；保留现有 Compose 测试 API/资源 API 弃用警告，不扩大为本轮重构。
- 最新定向结果位于 `build/test-results/testDebugUnitTest`，该目录会随筛选运行覆盖；首轮 9 项结果以本节及本轮工具回执为证据。未重复执行未变化的旧 39 项/parser 测试。

总控后续：注入 `wordMemoryDocuments(context)` 到媒体模块，接线学习包文件选择与导入结果、纯播放器及删除文档后的音频引用管理；在设备执行迁移/重复导入/并发与中断恢复链、书架刷新、旧学习数据、布局与播放回归。Studio 实际产物的跨端完整导包尚未覆盖。本功能交接完成后停止等待。

## 以下为 v0.7.0 及以前的历史证据

v0.7.0 证据日期：2026-11-07。只运行当时新增布局策略 JVM 测试、Android 测试源码编译和 AAR 构建；未运行设备验收。

## 已完成源码

- Android Library 功能模块：Kotlin、Jetpack Compose、Room；
- 系统文件选择器仅接收 `.docx`；
- 流式读取 DOCX 压缩包与正文 XML，不依赖云端和 AI；
- 按标题、英文段、紧随的 `【中文译文】` 段建立学习段；
- 合并 Word 拆分的相邻加粗片段，按不透明编号配对中英文；
- 导入错误清单、读取百分比、取消检查、数据库事务写入；
- 本地笔记本库：打开、重命名、删除、段数、目标数、上次位置；
- 学习页：目标强调、逐段中文显隐、独立默写框、自动保存和位置恢复；
- 解析器测试源码：正常文档、漏译、误加粗、大文档、跨语言乱序配对、纯数字与字母数字编号；
- Room 仪器测试源码：事务导入、目标项关系、中文显隐、默写、阅读位置、重命名与级联删除。
- 学习页右上角 `Aa` 十档字号控制，英文、中文和默写输入正文同步调整；
- 每本笔记本独立持久化字号，默认第 5 档，修改字号不改变最近编辑时间；
- Room 数据库 1→2 显式迁移，旧笔记本新增默认字号且不重建数据库；
- 字号映射、独立偏好、关闭重开及数据库迁移测试源码。
- v0.3.0 公共查词回调：`WordMemoryFeature(onLookupRequested: (String) -> Unit = {})`，原无参数调用保持兼容；
- 英文正文基于文本布局偏移处理长按，按 Unicode Latin 边界回传原始单词；
- 长按取词纯函数及普通词、大小写、撇号、连字符、标点、非 Latin 文本和越界测试。
- v0.4.0 公共朗读回调：全文、整段或单句只回传标题、英文段落列表、段落索引和句子原文；
- 学习页提供“全文朗读”和每段“朗读”入口，可在对话框中确认本段或实际分句内容；
- 英文分句处理常见缩写、小数、句末引号和无结尾标点的末句，空文本、中文和越界请求不触发回调。
- v0.5.0 可空 `readingContent` Composable 槽：有槽时在原学习页底部渲染宿主控件，选择全文/整段/单句只更新原页上下文，不调用旧跳页回调；
- 稳定文章身份为 `word-memory:<notebook.id>`；选区只保存段落索引和句子原文，按笔记本隔离、旋转可恢复，正文变动失效时回退全文并提示；
- 原 `LazyColumn` 和 `LazyListState` 保留，正文占剩余主要高度，底部槽不进入滚动列表；空加载态不向槽位传递旧文章。
- v0.5.1 依据已解析 target key/span 构建独立朗读文本，只移除已确认的学习编号及其分隔，保留年份、小数、金额、型号和正常标点；
- 全文、整段和单句使用同一组干净段落，分句在清理后进行；无法确认的 span/key/目标正文会停止交接并显示错误，不猜删。
- 首段界面连线测试源码覆盖：点击第1段范围入口、确认本段后，槽接收 `word-memory:42`、`paragraphIndex=0`及去编号段落，同时原页显示已选范围。
- v0.6.0 公共入口在既有参数末尾追加精确可空 `playbackControl(documentId, title, englishParagraphs, paragraphIndex)` Compose 槽，旧调用和旧回调保持兼容；
- 顶部在 `Aa` 同一区域注入全文播放槽并传 `paragraphIndex=null`，每段在中文显隐旁注入本段播放槽并传零起始索引；两处共用稳定文章 ID 和同一组去编号英文段落；
- 顶部更多菜单提供“生成全文”，只更新现有底部生成范围，不触发播放；原整段/单句选择、底部 180dp 生成槽、滚动位置和学习行为保持；
- 顶部操作区及每段中文显隐/播放操作区使用宽度响应布局，窄屏时分行；
- 功能1不查询音频、不推断缺失或播放状态、不实现播放器，宿主控件独占播放/暂停/继续与确认行为；
- 合成 `story-docx-v1` 解析→去编号测试覆盖全加粗标题、相邻加粗 runs、英中配对、`A0001`/`A10000` 跨段顺序及正常年份/小数保留；旧编号文档兼容规则未收窄。
- v0.7.0 书架重构为标题/导入区和文章卡片列表；卡片分层显示最多两行标题、合法范围内的上次阅读段落、目标数、继续学习和重命名/删除次级菜单；
- 阅读页把标题/工具、全文播放、段落元信息、正文、本段中文/播放、生成范围和默写区拆分；段号使用独立细蓝标记，不再与目标数、范围按钮和正文首行混排；
- 中文显隐和本段播放槽使用 `FlowRow`；320dp 使用 16dp、360dp及以上使用20dp水平留白，内容宽屏居中且最大约720dp；长标题最多两行，用户文章字号不缩小；
- 底部 `readingContent` 仍最大180dp；可展开播放器归语音宿主，本模块未增加播放器内容或改变槽签名；
- `WordMemoryFeature` 不再嵌套完整 `WordMemoryTheme`，正式配色继承根 App `MaterialTheme`；模块内 fallback 主题未作为公共入口包裹；
- 公共签名、Room 2/MIGRATION_1_2、DOCX/parser/cleaner、长按查词、默写、十档字号、显隐和阅读位置均未改变。

## 0.5.1 用户反馈与根因边界

- 用户报告“朗读打开后实际不能用”，并不是单纯的文案误解。
- 授权截图中底部显示“朗读·第1段”，说明截图时范围状态已到达宿主槽，但这不证明生成、结果保存或播放链成功。
- 功能1可确认的源码根因：v0.5.0 直接将包含 `A0001.` / `1048.` 的 `segment.englishText` 交给回调/槽，因此学习编号会进入语音文本；v0.5.1 已在本模块修正。
- “朗读完全不可用”的最终根因未在本模块确定：尚需总控在集成宿主与语音任务中检查“生成朗读”点击、请求、返回结果及播放状态。

## 验证边界

| 项目 | 当前状态 |
|---|---|
| 文件与依赖配置完整性检查 | 已完成 |
| 两份 Word 模板的独立结构检查 | 已完成，不等同于 App 运行验证 |
| D 盘工具链 | 已安装并验证：Temurin JDK 17.0.20、Android SDK 36、Build Tools 36.0.0、Platform Tools、Gradle 9.5.0 |
| Kotlin/Android 编译 | 已验证：v0.7.0 Library `assembleDebug` 成功并生成 AAR |
| JVM 单元测试 | v0.7.0 仅新增 `WordMemoryLayoutTest` 2项通过、0失败、0跳过；v0.6.0全部39项历史证据沿用，本轮未重跑parser或生成器fixture测试 |
| Android 仪器测试源码 | v0.7.0 新增 `WordMemoryResponsiveLayoutUiTest`，覆盖360dp书架及320dp/大字号阅读布局；全部Android测试源码 `compileDebugAndroidTestKotlin` 成功，但未在设备执行 |
| Android 仪器测试运行 | 尚未运行：2026-08-23 无已连接设备 |
| 模块 APK 边界 | 已验证：功能目录 APK 数量为 0；只能生成 AAR |
| AAR 产物 | `build/outputs/aar/feature-01-word-memory-debug.aar`，297611 bytes，SHA-256 `614181715F9B033A9525CD52836D52B0D6DE11E9ED6D0B1CB02BA2A259A9026F` |
| App APK 生成与签名 | 由总控负责；历史v0.3.0 test.002已签名归档并获用户验收；本轮未生成新APK |
| v0.1.0 真机核心流程 | 用户确认通过：2026-08-23 报告此前提供的测试清单全部正确 |
| v0.2.0 覆盖安装与字号交互 | 用户确认通过：2026-08-24 已验证可用、无问题 |
| v0.3.0 长按取词实机手势 | 用户于 2026-08-24 概括确认 test.002 其余验收正常；总控无设备且无逐项证据 |
| v0.4.0 朗读选择实机交互 | 未验证；本轮只有模块自动测试和编译证据 |
| v0.5.0 原页底部槽/边看边听 | 未实机验证；滚动状态为结构性保留证据，触摸、旋转、生成和播放待总控集成后验证 |
| v0.5.1 首段点击与去编号 | 编号清理已有 JVM 执行证据；点击→槽为 Android UI 测试源码编译证据，未在设备执行；生成/播放不在本模块内 |
| v0.6.0 全文/本段直接播放入口 | 公共接口、响应布局和接线测试源码已编译；无设备执行，不声称触摸、窄屏/大字体视觉、宿主播放状态或声音通过 |
| v0.7.0 书架/阅读布局 | 布局策略JVM测试与320/360dp Compose测试源码编译通过；无设备执行，不声称长标题、大字号、FlowRow换行或根主题视觉已实机通过 |
| `story-docx-v1` | 仓库内合成单元 fixture 已通过；生成器实际 builder 的最终合成 DOCX 也已完成一次定向 parser→cleaner 比对，详见下节；两者都不等同实机导入或朗读验收 |

验证过程记录：首次 `compileDebugAndroidTestKotlin` 因当前 Compose 测试库不提供 `assertExists` 扩展而失败；仅将测试存在性断言改为同版本支持的 `fetchSemanticsNode`，随后按相同任务完整重跑并成功。主功能实现未因该失败改用替代行为。

## 生成器最终合成 fixture 定向补验（2026-10-14）

- 只读取总控授权的两个精确外部文件，没有扫描目录、读取 Skill/词库或把 fixture 复制进 Git：
  - `D:\Codex_Project\Codex_EnglishApp\short-story-generator\fixtures\story-docx-v1\20261014\（A0001-A0004）20261014.docx`
  - `D:\Codex_Project\Codex_EnglishApp\short-story-generator\fixtures\story-docx-v1\20261014\（A0001-A0004）20261014.expected.json`
- DOCX 实测大小为 37191 bytes，SHA-256 为 `18CC2A65BC64798A26A6C86438CAF118DDF20A712AEEB02796108A00276885F5`，与总控简报及预期 JSON 一致。
- 新增 `GeneratorStoryDocxFixtureTest`，通过环境变量定向启用外部 fixture；未配置路径的普通模块运行会跳过这一项，避免把仓库测试永久绑定到项目外文件。定向运行必须显式传入两个授权路径，不能把“跳过”记为通过。
- 测试实际走当前 `DocxNotebookParser` 和 `prepareReadingParagraph`，核对 `story-docx-v1`、标题 `The 2026 Compass`、2 个学习段、4 个目标、显示正文逐段不变、纯净英文逐段与预期 JSON 完全一致，并确认 `2026`、`3.14` 保留。
- 精确执行命令如下；只运行新增测试类，没有重复原 39 项：

```powershell
$env:WORD_MEMORY_GENERATOR_FIXTURE_DOCX = 'D:\Codex_Project\Codex_EnglishApp\short-story-generator\fixtures\story-docx-v1\20261014\（A0001-A0004）20261014.docx'
$env:WORD_MEMORY_GENERATOR_FIXTURE_EXPECTED = 'D:\Codex_Project\Codex_EnglishApp\short-story-generator\fixtures\story-docx-v1\20261014\（A0001-A0004）20261014.expected.json'
& 'feature-01-word-memory\tools\test-module.ps1' -Tasks @(':feature-01-word-memory:testDebugUnitTest', '--tests', 'com.xuesui.englishapp.docx.GeneratorStoryDocxFixtureTest')
```

- 最终结果：`1 test / 0 failures / 0 errors / 0 skipped`，测试时间 0.137 秒；功能目录 APK 数量仍为 0。
- 首次定向编译因 Android 单元测试编译环境不提供 `Files.readString` 而失败；仅将测试 JSON 读取改为兼容的 `Files.readAllBytes + UTF-8`，随后使用相同 fixture 和相同定向任务重跑成功，产品源码未修改。
- 证据边界：这证明实际 builder 合成 DOCX 与当前 parser→cleaner 契约相容；不证明系统文件选择器、Room 导入、界面、生成语音、播放或实机流程通过。本轮没有重建 AAR，也没有执行设备测试。

## 下一道门槛

v0.7.0 已完成书架和阅读页布局分区、操作换行、宿主主题继承及现有播放槽重新摆放，总控已提交99a9547并合入[saber1.4.0 test.001](../_manager/releases/app/v1.4.0/test.001/RELEASE.md)。整包已构建签名归档，下一步在设备验证320/360dp、长标题、大字号、按钮可达与换行、滚动位置、生成/播放分离及全部既有学习行为。功能对话停止等待设备反馈，不自行提交、签名或发版。

历史v0.6.0交接：总控提交519c487，39项JVM、Android源码编译和AAR证据沿用；当时AAR 290911 bytes，SHA-256 `B0130A06EEE983F57BE016AD07902EFBD0A94E3AFADBF64E32D5437D993931B2`。后续实际builder fixture定向测试提交bb5691e，1项非跳过通过，产品源码未变。该版根App播放控件接线及18项宿主测试已通过，最终APK见总控1.3.0发布记录；不能当作本次0.7.0设备验收。

历史v0.5.1交接：提交1453bdb，AAR 275840 bytes，SHA-256 `1B5D84832CCF57E9D2847AA79C699A74C6721135F9D5546A443575D818149EA3`。该阶段修正编号输入并补首段UI测试源码，当时尚待语音修复/设备反馈；不因本模块完成追溯结案。2026-10-14用户现概括反馈语音基本正常，不替代本次0.6.0新增入口验收。

历史文档合并说明（2026-09-23）：README 原“长按手势尚未在设备上验证”是较早阶段状态；以本文件已登记的用户概括确认为准，但仍没有总控设备执行或逐项手势证据。2026-08-24 已验收的 v0.2.0 基线保持不变。
