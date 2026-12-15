# 功能 2 当前状态（Android Library）

更新时间：2026-12-15

## 0.4.1 离线查词性能

已集成到 [Android 2.1.0 test.002](../_manager/releases/app/v2.1.0/test.002/RELEASE.md)，待用户真机验收。2026-12-15，b83b 功能目录增量。无数据库迁移、公共契约、依赖或界面改动。

精确查询从上次建立索引的位置继续，到首次命中为止。后续查询保留同一规范键的最早源位置。首次需要建议时，按首个或前两个 UTF-16 单元分桶，再核对完整前缀。精确索引每键用两个 Int，每种已使用的前缀索引另用一个 Int 和固定桶表。单次首次未命中可能遍历剩余键。按块读取、重定向限制及 WebView 资源规则保持不变。

查询协调器按词典 ID 和输入复用已改写词条、未命中与建议，最多 96 项、估算载荷 2 MiB。MDD 资源最多 32 项、1 MiB，超过 256 KiB 的单个资源跳过缓存，缓存字节与调用者隔离。载荷预算包括键及字符串的 UTF-16 字节估算，不含对象开销。每次同步时按 MDX 与有序 MDD 的路径和哈希检查版本，变化或停用时清除对应缓存和引擎，关闭时全部释放。标签、排序、字号使用当前配置。

### 同机 JVM 对照

2026-12-15 在 b83b 的 0.4.0 代码上先运行 `DictionaryPerformanceTest`，修改后用同一脚本和负载单独复测。柯林斯与牛津共 94,637 个键，单次最大文件读取 93,792 bytes。时间为 JVM 毫秒，P95 使用最近秩，分配量为整组测试线程累计字节，调用次数在引擎接口处统计。未记录正文。

重开首查预热 3 次，每次新建协调器、打开两本词典、查询 apple 并关闭。保留 JVM 和文件系统缓存。其余组共用重新打开的同一组引擎。连续查词先轮查两轮，抽样取每本 8 个等距键，重复未命中沿用上一组末词，CSS 每本取首个匹配资源。复现时在工作树根目录执行下列命令，若沿用相同筛选条件可给测试任务加 `--rerun`。

```powershell
$env:SABER_DICTIONARY_BENCH='1'
& '.\feature-02-dictionary\tools\test-module.ps1' -Tasks @('--offline',':feature-02-dictionary:testDebugUnitTest','--tests','*DictionaryPerformanceTest')
```

| 负载 | 次数 | 旧版中位 / P95 | 旧版分配量 | 精确 / 前缀 / 资源调用 |
|---|---:|---:|---:|---:|
| 双词典重开首查 | 21 | 28.8664 / 64.6547 | 317793248 | 42 / 0 / 0 |
| 连续轮查 16 词 | 160 | 5.4453 / 10.5634 | 462628816 | 320 / 0 / 0 |
| 键表等距抽样 | 80 | 4.0295 / 7.8225 | 130060272 | 160 / 20 / 0 |
| 不同未命中 | 100 | 7.6768 / 10.8846 | 276085608 | 200 / 200 / 0 |
| 重复未命中 | 100 | 7.4137 / 9.3291 | 276014464 | 200 / 200 / 0 |
| 两本交替取 CSS | 100 | 0.3374 / 0.7132 | 15797088 | 0 / 0 / 100 |

| 负载 | 次数 | 新版中位 / P95 | 新版分配量 | 精确 / 前缀 / 资源调用 |
|---|---:|---:|---:|---:|
| 双词典重开首查 | 21 | 33.2041 / 39.2822 | 275721640 | 42 / 0 / 0 |
| 连续轮查 16 词 | 160 | 0.0203 / 0.1163 | 204032 | 0 / 0 / 0 |
| 键表等距抽样 | 80 | 0.0141 / 2.3450 | 5944208 | 32 / 0 / 0 |
| 不同未命中 | 100 | 0.0340 / 1.3251 | 764808 | 200 / 200 / 0 |
| 重复未命中 | 100 | 0.0066 / 0.0254 | 137776 | 0 / 0 / 0 |
| 两本交替取 CSS | 100 | 0.0043 / 0.0079 | 1779488 | 0 / 0 / 2 |

