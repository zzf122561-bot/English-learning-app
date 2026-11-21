# 对话登记表

只有用户可以确定或改变对话类型。未列出的新对话一律视为 `pending-user-classification`，总控不得读取其内容或自行归类。

在管的四个功能对话与 GitHub 同步对话均按根 `AGENTS.md` 的 2026-11-21 条款派发模型和推理强度。

| 对话标题 | 任务 ID | 用户指定类型 | 管理状态 | 目标目录 | 工作区/分支 | 最近汇报 |
|---|---|---|---|---|---|---|
| 电脑端：短文与语音工作台 | `01a1b6b8-de2d-7290-ba9f-8b3d84db1c71` | `app-feature`（用户批准双端计划） | 0.1.0 中文目录下的离线发音修复已集成，功能对话待命 | `desktop-studio` | `C:\Users\zzf86\.codex\worktrees\6bc7\Codex_EnglishApp` / `codex/desktop-studio` | 2026-11-21，开发验证已交接。修复 `f127536` 合入 `86280eb`，安装交付见 [setup.001](releases/studio/v0.1.0/setup.001/RELEASE.md) |
| 手机端：学习包与播放器 | `01a1b6b8-f6ae-7680-bb94-40edda9df294` | `app-feature`（用户批准双端计划） | 0.1.0随手机2.0.0正式交付，停止等待新需求 | `feature-03-media` | `C:\Users\zzf86\.codex\worktrees\adb4\Codex_EnglishApp` / `codex/feature-03-media` | 2026-11-08：d1ca2d0/6a07c67；模块证据沿用，用户手机总体验收见2.0.0 ACCEPTANCE |
| 总纲 | `01a024cb-1fba-7b23-a357-67eb2ad592b4` | `manager` | 总控 | 项目根目录与 `_manager` | `master` | 2026-11-08 |
| 功能1 | 当前：`01a02f8c-2b77-7360-9d8f-56d7faa11773`；交接前：`01a024d0-fa64-7382-96e0-920fec364fc5` | `app-feature` | v0.8.0随手机2.0.0正式交付，停止等待新需求 | `feature-01-word-memory` | `C:\Users\zzf86\.codex\worktrees\d2f2\Codex_EnglishApp` / `codex/1` | 2026-11-08：49970c3及333f767；模块证据沿用，用户手机总体验收见2.0.0 ACCEPTANCE |
| 功能2：词典 | `01a02fd4-7dcb-7882-aad0-0ed84ad3254c` | `app-feature`（用户于 2026-08-24 明确指定） | v0.3.0随手机2.0.0正式交付，停止等待新需求 | `feature-02-dictionary` | `C:\Users\zzf86\.codex\worktrees\b83b\Codex_EnglishApp` / `codex/feature-02-dictionary` | 2026-11-08：6402e84/bb21814；模块证据沿用，用户手机总体验收见2.0.0 ACCEPTANCE |
| GitHub同步：EnglishApp | `01a0a8b9-837e-7252-935f-8c92ce0cdb1b` | `github-sync`（用户于 2026-09-16 明确指定） | 本次主线及app-v2.0.0同步成功，停止等待新授权 | 不维护项目文件 | `C:\Users\zzf86\.codex\worktrees\299f\Codex_EnglishApp` / detached只读工作区 | 2026-11-16：远端main=c4f39f2，标签对象/提交一致；完整回执及主动消息审批例外见GITHUB_SYNC_LOG |
| 英语语境短文生成器 | `01a024f4-f059-7dd1-a10f-04bbc4211e7b` | `skill` | 用户限定授权Studio接口已完成，仍独立Skill | `short-story-generator` → `D:/CodexData/skills/english-vocabulary-story`；唯一库见HANDOFF | 不纳入本仓库 | 2026-11-08：从授权MANAGER_OUTBOX接收7操作/11新+6旧组隔离测试；保留消息平台拒绝；生产库不变，当前等待 |
| 本地模型验证：Qwen语音 | `01a0fd10-c97b-7110-abab-9a56c6f3794b` | `app-feature`（2026-10-03用户追加批准正式语音内嵌，保留独立测试App） | 已退出开发；替代手机版验收门槛已解除，工作树/对话最后退役尚未执行 | `experiments/tts-device-probe`（历史，根工作区已移除） | `C:\Users\zzf86\.codex\worktrees\5551\Codex_EnglishApp` / `codex/model-probe`；GPT-6-astra / xhigh | 2026-11-07：b01f3f1/4344e08；历史第15节收据保留，不提高旧Qwen验收 |

