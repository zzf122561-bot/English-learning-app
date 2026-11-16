# GitHub 同步记录

本文件只追加记录每次由用户明确授权的 GitHub 同步尝试。成功、失败和部分完成必须分别写明；没有远端证据时不得标记成功。

## 2026-09-16 — 首次上传尝试 001

### 授权范围

- 用户明确授权：是。
- 远端：`zzf122561-bot/English-learning-app`。
- 传输地址：`git@github.com:zzf122561-bot/English-learning-app.git`。
- 主分支：本地 `refs/heads/master` → 远端 `refs/heads/main`。
- 授权主分支提交：`1701d5f76c49a8faca1904c0940c68bf2fa31e9e`。
- 授权标签：`app-v0.3.0`、`feature-01-v0.1.0-user-tested`、`feature-01-v0.2.0-font-sizing`、`feature-01-v0.2.0-user-tested`、`feature-01-v0.2.0-user-verified`。
- 强制推送、删除、镜像、批量分支：均未授权。

### 前置证据

- GitHub插件确认仓库存在、公开、size为0、默认分支为`main`，当前插件连接具有pull和push权限。
- 同步任务确认工作树干净。
- 本地`refs/heads/master`与授权SHA一致。
- 五个标签的直接对象SHA逐一与总控授权一致。
- Git跟踪文件扫描未发现APK、AAB、JKS、keystore、MDX、MDD、数据库或`local.properties`候选。

### 执行结果

- 状态：`blocked_before_push`。
- 同步任务先执行SSH只读远端核验，并为本次授权申请网络权限后重试。
- 两次均失败于：`Could not resolve hostname github.com: Temporary failure in name resolution`。
- 连接没有进入SSH认证阶段，因此没有判定SSH密钥是否有效。
- 未配置`origin`，未执行fetch、pull或push。
- 远端没有本任务造成的分支、标签或部分内容。
- 本地文件、配置和Git历史未被同步任务修改。

### 授权终止

- 本次授权随失败回报结束。
- 网络恢复后不得自动补传；再次尝试必须取得用户新的明确授权，并按当时最新本地`master`重新固定SHA。
- 不得改用GitHub内容API逐文件重建仓库历史。

## 2026-09-16 — 首次上传重试 002

### 授权范围

- 用户再次明确授权重试，并确认GitHub连接器已经连接。
- GitHub连接器重新确认仓库存在、公开、size为0、默认分支为`main`、分支列表为空，当前连接具有push权限。
- 本地 `refs/heads/master` → 远端 `refs/heads/main`。
- 本次固定的本地主分支提交：`828313db1a8dc694de53872b13b4f73af0a1d84b`。
- 授权标签仍为attempt 001列出的五个精确标签；未授权功能分支、强推、删除或镜像。

### 执行结果

- 状态：`blocked_before_push`。
- 同步任务重新确认工作树干净、`master`与授权SHA一致、五个标签直接对象SHA一致、当前仍未配置remote。
- 同步任务申请网络权限后，用SSH地址执行只读`ls-remote`。
- 仍失败于：`Could not resolve hostname github.com: Temporary failure in name resolution`。
- 连接没有进入SSH认证；连接器成功不等于本地Git终端的DNS和SSH链路可用。
- 未配置`origin`，未fetch、pull或push；远端没有分支、标签或部分上传；本地无同步任务造成的变更。

### 授权终止

- 本次重试授权随失败回报结束。
- 后续重试仍需用户新的明确授权，并以届时最新本地`master`重新固定SHA。

## 2026-09-16 — 首次上传成功 003

### 授权范围

- 用户在专用GitHub同步任务中直接明确授权，把本地`master`推送到公开仓库`zzf122561-bot/English-learning-app`的`main`，并逐个推送五个既有历史标签。
- 授权的主分支提交：`828313db1a8dc694de53872b13b4f73af0a1d84b`。
- 未授权功能分支、未提交文件、强推或删除远端引用。

