# Turing 平台接入核对

核对日期：2026-11-03。状态：用户已提供 Key，已写入本地配置；DeepSeek 与 Embedding 均真实 HTTP200。首轮视频分析已完成，验收细节见 research-baseline.md。

## 已选配置

用户指定平台：https://live-turing-docs.cn.llm.tcljd.com/ 。

实际 API 根地址是 `https://live-turing.cn.llm.tcljd.com/api/v1`，不是文档站地址。
使用 `Authorization: Bearer <API Key>`。保留项目的 LangChain4j 和 OkHttp，不为切换供应商更换 Java 技术栈。

| 用途 | 本地配置 | 状态 |
| --- | --- | --- |
| DeepSeek 分析 | LLM_MODEL=deepseek-flash | 已验证文本与真实视频分析响应 |
| 文本向量 | EMBEDDING_MODEL=aliyun/text-embedding-v4 | 已验证 HTTP200 和1024维 |
| 语音转写 | 平台服务 aliyun/tingwu | 与现有客户端协议不兼容，不能只替换地址 |

本地 `.env` 的 LLM_BASE_URL 和 EMBEDDING_BASE_URL 已指向上述根地址，用户的 Key 已分别写入 LLM_API_KEY 和 EMBEDDING_API_KEY。
不要把 Key 提交到 Git、写入前端 VITE 变量或打印到日志。

向量集合使用 `research_aliyun_embedding_v4`，避免与原 bge-m3 集合混用。即便两种模型维度相同，向量语义空间也不能混用；更换模型必须重建索引。
`deepseek-flash` 是平台的浮动别名，应在实际验收记录中保存响应模型标识。不能据文档推断当前账号一定具有访问权限。

## ASR 的真实差异

上游 AliyunAsrUtils 实际是通用 multipart 客户端：上传本地 file 和 model，立即读取 JSON 的 text。
Turing 文档中的语音接口是 JSON POST `/audio/transcriptions/runs`，传入 service_name=aliyun/tingwu、language_code，以及 file.type=public_uri、file.file_uri=公网音频地址；随后用 task_run_id 轮询任务并读取 transcript/segments。

本机 `127.0.0.1` 的 MinIO 签名 URL 对平台不可达。不可把 `/runs` 填进 ASR_URL 并宣称完成接入，也不可把 Turing Key 发往原 SiliconFlow ASR 地址。
平台 ASR 未接通。本地已改为 127.0.0.1:18080 的 faster-whisper small，使用独立本地 Key，不转发 Turing Key。

本地开发已实现并运行离线转写，首轮英语访谈完成 ASR/OCR 上下文约33秒。中英文准确率仍需专门验收；人名在英文样本中存在误识别。运行方式见 local-runtime.md。
若后续部署具备平台可访问的私有对象存储签名地址，可实现单独的 Turing 异步转写适配器：有界轮询、总截止时间、失败状态、任务 ID 持久化及临时文件生命周期。无需更换文本分析服务。
平台返回的逐句时间戳也不能自动视为已接入：原代码目前仍按 60 秒分片构造区间。

## 收到 Key 后的验证顺序

1. 小请求验证 DeepSeek 文本响应，再验证真实工具调用和 JSON 解析；不把 HTTP 200 当作所有能力通过。
2. 一条中文文本验证 embedding 返回非空且维度符合预期；再验证 Qdrant 写入/检索。
3. 确定并实测本地音频转写路径，保留错误而不伪造转录。
4. 对公开访谈样本进行登录、上传、分析、持久化、重启和前端回看验收。

当前不宣称“一把 Key 已打通视频全链路”。单元测试只证明配置隔离与旧配置兼容，不证明平台权限、计费或可用性。

## 官方资料

- [首次调用与根地址](https://live-turing-docs.cn.llm.tcljd.com/quickstart/first-call/)
- [DeepSeek 模型目录](https://live-turing-docs.cn.llm.tcljd.com/panel/chat_completions/)
- [向量模型目录](https://live-turing-docs.cn.llm.tcljd.com/panel/embedding/)
- [语音转写协议与任务状态](https://live-turing-docs.cn.llm.tcljd.com/api-guides/generation/stt/)