两版抽样均有 20 次只有一本命中，前缀调用由 20 降至 0。连续轮查体现已预热结果的复用。不同未命中仍各执行 200 次精确与前缀查询，可单独观察索引效果。双词典重开首查中位数增加 4.34 ms，P95 降低 25.37 ms，不能断言冷启动普遍加速。重开组累计分配减少约 42 MB。负载结束时保留两本词典与缓存，GC 后堆增量由 8,138,512 增至 9,271,416 bytes（约增加 1.08 MiB）。GC 与宿主负载会影响单轮数字。这里未测 Android 进程冷启动、UI 渲染、峰值 RSS 或设备体验。

### 定向验证

基准单独执行 1 项通过，汇总数值保留在上表。随后 9 个测试类共 44 项 JVM 回归通过，失败、错误、跳过均为 0。覆盖索引与线性结果对照、重复键首项、偏移截断、跨词典建议、缓存预算和失效、真实词典及 HTML、重定向、损坏文件、入口与 WebView 安全策略。XML 位于 `build/test-results/testDebugUnitTest/`，以末次回归为准。4 个 Android 测试源码文件编译通过，未运行仪器测试。未打包，脚本只检查了已有 AAR。

```powershell
& '.\feature-02-dictionary\tools\test-module.ps1' -Tasks @('--offline',':feature-02-dictionary:testDebugUnitTest','--tests','*KeyIndexTest','--tests','*RealDictionaryCompatibilityTest','--tests','*DictionaryQueryCoordinatorTest','--tests','*RedirectGuardTest','--tests','*DictionaryWebSecurityPolicyTest','--tests','*DictionaryHtmlRewriterTest','--tests','*RealDictionaryHtmlCompatibilityTest','--tests','*CorruptDictionaryGateTest','--tests','*DictionaryFeatureContractTest',':feature-02-dictionary:compileDebugAndroidTestKotlin')
```

## 历史阶段 · 0.4.0 / Android 2.1

`ready_for_integration / awaiting_manager_build`。来源为总控登记的 `841d085`。词典使用宿主明暗配色，搜索草稿可以独立清除。结果选择、建议和排序控件使用局部短动效。管理返回保留有效的词典标签和当前正文视图。

| 定向验证 | 本轮证据 |
|---|---|
| JVM | 25 项通过，失败、错误、跳过均为 0。入口契约 7 项、查询协调 7 项、WebView 策略 11 项。XML 在 `build/test-results/testDebugUnitTest/`。 |
| Android 测试 | 4 个源码文件、16 项编译成功，其中布局测试 6 项。新增深色界面用例使用合成词条检查管理往返、草稿清除、单 WebView 与阅读位置。仪器测试未执行。 |
| 构建 | `BUILD SUCCESSFUL`，37 tasks，10 executed、27 up-to-date。功能目录 APK=0，AAR native/JNI=0。 |
| AAR | `build/outputs/aar/feature-02-dictionary-debug.aar`，493,984 bytes，SHA-256 `E26DBA2FF14ECE57EEE017BE9DAF620D49B809466782CF33050CC9522666017F`。 |
| 契约及数据 | 公共 Compose 入口沿用现有签名，数据库为 Room 2，本轮迁移数为 0。 |

使用 `tools/test-module.ps1 -Tasks` 运行模块的 `testDebugUnitTest`（以 `--tests` 选择上表三个测试类）、`compileDebugAndroidTestKotlin` 和 `assembleDebug`。首次获取已有协程依赖时 Maven Central 出现 TLS 握手错误，成功构建仅为该进程传入 `-Dhttps.proxyHost=127.0.0.1` 与 `-Dhttps.proxyPort=7897`。

设备验收待办为宿主明暗主题与读屏、关闭系统动画、真实词典的脚本/滚动/发音，以及从文章长按查词后一次返回原位。解析许可与真实词典扫描沿用已有证据。

## 历史阶段 · 0.3.0 / saber 1.4.0

