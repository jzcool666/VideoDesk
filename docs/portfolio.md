# 项目介绍与简历展示

## 项目定位

**VideoDesk · 访谈证据与报告工作台｜Java 后端 / 全栈个人项目**

开发者：[jzcool666](https://github.com/jzcool666)。

围绕课程调研和用户访谈，将视频整理成可追溯证据，再生成、修订和导出研究报告，覆盖研究项目、证据工作区与报告交付流程。

仓库：[jzcool666/VideoDesk](https://github.com/jzcool666/VideoDesk)。当前为私有仓库，简历分享时须另行安排仓库访问或使用经审阅的截图与演示材料。

## 简历条目

项目描述与主要工作：

> **VideoDesk · 访谈证据与报告工作台**　Java 21 / Spring Boot / MySQL / Vue 3
>
> 开发面向访谈研究的证据与报告工作台，负责研究项目、跨视频证据检索、报告生成与人工核验流程，支持带冻结引用的 Markdown / HTML 交付。
>
> - 设计证据版本与报告输入快照，在事务内核对卡片版本并冻结原文、批注及来源，保证历史报告不随当前证据编辑而漂移。
> - 实现 MySQL 持久报告任务，通过条件领取、租约 token、有限重试及幂等提交处理任务恢复，拒绝过期执行者覆盖有效结果。
> - 实现 1–5 视频统一检索，共享查询改写与 Embedding，复用存量分块排序，支持部分结果、关键词降级及来源一致的证据采纳。
> - 实现追加式人工修订与指定版本确认，通过父行锁及基准版本校验拒绝过期编辑，保留历史版本并支持按版本导出。

简历篇幅有限时，保留项目简介及两到三项主要工作。

## 贡献与实现入口

| 可以展开的主题 | 关键实现 | 验证依据 |
| --- | --- | --- |
| 权限、原文校验、重复采纳与版本冲突 | [ResearchService](../server/src/main/java/io/github/jzcool666/videodesk/research/ResearchService.java) | [ResearchServiceTest](../server/src/test/java/io/github/jzcool666/videodesk/research/ResearchServiceTest.java) |
| 冻结输入、提交幂等、报告媒体引用 | [ReportService](../server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportService.java)、[ReportRepository](../server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportRepository.java) | [ReportSafetyTest](../server/src/test/java/io/github/jzcool666/videodesk/research/report/ReportSafetyTest.java)、[真实数据库记录](research-reports-verification.md) |
| 租约恢复、过期写回拒绝、失败分类 | [ReportWorker](../server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportWorker.java) | [ReportDatabaseProbe](../server/src/test/java/io/github/jzcool666/videodesk/research/report/ReportDatabaseProbe.java) |
| 人工修订、并发保存与确认语义 | [ReportReviewService](../server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportReviewService.java) | [ReportReviewTest](../server/src/test/java/io/github/jzcool666/videodesk/research/report/ReportReviewTest.java)、[人工修订验收](report-review-verification.md) |
| 多来源授权、共享查询与降级 | [ProjectSearchService](../server/src/main/java/io/github/jzcool666/videodesk/research/search/ProjectSearchService.java) | [ProjectSearchTest](../server/src/test/java/io/github/jzcool666/videodesk/research/search/ProjectSearchTest.java)、[统一检索验收](project-search-verification.md) |
| 旧响应隔离、编辑保留与导航 | [useProjectEvidenceSearch](../client/src/useProjectEvidenceSearch.js)、[useReportReview](../client/src/useReportReview.js) | 相邻 `.test.js` 文件及[网页验收](website-ui-verification.md) |

## 面试开场示例

“我做的是一个访谈证据与报告工作台，重点开发了项目、证据和报告业务。用户检索视频后可以回看、采纳原文并加批注，再基于已确认的证据生成报告。我重点处理了两个问题：历史报告不能随当前证据修改而变化，以及耗时模型任务失败后能够恢复，同时拒绝过期结果写回。报告还支持人工修订和按版本交付，当前定位是单机个人工作台。”

## 建议准备的追问

1. **为什么冻结证据，而不是报告查询时再取最新卡片？** 历史交付要对应生成时的输入。描述事务边界、版本核对和媒体引用保护，并演示编辑当前卡片后历史内容保持不变。
2. **为什么报告没有继续用 RocketMQ？** 当前报告吞吐低，任务数据本来就要持久化，数据库扫描便于统一任务状态和恢复。原视频链路仍使用 MQ；若任务积压、调度竞争或需要多实例扩展，再评估队列与调度改造。
3. **租约为什么还需要 token？** 租约可能过期，旧调用仍可能返回。领取生成的新 token 配合状态与有效期条件，阻止旧执行者覆盖结果。
4. **能否保证模型只调用一次？** 不能。提交幂等与有效写回控制解决数据库结果重复，模型返回后进程崩溃仍可能重新调用。需要供应商支持的幂等能力或其他成本策略才能进一步约束。
5. **一次查五个视频为什么只准备一次查询？** 同一问题共享改写和查询向量，减少重复外部调用；逐来源读取存量证据并独立返回状态。未做大规模召回质量与延迟收益测量。
6. **为什么引用合法仍要人工核验？** 结构校验只能证明引用属于冻结集合，无法保证原文支持结论；ASR / OCR 和分钟级时间区间仍有限制。
7. **确认后的报告还能修改吗？** 可以追加新 DRAFT，旧 CONFIRMED 版本仍保留。确认记录绑定具体内容，不能沿用到新内容。

## 当前规模

当前为单机个人工作台，一次项目检索支持 1–5 份视频。已有业务与异常路径验证，不包含生产容量、多人审批或逐句精确转写的验收结论。
