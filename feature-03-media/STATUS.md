# 当前状态

**2026-12-15 · feature-03-media 0.2.1** 已集成到 [Android 2.1.0 test.002](../_manager/releases/app/v2.1.0/test.002/RELEASE.md)，待用户真机验收。本工作区 0.2.0 后的媒体模块差异。导入、恢复、存储布局和公开接口不变，无数据库迁移或依赖变更。播放只锁定已安装的不可变版本，按段在 Media3 数据源打开前核对清单版本、段落身份、长度、WAV 和 SHA-256。主动预备仅提前绑定下一段、读取 WAV 头，不复用校验成功的文件哈希。切换取消旧准备，最后一个打开操作退出后才允许回收。进度流只供播放条、唱片与时间轴使用，定时刷新只在播放时运行。

### 同负载基线与复测

使用授权 118 段真实样包，临时安装，fake gateway，Windows JDK 17 离线 JVM。每组先预热 3 次，再测 20 次，中位数取第 10、11 项均值，P95 取第 19 项。单段按固定顺序分散取样，全文取首段。计时范围为取得文章和版本至可打开目标 WAV（旧版 acquire，新版 acquire + verify）。WAV 数量和字节按实际校验路径及对应文件长度累计，不含头部额外读取。无正文输出。

| 负载 | 中位数 ms 旧 → 新 | P95 ms 旧 → 新 | WAV 校验次数 旧 → 新 | WAV 哈希字节 旧 → 新 |
| --- | ---: | ---: | ---: | ---: |
| 单段 | 273.603 → 24.410 | 324.813 → 28.954 | 2360 → 20 | 3187255840 → 27040480 |
| 全文首段 | 253.587 → 18.526 | 274.648 → 22.775 | 2360 → 20 | 3187255840 → 25992880 |

执行 `:feature-03-media:testDebugUnitTest` 按类筛选，另执行 `:feature-03-media:compileDebugAndroidTestKotlin`，均使用 `--offline --configure-on-demand --no-daemon --no-configuration-cache --max-workers=2`。仅样包测试显式设置 `SABER_MEDIA_BENCHMARK=118`。日志位于模块 `build/reports/`。

- `media-020-before.log` 保存改动前 PlaybackPerformanceTest 基线。新版 `media-021-after.log` 对应 PlaybackPerformanceTest 1 项、MediaStoreTest 19 项与 PlaybackQueueTest 7 项。
- `media-021-switch.log` 对应 PlaybackRevisionTest 5 项，覆盖 118 段、30 次快切准备、取消与引用释放、预备后同大小音频损坏、格式与文件缺失、文章与版本错配、打开时并发替换。新版累计 32 项通过，0 失败、0 错误、0 跳过。最终 Android 测试源码编译通过。

未执行设备测试。以上耗时不含实际数据库、Media3 构建列表、后续自动缓冲、解码和出声。Media3 每次重新打开文件都会再校验，已缓冲数据不重复读取。请总控在集成后验证实际首响、连续播放、损坏段切入、暂停与空闲回调、快速切换和通知锁屏。本轮未制作交付包。

## 0.2.0 历史交接

**2026-12-12 · Android 2.1 / feature-03-media 0.2.0 · ready_for_integration**。对应总控下发的 `841d085` 后本工作区媒体模块差异。总控可直接沿用 `MediaMiniPlayer()`、`MediaPlayButton(...)` 和原服务接线。播放器继续使用 Media3 1.11.1，新增 Compose 动画和 Android UI 测试依赖使用工程已有 BOM。学习包协议、存储、数据库及权限没有变更。

播放条随选曲出现，沉浸听读页支持当前段定位、队列选段、译文显隐、倍速和段内进度调节。进度提交前核对 Media3 当前条目标识和 seek 能力，切段、音频更新及暂停状态均由现有播放器管理。

定向验证在本 worktree 运行 `:feature-03-media:testDebugUnitTest --tests com.xuesui.englishapp.media.PlaybackQueueTest :feature-03-media:compileDebugAndroidTestKotlin :feature-03-media:bundleReleaseAar`。最终离线构建成功。7 项 JVM 测试通过（0 失败、0 错误、0 跳过），覆盖单段结束、全文重播、相邻/越界、暂停切段、取消与旧拖动、未知时长和时间钳制。日志 `build/reports/android-2-1-player.log`，结果 `build/test-results/testDebugUnitTest/TEST-com.xuesui.englishapp.media.PlaybackQueueTest.xml`。

