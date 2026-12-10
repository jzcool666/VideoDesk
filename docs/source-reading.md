# VideoDesk 源码导读

在 VS Code 按 `Ctrl+P` 输入文件名，打开后按 `Ctrl+Shift+O` 跳到方法。下表按页面上的动作列出入口；文件里的中文注释接着解释数据和判断条件。

## 从页面操作找到实现

| 想弄明白的问题 | 从哪里读 | 接下来追哪个值 |
| --- | --- | --- |
| 登录后，接口怎么知道是谁？ | [UserController.java](../server/src/main/java/io/github/jzcool666/videodesk/identity/UserController.java) 的 `login` → [AuthService.java](../server/src/main/java/io/github/jzcool666/videodesk/identity/AuthService.java) 的 `createSession` → [AuthInterceptor.java](../server/src/main/java/io/github/jzcool666/videodesk/identity/AuthInterceptor.java) 的 `preHandle` | 登录时 Redis 保存 token 摘要与用户 ID 的对应关系；在下一次请求里找 `REQUEST_USER_ID`，就能看到这个 ID 怎样到达业务接口。 |
| 一个视频分几次上传，断线后怎么接着传？ | [chunkUpload.js](../client/src/chunkUpload.js) 的 `uploadVideoInChunks` → [MediaController.java](../server/src/main/java/io/github/jzcool666/videodesk/media/MediaController.java) → [ChunkUploadService.java](../server/src/main/java/io/github/jzcool666/videodesk/media/ChunkUploadService.java) 的 `complete` | 上传过程中找 `uploadId` 和分片编号，合并成功后找返回的媒体 ID。对照 [ChunkUploadServiceTest.java](../server/src/test/java/io/github/jzcool666/videodesk/media/ChunkUploadServiceTest.java) 中模拟合并响应丢失的用例。 |
| 点击转写为什么可以先返回？ | [MediaProcessingController.java](../server/src/main/java/io/github/jzcool666/videodesk/parsing/MediaProcessingController.java) 的 `transcribe` → [TranscriptionWorker.java](../server/src/main/java/io/github/jzcool666/videodesk/parsing/TranscriptionWorker.java) 的 `tick` → [TranscriptionJobs.java](../server/src/main/java/io/github/jzcool666/videodesk/parsing/TranscriptionJobs.java) 的 `process` | HTTP 202 表示任务已经受理。追踪任务的状态，再看 [SegmentedTranscriptionService.java](../server/src/main/java/io/github/jzcool666/videodesk/parsing/SegmentedTranscriptionService.java) 怎样把音频段内时间加上偏移，换回原视频时间。 |
| 视频分析的计划、草稿、评审分别在哪里？ | [AnalysisController.java](../server/src/main/java/io/github/jzcool666/videodesk/analysis/AnalysisController.java) → [AnalysisDispatchService.java](../server/src/main/java/io/github/jzcool666/videodesk/analysis/AnalysisDispatchService.java) → [AnalysisOutbox.java](../server/src/main/java/io/github/jzcool666/videodesk/analysis/AnalysisOutbox.java) → [VideoAnalysisConsumer.java](../server/src/main/java/io/github/jzcool666/videodesk/analysis/VideoAnalysisConsumer.java) 的 `onMessage`，再到 [AiService.java](../server/src/main/java/io/github/jzcool666/videodesk/analysis/AiService.java) 和 [AgentLoopService.java](../server/src/main/java/io/github/jzcool666/videodesk/analysis/AgentLoopService.java) | 提交和执行分属两个阶段。看 `requestId` 如何跟随消息，再看 `runWithinBudget` 里的 `state.round()` 和 `critique().passed()`，判断还能否继续下一轮。 |
| 为什么同一段视频有转写、画面字和 AI 解读三种文字？ | [VideoContextService.java](../server/src/main/java/io/github/jzcool666/videodesk/parsing/VideoContextService.java) 的 `finishContext` → [VideoReadingService.java](../server/src/main/java/io/github/jzcool666/videodesk/reading/VideoReadingService.java) 的 `read` → [VideoReader.vue](../client/src/VideoReader.vue) | 在 Chapter 中分别找 `transcript`、`ocrTexts` 和 `commentary`。原始解析变更后，用 `sourceVersion` 判断原分析是否还适用于这些片段。 |
| 只选一句话提问，模型能引用的范围有多大？ | [ReadingQuestions.vue](../client/src/ReadingQuestions.vue) → [ReadingQuestionService.java](../server/src/main/java/io/github/jzcool666/videodesk/reading/ReadingQuestionService.java) 的 `submit` → [ReadingQuestionWorker.java](../server/src/main/java/io/github/jzcool666/videodesk/reading/ReadingQuestionWorker.java) → [ReadingQuestionValidator.java](../server/src/main/java/io/github/jzcool666/videodesk/reading/ReadingQuestionValidator.java) | 服务端从阅读文档核对选区，将原文和问题一起存成快照。对照 [ReadingQuestionValidatorTest.java](../server/src/test/java/io/github/jzcool666/videodesk/reading/ReadingQuestionValidatorTest.java) 看改写文字和逐字引用如何分别处理。 |
| 搜索结果怎样变成可回看的证据卡？ | [ProjectSearchService.java](../server/src/main/java/io/github/jzcool666/videodesk/research/search/ProjectSearchService.java) 的 `search` → [ResearchWorkspace.vue](../client/src/ResearchWorkspace.vue) 的 `adopt` → [ResearchService.java](../server/src/main/java/io/github/jzcool666/videodesk/research/ResearchService.java) 的 `adopt` → [ResearchRepository.java](../server/src/main/java/io/github/jzcool666/videodesk/research/ResearchRepository.java) 的 `insert` | 从一次命中记下 `mediaId`、起止毫秒和引文。成功采纳后才有卡片 ID。回看时继续跟网页的 `seekPending`，播放器用秒。 |
| 写报告时，后来改过的卡片会不会影响旧报告？ | [ReportService.java](../server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportService.java) 的 `submit` → [ReportWorker.java](../server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportWorker.java) 的 `process` → [ReportValidator.java](../server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportValidator.java) → [ReportReviewService.java](../server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportReviewService.java) 的 `edit` | 提交时冻结选中的证据。模型草稿和人工修订都用该快照核对引用；已保存的人工稿通过追加修订号保留历史。 |
| 浏览器扩展和网页共用什么？ | [manifest.json](../extension/manifest.json) → [sidepanel.js](../extension/sidepanel.js) 的 `submitAnalysis` 和 `startStream` → [sseParser.js](../extension/lib/sseParser.js) | 扩展自己读取当前标签页、保存会话、展示进度，用 HTTP 调后端的业务接口。点击时间戳时再检查当前标签页是否仍是原视频。 |

