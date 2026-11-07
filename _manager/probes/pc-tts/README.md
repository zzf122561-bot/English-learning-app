# 电脑离线语音试听

2026-11-08 当前选择：用户选定 Kokoro，转入 saber Studio，实施入口为 `_manager/DUAL_END_PLAN.md`。Pocket 专用环境/权重已清理，下面试听结果与成品证据保留；历史复现命令不表示当前已安装 Pocket。Kokoro 固定模型/环境暂供新 Studio 复用，后续由 Studio 自身依赖锁接管。

2026-11-07 用户同意先比较 Kokoro 与 Pocket TTS 的三段本地样音。此目录是总控的可行性实验工具，不是新的 App 模块或功能对话；不修改 Android App、模型选择、版本或签名。

## 范围与文件

- 运行环境、下载权重、临时文件：`_manager/local/pc-tts-audition/`，全部 Git 忽略。
- 试听产物：`_manager/artifacts/pc-tts/2026-11-07-audition001/`，全部 Git 忽略。
- 第一段只复用已授权的 68 词去编号样例；原位置为 `_manager/probes/tts-device/app/src/main/assets/probe-sample.txt`，2026-11-08 旧宿主退出后保留到 `_manager/local/pc-tts-audition/probe-sample.txt`。另外两段是本实验的合成对话/数字长句样例，50/83 词。既有 samples.json 和试听证据保留，两个引擎使用完全相同的输入。
- 不读取 Skill 词库或其他故事；不把私有样例、音频或模型提交 Git、上传服务。下载请求只有公开软件和模型文件，合成时禁用 Python socket 连接及模型联网查找。
- 当前状态：两套模型各三段成功，离线 HTML 与 ZIP 已生成；等待用户试听。声音自然度与内容正确性尚未验收，不宣称已取代手机语音。

## 本机结果

Core Ultra 5 125H / 约 16 GB 内存 / Windows / Python 3.12.10 / PyTorch 2.15.0+cpu；两个模型串行运行，均 CPU 2 线程，没有 GPU/NPU。每个输入仅取一次成功合成，属于可行性样本，不是多轮性能基准。

| 样例 | Kokoro 生成/音频秒数 | Pocket TTS 生成/音频秒数 |
|---|---:|---:|
| 原短文第一段，68 词 | 13.832 / 27.075 | 8.829 / 27.280 |
| 合成对话，50 词 | 7.804 / 15.975 | 4.827 / 14.640 |
| 合成数字长句，83 词 | 13.482 / 28.150 | 8.312 / 25.120 |
| 合计 | 35.118 / 71.200 | 21.968 / 67.040 |

本次模型初始化另计 Kokoro 8.112 秒、Pocket 16.880 秒，不包含 Python/依赖启动及首次下载，不能解释成首次安装至出声时间。六段均 24 kHz / 单声道 / PCM16，模型浮点输出有限、非静音、削波比例 0；没有自动语音识别或人工逐字听验结论。

完整结果、模型来源和音频哈希分别保存在产物目录的 `kokoro/RESULT.json`、`pocket/RESULT.json`，不在其他状态文档复制正文。`试听对比.html` 支持同段切换、单个音频播放、倍速和暂停全部；`all-three.wav` 是便于试听的三段合辑，段间插入 1 秒静音，不改变逐段原始结果。可携带 ZIP 为 `_manager/artifacts/pc-tts/2026-11-07-audition001.zip`。

## 可复现操作

使用 Windows / Python 3.12 / uv。两个独立 venv 分别位于上述本地目录的 `kokoro-env` 与 `pocket-env`。依赖锁定在本目录两个 `*-requirements.txt`；`setup.ps1` 只安装到指定 venv，uv/Hugging Face 缓存固定在项目忽略区。

1. 为两个引擎创建 Python 3.12 venv。
2. `pwsh -NoProfile -File _manager/probes/pc-tts/setup.ps1 -Engine kokoro`（Pocket 使用 `-Engine pocket`）。
3. `python _manager/probes/pc-tts/prepare_samples.py`。
4. 分别执行 `python _manager/probes/pc-tts/download_models.py kokoro` 与 `... pocket`。下载固定 revision，记录大小和 SHA-256；模型来源仅官方仓库，Pocket 使用官方公开的无声音克隆版本及匹配的内置 Alba embedding。
5. 用各自 venv Python 串行执行 `audition.py kokoro` 和 `audition.py pocket`。默认 CPU 2 线程，随机种子 42/43/44；已有音频不覆盖，重跑需传新的 `--run` 名称。Kokoro 使用 `af_heart` / speed 1.0；Pocket 使用默认英文 2026-10 配置 / Alba / 默认 temperature 0.3 / 不量化。
6. 两套完成后执行 `python _manager/probes/pc-tts/render_results.py`，得到离线 HTML 播放页和 ZIP。

权重先校验再加载。模型初始化与逐段合成分别计时，合成计时不包括写 WAV、下载和进程启动；第一段标记为模型加载后的首次合成，后两段复用同一模型。默认参数是此次可行性试验配置，不是最佳性能结论。每段检查非空、有限浮点、非静音及削波比例；这些检查不替代听感或逐字正确性验收。

Windows 沙箱首次拒绝 phonemizer 将发音 DLL 复制到临时目录，导致 Kokoro 缺少生僻词回退。保留失败并停止的行为；未绕过生僻词检查。临时目录已收敛到项目忽略区，实际 Kokoro 合成经执行工具批准在正常权限下运行。没有关闭 TLS、修改全局代理或改写系统 Python。

Pocket 首次合成因实验脚本外层 `inference_mode` 与其后台生成线程的可写 KV cache 冲突失败，没有交付失败音频。仅将 Pocket 调用上下文改为其官方 API 使用的 `no_grad` 后成功；Kokoro 调用与已完成结果不变，不重复生成。失败日志保留在忽略目录 `pocket-inference-mode-failure.log`。

## 来源与许可

- [Kokoro 官方代码](https://github.com/hexgrad/kokoro) / [权重](https://huggingface.co/hexgrad/Kokoro-82M)：Kokoro 0.9.4，权重 Apache-2.0；模型 revision 固定在 `download_models.py`，不复制模型进 App。
- [Pocket TTS 官方代码](https://github.com/kyutai-labs/pocket-tts) / [公开无克隆权重](https://huggingface.co/kyutai/pocket-tts-without-voice-cloning)：Pocket TTS 4.0.1 代码 MIT、模型 CC-BY-4.0；使用官方配置对应的权重、tokenizer 与内置音色，不调用受限声音克隆文件或使用凭据。
- 发音与运行依赖保留原安装包内许可证；此次个人本机试听不等同第三方组件进入 APK 的许可证审查或 App 发布验收。

后续仅在样音可接受后规划电脑批量生成和手机音频包导入。当前 App 尚未新增外部逐段音频导入入口。
