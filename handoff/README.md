# saber 使用与交接入口

更新于 2026-12-15。适用于 Windows saber Studio 0.1.0 Setup.002、Android saber 2.0.0 和 2.1.0 测试版。

## Windows EXE 安装包

双击 [Windows x64 离线安装包](installers/SaberStudio-0.1.0-Setup.002-x64.exe) 开始安装，附 [SHA-256 校验文件](installers/SaberStudio-0.1.0-Setup.002-x64.exe.sha256)。在“选择目标位置”点击“浏览”可选程序文件夹，也可沿用默认位置 `%LOCALAPPDATA%\Programs\saber Studio`。完成后从开始菜单或桌面快捷方式启动。程序文件夹内的 `docs` 也有教程和 AI 交接说明。

包内包含现有0.1.0完整程序、Python/PySide6运行依赖、Kokoro模型与Heart音色、许可说明、教程，以及外部共享Skill的首次部署文件和制作当天的词库一致性快照。安装时无需下载模型或安装Python。它是含个人词库的本机交付件，不公开上传。

程序位置可选，**共享Skill和唯一词库仍固定在 `D:\CodexData`，因此此版要求D盘存在且可写**。安装器检测到已有完整Skill或词库时直接沿用；只在它们缺失时恢复相应组件，不覆盖已有编号、释义和使用历史，不在程序目录建立第二份活动词库。已有Skill不完整或出现孤立词库日志时停止，交总控处理。

安装前退出Studio。完成后在“设置”点击“检查模型”和“检查共享词库接口”。已自定义模型路径或已排队任务仍保留原绝对路径；在旧任务结束或明确取消前，保留旧目录。之后新任务可在设置页选本次安装目录下的 `_internal\models\kokoro` 并保存。

卸载可从Windows“已安装的应用”进入，删除程序与快捷方式；保留 `%LOCALAPPDATA%\saber\Studio` 工作数据，以及 `D:\CodexData` 共享资源。重新安装沿用它们。换电脑使用安装包内快照前，要另行备份并迁移这之后新增的词库记录和Studio数据；安装包不是自动同步。

[新版安装记录](../_manager/releases/studio/v0.1.0/setup.002/RELEASE.md) · [上个安装包与验证记录](../_manager/releases/studio/v0.1.0/setup.001/RELEASE.md)。旧版安装包仍在原位置。

## Android 测试版

[saber 2.1.0 test.002](../_manager/artifacts/app/v2.1.0/test.002/saber-v2.1.0-test.002-604a227.apk) 支持覆盖安装。用 Studio 导出记忆卡后，将配套的 `.selection.json` 发到手机，再到“记忆卡”选择“导入 Studio 选词”。[性能与验收记录](../_manager/releases/app/v2.1.0/test.002/RELEASE.md) 单独列出模拟器和真机结论。

本私人安装包未配置 Windows 代码签名证书；发布记录与旁边的 SHA-256 文件用于核对本机交付文件身份。它不是自动更新器，安装后的后续更新仍由总控制作新包。

## 教程与AI交接

- **用户详细教程**：[saber-Studio-Windows-使用教程.pdf](saber-Studio-Windows-使用教程.pdf)。18页，带可点击目录和界面示例。先看“十分钟走通第一篇”，再按需要查阅生词本、记忆卡、任务恢复与备份章节。
- **交给下一位 AI 的文件**：[英语语境短文生成器-交接说明.md](英语语境短文生成器-交接说明.md)。这是角色与现有资源的接手说明，不是另一份 Skill 或词库。
- 教程可维护正文：[saber-Studio-Windows-使用教程.md](saber-Studio-Windows-使用教程.md)。PDF 生成入口：`_manager/tools/build-user-guide.py`；示例界面在 `assets/`，仅包含隔离测试数据。

给新 AI 的开场消息可以直接写：

> 请接手英语语境短文生成器。先读取 D:\Codex_Project\Codex_EnglishApp\handoff\英语语境短文生成器-交接说明.md，再读取其中指定的现行 SKILL.md，确认唯一词库可用。先汇报你识别到的词库和格式；随后按我提供的单词或范围生成。不要重建词库、重新编号或复制一份活动库。

此目录存使用说明、交接入口和本地安装包。生产词库、共享Skill、用户DOCX、音频和学习包仍在原位置；安装包中的词库仅为非活动恢复快照。PDF和EXE成品不提交Git，Markdown、生成脚本与无私人内容的示意图进入本地Git。后续推送GitHub仍须用户另行授权。

维护时在项目根目录执行 `python _manager/tools/build-user-guide.py`，环境需要 ReportLab、Pillow、pypdf 和 Windows 微软雅黑字体；可加 `--render-dir _manager/local/user-guide-preview` 输出逐页预览（另需 pypdfium2）。生成后检查目录跳转、中文与分页。
