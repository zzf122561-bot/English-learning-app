# 纯媒体 0.1.0 开发简报

唯一回复对象 ENG-APP管理员 `01a024cb-1fba-7b23-a357-67eb2ad592b4`。用户已批准本任务与主动回复，模型 GPT-6.1 Sol / Max。完成/阻塞一次完整报告，含路径、证据、接口/数据库、风险、未覆盖、需总控动作，然后等待；发送被平台拒绝写 MANAGER_OUTBOX，不绕过。

可改仅自己 worktree 的 feature-03-media。只读根 AGENTS.md/PROJECT.md、公共 study-contracts 整目录、`_manager/DUAL_END_PLAN.md`、`_manager/REPORTING_PROTOCOL.md`、`D:/Codex_Project/Codex_EnglishApp/_manager/tools/gradle-hosts.txt`（仅构建hosts）。允许使用 D:/CodexData/android-toolchain 的 JDK17/SDK36/Gradle9.5；进程级 JAVA_TOOL_OPTIONS=-Djdk.net.hosts.file=上述文件，模块测试带 --configure-on-demand --no-daemon --no-configuration-cache --max-workers=2；不得读签名/local.properties 密钥配置。工具级审批照常遵守。

为提取已认可播放器，额外只读自己 worktree 中旧模块以下精确文件（不授权遍历其余实现）：
- `experiments/tts-device-probe/build.gradle.kts`
- `experiments/tts-device-probe/src/main/AndroidManifest.xml`
- `experiments/tts-device-probe/src/main/java/com/xuesui/englishapp/modelprobe/runtime/ManagedSpeechPlayback.kt`
- `experiments/tts-device-probe/src/main/java/com/xuesui/englishapp/modelprobe/runtime/SpeechMediaService.kt`
- `experiments/tts-device-probe/src/main/java/com/xuesui/englishapp/modelprobe/runtime/SpeechExpandedPlayer.kt`
- `experiments/tts-device-probe/src/main/java/com/xuesui/englishapp/modelprobe/runtime/AndroidAudioFactory.kt`
- `experiments/tts-device-probe/src/main/java/com/xuesui/englishapp/modelprobe/runtime/SpeechReadingPlayButton.kt`
- `experiments/tts-device-probe/src/main/java/com/xuesui/englishapp/modelprobe/runtime/SpeechInlineReadingFeature.kt`
- `experiments/tts-device-probe/src/main/java/com/xuesui/englishapp/modelprobe/features/reading/PlaybackIntent.kt`
- `experiments/tts-device-probe/src/main/java/com/xuesui/englishapp/modelprobe/features/speech/SpeechPlayback.kt`
不存在的路径报告并可独立重建等价纯播放能力；不得扩读引擎/功能1/词典/Skill。提取后换自身包，禁止依赖旧模块或把 generation/model/settings 搬进来。

按协议实现 importStudyPackage、MediaRuntimeHost、MediaPlayButton、MediaMiniPlayer（含点开沉浸页）。导入全部 IO 后台，zip 输入不可信，流式累计限额/哈希/WAV/空间/重复/路径/压缩炸弹；持久 staging 与 journal 可恢复，只有完整验证后调 gateway，最终切活动音频指针。并发导入/播放引用不可删正在播文件，更新失败保留旧指针。duplicate同内容复用原学习ID，不替换学习状态。

MediaSessionService 仅 mediaPlayback，保留音频焦点/耳机拔出暂停、离页后台、seek/倍速/切段；首次打开不自动出声，不生成/不下载。只需 playback 前台权限，宿主总控处理通知申请。使用原已锁 Media3 1.11.1，不为本轮换依赖。尽量复用已认可视觉/行为但切断旧 store/queue耦合。

模块独立持久音频索引可用 SQLite/原子文件，公开接口不透出实现；共享 DTO 只读，变更交总控。新增小范围单元测试覆盖身份/路径/错包/原子恢复/音频切换/单段结束/播放列表/取消；Android源码覆盖实际导入/Service必要链路并编译，不宣称无设备实机通过。只跑新增受影响测试，交 AAR+版本/大小/SHA/无APK/无JNI证据。完成后 ready_for_integration，停止等总控。
## 2026-11-08 总控接收与真实学习包互通补充

0.1.0 模块54项证据已由总控接收，提交 `d1ca2d0` 并合入主线；不重审/复跑未变实现。为覆盖尚未验证的 Studio→Kotlin 互通，只新增一项显式启用的 JVM 集成测试，沿用本模块 PackageValidator/MediaStore 与 fake StudyDocumentGateway。

- 精确只读授权 `D:/Codex_Project/Codex_EnglishApp/_manager/local/dual-end-interop/studio-smoke.saber.zip`。此文件将由总控从真实 Studio 导出后放置，属于用户私有测试产物，不复制/提交 Git。
- 测试仅在环境变量 `SABER_STUDIO_INTEROP_PACKAGE` 等于上述精确路径时运行；未提供时通过 JUnit Assume 标记跳过，不伪称真实包验证通过。文件尚未提供不构成阻塞，不循环等待。
- 验证真实 ZIP 可以通过本模块全部生产校验与文件安装；gateway 收到有效文档，共同身份/段数/去编号内容哈希与清单一致；同一包第二次导入沿用原 documentId，学习状态不变化；音频可以按自然段建立完整播放列表。不要将真实正文或词条写进报告/源码。
- 只修改本模块测试与必要状态证据；新增测试编译即可，实际读取包由总控在产物准备完成后定向执行。完成一次报告到总控 `01a024cb-1fba-7b23-a357-67eb2ad592b4` 后等待，不联系其他 Agent，不 Git/APK。
