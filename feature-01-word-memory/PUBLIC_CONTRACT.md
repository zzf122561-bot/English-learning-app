# 功能1公共契约

## Android 2.1 记忆卡入口（模块 v0.9.0）

宿主在独立的「记忆卡」目的地调用 `com.xuesui.englishapp.feature.WordCardsFeature()`。这是无参数的 Composable，沿用宿主 Material 主题。阅读页仍调用下方的 `WordMemoryFeature`。记忆卡通过系统文件选择器直接接收 Studio 选词，宿主无需转发文件或持有复习状态。

- 文章来源按笔记本和原段、目标顺序读取。卡片身份取完整编号、英文及中文三项。相同词条可跨来源共用评分，旧资料的同号异词或异义各自保存。
- Studio 选词按 UTF-8 流式读取，最多 4 MiB、10,000 张，每个编号最多 128 个 UTF-16 单元，每段词条文本最多 4,096 个。校验 `saber-export-selection-v1`、唯一编号、非空文本以及 `order` 与 `records` 的集合完全相同，成功后按 `order` 一次入库。相同内容与顺序重复导入会复用原选词组，调整顺序可形成另一组，共享已有词条评分。
- 文章、默写和阅读位置继续使用原 `word-memory.db`（Room 3）。独立的 `word-cards.db`（Room 1）保存导入组、阶段、到期日、历史忘记次数、间隔和当前练习快照。一次只恢复一组练习，包括实际顺序、方向、卡片位置、翻面和评分。新练习替换未完成队列前需确认，已计分的历史独立保留。
- “今日到期”含逾期卡，“未学习”指没有评分记录，“易错”指至少评过一次忘记。记住前进一阶段，首次进入第一阶段，最高第六阶段。模糊保留当前阶段，忘记回到第一阶段，这两类均于本地日历次日到期。默认天数为 1、2、4、7、15、30，可设六个递增的 1～3650 天间隔，后续评分使用新值。
- 点击卡片或「显示答案」翻面，评分与当前卡片位置在同一事务写入，只有评分完成后才能前进。重复评分或来自旧会话、旧位置的动作失效。

## Android 入口

```kotlin
@Composable
fun WordMemoryFeature(
    onLookupRequested: (String) -> Unit = {},
    onReadingRequested: (title: String, englishParagraphs: List<String>, paragraphIndex: Int?, sentenceText: String?) -> Unit = { _, _, _, _ -> },
    readingContent: (@Composable (
        documentId: String,
        title: String,
        englishParagraphs: List<String>,
        paragraphIndex: Int?,
        sentenceText: String?,
    ) -> Unit)? = null,
    playbackControl: (@Composable (
        documentId: String,
        title: String,
        englishParagraphs: List<String>,
        paragraphIndex: Int?,
    ) -> Unit)? = null,
    onImportStudyPackage: (() -> Unit)? = null,
    onDocumentDeleted: (documentId: String, articleId: String?) -> Unit = { _, _ -> }
)
```

入口由功能模块内部创建 Room 数据库、Repository 与 ViewModel，并渲染现有语境记忆界面。根 App 壳不得直接访问功能模块内部的数据类、DAO、解析器或页面私有实现。

学习英文正文中长按 Unicode Latin 单词时，功能模块通过 `onLookupRequested` 回传保留原始大小写和字符的普通 `String`。默认空回调保证原有 `WordMemoryFeature()` 调用继续有效；功能模块不创建词典页面或持有根 App 导航。

`onReadingRequested` 保留旧签名，只回传笔记本标题、按存储段落顺序排列的英文朗读文本，以及可选的零起始段落索引和句子朗读文本：

- 全文：`paragraphIndex = null`、`sentenceText = null`；
- 整段：`paragraphIndex` 为有效索引、`sentenceText = null`；
- 单句：`paragraphIndex` 为有效索引，`sentenceText` 为该段中非空的连续原文片段。

朗读文本与屏幕/数据库中的学习正文分离：

- 依据每个已解析 target 的 `key`、`englishStart`、`englishEnd` 及 `english` 内容，只在该 target span 内移除已确认的“编号＋句点＋空白”学习标记；
- 支持项目已有的纯数字和字母数字编号，不扫描或删除其他数字，因此年份、小数、金额、型号和词内字符保留；
- 先构建整篇干净朗读段落，再进行单句切分；全文、整段和单句使用同一组段落；
- span、key 或目标正文不一致时不猜删、不传递半截文本，而是停止该文章的朗读交接并在原页提示。