### 执行结果

- 状态：`success`；使用标准Git普通非强制push，无部分失败。
- 远端`refs/heads/main`经只读复核为`828313db1a8dc694de53872b13b4f73af0a1d84b`。
- 远端`refs/tags/app-v0.3.0`直接对象SHA：`22ad46b4f9e97aaf100a8fb395092f1fc6f2bff2`。
- 远端`refs/tags/feature-01-v0.1.0-user-tested`直接对象SHA：`1bfcb294ef7ef5461d981410cc70dd5a61f46d41`。
- 远端`refs/tags/feature-01-v0.2.0-font-sizing`直接对象SHA：`e920eae7b377449e53945776c06d73381b18a366`。
- 远端`refs/tags/feature-01-v0.2.0-user-tested`直接对象SHA：`e51c17344cd88189ea75b35783fc4741234d04fd`。
- 远端`refs/tags/feature-01-v0.2.0-user-verified`直接对象SHA：`4ddb33d2217bfd8c0c893759239ea40024136b10`。
- 未推送功能分支、APK、用户词典、签名密钥或未提交改动；`origin`保持登记的HTTPS地址。

### 后续分支范围

- 用户随后要求同步所有本地分支：`master`、`codex/1`和`codex/feature-02-dictionary`。
- 功能分支工作树干净，提交分别为`207e308bb3d3106648eb82550698e1eb98d2baff`与`de23797a29fa2c0c3927ce376bca6c4f8c3a65d5`，均已被本地`master`包含。
- 2026-09-16只读预检确认远端功能分支尚不存在；公开推送等待用户在专用同步任务中直接确认，不得把本条记录视为授权。

## 2026-11-07 — saber 1.4.0 主线同步授权

- 用户在总纲`01a024cb-1fba-7b23-a357-67eb2ad592b4`直接发送“推送github”，授权同步刚交付的项目主线；无需到同步对话重复确认。
- 同步执行对象：`01a0a8b9-837e-7252-935f-8c92ce0cdb1b`。完成或失败仅向上述总纲主动报告一次，随后停止等待；工具审批/认证/网络异常、无法快进或范围变化立即停止并报告。
- 远端固定`https://github.com/zzf122561-bot/English-learning-app.git`；范围仅`refs/heads/master`普通推送到已有`refs/heads/main`，不创建其他分支/标签，不自动跟随标签，不上传Release附件。
- 授权前主线为`e079b641b0b8913639517ea23e0a21ce25be7eec`，工作区干净。总控将本条授权记录先提交本地，随后把包含本条记录的精确主线SHA写入跨对话指令；同步任务必须核对该SHA，不自行选择更新提交。
- 执行前仅核对授权引用、登记远端、快进关系和待上传Git对象中的受保护资料；保留完整本地历史，禁止强推、删除、pull/merge/rebase或逐文件重建。详细权限与回报字段沿用`_manager/GITHUB_SYNC_POLICY.md`。
- 状态：待同步任务执行与一次完整结果回报。此授权记录本身不证明GitHub已更新。

### 2026-11-07 执行结果

- 状态：`success`，总控接收专用同步任务的一次完整主动回报，直接沿用其远端核验，不重复查询。
- 实际引用：本地`refs/heads/master` → `https://github.com/zzf122561-bot/English-learning-app.git`的`refs/heads/main`。
- 授权/本地SHA：`3a23ae50284fff7e96ba5f043136ed7c90ed4e42`；推送前master/HEAD与此一致，工作区干净，origin精确匹配登记URL。
- 远端从`ce9bf2554bcfd2f339f60fa0161b3cf59c5eef5a`快进到`3a23ae50284fff7e96ba5f043136ed7c90ed4e42`，推送后只读查询核对完整SHA一致。
- 上传范围检查：69个新增提交、1354个新增对象路径；初筛11项均为vendor/qwen3-tts tokenizer C/C++源文件误报。精确路径/扩展名检查未发现禁止的APK、模型、MDX/MDD、密钥、数据库或凭据配置候选，无新增≥20MiB大文件；没有读取/输出凭据内容。此为该扫描范围的结果，不扩称内容安全审计。
- 执行`git -c push.followTags=false -C D:\Codex_Project\Codex_EnglishApp push --no-follow-tags origin refs/heads/master:refs/heads/main`，退出码0，输出`ce9bf25..3a23ae5 master -> main`。
- 无部分失败、无未推送授权内容、无认证/网络/审批阻塞。没有其他分支/标签、GitHub Release或附件上传；没有fetch/pull/merge/rebase、强推或删除。
- 本次授权完成，任务停止等待；本条回执作为推送后的本地审计提交保存，不追加推送或循环上传回执。

