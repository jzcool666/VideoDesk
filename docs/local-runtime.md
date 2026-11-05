# VideoDesk：Windows + WSL 运行

在 `D:\project\video\VideoDesk` 开发。前端可在 Windows 运行；后端与基础设施使用 Ubuntu-22.04 WSL2。使用完整 JDK 21（含 javac）、Node.js 22+、Docker Compose、支持 `-fps_mode` 的 FFmpeg 和带 `chi_sim` / `eng` 的 Tesseract。

## 准备环境

从 `.env.example` 复制 `.env` 并配置自己的凭据。新仓库不复制旧 `.env`、模型、媒体工具和数据。检查端口，避免与旧项目同时占用。默认 Compose 项目名 `videodesk` 使用独立数据卷，不会自动读取旧卷。

在 WSL 仓库根目录准备可选本地 ASR：

```bash
python3 -m venv .local/asr-venv
.local/asr-venv/bin/pip install -r scripts/requirements-local-asr.txt
.local/asr-venv/bin/python -c "from faster_whisper import WhisperModel; WhisperModel('small', device='cpu', compute_type='int8', download_root='.local/models')"
```

在 `.env` 设置 `LOCAL_ASR_PYTHON=.local/asr-venv/bin/python`、`ASR_URL=http://127.0.0.1:18080/v1/audio/transcriptions`、独立 `ASR_API_KEY` 与 `ASR_MODEL=small`。模型首次需要下载，运行服务不在请求中隐式下载。

链接导入需要单独安装 yt-dlp：

```bash
python3 -m venv .local/ytdlp-venv
.local/ytdlp-venv/bin/pip install -r scripts/requirements-video-tools.txt
```

设置 `YTDLP_PATH=.local/ytdlp-venv/bin/yt-dlp`。Cookie 仅存本地；源站限制会影响下载。

## 启动

按需在 Windows 运行 `./scripts/configure-wsl-local.ps1`，更新 WSL 地址；先检查其中的端口是否符合自己的 `.env`。该脚本仅适用已有的 Windows 到 WSL 配置方式。

在 WSL 仓库目录依次运行，服务分别保留前台终端：

```bash
python3 scripts/local_runtime.py asr
bash scripts/local-infra-up.sh
cd server && ./mvnw -B test package
cd .. && python3 scripts/local_runtime.py backend
```

如果使用远程 ASR，可跳过本地 ASR 进程。Windows 前端在 `client` 运行 `npm ci`、`npm run dev -- --host 127.0.0.1`。默认打开 `http://127.0.0.1:5173`。

后端 jar 为 `videodesk-server-0.0.1-SNAPSHOT.jar`，启动和验收脚本使用相同名称。已有环境升级前先阅读[命名迁移](identity-migration.md)。FFmpeg 必须在 PATH 中，或位于脚本支持的 `.local/tools` 路径；不会自动从旧目录复制工具。

停止应用使用相应终端 Ctrl+C；基础设施使用同一项目名和配置执行 `stop`，保留数据卷。已有数据的备份、迁移与恢复见 [备份说明](upgrade-and-backup.md)。