- 功能版本：`0.3.0`，目标集成 saber `1.4.0`。
- 状态：`integrated / awaiting_user_device_validation`；总控已提交6402e84并合入[saber1.4.0 test.001](../_manager/releases/app/v1.4.0/test.001/RELEASE.md)，整包已构建签名归档，设备未执行。
- 本轮来源为总控登记的 `de23797`，仅改 Compose 查询/结果/管理布局、UI 测试及功能文档；未执行 Git。
- 查询页区分页头/搜索、词头/发音、词典标签和正文；长词头及按钮可换行，顶部大字号内容可滚动，正文拥有独立可见区域。
- 管理页使用纵向卡片，长名称完整换行，启停、排序、字号和删除各自成区；字号对话框只改排版，保存/取消、十档映射与删除确认继续使用原逻辑。
- 直接使用宿主 MaterialTheme，留白 16/20dp、圆角 16dp、轻边线、主要触点至少 48dp，宽屏内容居中且不超过 720dp；宿主负责 system bar/bottom bar inset。
- v0.2.1 受控内部链接和脚本兼容、词典 CSS 与逐词典字号继续保留。解析、资源、HTML 改写、音频、导入、Room v2/迁移和公共 DictionaryFeature 签名未修改。

## v0.3.0 验证与产物

命令（本 worktree，使用既有授权 hosts 文件）：

```powershell
& 'feature-02-dictionary\tools\test-module.ps1' -Tasks @(
  ':feature-02-dictionary:testDebugUnitTest',
  '--tests', 'com.xuesui.englishapp.dictionary.DictionaryFeatureContractTest',
  ':feature-02-dictionary:compileDebugAndroidTestKotlin',
  ':feature-02-dictionary:assembleDebug'
)
# UI 测试 API/视口定位与空词典提示优先级收尾后的最终增量编译：
& 'feature-02-dictionary\tools\test-module.ps1' -Tasks @(
  ':feature-02-dictionary:compileDebugAndroidTestKotlin',
  ':feature-02-dictionary:assembleDebug'
)
```

| 项目 | 2026-11-07 结果 |
|---|---|
| Gradle | 定向回归 BUILD SUCCESSFUL，37 tasks：12 executed、25 up-to-date；最终增量编译 BUILD SUCCESSFUL，31 tasks：6 executed、25 up-to-date |
| 受影响 JVM 契约 | 7 tests，0 failures/errors/skipped；覆盖 FULL→QUICK、新查询、安装门槛、一次关闭与字号草稿 |
| Android 测试源码 | 4 个 Kotlin 源文件、15 项测试编译成功；新增 UI 5 项，未在设备执行 |
| UI 用例范围 | 管理页 320dp/200% 与 360dp/150% 字号、长名称换行、启停/排序/字号保存取消/删除确认可达；查询页 360dp/200% 长词头与长标签、搜索和发音回调及正文分区；QUICK 继承管理态时系统/页面返回共用一次关闭 |
| AAR | `build/outputs/aar/feature-02-dictionary-debug.aar`，480,961 bytes |
| AAR SHA-256 | `DFCD2059E82FB745F995EF7C7FC4A268C5EBB6B37A8A62F0321D873CA6D0B463` |
| 模块边界 | Android Library 不变；AAR Manifest 无 Activity，native/JNI=0，功能目录 APK=0 |
| 数据库/公共契约 | Room 2 与 `MIGRATION_1_2`、`DictionaryFeature(...)` 均无变化 |
| 未覆盖 | 无 Android 设备，新增 UI 用例只编译；未进行视觉、仪器或用户实机验收 |

- 首次沙箱执行在 Gradle 启动时无法加载 `native-platform.dll`，未进入源码编译；经平台授权在沙箱外执行同一命令后成功。
- 新 UI 测试使用当前 Compose `junit4.v2` API，4 个源文件/15 项测试已编译；最终只涉及外围显示条件的小改动未改变测试源码，AndroidTest 编译任务为 up-to-date。7 项入口契约结果继续适用，未重复运行无变化用例。
- 仅增加 BOM 管理的 AndroidX Compose UI 测试依赖：`androidTestImplementation(ui-test-junit4)` 与 `debugImplementation(ui-test-manifest)`；测试宿主不进入生产源码/本 AAR Manifest，无新解析或音频依赖。
- 入口测试 XML：`build/test-results/testDebugUnitTest/TEST-com.xuesui.englishapp.dictionary.DictionaryFeatureContractTest.xml`。本轮未复跑未受影响的 63 项旧全套；其清晰证据沿用既有总控记录和下列审计入口。