## 2026-11-08 — 双端主线与手机正式2.0.0同步授权

- 用户在总纲 `01a024cb-1fba-7b23-a357-67eb2ad592b4` 直接发送“手机测试没问题，上传github”。本次授权包含已交付双端代码、手机用户验收记录与依发布规则创建的正式标签，无需用户到同步对话重复确认。
- 执行对象：`GitHub同步：EnglishApp`，任务 `01a0a8b9-837e-7252-935f-8c92ce0cdb1b`。只向上述总纲一次完整汇报成功、部分成功、失败或阻塞，然后停止等待；不需要纯确认回执。
- 远端固定 `https://github.com/zzf122561-bot/English-learning-app.git`。
- 范围一：本地 `refs/heads/master` → 已有远端 `refs/heads/main`，普通快进、不自动跟随标签。总控先提交本段及验收记录，再在跨对话指令提供包含这些记录的精确完整提交SHA；执行时必须匹配，不自行改用更新提交。
- 范围二：本地 `refs/tags/app-v2.0.0` → 远端同名标签，允许首次创建。标签解引用提交固定 `4691ae100378f6e837e30fad2a36414df081f9b9`；本地创建后由总控在指令提供精确标签对象SHA。远端同名同对象时跳过；存在不同对象即停止，不覆盖。
- 不推送其他功能分支或标签，不创建GitHub Release，不上传APK、Windows程序、学习包、模型、词典、词库、签名及其他Git忽略资料。不得强推、删除、镜像、pull/merge/rebase或以内容API重建历史。
- 仅做本次授权引用/远端/快进关系及待上传Git对象的受保护资料检查；执行前后远端SHA核对由同步任务完成。平台审批拒绝、认证或网络错误、不能快进、范围变化立即停止并报告，不换路径绕过。
- 状态：待执行。此授权正文不表示已上传。成功后总控只保存一次本地审计回执，不循环追加推送回执提交。

### 2026-11-08 执行结果：远端前置查询失败

- 状态：`blocked_before_push`。总控接收专用同步任务一次完整回报，不重复查询远端。
- 本地前置检查通过：工作树干净，`master=99ba8e47b5dc4a50651148d79994b3c28d6a25f2`；`app-v2.0.0` 标签对象 `0b00d1740904ef8a5db9dc9ac2b65ddc5831710d`，解引用提交 `4691ae100378f6e837e30fad2a36414df081f9b9`；origin精确匹配登记HTTPS URL。
- 远端命令：`git -C D:\Codex_Project\Codex_EnglishApp ls-remote origin refs/heads/main refs/tags/app-v2.0.0 refs/tags/app-v2.0.0^{}`。
- 退出码128：`TLS connect error: error:0A000126:SSL routines::unexpected eof while reading`。未取得本轮远端main或标签SHA，无法判定快进关系或同名标签状态；未进入新增对象扫描与push阶段。不把它解释为已确定的DNS、凭据或权限问题。
- 实际推送为零，两个授权引用均未推送，无部分成功或本次任务造成的远端变更。未重试、改传输路径、fetch/pull/merge/rebase、强推或删除，未编辑项目文件或读取凭据。
- 本次授权依协议随失败回报结束；需用户新指令后再固定最新本地提交及同一标签重试。本条失败回执只提交本地，不据此自动推送。