新增 `PlayerAccessibilityTest` 编译通过，测试使用真实界面组件和合成播放状态，覆盖空闲折叠、按钮语义、无障碍进度操作、队列当前项及收起保持暂停。本轮设备执行、TalkBack、动画开关、窄屏/横屏/大字体实看、跨标签连续播放与锁屏控制待总控集成验收。既有导入和后台服务证据沿用。

0.2.0 产物 `build/outputs/aar/feature-03-media-release.aar`，220479 字节，SHA-256 `194ccafe8f4d8b745019701b6443a52d6fb5e476def447d16f86c77927419c3e`。检查 AAR 内 JNI、.so、.apk 条目共 0 项。

## 0.1.0 历史交接

目标 **0.1.0**，状态 **ready_for_integration**。本轮实现基于总控初始化 `0917d1f942864090799bdc2dd859a68ccb207122`；功能对话未执行 Git，最终差异由总控登记。仅维护 `feature-03-media` 的源代码、测试与文档；模块完成不等于 App 集成、正式发布或设备验收。

## 2026-11-08 Studio 真实产物互通测试补充

总控消息确认：0.1.0 本体及原 54 项证据已接收，提交 `d1ca2d0` 并合入主线。本次仅新增 `src/test/java/com/xuesui/englishapp/media/StudioPackageInteropTest.kt` 和本节，生产实现、公共接口、数据库与既有证据不变。

新增唯一测试 `studioExportImportsIdempotentlyAndBuildsFullParagraphPlaylist`：沿用生产 `MediaStore`/`PackageValidator` 和 fake gateway，验证完整校验/安装、gateway 文档及文章/段落/干净英文哈希与清单一致、重复导入的学习 ID/状态保留，以及完整有序自然段播放列表。

仅当 `SABER_STUDIO_INTEROP_PACKAGE` **完全等于** `D:/Codex_Project/Codex_EnglishApp/_manager/local/dual-end-interop/studio-smoke.saber.zip` 时读取该只读产物；未显式启用或文件缺失通过 JUnit Assume 标记跳过，不等待。真实内容只在临时测试安装与内存中使用，安装在 finally 清理；不作为仓库 fixture，不输出正文/词条，异常消息与 cause 统一屏蔽，仅报告固定检查阶段和异常类型。

仅执行 `:feature-03-media:compileDebugUnitTestKotlin --configure-on-demand --no-daemon --no-configuration-cache --max-workers=2`，授权工具链与 hosts 同下。最终 **BUILD SUCCESSFUL**（29s；18 actionable tasks，1 executed / 17 up-to-date），日志 `build/reports/studio-interop-compile.log`。没有运行测试、检查/读取私有包、轮询产物或重跑原 54 项；没有重新生成 AAR/APK，原 AAR 证据继续沿用。

实际互通结果仍待总控在产物就绪后设置上述环境变量，定向执行 `:feature-03-media:testDebugUnitTest --tests com.xuesui.englishapp.media.StudioPackageInteropTest`；本次编译成功不记为真实学习包互通通过。完成后主动一次报告并等待总控。

## 已完成与接口

- 学习包流式输入/解包限额、严格 JSON、ZIP 中央/本地头与路径/链接/重复/加密/多卷检查、CRC/SHA/身份绑定、24kHz 单声道 PCM16 WAV 校验及空间预留。
- 私有不可变 revision、fsync/原子发布、持久 journal、幂等重放、失败与取消清理、同内容复用原学习 ID/状态；活动指针切换与播放 lease 共同保护旧成功音频。全部导入 IO 在后台，新增合成故障注入证据。
- 固定公开 `MediaRuntimeHost`、`MediaPlayButton`、`MediaMiniPlayer`、`importStudyPackage`。新增显式 `recoverStudyPackages`/`removeStudyPackageAudio` 供宿主生命周期及删除钩子使用；具体所有权、事务窗口、清理规则和接线只维护在 `README.md`。
- 纯 Media3 1.11.1 Service/Session：本段结束即停、全文列表、后台控制接线、seek、倍速、切段、重播；沉浸 UI 的目标强调/译文显隐。首次打开不出声，离页不释放，缺音频提示“请从电脑导入学习包”。
- 公共 study-contracts 未修改；只依赖公共 DTO/Gateway，无功能1或词典 DB 访问、旧生成 runtime、模型/生成队列/推理/JNI。

