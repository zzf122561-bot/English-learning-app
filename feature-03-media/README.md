# 学习包与播放器 0.2.1

Android Library。读取电脑导出的完整 `.saber.zip`，保存逐段音频，并提供一套 Media3 播放器与后台 MediaSession。没有手机生成、模型安装、下载或旧 runtime 依赖。协议唯一正文为 `../study-contracts/STUDY_PACKAGE_V1.md`；当前交付和证据见 `STATUS.md`。

## 宿主接线

宿主创建并复用同一个 `StudyDocumentGateway`，在根 Compose 中调用 `MediaRuntimeHost(documents)`。它只恢复未完成的导入，不启动声音。阅读页自然段调用 `MediaPlayButton(documentId, paragraphIndex, documents)`，顶部传 `paragraphIndex = null` 播放全文。在需要显示全局控制的位置调用 `MediaMiniPlayer()`，点击展开沉浸播放器；控件离页/收起不释放播放器。译文默认隐藏，可手动显隐，目标词在沉浸正文中加粗。

播放条在选中音频后出现。点击篇名展开听读页，点右上角队列可直接定位当前段或另选一段。可拖动本段进度、点按上一段或下一段、调整倍速；暂停时切段会继续保持暂停。返回键先退出队列，再收起听读页。宿主可以直接放置 `MediaMiniPlayer()`，空闲时该组件不占高度。

文件选择与通知运行时权限由宿主处理。取得内容流后在宿主的后台协程调用：

```kotlin
val result = importStudyPackage(context, inputStream, documents)
// result: documentId/articleId/created/paragraphCount
```

函数接管并关闭输入流，内部切到 IO dispatcher；异常提供中文原因，`CancellationException` 原样传播。不要把输入流绑定到短生命周期控件的关闭回调。首次进入与重启只恢复文件事务；只有明确播放操作会启动服务。

`recoverStudyPackages(context, documents)` 可供非 Compose 宿主显式恢复。`MediaRuntimeHost` 已调用同一恢复能力；正常 Compose 接入不必重复调用。

显式删除音频或在删除学习文档前，可调用 `removeStudyPackageAudio(context, articleId)`。它仅删除本模块活动音频引用，不改学习/词典数据库；正在播放的旧 revision 会保留至播放器释放。若该文章有待恢复导入，删除入口会明确拒绝，先恢复再删除。宿主删除文档时应保存其 articleId 并调用此钩子；媒体模块不订阅或直接访问功能1数据库。

## 校验与恢复

数据仅位于 App 私有 `noBackupFilesDir/study-media-v1`：

- `staging/` 保存有界输入 ZIP 和临时展开内容。原始与展开累计各 2GiB、音频 256MiB、原 DOCX 32MiB、document 16MiB、manifest 4MiB；最多 4096 段/4099 文件。展开前检查预计空间，流式写入持续保留 64MiB 余量，不按压缩声明分配内存。
- JSON 拒绝重复 key、BOM、无效 UTF-8/代理对、非有限数字、深度/节点超限。公共身份工具校验 NFC、UTF-16 范围、目标、文章/段落/干净英文哈希。
- ZIP 同时检查中央与本地头、磁盘/加密位、链接属性、重叠区域、固定路径、大小写/重复名称、单文件与累计实际展开量、CRC 和 SHA。支持 STORED/DEFLATE、data descriptor，以及 Python 小文件的本地 force_zip64 extra；v1 限额不需要 ZIP64 中央目录，遇到这种目录明确拒绝。
- WAV 验证 RIFF 长度、chunk 边界、PCM format 1、24kHz/1ch/16bit、byteRate/blockAlign、唯一非空 data 与帧数，允许标准额外 chunk。扫描与恢复哈希读取均支持取消。
- `revisions/<manifest-sha256>/` 为完整验证后的不可变包。文件 fsync、目录 fsync 与同文件系统原子 rename 后，才写 `journals/<revision>`。
- 持久 journal 先于文档 gateway 调用。gateway 按 articleId 幂等事务返回原学习 ID；随后原子替换 `active/<articleId>`，最后移除 journal。恢复只重放已完整验证 revision，未通过的内容绝不交给 gateway；临时 staging 与无引用孤儿在恢复中清理。

取消或失败发生在 journal 前时，清理本次暂存与未发布 revision；journal 后保留可恢复意图，重启/下次导入幂等重放。文档事务和活动指针之间允许一次可恢复窗口，因此“调用取消”不撤销已提交的完整导入。恢复中如果候选数据本身已损坏，会保留日志并明确报错，旧成功指针保持可用；应由宿主/维护流程处理损坏介质，不静默删除用户成功数据。

导入串行化使用进程内 Mutex 与文件锁；播放 lease 在同一临界区取得，活动音频切换不会删正在播放的 revision。只有 `ExoPlayer.release()` 完成后才关闭对应 lease，旧文件在无引用时回收。同内容重复导入复用学习 ID、不改标题/学习进度；标题、音色/速度不会改变文章身份，正文变化生成新文章身份。

原 DOCX 按清单校验与保存，手机使用 `document.json` 导入，不对源 DOCX 重新解析或改写。两端 DOCX/结构化内容等价由 Studio 导出侧负责。

## 播放与验收边界

播放取得文档后按文章身份锁定一个已安装版本。单段只检查所选音频，全文在播放时提前核对下一段的身份与容器头。每次 Media3 打开文件（包括缓冲、重播和需要重新打开的跳转）都要核对该版本的清单指纹、音频长度、WAV 格式与帧数、SHA-256。文件损坏会阻止读取该段，其他段仍可独立点播。导入和恢复仍校验整包。

一套 `StudyMediaService` / MediaSession / ExoPlayer 支持自然段列表、本段播完即停、全文顺播、暂停/继续/重播、seek、0.5–2.0 倍速、上一/下一段、通知与锁屏控制。服务只声明 mediaPlayback 类型，使用音频焦点、耳机拔出暂停和播放 wake lock；不依赖 Activity/ViewModel，不因页面销毁停止。Service 结构依照 [Android Media3 后台播放文档](https://developer.android.com/media/media3/session/background-playback)，具体系统行为仍需设备验收。

单元测试采用合成包/fake gateway，覆盖校验、故障注入、幂等与文件引用；JVM 与 androidTest 下的 `PackageFixtures.kt` 是同一合成 fixture 的镜像。Android 测试源码覆盖实际公开导入、私有存储、Service/MediaController 的静默启动与单段/全文结束，当前仅编译，未运行。设备文件选择、后台/通知/锁屏、音频焦点/拔耳机、进程终止与真实 Studio 包互通均由总控接线后验收。