该回调默认为空实现，因此旧的无参或仅查词调用仍可继续编译。功能1不暴露语音枚举或引擎类型，不调用系统 TTS，也不负责朗读页面导航。

v0.8.0 起手机退出语音生成。`readingContent` 保留同一公共签名，用于将宿主纯播放器注入原学习页底部：

- `documentId` 稳定为 `word-memory:<notebook.id>`，重命名不改变身份，不同笔记本不共用身份；
- 已注入 `playbackControl` 时，顶部全文/段后本段操作直接交由该槽处理，不改变底部播放器的文章上下文；
- 未注入播放槽时，旧全文/本段朗读入口在有 `readingContent` 时更新底部段落范围，否则调用 `onReadingRequested`；`sentenceText` 为 null；
- 槽只在有效的 `StudyScreen` 中绘制，初始选区为全文；空加载态不传递旧文章上下文。

兼容选区只保存段落索引，不将全文数组写入 Bundle。切换笔记本时重置为全文，旋转可恢复当前轻量选区；正文变动使原选区失效时，会回退到全文并在原页提示。

“生成全文”、本段/单句生成范围选择及“请点击生成朗读”的提示均已退出手机界面。缺音频提示和播放行为由媒体控件负责，功能1不承诺未注入宿主的音频能力。

`playbackControl` 是直接播放控件槽：

- 顶部与 `Aa` 同一区域绘制一次，传入 `paragraphIndex = null`，表示按自然段顺序播放全文；
- 每段在中文显示/隐藏操作旁绘制一次，传入该段的零起始索引；中文显隐不影响播放入口；
- `documentId`、标题和英文段落列表与 `readingContent` 使用相同身份及同一组去编号文本；功能1不查询音频、不推断缺失状态，也不实现播放器；
- 窄屏下顶部操作和“中文显隐＋播放本段”操作改为分行布局，避免宿主按钮挤压正文；
- 槽为 `null` 时保留“全文朗读/本段朗读”兼容入口，不显示生成菜单或生成提示。

`playbackControl` 只接收 Compose 和 Kotlin 基础类型，宿主提供“播放/暂停/继续”、缺音频提示及全局播放状态。功能1不触发语音生成。

`onImportStudyPackage` 是书架学习包导入入口的可空回调，与 Word 文件选择器分开。非 null 时显示“导入学习包（含音频）”；宿主负责选择 ZIP、调用媒体导入器和展示导入结果。入口为 null 时仍显示 Word 导入。书架通过原 Room Flow 观察外部 gateway 事务提交后的列表变化。

`onDocumentDeleted` 是本模块删除事务成功后的事件，追加于所有旧参数末尾，默认空实现：

- 原删除确认流程保留；只有确认后实际删除一条笔记本记录且事务提交成功，才调用一次。取消确认、删除失败或记录已经不存在均不回调。
- 删除事务内先通过已验证的文档映射/身份工具计算 articleId，再删除原记录；旧内容无法形成有效身份时仍允许删除，事件中 articleId 为 null。原映射表外键级联清理不变。
- 删除和通知交接由 ViewModel 发起，确认后的提交与通知阶段使用 NonCancellable 完成，避免列表行或页面消失造成已提交事件丢失；回调不属于列表行的生命周期副作用。普通 ViewModel 调用从主线程回调，数据库计算/事务在 IO 执行。
- 宿主回调抛错不会回滚已成功删除的文章，功能1不会自动重发；界面区分数据库删除失败和删除已完成但通知失败。
- 宿主接收后应立即持久登记清理请求，通过 gateway 查询该 articleId 是否仍有其他笔记本；有重复文章时保留共享音频，无引用后才调用媒体公开删除接口。null 身份按 documentId 处理，禁止猜测其他文章的音频归属；失败重试由宿主持久记录负责。
- 功能1不读取或删除媒体文件。事件是进程内提交后的通知，不声明它与宿主持久队列之间具备跨进程崩溃原子性。

## 文档桥接（v0.8.0）

公共工厂位于 `com.xuesui.englishapp.feature`：

```kotlin
fun wordMemoryDocuments(context: Context): StudyDocumentGateway
```

它实现 `study-contracts` 的固定接口（通过本模块 `api(project(":study-contracts"))` 公开），不暴露 Room/DAO：

