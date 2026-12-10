# 架构与关键取舍

## 业务边界

单体 Java 应用承载视频基础链路和研究业务，使用 Java 21、Spring Boot、MySQL。按数据所有权组织模块，外部系统通过适配器接入。保留 MyBatis-Plus 与 JdbcTemplate，各自服务清楚的持久化职责。

目标是个人研究者的小规模视频整理。各任务保留自己的恢复规则，不建设通用任务平台或微服务。

| 包 | 拥有的职责 | 主要依赖 |
| --- | --- | --- |
| `identity` | 账户、会话及请求鉴权 | 用户持久化、Redis |
| `media` | 上传、媒体归属、删除与下载 | 存储和媒体工具适配 |
| `parsing` | 规范解析资料、转写、显式重新解析 | 媒体、ASR/OCR、checkpoint 兼容适配 |
| `analysis` | 目标相关 Agent 结果、预算、派发、分析投递意图 | 解析读取、检索、模型、RocketMQ |
| `reading` | 阅读、目录、问答、建议及独立字幕来源 | 解析读取、媒体归属、共享配额 |
| `retrieval` | 分块策略、向量身份、索引状态和显式重建 | 解析读取、Embedding、Qdrant |
| `research` | 项目、证据与版本 | 媒体归属、解析读取 |
| `research.search` / `research.report` | 项目检索、冻结报告及追加修订 | 检索能力、业务模型接口 |
| `ai` / `infrastructure` | 原配额策略；模型、S3、媒体工具与事件适配 | 具体 SDK 与外部服务 |

`dto`、`entity`、`mapper`、`repository` 暂保留兼容的公共数据与持久化格式。checkpoint 表名保留旧名称；逻辑所有权已转到解析接口。模型适配保留业务提示词与校验器，网络超时、禁止底层隐式重试和响应大小限制集中在 `ModelHttp`，Agent 的非流式 SDK 调用通过有界传输适配接入。用量继续由各业务结果/遥测记录。

## 解析资料是真源

`ParsedMediaReader` / `ParsedMediaStore` 统一阅读、研究和 Agent 访问，首轮由 `CheckpointParsedMediaStore` 适配既有 `media:context` JSON。纯结构移动保留旧来源摘要算法，不批量改写历史解析。

外部 ASR/OCR 在事务外执行。最终保存锁媒体父行，核对调用前捕获的来源版本，再将 JSON 与全文投影在同一事务提交；并发旧结果返回 STALE。独立转写保存句级时间；供应商只提供分钟窗口时保留片段定位，不把它伪装成逐句时间。再次转写替换语音，保留原有 OCR、真实抽帧与 `frameRefs`；导入字幕仍独立版本化。

跨媒体复用通过 `EvidenceFrameCopier` 创建目标媒体独立拥有的对象，统一改写画面和帧引用，保留原始时间。复制中失败清理本次新对象，保存失败也回收本次副本。旧占位引用继续按旧精度读取；通过 `POST /media/{id}/reparse` 显式恢复真实画面，可能产生模型费用。

新来源不会混入旧目录、问答或建议；历史报告继续读取自己的冻结输入。

## 分块和索引是可恢复的派生数据

目标既有 V13 已创建 `media_index_state` 和独立 `media_index_jobs`；本次 V14 补充 `chunks_json` 持久化派生资料。解析就绪通过规范资料判断；已持久化的分块/向量、远程索引就绪分别判断。存在分块不代表 Qdrant 写入成功。

派生数据同时绑定解析摘要、`five-minute-v1` 策略、Embedding 配置摘要、模型名、显式修订号和维度。`EMBEDDING_REVISION` 在模型语义变化时必须更新。缺少身份的旧向量不复用，普通读取只回到原文关键词，不自动付费重建。

| 接口 | 约定 |
| --- | --- |
| `GET /media/{id}/index` | 校验媒体归属，返回当前来源版本、状态、关键词/本地向量是否可用及远程索引存在性 |
| `POST /media/{id}/index/rebuild` | JSON 含 UUID `requestId` 和 `expectedSourceVersion`；受理返回 202，同请求和版本幂等；来源/模型身份冲突返回 409 |

状态为 `NOT_BUILT`、`QUEUED`、`RUNNING`、`READY`、`FAILED`、`STALE`。同一媒体只允许一个在途索引任务。先持久化身份匹配的本地向量，再写远程；远程失败后显式重试可复用已付费生成的向量。Qdrant 丢失时读取状态变为 STALE，重建恢复；集合和点按模型、维度及来源代隔离。提交后的旧任务不能覆盖新来源或新模型状态。

## 各任务如何恢复

| 任务 | 持久真源与执行 | 中断、重复与费用边界 |
| --- | --- | --- |
| 独立转写 / 重新解析 | 目标 V13 `transcription_jobs`，单线程执行器 | 排队重启继续；执行租约 120 秒、每 30 秒续期；过期变失败，显式重试，总尝试最多 3 次；不自动重试独立 ASR |
| 索引重建 | V13 `media_index_jobs`，单线程执行器 | token、租约、来源与模型身份校验；过期失败后显式提交；正常读取不触发重建 |
| 视频分析 | 原 RocketMQ + 目标 V13 `analysis_outbox` | 与受理事务一起保存 PENDING 意图，提交后发送；扫描补投，稳定 requestId；允许重复投递，消费者锁与终态检查幂等 |
| 报告 / 目录 / 问答 / 建议 | 各业务原任务表 | 保留各自重试、验证与冻结规则 |

任务完成写回必须核对 token 与有效租约，迟到执行者不能覆盖新结果。Redis 只承担缓存、锁及事件通知，不承载独立转写排队真源。视频分析保留原来有界恢复规则，因此仍可能重复外部调用；不能将消息去重等同于供应商只计费一次。