## 这些名字分别在追踪什么

| 在代码里看到 | 拿一次操作来理解 |
| --- | --- |
| `uploadId`、`mediaId`、证据卡 `id` | 一段视频分片上传时先得到上传会话编号；合并后拿到资料库里的媒体编号；同一视频可以采纳多张证据卡，每张卡又有自己的编号。 |
| ASR、OCR、SUBTITLE | ASR 把声音转成文字；OCR 从某一帧画面识别文字；SUBTITLE 是导入的字幕。校验引文时，来源决定应该回到哪份原文查找。 |
| `startMs`、`endMs` | 若原话从第 12.5 秒开始，接口的起点是 12500。浏览器播放器的 `currentTime` 使用秒，所以设置播放位置前要除以 1000。 |
| `sourceVersion`、证据卡 `version` | 前者用来发现资料来源变了，例如字幕已替换。后者用来发现卡片被编辑了，例如另一页面已保存了批注。 |
| `snapshot`（快照） | 报告排队时就保存选中的证据和研究问题。稍后模型拿到的是提交那一刻的内容，因此可以还原一份旧报告依据的材料。 |
| `lease_token`（租约标识） | 后台线程领走任务时取得临时处理权，完成更新时出示自己的标识。即使另一个线程已接手，迟到的老线程也不能把结果写到新任务上。 |

## 顺着一次请求读 SQL

以两个浏览器标签页同时修改同一张证据卡为例。两个页面打开时都读到 `version = 3`，各自保存了一份草稿。

1. 在 `ResearchWorkspace.vue` 的 `save(card)` 找请求体。它同时带上草稿和 **打开这张卡时读到的版本**。
2. 在 `ResearchRepository.edit` 把 UPDATE 的两半连起来读。前半段保存批注并把版本加一，后半段要求数据库中的版本仍等于提交值。第一个页面保存后版本是 4，第二个页面的条件匹配到 **0 行**。
3. 回到 `ResearchService.edit`。Repository 返回 false 时，Service 抛出带 CONFLICT 的业务异常，全局处理器把它转换成 HTTP 409。
4. 再看网页的 `catch`。页面重新获取已保存的卡供用户比对，输入框仍保留刚刚编辑的草稿。这样用户能看到另一页面改了什么，再决定保留哪份内容。