## 既有 v0.2.1 结构证据（沿用，未重新审查）

| 词典 | 抽样内部机制 | 事件/脚本机制 | 结论 |
|---|---|---|---|
| Collins | `entry:` 1307、相对链接 517 | 事件 0、脚本 0、MDD `.js` 0 | 静态内部链接默认兼容 |
| Oxford9 | `entry:` 553、相对链接 524 | `onclick` 386，均为 `className`；脚本文件与 MDD `.js` 0 | 需要受控内联 JavaScript |

只记录结构计数，没有记录或复制词典正文。本轮未读取私人词典，未重新扫描其链接或脚本。受控文档继续默认兼容内部路径/query/fragment、相对链接、自定义词典 scheme 与内联事件；外部网页、file/content/intent/跨应用访问仍隔离，不新增 JS Bridge。

## v0.3.0 交接记录

本轮已完成一次 FEATURE_MILESTONE 汇报并由总控接收，功能任务停止等待设备反馈。共享根主题/系统栏留白接线与 saber 1.4.0 候选构建已完成；设备需验证窄屏/大字号/长名称、管理操作、真实 CSS/正文和快速查词一次返回原阅读位置。不以模块或整包编译替代视觉实机。

## 历史验收与证据入口

- 总控既有记录确认 v0.2.1 已完成增量审查、独立模块复测与主线集成，App 1.0.0 test.002 已签名归档；其历史状态不是等待构建，没有新增设备通过结论。
- v0.1.1 随 App v0.3.0 获用户概括验收；历史接受 F02-LINK-001/F02-AUDIO-001，随后按用户授权在 v0.2.0/v0.2.1 实施。App 1.0.0 test.001 内部链接实机失败历史保留。
- v0.2.1 自动与结构证据：[V0.2.1_INTERNAL_LINK_COMPATIBILITY_AUDIT.md](V0.2.1_INTERNAL_LINK_COMPATIBILITY_AUDIT.md)；v0.2.0：[V0.2.0_AUDIT.md](V0.2.0_AUDIT.md)。
- 初版交接：[MILESTONE_3_HANDOFF.md](MILESTONE_3_HANDOFF.md)；解析来源与许可：[MILESTONE_1B_AUDIT.md](MILESTONE_1B_AUDIT.md)、[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。既有审计继续保留，本轮未重新审查未变化内核。

## 历史 v0.2.1 自动验证（2026-08-26）

以下为此前总控接收的历史表格；1 Application / 2 Library 是当时尚未集成语音的范围，不能替代当前整包边界。原 mdict-java/lzo-core GPL 路线仍停止；项目自有纯Kotlin/JVM解析内核的MIT来源证据继续沿用。

| 项目 | 当前状态 |
|---|---|
| 模块与边界 | 唯一公共Compose入口；DAO、实体、解析器和内部页面未公开；1个Application、2个Library |
| JVM 单元测试 | 强制复跑 63 tests，0 failures/errors/skipped；37 tasks 全部 executed |
| 真实词典兼容 | Collins/Oxford9内部链接精确命中；Oxford9 `onclick/className`机制已结构验证；未记录正文 |
| Android 测试源码 | 3 个源码文件、10 项测试编译成功；无设备，未运行 |
| AAR | 468,724 bytes；SHA-256 `69931817087AFB9A500E09D0FFDFF25D1BCAF9B577A40E0313997C662D2223AD` |
| native/JNI | AAR 内 0 |
| APK | 功能目录 0；功能任务未生成 APK |
| 数据库 | 保持 Room 2 与既有 `MIGRATION_1_2`，无变化 |
| 公共契约 | `DictionaryFeature(...)` 签名不变 |
| 实机 | 无设备；不得宣称 v0.2.1 内部链接已在设备修复 |
