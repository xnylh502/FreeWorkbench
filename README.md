# 免费工作台 (FreeWorkbench)

> **零 API Key · ChatGPT 前端美学 · 全网免 Key 免费模型自动发现与限流无感顺延切换的原生 Android AI 工作台**

受 ChatGPT 极简现代前端美学与 RikkaHub 多渠道客户端架构启发，**免费工作台**将传统「手动填 Key、遇限流直接报错」的 AI 客户端彻底改造为**全自动免 Key 免费模型通道引擎**：

- **零密钥开箱即用**：无需申请或填写任何付费 API Key，内置并动态扫描全网公开匿名 / 免 Key 免费通道。
- **限流不报错，自动顺延切换**：当某个免费模型触发 `429` 限流、免费额度耗尽、排队过久或节点超时时，系统不会弹出报错中断聊天，而是自动标记智能冷却倒计时，在当前对话/生成任务中无感顺延切换至下一个免 Key 通道，直至产出结果或全池耗尽。
- **可视化「通道切换轴」**：每一条 AI 回复、每一张生成图片、每一段生成视频上方均带有实时**通道切换轴（Switch Axis）**，**每个节点均明确标注真实模型型号、通道来源、耗时及限流/切换原因**，并可展开查看完整调度链路。
- **三大独立工作环境**：
  1. **自由对话工作台**：ChatGPT 风格浅色 / 深灰 / 纯黑 OLED 主题、侧边历史抽屉、流式 Markdown 渲染与代码块一键复制、换下一通道重生成。
  2. **免 Key 生图工作台**：内置**全语言自动英译视觉提示词引擎**（中/日/韩等任意语言自动润色为 FLUX / SDXL 原生可懂英文描述，通道切换轴实时记录英译节点与英文词）、风格预设、比例选择、反向提示词、画廊全屏预览、一键保存相册/分享，以及**一键送入图生视频**。
  3. **免 Key 生视频工作台**：同样内置**全语言自动英译镜头提示词**，支持**文生视频 (T2V)** 与 **图生视频 (I2V)**、内置 Media3 ExoPlayer 播放器与 MP4 保存；开启「混合首帧兜底」后，纯文生视频通道全满时会自动先免 Key 生图再无缝切入 Wan2.1 / Wan2.2 图生视频。
  4. **全网免费通道雷达**：一键并发扫描全网可用免 Key 节点，实时显示冷却倒计时、成功/切换统计、置顶优先级，并支持添加自定义免 Key OpenAI 兼容地址（如局域网 Ollama / LM Studio）、Hugging Face Space ID 或远程 JSON 订阅源。
  5. **永久固定签名覆盖升级 + 历史备份/恢复**：自 `v1.1.0` 起已锁定固定发布签名证书，后续所有版本可直接覆盖安装、完整保留对话与通道记录；设置页亦提供 JSON 一键导出与无损合并导入。

---

## 内置与自动探测的免 Key 通道生态

| 模态 | 通道来源 | 代表模型（支持实时动态发现） | 密钥要求 |
| :--- | :--- | :--- | :--- |
| **自由对话** | **Pollinations Classic** | `openai-fast` (`gpt-6-luna-classic`) | 无需 Key |
| **自由对话** | **LLM7.io Free Turbo** | `gemma4:31b`、`gpt-oss:20b`、`mistral-Nemo-Instruct-2407`、`default` | 无需 Key (`unused`) |
| **自由对话** | **AI Horde 分布式集群** | 动态拉取 20+ 在线社区 LLM（`Qwen4-35B-A3B`、`Qwen3.8-Flash-Next`、`Gemma4-26B`、`devstral-24B`、以及 `Qwen3.5-4B` / `Llama-3.2-3B` / `Qwen3-0.6B` / `Qwen2.5-0.5B` 等超轻兜底模型） | 无需 Key (官方匿名 `0000000000`) |
| **自由对话** | **Hugging Face Spaces** | 动态探测运行中的公开 Gradio Chat Space | 无需 Key |
| **免 Key 生图** | **Pollinations Classic** | `sana` | 无需 Key |
| **免 Key 生图** | **Hugging Face ZeroGPU** | `FLUX.1-schnell`、`SDXL-Lightning` 及雷达动态发现的 T2I Space | 无需 Key |
| **免 Key 生图** | **AI Horde 图像集群** | 动态拉取 130+ 在线模型中排队最快的节点（`ICBINP`、`Rev Animated`、`Deliberate`、`Flux.1-Schnell fp8`、`Juggernaut XL`、`AlbedoBase XL` 等） | 无需 Key (官方匿名 `0000000000`) |
| **免 Key 视频** | **Hugging Face ZeroGPU** | 文生视频：`LTX-Video-Distilled`、`CogVideoX-2B`、`ModelScope-T2V`<br>图生视频 / 混合兜底：`Wan2.1-Fast`、`Wan2.2-FP8-Faster` | 无需 Key |
| **自定义扩展** | **自定义源 / 局域网** | 任意免 Key OpenAI 兼容接口（Ollama / LM Studio）、任意 HF Space、远程 JSON 订阅 | 无需 Key |

---

## 下载安装

前往本仓库 **[Releases 页面](../../releases/latest)** 下载最新签名版 `FreeWorkbench-v1.1.0.apk`，在 Android 7.0+（API 24+）设备上直接安装即可使用。

---

## 本地构建

```bash
# 运行核心故障切换路由、Gradio 协议与通道发现单元测试
./gradlew testDebugUnitTest

# 编译可安装签名版 Release APK
./gradlew assembleRelease
```

构建产物位于 `app/build/outputs/apk/release/app-release.apk`。

---

## 说明

本软件仅接入公开声明支持匿名或免密钥调用的合法开源/社区免费推理接口（Pollinations Classic、LLM7 Free Tier、AI Horde 官方匿名集群及 Hugging Face 公开 Gradio Spaces）。公开免费节点的可用性与限流额度受社区算力实时波动影响，应用会自动通过通道切换轴顺延调度并在通道雷达中动态刷新。