同样是重复点击，目的不同会得到不同结果。重复**采纳同一段原文**时，唯一键帮用户取回同一张卡；重复**保存旧版本批注**时，版本条件阻止旧内容盖住新内容。对照 `ResearchRepository.insert` 和 `edit` 最容易看出区别。

## 查数据库时打开哪份 SQL

迁移文件按版本执行，已有部署会校验执行过的脚本。下面的说明直接连到原 SQL 和使用它的 Java 代码。读表时先找主键，再看唯一键、外键和更新语句的条件。

| 版本及脚本 | 对照的问题 | 代码入口 |
| --- | --- | --- |
| [V1__create_core_tables.sql](../server/src/main/resources/db/migration/V1__create_core_tables.sql) | 账号、媒体、分析检查点和失败任务各自保存什么？先看 media_files 的归属和文件引用。 | [MediaFile.java](../server/src/main/java/io/github/jzcool666/videodesk/entity/MediaFile.java) |
| [V2__add_media_content_hash.sql](../server/src/main/resources/db/migration/V2__add_media_content_hash.sql) | 内容摘要让不同媒体记录有机会复用相同视频的解析；脚本也检查列和索引是否已经存在。 | [MediaService.java](../server/src/main/java/io/github/jzcool666/videodesk/media/MediaService.java) |
| [V3__add_failed_task_mode.sql](../server/src/main/resources/db/migration/V3__add_failed_task_mode.sql) | 失败的分析要沿原来的模式重跑，失败任务记录增加了模式字段。 | [FailedAnalysisTaskService.java](../server/src/main/java/io/github/jzcool666/videodesk/analysis/FailedAnalysisTaskService.java) |
| [V4__research_projects_and_evidence.sql](../server/src/main/resources/db/migration/V4__research_projects_and_evidence.sql) | 一张卡属于哪个项目、哪段视频？关联表和证据表把两层关系分开；看唯一键里哪些列参与重复采纳判断。 | [ResearchRepository.java](../server/src/main/java/io/github/jzcool666/videodesk/research/ResearchRepository.java) |
| [V5__frozen_research_reports.sql](../server/src/main/resources/db/migration/V5__frozen_research_reports.sql) | 报告既保存提交时的 snapshot_json，也单独记录引用过哪些媒体；生成后的 result_json 属于输出。 | [ReportRepository.java](../server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportRepository.java) |
| [V6__analysis_task_timing.sql](../server/src/main/resources/db/migration/V6__analysis_task_timing.sql) | 为什么关掉页面再打开，任务耗时还能接上？看服务端怎么按分析任务存储计时。 | [AnalysisTaskTimingService.java](../server/src/main/java/io/github/jzcool666/videodesk/analysis/AnalysisTaskTimingService.java) |
| [V7__report_review_revisions.sql](../server/src/main/resources/db/migration/V7__report_review_revisions.sql) | 人工修订每次追加版本，旧报告仍可按修订号读取。 | [ReportReviewRepository.java](../server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportReviewRepository.java) |
| [V8__media_display_name.sql](../server/src/main/resources/db/migration/V8__media_display_name.sql) | 用户改显示名时，原始文件名保留在原字段中。 | [MediaSummary.java](../server/src/main/java/io/github/jzcool666/videodesk/dto/MediaSummary.java) |
| [V9__reading_topic_outlines.sql](../server/src/main/resources/db/migration/V9__reading_topic_outlines.sql) | 阅读页的主题目录如何按视频与来源版本保存、排队、恢复？ | [TopicOutlineRepository.java](../server/src/main/java/io/github/jzcool666/videodesk/reading/TopicOutlineRepository.java) |
| [V10__reading_questions.sql](../server/src/main/resources/db/migration/V10__reading_questions.sql) | 一条阅读问答既需要保存所选材料，也需要记录任务状态和回答。 | [ReadingQuestionRepository.java](../server/src/main/java/io/github/jzcool666/videodesk/reading/ReadingQuestionRepository.java) |
| [V11__reading_subtitles.sql](../server/src/main/resources/db/migration/V11__reading_subtitles.sql) | 字幕保留多个修订；证据表新增 source_version，记录被采纳的字幕来自哪一版。 | [SubtitleService.java](../server/src/main/java/io/github/jzcool666/videodesk/reading/SubtitleService.java) |
| [V12__reading_suggestions.sql](../server/src/main/resources/db/migration/V12__reading_suggestions.sql) | 推荐问题有独立任务记录，重新打开阅读器可以读取已有结果。 | [SuggestionRepository.java](../server/src/main/java/io/github/jzcool666/videodesk/reading/SuggestionRepository.java) |
| [V13__parsing_index_and_durable_jobs.sql](../server/src/main/resources/db/migration/V13__parsing_index_and_durable_jobs.sql) | 索引状态、索引任务、转写任务和待投递分析消息各有自己的表；重点对照租约和状态字段。 | [TranscriptionJobs.java](../server/src/main/java/io/github/jzcool666/videodesk/parsing/TranscriptionJobs.java) |
| [V14__persist_media_index_chunks.sql](../server/src/main/resources/db/migration/V14__persist_media_index_chunks.sql) | 分块数据也可在索引状态表保存；进一步看远端索引修复时怎样复用已算好的向量。 | [MediaIndexService.java](../server/src/main/java/io/github/jzcool666/videodesk/retrieval/MediaIndexService.java) |
| [V15__project_settings.sql](../server/src/main/resources/db/migration/V15__project_settings.sql) | 归档标记、设置版本和建项目请求标识分别服务于项目列表、并发修改和重复创建控制。 | [ResearchRepository.java](../server/src/main/java/io/github/jzcool666/videodesk/research/ResearchRepository.java) |