## 交接审计

- 2026-11-21 用户指定统一模型。总控通过客户端向表中四个在管功能对话及 GitHub 同步对话逐一以 `gpt-6.2-sol / high` 续派，五次调用均返回相应任务 ID。后续派工参数以根 `AGENTS.md` 为准。

- 2026-11-07 双端：新两功能类型由用户明确批准，模型按用户最新指定 GPT-6.1 Sol / Max。先写模块 MANAGER_LINK、DUAL_END_PLAN 和 study-contracts，再建独立对话；工具默认从旧远端main建立detached树，总控确认无修改后建codex分支切到0917d1f并续派，未由功能对话Git。功能1干净分支已快进同一初始化点，按 DUAL_END_BRIEFING 开发0.8.0；Skill按Git外STUDIO_API_BRIEFING扩展唯一词库接口。旧Qwen对话停止新开发，待播放器交接/新候选验收后具名删除；词典和GitHub同步本轮无新派工。上表原版本记录仍是历史交付，不是新双端完成状态。

- 2026-11-07：用户授权全App布局重设计、展开式播放器与语音性能排查。V1_4_0_PLAN.md及三份既有简报已先持久化，跨对话工具成功下发功能1/词典/语音，沿用d2f2/b83b/5551及现有模型设置；目标0.7.0/0.3.0/0.5.0。登记表最近汇报仍为旧完成记录，本次等待主动交接，无新设备证据/远端同步。语音工作区原STATUS发送收据保留。

- 2026-10-14：用户批准1.3.0计划；功能1/语音仍使用登记worktree，当前模块基线1453bdb/3023608。目标0.6.0/0.4.0；短文生成器仍skill，用户明确授权本轮共享迁移，不重新分类。单一计划V1_3_0_PLAN.md与各原有简报固定权限/回复/停止规则，交付前不更新上述旧版本为完成。

- 2026-08-24：功能1成功交接到独立 Codex worktree，分支与 `master` 同起点 `06fca5e`。
- 首次规则回报链路已打通；功能1未读取其他功能目录或 Skill 目录，也未修改文件。
- 功能1随后主动披露误读 `C:\Users\zzf86\.codex\memories\MEMORY.md` 第 50–59 行。该内容未用于改动，但超出授权范围；总控已补充禁止读取全局 memory 的明确规则。
- 二次确认仅授权读取根 `AGENTS.md`、功能 `AGENTS.md` 和 `MANAGER_LINK.md`；功能1逐项确认已读，本轮无越界读取。纠正验证通过，首次偏差记录永久保留。
- 2026-08-24：功能2由用户明确分类为 `app-feature`；总控从干净提交 `f3dcf49` 创建独立 worktree 任务并交接完整开发简报。
- `.worktreeinclude` 仅复制用户明确授权的两套 Git 忽略词典到功能2 worktree；总控已确认两个 MDX 文件存在，原始词典仍未进入 Git。
- 2026-09-16：用户明确创建 `github-sync` 类型对话。首次只读检查确认本地 `master` 为 `680193e`、工作树干净且尚未配置 remote；GitHub 域名解析失败，因此没有核对远端引用，也没有执行 fetch、pull、push 或修改 Git 配置。
- 2026-09-16：用户首次明确授权上传。总控固定 `master=1701d5f`、远端 `main` 和五个历史标签；同步任务核对本地引用无误，但即使申请网络权限，SSH只读预检仍因DNS无法解析`github.com`失败。授权以失败结束；远端未发生本任务造成的变更。
