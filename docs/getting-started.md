# 运行指南

已有版本升级前先阅读[VideoDesk 标识与数据兼容迁移](identity-migration.md)，保留已有数据库、数据卷、对象桶和消息资源配置。

## 只看界面

需要 Node.js 22+。在仓库根目录执行：

```bash
cd client
npm ci
npm run dev
```

打开 `http://localhost:5173/?demo`。这是 Video Agent 静态示例，不使用真实视频、后端或模型，也不演示研究项目和报告持久化。完整研究工作区需要下面的服务。

## 完整业务需要什么

| 组件 | 要求与用途 |
| --- | --- |
| JDK | 21+；Maven 启动及编译使用的 JDK 都需满足要求 |
| Node.js | 22+；Vue 开发与构建 |
| Docker Compose | v2；本地存储 override 使用 `!override`，需要支持该语法的版本 |
| MySQL / Redis / 对象存储 / RocketMQ / Qdrant | 由 Compose 编排，配置见 `.env.example` |
| FFmpeg / Tesseract | FFmpeg须支持 `-fps_mode`；Tesseract需中英文语言包 |
| 文本模型、Embedding、ASR | 三类独立能力；使用自己获授权的接口和凭据 |
| Python / faster-whisper | 可选，仅使用本地 ASR 时需要 |
| yt-dlp | 可选，仅在线链接导入需要；源站限制可能导致失败 |

模型调用可能产生费用。示例配置中的价格0不表示服务免费。当前已验收单张画面问答，视频主分析仍主要使用ASR与关键帧OCR，尚无连续视频原生视觉理解。

## 配置

在新克隆的仓库根目录复制 `.env.example` 为 `.env`，填写数据库、缓存、对象存储和模型配置。已有环境保留自己的 `.env`。密钥、视频、模型与数据目录均不提交。

- 新数据库的 `DB_USERNAME` 与 `MYSQL_APP_USER` 应一致。
- 替换示例密码，保证应用配置与 Compose 初始化一致。
- 文本模型使用 `LLM_BASE_URL`、`LLM_API_KEY`、`LLM_MODEL`。
- 向量服务使用 `EMBEDDING_BASE_URL`、`EMBEDDING_API_KEY`、`EMBEDDING_MODEL` 和显式 `EMBEDDING_REVISION`。
- 转写使用 `ASR_URL`、`ASR_API_KEY`、`ASR_MODEL`；当前客户端要求 multipart 转写协议。
- 原 SiliconFlow 兼容配置仍保留；Turing 接入和协议差异见 [turing-integration.md](turing-integration.md)。服务可用性与模型名称以供应商实际状态为准。
- 前端代理默认访问 9090；按后端实际地址设置 `VITE_DEV_PROXY_TARGET`。分开部署再设置 `VITE_API_BASE_URL`。

切换 Embedding 模型或其语义版本时更新修订号，在阅读页「资料处理与检索索引」显式重建；维度相同也不表示向量语义兼容。旧向量身份不明时保留关键词检索，普通读取不会自动重建。

## 支持环境与推荐启动路径

首个支持环境为 Linux 或 WSL2，使用 JDK 21、Node.js 22、Python 3.11 和 Docker Compose。Windows 原生可开发前端、编译后端；媒体工具、容器通信和脚本验收以 Linux/WSL2 为准。

推荐使用 `docker-compose.yml` 加 `compose.local-storage.yml` 的命名卷路径。该路径使用 RustFS 的 S3 兼容接口，保留现有 Java 存储客户端。首次启动前设置 `.env`，然后：

```bash
bash scripts/local-infra-up.sh
cd server
./mvnw -B test package
cd ..
python3 scripts/local_runtime.py backend
```

在另一个终端启动前端：

```bash
cd client
npm ci
npm run dev -- --host 127.0.0.1
```

JDK 排查同时运行 `java -version`、`javac -version` 和 `./mvnw -version`。如果 Maven 使用了旧 `JAVA_HOME`，仅终端 `java` 正确仍可能编译失败。

使用本地 ASR 时，单独建立 Python 虚拟环境，安装 `scripts/requirements-local-asr.txt`，在该环境执行 `python scripts/local_runtime.py asr`。默认使用当前 Python；也可设置 `LOCAL_ASR_PYTHON`。模型权重可能需要联网下载，首次运行前确认空间与许可。仅做 HTTP 契约测试时安装 `scripts/requirements-asr-test.txt`，无需安装模型。

现有机器的端口、可选工具目录和 Windows/WSL 通信配置见[本机运行记录](local-runtime.md)，不作为新安装的固定路径。RustFS 不自动迁移原 MinIO 数据；已有实例应沿用其 Compose 项目名和卷配置。

仅使用原 `docker-compose.yml` 的 MinIO 路径作为兼容选项保留，需要自行确认镜像可用性；当前新安装与 CI 按上面的 S3 兼容路径验证。

升级前阅读[升级、备份与恢复](upgrade-and-backup.md)。不要用删除数据卷的方式解决迁移问题。

## 启动后检查

1. 请求后端 `/health`，正常返回 `data: "UP"`。这只说明应用存活。
2. 打开 `http://localhost:5173`，注册或使用自己的本地账户。
3. 在独立演示项目上传获授权的视频，等待解析完成，进入证据工作区。
4. 按[演示脚本](demo.md)验证证据、报告及导出。上传完成不等于解析完成；模型失败需查看页面明确错误。

## 检查命令

```bash
# 仓库根目录
cd client
npm test
npm run build
cd ../server
./mvnw -B test
cd ../extension
node --test
```

MySQL 与 HTTP 探针的前置条件见[验证索引](verification.md)。数据库任务探针须先停止后端并满足脚本检查条件，避免与真实报告任务混跑。

结束应用时关闭相应前台进程；基础设施按启动时相同的项目名和 Compose 文件执行 `stop`。保留数据卷与已有资料。

2026-11-05已补做[空数据卷部署与干净前端安装](deployment-reproduction-verification.md)。低内存机器可串行运行前端测试：`node --test --test-concurrency=1 src/*.test.js`，避免多个测试进程同时占用内存。