## 2026-11-16 — 主线与app-v2.0.0重试授权

- 用户在总纲 `01a024cb-1fba-7b23-a357-67eb2ad592b4` 明确指示：“重试上传 GitHub，把主线和 app-v2.0.0 标签都推送上去。”这是本次新的授权，取代11月8日已结束的失败尝试。
- 远端仍为 `https://github.com/zzf122561-bot/English-learning-app.git`。仅 `refs/heads/master` → 已有 `refs/heads/main`，以及 `refs/tags/app-v2.0.0` → 同名远端标签；标签允许首次创建，不允许覆盖不同对象。
- 授权准备时主线 `236f0a9e6de68266f21d5c30dfd65648dc53f7ba`，工作树干净；本段先提交本地，包含本段的最终主线SHA由总控跨对话消息精确下发，不得自行换用其他提交。
- 标签对象保持 `0b00d1740904ef8a5db9dc9ac2b65ddc5831710d`，解引用提交 `4691ae100378f6e837e30fad2a36414df081f9b9`；不重建标签或APK。
- 执行对象与回报规则沿用本文件前次授权及 `GITHUB_SYNC_POLICY.md`：同步对话 `01a0a8b9-837e-7252-935f-8c92ce0cdb1b` 只向本项目总纲一次完整报告，随后停止等待。执行前后核对精确引用/SHA、远端与快进关系，扫描待上传对象的禁止资产；成功证据由总控直接沿用。
- 普通非强制逐引用push，禁用跟随其他标签；不上传附件/私有资产，不改传输地址、不关闭TLS校验，不fetch/pull/merge/rebase，不以其他工具重建历史。认证、网络、平台审批或非快进异常时停止并报告，不绕过。
- 状态：待本次执行结果；本段不证明上传成功。完成后仅在本地保存一次审计回执，不循环推送回执提交。

### 2026-11-16 执行结果：两项同步成功

- 状态：`success`；标准Git普通非强制逐引用push，两项命令均退出0，无部分失败。总控通过正常 `wait_threads` 完成结果接收下列完整证据，直接沿用，不重复查询远端。
- 远端：`https://github.com/zzf122561-bot/English-learning-app.git`。
- 主线：本地 `refs/heads/master` → 远端 `refs/heads/main`；推送前远端 `3a23ae50284fff7e96ba5f043136ed7c90ed4e42`，授权本地及推送后远端均为 `c4f39f2701b5f789ae85959b60f8a0c3bad21e87`，已核对一致，普通快进成功。
- 标签：本地 `refs/tags/app-v2.0.0` → 远端同名标签；推送前不存在，首次创建成功。远端标签对象核对为 `0b00d1740904ef8a5db9dc9ac2b65ddc5831710d`，解引用提交核对为 `4691ae100378f6e837e30fad2a36414df081f9b9`，两者均与授权本地对象一致。
- 待上传对象检查覆盖旧远端主线至新主线的35个提交、503个对象路径，未发现禁止的APK/AAB、Windows程序、模型、MDX/MDD、密钥、本地/凭据配置或数据库等候选，无新增≥20MiB大文件。未读取或输出凭据；这是本次路径/对象扫描结果，不扩称全部内容安全审计。
- 未推送其他分支/标签，未创建GitHub Release或上传附件，未强推/删除/fetch/pull/merge/rebase，未编辑项目文件或创建提交；同步结束时本地工作树干净。全部授权引用完成，任务停止等待新授权。
- 独立通信例外：同步任务向总纲发送完成消息被平台自动审批拒绝，要求用户直接授权该跨任务消息；任务没有重试或换路径发送。推送本身成功不受影响，总控已从受支持的任务完成结果读取本回执，无需为本次交付再发送消息。
- 本条回执及对应状态作为后续本地审计提交保存，不循环推送回执提交；远端主线准确停在上列授权提交。
