# saber 使用与交接入口

更新：2026-11-17。适用于 Windows saber Studio 0.1.0 与 Android saber 2.0.0。

- **用户详细教程**：[saber-Studio-Windows-使用教程.pdf](saber-Studio-Windows-使用教程.pdf)。18页，带可点击目录和界面示例。先看“十分钟走通第一篇”，再按需要查阅生词本、记忆卡、任务恢复与备份章节。
- **交给下一位 AI 的文件**：[英语语境短文生成器-交接说明.md](英语语境短文生成器-交接说明.md)。这是角色与现有资源的接手说明，不是另一份 Skill 或词库。
- 教程可维护正文：[saber-Studio-Windows-使用教程.md](saber-Studio-Windows-使用教程.md)。PDF 生成入口：`_manager/tools/build-user-guide.py`；示例界面在 `assets/`，仅包含隔离测试数据。

给新 AI 的开场消息可以直接写：

> 请接手英语语境短文生成器。先读取 D:\Codex_Project\Codex_EnglishApp\handoff\英语语境短文生成器-交接说明.md，再读取其中指定的现行 SKILL.md，确认唯一词库可用。先汇报你识别到的词库和格式；随后按我提供的单词或范围生成。不要重建词库、重新编号或复制一份活动库。

此目录仅存使用说明及交接入口。真实词库、Skill 源码、用户 DOCX、音频、学习包和模型仍在各自原位置。教程 PDF 是本地生成的交付件；Markdown、生成脚本与无私人内容的示意图进入本地 Git。后续推送 GitHub 仍须用户另行授权。

维护时在项目根目录执行 `python _manager/tools/build-user-guide.py`，环境需要 ReportLab、Pillow、pypdf 和 Windows 微软雅黑字体；可加 `--render-dir _manager/local/user-guide-preview` 输出逐页预览（另需 pypdfium2）。生成后检查目录跳转、中文与分页。
