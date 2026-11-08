# saber 2.0.0 / test.001

2026-11-08 总控从干净提交 `4691ae100378f6e837e30fad2a36414df081f9b9` 构建并签名。状态：**自动构建、产物检查和真实Studio两段/118段完整包的JVM互通通过，等待用户覆盖安装验收**；没有创建正式标签。电脑冻结程序自身证据见对应Studio发布记录。

产物与完整身份以本目录 `ARTIFACT.json` 为准：`saber-v2.0.0-test.001-4691ae1.apk`，114,561,401 bytes，SHA-256 `9495d5e0c144698acb3ac0bd91a8758ddf3442bc5824b7479a8c51f803397f77`。文件在 `_manager/artifacts/app/v2.0.0/test.001/`，不进入 Git。

## 本次行为

- 手机保留学习、词典、本段/全文播放、沉浸播放器与后台媒体服务；学习包导入后即可阅读播放，独立 DOCX 导入继续可用。
- 手机退出文章语音生成，移除其入口和构建依赖；新包不包含 Qwen 权重、推理 JNI 或生成服务。词典既有发音不受此移除影响。
- Room 2→3 显式新增文章身份映射；重复内容更新音频时保留学习 ID/默写/位置/字号/译文显隐。媒体持久导入日志负责失败恢复。
- 用户确认删除文章后，宿主登记音频清理请求；还有同内容笔记本时保留共享音频，失败留待重试。它不承诺数据库删除与文件队列在进程被杀时跨模块原子提交。
- 首次升级精确清理正式 App 私有旧生成目录；保留学习与词典数据。单独安装的 ModelProbe 由用户自行卸载。

## 验证依据

功能1的文档桥接10项新增证据、删除事件6项定向证据及Android源码编译，媒体54项JVM与Android源码编译，直接沿用各模块 STATUS，不重复审查。总控实际宿主接线24项JVM通过；完整构建 `BUILD SUCCESSFUL in 2m 1s`，277 tasks（123 executed / 154 up-to-date）。App自身 androidTest 没有源码，不能将 NO-SOURCE 写作设备验证。

包名 `com.xuesui.englishapp`、versionName `2.0.0`、versionCode `10`、minSdk29、应用名/图标、v2签名及原证书连续性、16KiB ZIP对齐、两本内置词典资源SHA均通过。唯一前台服务为纯媒体播放；权限清单、原生库白名单和模型/生成入口排除通过，详见 ARTIFACT。模块边界为1 Application / 4 Library。

## 真实学习包互通补充与待用户设备验收

2026-11-08 补充真实包互通：Kokoro断点恢复后由Studio实际导出的2段 `synthetic-resumed.saber.zip`（583,701 bytes；SHA-256 `a4b39a4a3026e2355491367318b0bda5db15f9fb6a26bc34985f6ad4516cad9f`）交给手机生产 PackageValidator/MediaStore，定向 `StudioPackageInteropTest` 1项通过、0失败/错误/跳过，Gradle37s。验证完整校验/安装、共同身份与干净英文哈希、重复包保留学习ID/状态、完整播放列表。源码与归档APK的媒体生产实现相同，仅追加测试；未重建不同二进制。证据 `_manager/local/dual-end-interop/studio-to-kotlin.log` 及模块该测试XML；没有运行实际Android数据库/文件选择/播放器。

同日完整长文补充：干净冻结Studio归档程序在43段后中断、重启后完成118段/1412目标，导出159,880,019 bytes完整包，SHA-256 `65febcae6776d4a3a809bb0323cbc69651a80fb5feae1b00f8f1e6bc0e23b98f`。同一生产链路定向测试实际执行1项，0失败/错误/跳过，测试50.496秒，Gradle总计1分18秒（25 tasks，仅1执行，其余沿用）；全段身份/干净英文/顺序、WAV及重复导入状态保持均通过。原两段输入与XML单独保留，未覆盖其历史证据。入口 `_manager/local/dual-end-interop/studio-long-to-kotlin.json`、同名log/XML。未修改媒体生产代码或重建APK，依然不是Android设备执行。

覆盖安装，不卸载旧 saber。核对旧文章、默写、阅读位置、字号与词典仍在；先导入少量段落学习包，再验证全文包。检查重复导入保留进度、损坏包拒绝且旧内容仍可用、本段结束即停/全文顺播、沉浸页进度/倍速/切段、锁屏与通知栏、耳机拔出和查词返回。检查删除文章后的音频空间回收与旧生成模型清理。当前没有真实Android设备或模拟器运行结果，以上均未标记通过。
