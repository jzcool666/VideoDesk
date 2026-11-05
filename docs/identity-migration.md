# VideoDesk 标识迁移方案

制定日期：2026-11-05；适用基线 `6f25b9b`。本次只沿现有历史正常提交，不重建仓库、不改写已有提交。

后续架构整合保留本方案。Java 的业务职责分包及新的 V14 升级边界见[架构整合验收](architecture-refactor-verification.md)；Redis 工具位于 `infrastructure.redis`，频道服务位于 `infrastructure.events`，命名规则保持不变。

## 迁移顺序

1. 备份数据库、对象存储、配置和 Redis。记录当前数据库名、Compose 项目/卷名、对象桶、向量集合及 RocketMQ 资源；停止后端、Worker 和其他旧版本实例，等在途操作完成。
2. 先以只读模式运行 Redis 命名迁移工具，确认所选 Redis 数据库属于本项目，再使用 `--apply --quiesced` 复制已知业务键。保留原键、值及剩余 TTL；不覆盖目标键。检查点/跟踪索引集合中的键引用同步改写。锁、限流器和 Pub/Sub 不作为持久数据复制；禁止新旧应用混跑。
3. 已有环境继续指定原 `DB_URL`、`MYSQL_DATABASE`、`MINIO_BUCKET`、`QDRANT_COLLECTION` 和 `ROCKETMQ_*`。数据库不重命名，Flyway 历史迁移不修改。新装默认使用 VideoDesk 名称。
4. 卷逻辑名称调整后，用 `VIDEODESK_MYSQL_VOLUME`、`VIDEODESK_REDIS_VOLUME`、`VIDEODESK_VECTOR_VOLUME`、`VIDEODESK_OBJECT_VOLUME` 指向已有实际卷。旧 broker 存储继续使用原集群/节点标识，通过 `ROCKETMQ_BROKER_CONFIG`、`ROCKETMQ_CLUSTER`、`ROCKETMQ_BROKER_NAME` 显式保留；不得直接改已有 broker 的身份。
5. 清理构建输出并构建 `videodesk-server`。所有 Java 运行类、Mapper 扫描和探针使用 `io.github.jzcool666.videodesk`。启动新版，核对健康、账户会话、任务状态、SSE、已存资料和报告。
6. 浏览器及扩展访问时迁移旧存储键。新值优先；只有新值写入成功后才移除对应旧键；存储失败时仍能读取旧值。退出登录同时清理新旧会话键，避免旧登录复活。匿名上传记录继续由服务端校验归属后迁移。

本次在独立测试资源上验证上述流程，不直接修改已有运行环境的配置、数据库、Redis 或卷。回退时停止新版，恢复备份和旧版配置；原 Redis 键与原卷保留供核对，但不能把切换后已变化的旧缓存直接作为最新状态。

旧认证键在复制后不再由新版的会话撤销逻辑同步维护。需要回退时，必须先使旧会话失效或恢复一致的Redis备份，不能直接启动旧版并复用迁移前留下的认证缓存。

## 已有环境的命令与配置

停机并备份后，针对本项目独立使用的 Redis 数据库执行：

```bash
python3 scripts/migrate_redis_namespace.py --env-file .env
python3 scripts/migrate_redis_namespace.py --env-file .env --apply --quiesced
```

默认只读，输出计数，不输出键名、会话值或凭据。出现 `conflicts` 时退出码为2，工具保留目标值，停止切换并逐项核对。工具不自动删除旧键；不要在仍有旧实例写入时执行。它可重放，但只保证已知业务前缀和非集群 Redis 数据库，不用于通用 Redis Cluster 迁移。限流计数在维护窗口后重新建立；旧分布式锁不复制，切换前须确认没有存活的旧应用/在途作业。

例如之前使用 `videodesk` Compose 项目和旧存储默认值的环境，在 `.env` 显式保留：

```dotenv
COMPOSE_PROJECT_NAME=videodesk
MYSQL_DATABASE=media_db
# 保留原 DB_URL，不要只改数据库名。
VIDEODESK_MYSQL_VOLUME=videodesk_research-mysql-data
VIDEODESK_REDIS_VOLUME=videodesk_research-redis-data
VIDEODESK_VECTOR_VOLUME=videodesk_research-vector-data
VIDEODESK_OBJECT_VOLUME=videodesk_research-object-data
MINIO_BUCKET=media
QDRANT_COLLECTION=video_chunks
ROCKETMQ_BROKER_CONFIG=./rocketmq/broker.compat.conf
ROCKETMQ_CLUSTER=DefaultCluster
ROCKETMQ_BROKER_NAME=broker-a
ROCKETMQ_PRODUCER_GROUP=video-analysis-producer
ROCKETMQ_ANALYSIS_GROUP=video-analysis-consumer
ROCKETMQ_ANALYSIS_TOPIC=video-analysis-topic
ROCKETMQ_ANALYSIS_DEAD_TOPIC=video-analysis-dead-topic
```

以上是兼容示例，应以 `docker inspect` 和实际旧配置为准。不同 Compose 项目必须填写自己的真实卷名；不要把示例指向其他项目的数据。`broker.compat.conf` 仅保留旧身份，其他曾自行修改的 broker 参数仍须沿用原配置。新装环境使用 `.env.example` 的 VideoDesk 默认值。

`scripts/check-identity-runtime.py` 创建临时 Redis，验证只读预览、TTL、哈希/列表/集合、索引引用、重复执行、目标冲突、旧登录会话和新事件频道。它不读取真实 `.env`，不访问已有容器。

## 身份边界

- 唯一根包：`io.github.jzcool666.videodesk`；Maven：`io.github.jzcool666:videodesk-server`；前端：`videodesk-client`。
- 新 Redis 业务键/频道与浏览器存储键均以 `videodesk:` 开头；数据库中检查点字段、表名和 HTTP 契约属于业务数据，不按品牌机械重命名。
- 技术依赖、标准协议、测试保留域名与第三方版权不属于旧品牌。历史测试记录明确标注日期和适用版本，保留真实证据，不伪造为本次验证。
- 旧标识仅允许出现在显式兼容映射、迁移测试和历史说明；实际写入与产品展示采用新标识。
