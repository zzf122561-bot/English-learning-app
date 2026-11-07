# saber-vocabulary-api-v1

由既有英语语境短文 Skill 实现的受控命令接口。唯一生产数据库 `D:/CodexData/skills-data/english-vocabulary-story/vocabulary.sqlite3`，唯一入口 `D:/CodexData/skills/english-vocabulary-story/scripts/vocab_story.py studio-api`。一进程一次 JSON 请求从 stdin 读取，stdout 只输出一条 JSON 响应；诊断 stderr，不输出凭据。Studio 通过包含依赖的自己子进程 `--skill-gateway` 使用 runpy 调用该精确脚本，不要求系统 Python；不能把 Skill 源码/词库复制进产品包。

请求顶层 `{ "protocol":"saber-vocabulary-api-v1", "operation":"...", "requestId":"...", "payload":{} }`；响应 `{ "protocol":"saber-vocabulary-api-v1", "requestId":"...", "ok":true, "data":... }`，失败 ok=false、error={code,message}，退出码非零。只接受已知 operation；输入最多 16MiB。缺库、版本不支持、路径不符不自动建库。

| operation | payload | data |
|---|---|---|
| capabilities | {} | databasePath、schemaVersion、operations（列表）、writable（布尔） |
| query | 可选 query（ID/单词/释义文本）、ids（精确ID列表）、usage（all/used/unused）、articleId、limit/offset | records、total；record 为 id,word,chinese,usageCount,articles；article 为 id,title,date |
| articles | {} | articles 数组（id,title,date） |
| usage_details | 可选 ids/articleId | rows（id,word,chinese,articleId,articleTitle,date），不能重复统计同一使用事件 |
| upsert | words:[{word,chinese}], sourceRef | records；复用原编号/事务分配新编号，调用原实现；原规则 single-word only |
| update_meaning | id,chinese,sourceRef | record；写入变更历史，禁止改 ID/英文 |
| validate_targets | targets:[{id,word,chinese}] | valid, conflicts:[{id,reason}]；只读，编号/英文冲突必须报错。释义差异返回明确提示，不擅自改词库 |

不存在的 IDs 不静默丢弃；query 中 ids 可任意排序，实际导出顺序由 Studio 保存。搜索/过滤只在接口内实现，Studio 不直连 SQLite。含新旧 usage 表时由 Skill 统一去重/统计，不能抛弃历史记录。articleId 是共享记录自身 ID，不等同学习包内容 articleId；Studio 本地文章关联可通过 targets IDs 导出，禁止混淆两种身份。

Studio 批量导出先固定选中 IDs 和字段快照，之后排序/随机；导出不写使用历史（生成故事才按现有规则写）。查询分页受控最大 10000 条，Studio 读完全部页后导出；不得截断后仍声称导出全部。测试隔离 DB 使用 Skill 原有 --db/测试机制，禁止用生产词库测试写入。

## 2026-11-08 接口就绪交接

Skill 已实现全部7操作，命令为 `vocab_story.py studio-api [--db ISOLATED_TEST_DB]`（--db 在子命令之后）。Python3.10+，已验证3.12.14、python-docx1.2.0/lxml6.1.1/typing_extensions4.16.0；不调用外部shell。11组新增接口/并发/缺库/历史回归与6组既有生成回归通过，runpy精确入口已验证；生产库只读验证前后文件不变。直接沿用这些证据，Studio只补自己的进程接线/冻结入口，不复跑整套Skill测试。

Studio任务额外明确授权：只读/执行精确 `D:/CodexData/skills/english-vocabulary-story/scripts/vocab_story.py`，只读 `scripts/studio_api_test.py` 用于了解隔离测试库构造；不得人工读取生产DB、不得修改Skill源码或将它复制进Studio包。所有写入验证只对自身.local隔离库。可在程序正常运行时通过受控接口访问唯一词库，测试不自动执行生产upsert/update_meaning。接口源的后续变更仍由Skill对话维护。
