# saber-study-package-v1

总控所有；Python 与 Kotlin 共用的固定 v1 协议。运行实现不得自行改字段/身份规则，变更先报告总控。`fixtures/identity-v1.json` 为共同合成样例，无用户正文。

## 文档与位置

JSON UTF-8，无 BOM，拒绝重复 key、非有限数字/未知格式版本。`document.json`：

```json
{"format":"story-document-v1","title":"Example","paragraphs":[{"index":0,"english":"An A0001. apple costs 3.14 in 2026.","chinese":"一个A0001. 苹果在2026年卖3.14。","targets":[{"key":"A0001","english":"apple","chinese":"苹果","englishStart":3,"englishEnd":15,"chineseStart":2,"chineseEnd":11}]}]}
```

所有文本在定位前统一 NFC，CRLF/CR 转 LF；不折叠内部空格、不改大小写。文档标题和正文不能为空。中文正文不含 `【中文译文】` 标记（DOCX 导入时剥离）。index 从 0 连续；targets 按 englishStart 升序，英/中范围各自不重叠，key 全文唯一，包内新文档 key 为 `A[0-9]{4,}`（四位以上自然扩展）。范围采用 **UTF-16 code units、左闭右开**，覆盖整个 `A0001. word`（含编号、ASCII句点、一个ASCII空格），字段 english/chinese 只含词/释义。不得切开代理对。完整片段必须等于 `key + ". " + target.english/chinese`。禁止忽略无效范围继续生成。旧 DOCX 的兼容解析由功能1保留；普通数字不当目标删除。

干净英文：逐个按范围用 target.english 替换完整标记，其他字符逐字保留。音频的 spokenTextSha256 = SHA256(干净英文 UTF-8)，小写 hex。

## 身份算法（非 JSON 序列化哈希）

`pack(strings)`：对每个字符串，先写 UTF-8 字节长度的 **4 字节无符号大端整数**，再写字节，不加分隔符/BOM/结尾换行。整数先用无前导零十进制字符串（0 写 "0"），再按同样规则 pack。

一个段落的字段序列 P：index、english、chinese、targets.count，然后按英文位置顺序的每个 target：key、english、chinese、englishStart、englishEnd、chineseStart、chineseEnd。

- paragraphId = sha256(pack(["paragraph-identity-v1"] + P))。
- articleId = sha256(pack(["story-identity-v1", paragraphs.count] + P0 + P1 + ...))。
- 标题、文件名、DOCX ZIP 元数据、数据库 ID、音色/语速不进文章身份；段落顺序、正文、目标/释义/范围进入。
- 规范化文本后重新计算范围；不得对已定位文本直接做 NFC 而不更新偏移。共享 Kotlin 工具提供 normalizeDocument（重算范围）、validate、cleanEnglish、articleId、paragraphId、spokenTextSha256。

## ZIP 与 manifest.json

固定文件：`manifest.json`、`document.json`、`original.docx`、`audio/000001.wav` 等（六位段序号，index+1）。不允许额外条目、同名/大小写碰撞、加密、多卷、符号链接、目录穿越、反斜杠或绝对路径。清单不列自身，其他每个文件必须恰好列一次；JSON 解析与 ZIP 解压均设限。

```json
{"format":"saber-study-package-v1","schemaVersion":1,"articleId":"64lowerhex","document":"document.json","originalDocx":"original.docx","generation":{"engine":"kokoro","modelRevision":"f3ff3571791e39611d31c381e3a41a3af07b4987","voice":"af_heart","speed":1.0,"cpuThreads":2},"paragraphs":[{"index":0,"paragraphId":"64lowerhex","spokenTextSha256":"64lowerhex","audioPath":"audio/000001.wav","frames":24000}],"files":[{"path":"document.json","bytes":1,"sha256":"64lowerhex"},{"path":"original.docx","bytes":1,"sha256":"64lowerhex"},{"path":"audio/000001.wav","bytes":48044,"sha256":"64lowerhex"}]}
```

示意值不是有效测试包。所有段均有音频才是完整包；WAV 必须 RIFF/WAVE PCM format 1、24,000Hz、1ch、16bit，帧数从 data chunk 校验，允许标准额外 WAV chunk（受整体大小限制）。duration 由 frames/24000 推导，不信任用户输入。生成配置信息只用于溯源，不影响内容 ID。

v1 硬限：ZIP 原始和累计展开各最多 2GiB，单音频 256MiB，original.docx 32MiB，manifest 4MiB，document 16MiB，最多 4096 段、4099 文件。流式校验累计预算和 SHA；不信任 ZIP 声称大小。至少预留预计展开量+64MiB 可用空间；失败删除本次 staging，不删旧成功数据。限制超过时明确拒绝。

original.docx 是源凭据；Studio 导出前保证解析内容与 document 相同，手机结构化导入使用 document；手机另保留原 DOCX 单独导入能力。

## 导入发布与模块公共接口

`StudyDocumentGateway` 是功能1实现、宿主注入媒体的能力接口：findByArticleId、getDocument(documentId)、importDocument(document, originalFileName)。只传 DTO/字符串，不透出 Room/DAO。importDocument 必须本模块事务、按 articleId 幂等，已有内容返回原 documentId，不覆盖学习状态。

媒体模块 `suspend importStudyPackage(context, input, documents)` 负责边界/校验/staging/持久恢复日志。先完整校验并安装不可变音频 revision，再调用文档 gateway 原子导入；最后切换 articleId 的活动音频指针。旧指针在新包全部成功前保留；新文章在文档导入成功前不在学习列表出现。崩溃恢复幂等重放日志，绝不把未经完整验证的半包交给文档 gateway；旧音频延迟到无播放引用后清理。文档事务已提交而进程被杀时，重放通过相同 articleId 复用原记录，不产生重复。删除学习文档与清理音频必须有明确入口和引用规则。

公共 UI 接口固定在 `com.xuesui.englishapp.media`：MediaRuntimeHost(documents)、MediaPlayButton(documentId, paragraphIndex, documents, modifier)、MediaMiniPlayer(modifier)；均 Compose，paragraphIndex=null 为全文，单段播完即停。包导入函数 `suspend fun importStudyPackage(context: Context, input: InputStream, documents: StudyDocumentGateway): StudyPackageImportResult`。媒体内部类型保持 internal。缺音频提示“请从电脑导入学习包”，绝不触发生成。

功能1新增公开工厂 `fun wordMemoryDocuments(context: Context): StudyDocumentGateway`；WordMemoryFeature 末尾新增可选 `onImportStudyPackage: (() -> Unit)? = null`，书架文件导入区域展示学习包入口。原调用保持兼容；旧 readingContent/playbackControl 槽保留，但不再出现生成入口。宿主负责选择 ZIP/调用导入/刷新，功能1应观察 DB 或提供由数据变化触发的正常刷新。

## 验证边界

共同样例覆盖非 BMP 字符、组合重音 NFC、中文目标顺序、普通年份/小数/型号、标题改变不改身份、正文改变必须改身份。包错误覆盖重复/越界/压缩炸弹/哈希/缺文件/WAV 格式/空间/中断；不能用 JVM 成功代替手机文件选择/MediaSession/锁屏验收。
