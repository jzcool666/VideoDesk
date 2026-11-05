# VideoDesk 架构整合验收

日期：2026-11-05。目标基线 `829a63a`；源端范围 `c548eac..9e5245a`，共9个提交、210个路径变更。源端已做的验证与本页目标重验分开记录，不将源端成绩直接当作目标已通过。

后续已继续执行[本机运行升级与真实功能复验](runtime-upgrade-verification.md)。本页保留初次源码整合的验证边界；实际数据库及进程切换结果以后续记录为准。

## 最终架构

后端采用本轮源端的业务职责分包：`identity`、`media`、`parsing`、`analysis`、`retrieval`、`ai`、`reading`、`research`、`infrastructure`。根包保持 `io.github.jzcool666.videodesk`，Maven保持 `io.github.jzcool666:videodesk-server`。旧横向 `service`、`utils`、`consumer` 包的实现已移出并删除旧路径，Spring扫描、Mapper、构造器、测试和PropertiesLauncher探针一起适配。

实际调用链使用规范解析存储及来源版本、带时间的独立转写、独立画面副本、带模型/修订/维度身份的索引、显式重建、数据库持久转写任务和分析outbox。普通读取不自动付费重建；重新解析由用户主动操作。模型HTTP有响应上限、超时和底层禁止隐式重试。

前端使用应用壳、登录、上传、资料库、分析侧栏及资料处理面板。原有hash路由、会话隔离、报告编辑保护、品牌及浏览器存储兼容保留；新增索引状态、重建与重新解析入口。

## 合并方式与冲突

没有导入旧Git历史或执行整串cherry-pick。先固定两个端点并保存仓库外快照，对照源基线、源终点和目标；目标首次建仓捕获的本地中间快照用于辨认已经迁入的部分，再按职责逐文件三方合并。未整仓覆盖，也未修改源工作区。

初次文本合并出现9个冲突文件，均已处理：

| 文件/范围 | 取舍 |
| --- | --- |
| `CHANGELOG.md` | 合并新架构功能和目标独立命名记录，迁移编号按目标历史改写 |
| `analysis/AgentCheckpointService`、`AgentTelemetry`、`AnalysisDispatchService` | 合并必要导入，采用新职责分工和共享配额，保留目标Redis命名空间 |
| `parsing/CheckpointParsedMediaStore` | 采用源端媒体父行锁、版本校验、同事务全文投影及数据库真源读取；保留目标缓存前缀 |
| `parsing/TranscriptionTaskService` | 使用持久任务实现，去掉旧Redis任务实现遗留导入 |
| `analysis/AiServicePersistenceTest` | 保留目标真实受管图片复制、原引用不被改写及版本断言，同时适配新业务包 |
| `reading/VideoReadingServiceTest`、`research/ResearchServiceTest` | 保留目标等价的解析边界适配写法，更新引用 |

另外修正移动后的嵌套类型导入，以及目标专属Redis探针的认证服务导入。新旧实现没有并存。当前目标有225个Java源文件，保留源端功能与目标专属守卫/测试。

目标的项目许可、品牌资源、favicon、存储适配器、部署资源覆盖和身份验证工具保留。源端不适用于本独立仓库的旧审查/历史清理/发布准备材料及整仓来源声明不迁入；本文件重新记录目标验证。实际依赖的许可按升级后解析版本刷新。

## 数据库：保留目标V13，追加V14

目标原 `V13__parsing_index_and_durable_jobs.sql` 已创建 `media_index_state`、`media_index_jobs`、`transcription_jobs`、`analysis_outbox`。与源端V13–V15合并结构比较，只缺 `media_index_state.chunks_json`。

因此原V1–V13保持不变，只新增 `V14__persist_media_index_chunks.sql` 补充可空的 `LONGTEXT` 列；不复制源端重复建表的V13–V15，不执行Flyway repair、DROP或反向迁移。`scripts/migration-history.json` 固定原13个文件的LF标准化SHA-256；身份检查拒绝历史SQL修改和重复版本。

隔离测试先运行至真实Flyway V13，记录校验和并插入旧索引/媒体数据，再启动新版执行V14。已验证原13个校验和一致、旧索引来源和全文保留、新列为空且可读，随后完成完整业务流程和备份恢复。

目标工作区未配置个人 `.env`，本次没有查询或修改真实业务库。实际部署前仍须只读核对自己的 `flyway_schema_history` 和备份；步骤见[升级说明](upgrade-and-backup.md)。

## 目标实际验证

| 检查 | 结果 |
| --- | --- |
| JDK21 Maven测试与打包 | 148项通过，0失败、0错误、0跳过；Spring Boot 3.5.16 JAR构建成功 |
| 前端Node测试与Vite构建 | 77项通过，构建成功 |
| 浏览器扩展 | 56项通过，含目标存储兼容检查 |
| Playwright | 5项通过；保留原4项场景，新增索引/重新解析仅显式触发、提交捕获来源版本的检查；重拍3张自制资料截图 |
| Python ASR契约 | 7项通过，无真实转写模型下载/调用 |
| SQL/S3/Qdrant | 72条真实数据库及服务断言通过，覆盖并发来源保存、图片独立复制、索引代与身份、租约/token、outbox补投及报告规则 |
| 隔离完整流程 | 真实注册、上传、独立转写排队后重启、来源问答、字幕、项目检索、采纳确认、冻结报告、人工修订确认、Markdown/HTML导出、备份恢复及重启读取通过 |
| 模型协议 | 本机loopback夹具5次请求，外部付费请求0；不冒充真实模型效果验收 |
| V13→V14 | 原Flyway校验和、既有全文与来源保留，14个目标迁移成功 |
| Redis兼容 | 原键/TTL、索引引用、重放、冲突保护、迁移后会话和新Pub/Sub频道均通过 |
| 配置和静态守卫 | Compose默认/兼容覆盖、Shell与Python语法、根包/坐标/存储写入/旧横向包/Redis前缀/历史SQL检查通过 |
| 依赖 | npm production audit为0公告；刷新42个npm包、231个Maven解析构件通知；核对131个内嵌运行构件坐标 |

前端页面夹具没有调用后端模型，隔离完整流程使用真实存储和本机协议夹具，两者验证范围不同。未重复源端那3次真实供应商请求，也未重新评测真实ASR准确率。源端[依赖风险记录](dependency-review.md)的未关闭候选继续跟踪，未宣称Java、容器和系统包漏洞全部清零。

CI沿用目标五类job和身份守卫，执行整合后的隔离流程与Redis检查；远端状态以[本仓库Actions](https://github.com/jzcool666/VideoDesk/actions)为准。最终提交SHA、远端结果与完整文件清单在仓库外交付记录中提供。

## 防止旧问题回归

- 所有Java业务引用采用目标根包，不允许恢复旧横向包或模板命名空间。
- Redis业务键由 `infrastructure.redis.RedisKeys` 统一加 `videodesk:`；事件频道仍为 `videodesk:task-events`。
- 网页和扩展的新存储写入保留目标前缀；旧名称只在集中兼容映射与测试中存在。
- 原Maven坐标、前端包名、默认部署资源与显式旧资源覆盖不被源端配置替换。
- CI继续检查包路径、元信息、存储写入、文档链接、Redis前缀、历史迁移摘要和版本唯一性。

没有遗留的代码合并冲突。尚未执行真实业务库部署升级、外部真实模型全链路、完整重新OSV/容器审计；这些范围没有被自动化夹具结果替代。源码迁移不自动切换现有数据卷、模型或运行进程。
