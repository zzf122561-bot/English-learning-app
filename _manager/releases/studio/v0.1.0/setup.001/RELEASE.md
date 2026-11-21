# saber Studio 0.1.0 / setup.001

2026-11-21 已交付 Windows x64 离线安装包。安装向导可自选程序目录，实际安装后的程序已完成短文导入、离线生成、完整学习包导出和校验。用户入口在[项目 handoff](../../../../../handoff/README.md)。

## 包含与数据边界

Windows x64，含 Python/PySide6、固定 Kokoro/Heart、依赖与许可、18页使用教程。共享 Skill 以六个明确文件首次部署到原 `D:\CodexData\skills\english-vocabulary-story`；词库使用 SQLite 只读 backup API 的一致性快照，首次恢复到原 `D:\CodexData\skills-data\english-vocabulary-story\vocabulary.sqlite3`。不在程序目录创建第二份活动词库。

程序目录可选择，默认 `%LOCALAPPDATA%\Programs\saber Studio`；当前共享路径仍要求可写 D 盘。完整既有 Skill 与词库保留，部分 Skill 或孤立词库 WAL/journal 时停止；卸载保留共享资源与 `%LOCALAPPDATA%\saber\Studio` 工作数据。安装包包含个人词库快照，属于私有交付，不进入 Git/GitHub。

## 构建来源

官方 Inno Setup 7.1.1 x64 下载件已核对 Authenticode Valid、Pyrsys B.V.，下载 SHA-256 `8a5a6711c3766a6e5fb74f280ba0e3551e719ce94538d901fdbd1f8f9920b3f0`。工具仅在 `_manager/local/installer-tools`。包装源码 `_manager/installer/SaberStudio.iss`，准备/构建/验证入口分别为 `_manager/tools/prepare-studio-installer.py`、`build-studio-installer.ps1`、`verify-studio-installer.py`。

程序依原发布文件清单逐文件收集并验哈希；不递归夹带用户后来添加的快捷方式或其他文件。安装器与 PDF 二进制忽略，脚本、交接 Markdown 和本记录进入本地 Git。

## 已获得的增量证据

- 首次包装尝试 `setup001-a`：源 `37f82fa`，复用 `c7dee0b` 的 8267 个原归档文件，安装至包含中文/空格的长目录后逐一哈希相等、教程存在。真实生成失败，错误为 espeak-ng 数据目录落回其构建机器路径 `D:/a/.../phontab`；**该尝试不交付**。失败记录 `_manager/local/studio-installer-validation/setup001-a/RESULT.json` 与其 installed-runtime.log 指向的冻结日志保留。总控已按 MANAGER_LINK 定向交给 Studio 修复，不把旧英文路径生成结果当作任意安装位置通过。
- 原生安装向导已通过 computer-use 实际操作到“选择目标位置”：可编辑路径、有“浏览”按钮；输入中文自定义目录后进入“准备安装”，目标正确，明确显示保留现有 Skill/词库。随后取消并确认向导关闭。没有在这次交互中重复安装。该 UI 证据只适用于未变化的安装器界面。
- 同安装器源码的小型隔离 fixture 验证通过：首次恢复词库/Skill；在隔离库添加新记录、修改隔离脚本后重装，两者字节不变；卸载仍保留；测试卸载登记已移除；生产共享文件哈希未变化。唯一收据 `_manager/local/studio-installer-validation/shared-001/RESULT.json`。fixture 采用独立 SharedRoot/AppId，没有写生产词库。
- 2026-11-21 的 `setup001-b` 从 `cd3a974` 打包 `test.002`，在中文及空格目录实际安装。8,267 个程序文件全部匹配，三份随附教程/交接文档与 handoff 哈希一致。真实 Kokoro worker 的首段记录“缺少 espeak-ng 生僻词发音回退”，第二段待处理，完整包导出正确拒绝。该尝试未交付。证据在 `_manager/local/studio-installer-validation/setup001-b/RESULT.json`、同目录 `INSTALLED-DOCS.json` 和 `desktop-studio/.local/frozen-smoke-a40f6ccc/child-diagnostics.log`。增量修复简报见 desktop-studio/MANAGER_LINK.md 的 2026-11-21 小节。

## 中文安装目录的修复与验证

电脑端在旧初始化顺序下复现了英文发音回退被判为不支持。Misaki 导入时覆盖原生路径，Kokoro 捕获了原始错误。修复 `f127536` 已合入干净提交 `86280eb`。三项受影响的中文路径用例通过，实际英文生僻词触发回退并生成 3.700 秒有效 WAV。开发侧证据见 [Studio 状态记录](../../../../../desktop-studio/STATUS.md)。

新冻结程序在含中文及空格的目录中独立启动，完成 DOCX 导入、两段离线生成、学习包导出和再次校验，音频共 7.975 秒。子进程的 PATH 只含 Windows System32。证据为 `desktop-studio/.local/frozen-runtime-setup001-kokoro-prepack/RESULT.json`。先前失败的测试安装已卸载，卸载登记已移除，共享词库与受检脚本保持一致。

## 交付文件

| 项目 | 最终交付 |
|---|---|
| 文件 | [SaberStudio-0.1.0-Setup.001-x64.exe](../../../../../handoff/installers/SaberStudio-0.1.0-Setup.001-x64.exe) |
| 大小 | 548,316,401 字节 |
| SHA-256 | `593bced4dd1a241b3df6464db030af58ecdd5218abe0694b3290c44aa03183aa` · [校验文件](../../../../../handoff/installers/SaberStudio-0.1.0-Setup.001-x64.exe.sha256) |
| 程序归档 | [test.003 文件身份](../test.003/ARTIFACT.json)，来源 `86280eb5c08afbedef970ec008db172547aad13b` |
| 安装包构建 | 本地干净提交 `81f920acde6ec701bf9c2e2d1fb4fb4c9011983b`，收据 `_manager/local/studio-installer-build/setup001-c/BUILD.json` |
| Windows 签名 | `NotSigned`，本次个人交付未配置产品代码签名证书 |

最终试装使用上述同一 EXE，安装到了含中文和空格的自选目录。8,267 个程序文件、三份教程与交接文件及五张配图逐项校验一致。安装后的程序在隔离词库中读写成功，导入两段 DOCX，打开桌面界面并完成离线生成、整包导出与校验。直接读取包中 WAV 得到 87,600 和 103,800 帧，两段均含非零采样，合计 7.975 秒，24 kHz、单声道、PCM16。

卸载了该测试副本，测试登记已移除，生产共享词库与受检 Skill 文件的哈希在安装、运行和卸载前后相同。完整流程见 `_manager/local/studio-installer-validation/setup001-c/RESULT.json`，实际学习包音频见同目录 `INSTALLED-AUDIO.json`。正式交付路径的文件重新核对了大小和 SHA-256，与试装文件完全一致。

最终包内六个 Skill 文件及 1,412 词快照的哈希与已验证样本相同，安装器的向导与共享文件规则也相同，沿用上文的目录选择、首次恢复和重装保护结果。测试覆盖本机 Windows 安装与程序运行；原版本四个主页面的用户反馈和长文测试仍见 [test.001 记录](../test.001/RELEASE.md)。本安装包的终端用户验收另记。

完成替换与最终文件核对后，已移除两个未交付的失败试制 EXE（setup001-a 与 setup001-b），共 1,096,658,728 字节。两次的构建收据、哈希、失败原因与卸载结果继续保留。
