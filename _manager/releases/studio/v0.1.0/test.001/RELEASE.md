# saber Studio 0.1.0 / test.001

2026-11-08 从干净功能提交 `c7dee0bda3ba1a00addfcebabddecea4642687de` 构建 Windows x64 onedir 候选。当前状态：**独立程序两段与118段真实生成/恢复/完整包校验通过，用户确认四个主页面；手机互通及覆盖安装分别记录**。这是候选，没有正式标签，尚未获得所有业务与听感验收。

程序入口 `_manager/artifacts/studio/v0.1.0/test.001/SaberStudio/SaberStudio.exe`。目录共8267文件、1,257,251,898 bytes；EXE SHA-256 `496d3c236ac747556350867a91615f94a646ebfe9053cc460406e7ea5ed46858`。每文件复制后校验，清单SHA-256 `f9644f5bf491aedf28072517a084d95e89639bb9daa43d669920d2f9abca2437`。完整身份/模型来源见 ARTIFACT.json；二进制和 FILE_HASHES.json 在 Git 外归档目录。

## 使用

双击 SaberStudio.exe；移动时保留完整 SaberStudio 目录及 `_internal`。不需要另装Python。程序更新不覆盖默认 `%LOCALAPPDATA%/saber/Studio/` 中的文章、任务、音频和复习记录。固定共享 Skill 与词库仍使用 D:/CodexData 已有路径，缺失时明确停止，不自动另建词库。

短文库导入生成器 DOCX → 预览和结构校验 → 生成全文或单段 → 试听 → 所有段完成后导出 `.saber.zip`。默认 Kokoro / Heart / 1.0 / CPU2。任务页可暂停、继续、重试；成功段逐段保留。将包传到手机，通过 saber 2.0.0 的学习包导入入口安装，随后本段或全文播放。

生词本可筛选、逐项勾选、随机导出记忆卡；卡片为英文—留白—中文，提供PDF/DOCX、遮挡和答案页。CSV/Excel明细与复习页规则详见 desktop-studio/README.md。复习是可调日历间隔辅助，不预测个人遗忘曲线。Skill、原DOCX、私有词库与生成内容不随程序进入Git或GitHub。

## 验证与失败处置

模块61项原证据、实际两段中断恢复、原生Qt四页/生词子页、PDF/Word/Excel渲染与唯一词库接口，直接沿用 desktop-studio/STATUS.md；新增冻结依赖策略4项、动态注册2项、TorchScript源映射1项也沿用对应同版收据，不重复旧业务。

打包时依次发现并修复：依赖索引优先级、过长许可文件路径、继承PATH引入外来ICU、language_tags静态JSON、spaCy/Thinc动态注册、TorchScript运行源码。112个固定依赖和模型/音色未改变，没有禁用模型检查或改变生成语义。旧构建/隔离诊断日志保留；失败目录不作为可用程序交付。

干净候选新缓存构建283秒；`desktop-studio/.local/frozen-runtime-c7dee0b-t1/RESULT.json`：子进程PATH仅Windows System32，无PYTHONPATH/PYTHONHOME/VIRTUAL_ENV/CONDA；GUI存活5秒；真实worker两段完成，24.141秒包含进程与模型启动，音频总长7.975秒；完整包导出与校验通过。该速度只描述这个短样例，不代表长文稳态性能或用户听感。

冻结 Skill 三操作、DOCX和PDF/DOCX/CSV/XLSX实际导出证据沿用同业务源码的 `.local/frozen-smoke-09cb50aa` 组件收据。最终修复仅影响新增模型/原生依赖收集；诊断包成功后仍重新从干净提交执行了正式候选生成门禁。总控脚本曾把worker JSONL误当单JSON；脚本已修正，诊断失败与续做结果都保留，产品worker输出未改。

## 长文与界面边界

118段/1412目标长文实际完成，结果唯一入口 `desktop-studio/.local/manager-long-v0_1_0-test001/RESULT.json`。从归档后的EXE运行，在43段成功、第44段运行时终止worker，重启续跑至118段；前43段全部哈希不变且attempts仍为1，第44段为2。完整包导出与冻结程序再次校验通过，原DOCX哈希未改变。

本机固定Heart/1.0/CPU2，整次墙钟1719.547秒（约28分40秒，含启动、一次中断重启、打包与校验），音频3319.950秒（约55分20秒）。这是本机本次长文的实际结果，不等于其他机器性能、每段恒定耗时或已逐字听验。完整包159,880,019 bytes，SHA-256 `65febcae6776d4a3a809bb0323cbc69651a80fb5feae1b00f8f1e6bc0e23b98f`；原始测试路径为上述long目录的 `A0001-A1412-complete.saber.zip`，交付副本在本候选的Git外 `samples/` 目录。

该完整包已交给手机生产校验/安装/播放列表链路执行定向JVM互通，通过全部118段及重复导入状态保持。唯一互通证据正文见 `_manager/releases/app/v2.0.0/test.001/RELEASE.md`，不将它当作手机设备验收。

冻结窗口使用隔离测试词库。computer-use首次访问授权超时；用户明确同意重试后，工具连窗口列表也无法返回，按恢复规则重连后仍超时，自动窗口操作未完成。失败分别记录在 `desktop-studio/.local/frozen-runtime-b525b00-t1/VISIBLE_CHECK.json` 与最终 `frozen-runtime-c7dee0b-t1/VISIBLE_CHECK.json`，未改用其他自动化绕过。

2026-11-08 用户已在最终归档程序窗口明确回复“**四页均正常显示，可以切换**”，对应短文库、生词本、生成任务、设置。此项为用户实际界面确认，独立于源码Qt检查/进程存活；不扩展为所有业务或全文听感。电脑端全文听感与完整用户工作流仍待用户验收；后续手机用户自测概括通过单独记录于 `_manager/releases/app/v2.0.0/test.001/ACCEPTANCE.md`，不写成总控Android设备或模拟器执行。

## 替换后清理

所有上述候选与验证证据已先提交本地5e1af4b，随后执行受控清理。10处失败/重复build-output、studio-build、Analysis/cache与torchsrc诊断副本已删除（42,698文件、8,376,318,767 bytes逻辑大小）；最终归档目录和完整学习包保留。构建日志、模块证据JSON与源提交仍可追溯，历史失败目录不再是可运行路径。精确收据 `_manager/local/studio-build-cleanup.json`，清理脚本先要求118段PASS与归档EXE身份匹配，再核对绝对路径及链接边界。用户资料、共享词库和源代码未列入本次清理。
