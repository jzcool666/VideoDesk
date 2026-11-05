# VideoDesk 本地运行基线

迁移基线为 2026-11-05 的本地项目文件快照，包含前端模块拆分、解析存储边界、V13 数据库迁移、测试和部署脚本。远端旧仓库内容不覆盖本地文件。旧 Git 提交及标签不导入新仓库。

## 运行结构

- Vue 3 / Vite 前端；Spring Boot 3.5.16 / JDK 21 后端。
- MySQL / Flyway 管理业务数据和任务，Redis、RocketMQ、S3 兼容对象存储与 Qdrant 支持视频链路。
- FFmpeg、Tesseract 和可选本地 ASR 为独立运行时工具，模型凭据通过本地环境配置。
- 本次迁移的实际检查结果见 [迁移验收](migration-verification.md)。历史阶段文档仅说明对应日期的结果，不作为新仓库重验结果。

## 运行入口

安装与构建见 [运行指南](getting-started.md)，Windows + WSL 配置见 [本机运行](local-runtime.md)，设计见 [架构](architecture.md)。

新项目默认 Compose 名为 `videodesk`，与旧环境隔离。不复制 `.env`、数据卷、数据库、媒体、模型或 Git 目录；已有运行数据需要按 [备份与恢复](upgrade-and-backup.md)单独迁移。