`AiQuotaService` 保留原每账户每分钟 5 次、全局每分钟 30 次规则。阅读和研究不再借用整条分析派发链路。调度在独立 `SchedulingConfig` 启用；日志记录任务、媒体、请求标识和故障类别，不写凭据或完整私密来源。

## 前端职责

`App.vue` 负责导航、会话入口和页面装配。`app/useApplicationShell` 协调应用状态；登录、上传、资料库和分析侧栏位于 `features/auth`、`features/media`、`features/analysis`，上传与认证各有 composable。现有 hash 路由保留。

HTTP 适配提供 JSON、文本和流式响应入口，集中处理状态错误、取消与会话失效。异步动作保留会话代号与媒体标识校验；退出登录、切换视频后的迟到请求不能回填其他会话。报告编辑冲突、未保存导航提醒和弹窗键盘焦点规则保持原有行为。阅读页提供显式索引重建和重新解析入口，并标注费用含义。

## 一份报告如何形成

```mermaid
sequenceDiagram
    actor U as 用户
    participant API as ReportService
    participant DB as MySQL
    participant W as ReportWorker
    participant LLM as 文本模型适配器
    U->>API: requestKey + 证据 id/version
    API->>DB: 事务锁定归属项目
    API->>DB: 查询已有提交与请求指纹
    alt 相同提交重放
        DB-->>API: 原报告任务
    else 新提交
        API->>DB: 核对并锁定证据，写入冻结快照与任务
    end
    API-->>U: 返回持久任务
    W->>DB: 条件领取，生成 token 与租约
    W->>LLM: 事务外生成结构化草稿
    LLM-->>W: 结果与用量
    W->>W: 校验结构与冻结引用
    W->>DB: token / 状态 / 租约有效才完成写回
    U->>API: 查看结果，编辑并确认指定版本
    API->>DB: 锁报告父行，核对 baseRevision，追加修订
    API-->>U: 指定版本及冻结引用的导出文件
```

## 数据所有权与历史

| 数据 | 保存的事实 | 约束 |
| --- | --- | --- |
| `research_projects` | 所有者、项目名、研究问题 | 访问首先核对归属 |
| `research_project_media` | 项目关联的视频集合 | 关联前核对媒体归属 |
| `research_evidence` | 来源区间、原文、哈希、批注、标签、确认、版本 | 采纳核对原始解析；重复原文使用唯一约束去重；编辑带版本 |
| `research_reports` | 请求指纹、冻结 JSON、任务状态、租约、模型结果与用量 | 同项目 requestKey 唯一；模型调用在事务外 |
| `research_report_media` | 报告引用的媒体 | 源卡片移除后仍保留对视频的保护 |
| `research_report_revisions` | 追加的内容、版本、确认状态、说明、时间 | 报告与修订号联合主键；原模型结果保持独立 |

数据库迁移见 [V4](../server/src/main/resources/db/migration/V4__research_projects_and_evidence.sql)、[V5](../server/src/main/resources/db/migration/V5__frozen_research_reports.sql) 和 [V7](../server/src/main/resources/db/migration/V7__report_review_revisions.sql)。JSON 快照含 schemaVersion，为后续格式演进保留识别边界；当前没有实现通用事件溯源框架。

## 幂等与恢复的不同职责

- 提交层：同项目 `requestKey` 与证据 id/version 指纹相同，返回原任务；同 key 不同指纹报冲突。先查询旧提交，再检查当前证据，避免卡片变化破坏正常重放。
- 执行层：扫描 QUEUED 或租约过期的 RUNNING，条件更新领取；每次领取生成新 token，租约 150 秒，自动最多 3 次尝试。
- 结果层：仅 RUNNING、token 匹配且租约有效时允许完成或失败写回。过期调用返回不能改写新任务结果。
- 重试层：可恢复错误有限退避；耗尽或不可恢复错误进入 FAILED。用户可基于任务版本显式重试原冻结输入。

数据库有效提交一次不等于外部调用一次。恢复会保留任务，但模型侧可能重复计费。当前单线程报告执行器使用无等待队列，持久积压留在数据库；每项目最多两份待处理报告。

## 为什么小规模搜索使用本地排序

项目范围上限为五份视频，已有分块和向量已持久化。共享一次问题改写和查询向量后，可以复用原评分逻辑，对存量分块进行本地混合排序，避免逐视频重新调用模型与远程向量检索。

先验证整个范围的权限，再读取解析，最后才允许外部查询增强。无可检索资料不调用模型。逐视频区分 NOT_READY、EMPTY、FAILED、SEARCHED，保留部分结果。存量分块原文不匹配时弃用其向量，回到当前原文关键词检索。

搜索有独立两线程、四排队上限及单账户一个在途请求保护；这些是单机资源限制。仅使用身份匹配的持久向量，更换模型或修订后显式重建。若未来扩大资料规模，应评估索引、召回质量和调度策略，不能仅提高当前上限。

## 人工修订为何追加版本

用户确认的是一份特定内容。保存编辑追加 DRAFT，确认再追加同内容的 CONFIRMED；继续修改产生新 DRAFT。保存和确认均在事务内锁报告父行，再校验最新修订号，旧页面得到冲突而不能覆盖新内容。

前端保留冲突文本，轮询不覆盖编辑；未保存内容只在页面内存中，离开时提醒，尚无跨设备草稿同步。确认代表账户所有者作出的核验记录，不是电子签章。

## 验证与局限

单元测试与各链路验证脚本分别位于 `client/`、`server/`、`extension/` 与 `scripts/` 目录。系统仍是单机个人原型，数据规模、生产性能、多实例调度、中文转写质量和结论语义支持关系不能由单元测试推断。