## 本轮验证

使用授权的 JDK17 / SDK36 / Gradle9.5.0，`JAVA_TOOL_OPTIONS=-Djdk.net.hosts.file=D:/Codex_Project/Codex_EnglishApp/_manager/tools/gradle-hosts.txt`。执行：

```text
gradle.bat :feature-03-media:testDebugUnitTest :feature-03-media:compileDebugAndroidTestKotlin :feature-03-media:bundleReleaseAar --configure-on-demand --no-daemon --no-configuration-cache --max-workers=2
```

最终 **BUILD SUCCESSFUL**（47s；63 actionable tasks，9 executed / 54 up-to-date）。早期 SDK 常量/sourceSets 不兼容已在本模块修正，最终编译无 Kotlin 警告。

| 测试类 | 数量 | 失败/错误 |
| --- | ---: | ---: |
| PackageValidationTest | 30 | 0 / 0 |
| MediaStoreTest | 19 | 0 / 0 |
| PlaybackQueueTest | 5 | 0 / 0 |
| 合计 | **54** | **0 / 0** |

覆盖共同 UTF-16/非 BMP 身份 fixture、普通数字、标题/正文身份差异、错误 ZIP/JSON/哈希/WAV/清单/路径/重复/链接/磁盘、原始/展开/单文件/空间限额、真实 Job 取消、WAV 取消与恢复读取限额；导入各提交点故障恢复、已提交文档幂等、旧音频替换失败保护、并发导入、重复学习状态、播放引用回收、单段/全文列表及 seek/fence。

证据：`build/reports/final-build.log`、`build/reports/tests/testDebugUnitTest/index.html`、`build/test-results/testDebugUnitTest/TEST-*.xml`。Android 测试源码 `src/androidTest/.../MediaAndroidTest.kt` 已编译，覆盖实际公开导入/IO、私有目录、Service/MediaController 静默启动、单段/全文结束与 transport 控制；**没有运行设备测试**。

## AAR 交付

- 版本：feature-03-media **0.1.0**（模块交付，未正式发布）。
- 文件：`build/outputs/aar/feature-03-media-release.aar`。
- 大小：**188175 bytes**。
- SHA-256：`a685fe4085da4c5b7b360ad11f5c5ad5313803467ea60972cbdca0388178a50d`。
- 检查本 AAR ZIP 条目：无 `jni/`、`.so` 或 `.apk`；classes.jar 无 modelprobe/Qwen/GenerationService/RunStore 类。
- AAR manifest 仅 FOREGROUND_SERVICE、FOREGROUND_SERVICE_MEDIA_PLAYBACK、WAKE_LOCK；唯一 Service 类型为 mediaPlayback，exported=false，无 launcher。
- 本模块 build 目录无 `.apk`；未签名、未调整 App 版本或根宿主，未提交/推送。

## 总控后续与验收边界

1. 接收本模块差异并提交，宿主增加 module 依赖、公共 gateway 注入、根 Host、阅读页本段/全文按钮、迷你播放器、ZIP 文件选择及导入反馈/必要通知权限；学习文档删除时调用音频删除钩子。功能1 gateway 证据由对应任务提供，本模块只使用 fake gateway 验证。
2. 总控负责旧生成接线退出、旧生成数据的精确清理、App 版本/签名/APK、架构集成边界与新增调用链验证；本模块未进入旧存储。
3. 接真实 Studio 包验证两端互通、手机文件选择/重复导入/损坏/不足空间/进程终止恢复；验证实际后台/通知/锁屏、音频焦点/耳机拔出、系统回收、读页切换、seek/倍速/切段，以及旧学习/词典数据保护。没有真实设备/用户结果，不提高验收级别。
4. v1 限额内普通 ZIP 与 Python 本地 force_zip64 extra 已支持；不支持 ZIP64 中央目录（v1 所有大小/条目上限均不需要这种目录）。已验证候选在磁盘上后来损坏时，恢复会保留 journal 报错，避免静默覆盖或删除旧成功数据；处理规则见 README。

交接后停止，等待总控；本次一般完成仅主动发送一次完整报告。