```kotlin
interface StudyDocumentGateway {
    suspend fun findByArticleId(articleId: String): StudyDocumentBinding?
    suspend fun getDocument(documentId: String): StudyDocument?
    suspend fun importDocument(document: StudyDocument, originalFileName: String): StudyDocumentBinding
}
```

正文协议与身份算法只以 [STUDY_PACKAGE_V1.md](../study-contracts/STUDY_PACKAGE_V1.md) 及共享 `StudyIdentity` 实现为准。桥接行为：

- `documentId` 继续为 `word-memory:<notebookId>`；`articleId` 取规范化正文、目标和范围，不含标题、文件名或笔记本 ID。
- 旧中文 `【中文译文】` 标签只在输出 DTO 副本中剥离并调整目标范围，然后调用 `normalizeDocument` 重算 NFC/换行规范化后的 UTF-16 偏移；原展示正文、目标位置和学习状态不重写。
- 新包经 `normalizeDocument` 和严格包校验后才进入事务，不接收旧编号伪装的新包。旧 DOCX 解析及纯数字等编号兼容继续保留。
- Room 2→3 只新增 `notebook_article_ids(notebookId PRIMARY KEY, articleId nullable)`，按 articleId 建非唯一索引，外键随笔记本级联删除；1→2 迁移仍保留并可串联。
- 查询/导包在同一 Room 事务内补齐未建索引的旧文章，再匹配身份。重复包复用原 ID，不修改标题、文件名、时间、正文、目标、字号、位置、默写或显隐。
- 旧重复笔记本不合并、不删除；同指纹稳定返回最小 notebookId。旧 DOCX 的“每次导入建立一本笔记本”行为仍保留，之后包导入会优先匹配已有记录。
- 无法通过共享契约校验的旧内容保留原数据，映射记 null，不猜测身份；有效文章仍可继续匹配。`getDocument` 对不存在或无效 ID 返回 null，对存在但无效的正文报校验错误。
- 数据库事务串行完成查找/插入；不同 gateway 实例共用同一数据库工厂，内部并发同包导入返回同一 ID。取消或异常回滚整个文档与身份写入。
- 媒体 ZIP/音频校验、staging、恢复日志、活动音频指针和删除引用管理由宿主/媒体负责；功能1仅导入已经完整校验的 DTO。

## 宿主主题与阅读布局

- `WordMemoryFeature` 不再在公共入口外层创建完整的嵌套 `MaterialTheme`；正式 App 的颜色、按钮和 Material 色阶由根宿主主题提供，功能1只读取当前 `MaterialTheme.colorScheme`。
- 书架把导入主操作与文章列表分区；文章项显示最多两行标题、上次读到的真实段落位置、目标数、继续学习和重命名/删除次级菜单。
- 阅读页把文章标题与工具、全文播放、段落元信息、英文正文、本段主要操作和默写区拆开；段号、目标数、按钮不得与正文首行混排。
- 英文文章标题允许最多两行并使用 Serif；中文界面、按钮和说明沿用宿主 SansSerif/Material 排版。用户保存的十档文章字号继续优先，不以强制缩字解决布局问题。
- 手机宽度小于 360dp 时使用 16dp 水平留白，其余手机使用 20dp；内容在宽屏上居中且最大约 720dp。本段中文显隐和宿主播放槽使用可换行操作区。
- `readingContent` 仍在阅读页底部且最大 180dp；展开播放器由媒体模块实现，功能1不增高该槽、不实现播放页面。

上述布局继续沿用 v0.7.0；新导包入口追加在既有公共参数末尾。

## story-docx-v1 兼容范围

- 新生成文档可使用：核心标题与全加粗英文标题段一致，其后严格按英文自然段与 `【中文译文】` 自然段成对排列；学习目标为完整加粗的 `A0001. word` 形式，相邻的加粗 Word runs 会先合并。
- 功能1继续兼容既有纯数字和其他稳定编号文档，不把新生成格式收窄为唯一可导入格式。
- 朗读文本仅按已解析 target span 去除学习编号；`2026`、`3.14` 等普通数字保持原样，跨自然段顺序保持与导入文档一致。

## 稳定性

- 界面入口不接受其他功能的内部对象；查词、旧朗读回调和播放槽只使用 Compose 及 Kotlin 基础类型，文档 gateway 只使用公共契约 DTO。
- 数据仍写入 `word-memory.db`，Room 版本3通过显式2→3迁移新增映射，不重建用户表。
- 修改本契约必须先向总控汇报，由总控评估集成和 App 版本影响。
