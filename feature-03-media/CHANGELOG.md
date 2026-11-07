# 变更记录

## 0.1.0（模块完成，待总控集成）

- 实现 `.saber.zip` 完整包的有界输入、严格 JSON/ZIP、清单/身份/SHA/CRC 与逐段 WAV 校验；全部导入 IO 在后台。
- 新增独立私有音频索引、不可变 revision、持久导入 journal、幂等恢复和原子活动指针；重复内容复用学习 ID，更新失败及正在播放的旧音频受保护。
- 提供固定公共 `MediaRuntimeHost`、`MediaPlayButton`、`MediaMiniPlayer` 和 `importStudyPackage`，并提供显式恢复/删除音频钩子。只通过 `StudyDocumentGateway` 协作，不互访功能数据库。
- 提取纯 Media3 播放服务，支持本段/全文、后台/通知与锁屏控制的服务接线、seek、0.5–2.0 倍速、切段、重播和沉浸 UI；目标强调与译文显隐，缺音频提示从电脑导入。
- 增加合成包/fake gateway 单元与 Android 链路测试源码。验证结果和设备边界统一见 `STATUS.md`；本模块尚未正式发布。
