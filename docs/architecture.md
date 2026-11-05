# 架构与关键取舍

## 业务边界

单体 Java 应用承载视频基础链路和新增研究业务。研究业务按 `research`、`research.search`、`research.report` 分包，通过已有媒体、解析、鉴权接口集成；前端分别组织研究工作区、项目检索、报告和人工修订组件。

目标是个人研究者的小规模视频整理。现阶段没有引入微服务、新搜索索引或额外报告消息中间件。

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

搜索有独立两线程、四排队上限及单账户一个在途请求保护；这些是单机资源限制。已有向量未保存模型版本，更换 Embedding 模型需重建。若未来扩大资料规模，应评估索引、模型版本、召回质量和调度策略，不能仅提高当前上限。

## 人工修订为何追加版本

用户确认的是一份特定内容。保存编辑追加 DRAFT，确认再追加同内容的 CONFIRMED；继续修改产生新 DRAFT。保存和确认均在事务内锁报告父行，再校验最新修订号，旧页面得到冲突而不能覆盖新内容。

前端保留冲突文本，轮询不覆盖编辑；未保存内容只在页面内存中，离开时提醒，尚无跨设备草稿同步。确认代表账户所有者作出的核验记录，不是电子签章。

## 验证与局限

[验证索引](verification.md) 区分本次回归、历史 MySQL / HTTP 探针和真实模型验收。系统仍是单机个人原型，数据规模、生产性能、多实例调度、中文转写质量和结论语义支持关系不能由单元测试推断。
