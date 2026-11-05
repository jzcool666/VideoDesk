# 升级、备份与恢复

数据库、对象存储、配置共同构成一份可恢复的工作台。Redis 缓存和向量索引不替代原始资料与冻结报告备份。

## 升级

从目标 `829a63a` 升级时，保留已执行的 V1–V13。目标 V13 已含索引、转写任务和 outbox 四张表；本次只追加 V14 的 `media_index_state.chunks_json`，不要复制源端会重复建表的 V13–V15，也不要执行 Flyway repair 掩盖校验和冲突。`scripts/migration-history.json` 固定此前 SQL 校验摘要，CI 会拒绝覆盖或重复版本。实际业务库未配置在本目标工作区，本次仅在隔离库验证 V13→V14；部署前仍须只读核对自己的 `flyway_schema_history`。

记录当前提交与配置，暂停应用写入和 Worker（停止应用后端即可，基础设施继续运行）。先备份并在隔离环境验证恢复，再构建新版本。Flyway 只执行新增迁移；不要编辑已经执行的迁移文件，也不要清空真实数据卷。

新任务表启用后，回退应用前先暂停任务领取并处理在途任务，确认旧版本不会误解释新状态。新增数据库表保留，不自动执行 DROP 或反向数据迁移。旧报告快照与修订应在升级前后逐项比对摘要。

## 备份

推荐命名卷安装可使用以下命令。目标应位于仓库之外，必须是尚不存在的新目录：

```bash
python3 scripts/backup_workspace.py \
  --project videodesk \
  --compose docker-compose.yml --compose compose.local-storage.yml \
  --destination /your/private/backups/videodesk-YYYYMMDD \
  --quiesced
```

`--quiesced` 是操作者对已暂停应用写入的确认。脚本不会自动停止其他进程。它通过容器内环境读取数据库凭据，备份 MySQL 和受管对象命名卷，生成 SHA-256 清单，不覆盖旧备份。

配置文件另行加密保管，不上传 GitHub。数据库和对象归档都可能包含私人访谈、账户信息与报告，需按私人资料保护。原 MinIO bind mount 路径应使用相应文件系统备份，本脚本会拒绝将其误当命名卷。

## 恢复验证

先在独立 Compose 项目和端口建立空数据库/对象卷，校验清单，恢复 `database.sql` 和 `objects.tar`，再用对应配置启动应用。检查账户归属、源视频读取、原文版本、证据与冻结报告；确认完成后再制定正式切换。不要直接把新备份解压到正在使用的对象卷。

`scripts/check-clean-deployment.py --local-clean-fixture` 使用自建测试账户和临时卷，执行 SQL/对象备份与恢复、数据库契约和重启检查。它不读取现有 `.env`，不停止现有容器，不调用真实模型。结果只证明对应测试场景，不能代替用户备份介质的恢复演练。
