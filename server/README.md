# VideoDesk 后端

视频智能分析与研究工作台的 Spring Boot API 和任务服务。

- JDK 21；Maven 坐标 `io.github.jzcool666:videodesk-server`。
- 根包 `io.github.jzcool666.videodesk`，启动类 `VideoDeskApplication`。
- 配置、数据库和媒体服务见[运行指南](../docs/getting-started.md)。已有环境先阅读[命名迁移](../docs/identity-migration.md)。

```bash
./mvnw -B clean test package
```

Windows 使用 `mvnw.cmd`。构建产物为 `target/videodesk-server-0.0.1-SNAPSHOT.jar`；从仓库根目录执行 `python3 scripts/local_runtime.py backend`，从本地 `.env` 加载配置后启动。

数据库迁移位于 `src/main/resources/db/migration`，不得修改已执行的迁移。业务 Redis 键集中使用 `videodesk:` 命名空间，外部依赖包名与数据库的业务字段保持原有语义。
