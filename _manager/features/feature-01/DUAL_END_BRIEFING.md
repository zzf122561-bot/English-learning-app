# 功能1 v0.8.0：双端文档接入

2026-11-07 用户批准双端计划。唯一总控/回复任务 `01a024cb-1fba-7b23-a357-67eb2ad592b4`，用户直接授权本项目主动交接。功能1只改自己 worktree 的 feature-01-word-memory；不得读媒体/词典/Studio/Skill/全局memory，不 Git/版本/签名/APK。

额外只读自己 worktree 中 `study-contracts` 整目录（协议/公共DTO/身份工具/fixtures）、本文件、根 PROJECT/AGENTS、`_manager/REPORTING_PROTOCOL.md`、`_manager/DUAL_END_PLAN.md`；构建可只读 `D:/Codex_Project/Codex_EnglishApp/_manager/tools/gradle-hosts.txt` 并使用 D:/CodexData/android-toolchain。明确允许本模块 build.gradle.kts 添加 api(project(":study-contracts"))；全局配置总控已建。

实现公开 `fun wordMemoryDocuments(context: Context): StudyDocumentGateway`，见共同协议精确签名。新 DTO 与现有解析/数据转换，文章身份基于正文/目标，标题/文件名不影响。提供 findByArticleId、getDocument(documentId) 和事务性幂等 importDocument；重复包必须复用旧 notebookId，保留默写/字号/位置/显隐。旧 DOCX 仍可导入（包括老编号），内容指纹按 normalizeDocument 重算范围；原展示内容和学习数据不重写。旧已有文章应能匹配相同新包，不能因升级已有记录无hash就重复插入。可新增映射表或字段采用显式 Room 2→3 migration，保留旧ID；旧重复文章不擅自合并/删除。内部并发导入应一致。

WordMemoryFeature 末尾加可空 onImportStudyPackage 回调；书架导入区明确区分 DOCX 与学习包。保留 readingContent/playbackControl 槽兼容宿主新纯播放器，保留本段播放/全文播放入口位置和学习布局。手机已退出生成，去掉“生成全文/生成朗读/选范围生成”专用操作与按钮；若旧槽没有注入，不展示生成提示。单句选择可保留学习需要，但不产生不存在的生成能力。无音频提示由媒体控件负责。中文显隐/默写/位置/字号/查词/受保护解析不改。

对新增桥接、身份一致性/非BMP UTF16/NFC、重复包保留数据、显式迁移、导入入口和去生成UI加必要测试；沿用未变39项等旧证据，不重审旧parser。公共共同fixture是真实测试输入，未来 Studio 产物再补跨端集成。运行模块 JVM、Android测试源码、AAR；配置携带 --configure-on-demand --no-daemon --no-configuration-cache --max-workers=2，JAVA_TOOL_OPTIONS 使用上述hosts。无设备不得标记实机通过。

完成/阻塞/例外主动一次报告：路径/差异、结果/未覆盖、schema/公共API、总控动作；交接后停止等待。不能发送写MANAGER_OUTBOX。不得直接联系其他子任务；具体契约问题交总控，不自行改 study-contracts。