## 目录里容易找错的位置

- **数据库访问有两种写法。** 账号和媒体使用 MyBatis-Plus，可以从 [UserMapper.java](../server/src/main/java/io/github/jzcool666/videodesk/mapper/UserMapper.java) 或 [MediaFileMapper.java](../server/src/main/java/io/github/jzcool666/videodesk/mapper/MediaFileMapper.java) 追到实体。研究工作区使用 JdbcTemplate，采纳证据的 SQL 就在 [ResearchRepository.java](../server/src/main/java/io/github/jzcool666/videodesk/research/ResearchRepository.java)。想查证据表时从这里进更快。
- **解析与检索分工。** [ParsedMedia.java](../server/src/main/java/io/github/jzcool666/videodesk/parsing/ParsedMedia.java) 保存资料的原文和版本，[VideoChunkingService.java](../server/src/main/java/io/github/jzcool666/videodesk/retrieval/VideoChunkingService.java) 把片段整理成适合检索的块，[VideoEvidenceRetrievalService.java](../server/src/main/java/io/github/jzcool666/videodesk/retrieval/VideoEvidenceRetrievalService.java) 根据问题给片段排序。若播放正常却搜不到原话，先区分「解析中有没有原文」和「有原文但搜索没命中」。
- **进度有存储和通知两部分。** [TaskEventService.java](../server/src/main/java/io/github/jzcool666/videodesk/infrastructure/events/TaskEventService.java) 把变化推给浏览器，[taskEvents.js](../client/src/taskEvents.js) 处理断线重连；想知道服务器如何恢复分析进度，应看 [AnalysisStatusService.java](../server/src/main/java/io/github/jzcool666/videodesk/analysis/AnalysisStatusService.java) 和 [AgentCheckpointRepository.java](../server/src/main/java/io/github/jzcool666/videodesk/repository/AgentCheckpointRepository.java)。
- **模型与本地工具。** [DeepSeekUtils.java](../server/src/main/java/io/github/jzcool666/videodesk/infrastructure/model/DeepSeekUtils.java) 组织分析模型的输入输出，[EmbeddingUtils.java](../server/src/main/java/io/github/jzcool666/videodesk/infrastructure/model/EmbeddingUtils.java) 得到数值向量，[AliyunAsrUtils.java](../server/src/main/java/io/github/jzcool666/videodesk/infrastructure/model/AliyunAsrUtils.java) 处理语音服务协议，[OcrUtils.java](../server/src/main/java/io/github/jzcool666/videodesk/infrastructure/media/OcrUtils.java) 从画面读取文字。启用本机语音服务时，可继续看 [local_asr.py](../scripts/local_asr.py)。
- **启动与依赖。** [docker-compose.yml](../docker-compose.yml) 描述基础服务，[application.properties](../server/src/main/resources/application.properties) 连接 Spring Boot 配置，[pom.xml](../server/pom.xml) 和 [package.json](../client/package.json) 分别描述后端与网页的构建依赖。[manifest.json](../extension/manifest.json) 声明扩展权限和入口。自动验收实际执行的命令在 [ci.yml](../.github/workflows/ci.yml)。
- **从测试找例子。** 查同名 `*Test.java` 或 `*.test.js` 看一条输入和预期结果；查 [workbench.spec.js](../client/e2e/workbench.spec.js) 看浏览器如何点击操作；查 [isolated_deployment.py](../scripts/isolated_deployment.py) 看多个服务怎样在隔离环境中一起工作。
