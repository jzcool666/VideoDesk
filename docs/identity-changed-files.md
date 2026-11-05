# VideoDesk 本次修改文件清单

相对基线 `6f25b9b`，包含实际更改及Git识别出的Java目录迁移。审查结果见 [审查报告](identity-audit.md)。本清单、审查报告和问题清单也是本次新增文档。

| Git状态 | 文件（重命名显示旧路径 → 新路径） |
| --- | --- |
| M | `.env.example` |
| M | `.github/workflows/ci.yml` |
| M | `CHANGELOG.md` |
| M | `README.md` |
| M | `THIRD_PARTY_NOTICES.md` |
| M | `client/e2e/workbench.spec.js` |
| M | `client/index.html` |
| A | `client/public/favicon.svg` |
| M | `client/src/App.vue` |
| M | `client/src/api.js` |
| M | `client/src/api.test.js` |
| M | `client/src/app/useApplicationShell.js` |
| M | `client/src/chunkUpload.js` |
| M | `client/src/features/analysis/useAnalysisWorkspace.js` |
| M | `client/src/features/auth/useAuthentication.js` |
| A | `client/src/storage.js` |
| A | `client/src/storage.test.js` |
| M | `client/src/useAnalysisWorkspace.test.js` |
| M | `compose.local-storage.yml` |
| M | `docker-compose.yml` |
| M | `docs/getting-started.md` |
| A | `docs/identity-audit.md` |
| A | `docs/identity-changed-files.md` |
| A | `docs/identity-findings.json` |
| A | `docs/identity-migration.md` |
| M | `docs/images/videodesk-evidence.png` |
| M | `docs/images/videodesk-reading.png` |
| M | `docs/images/videodesk-report.png` |
| M | `docs/local-runtime.md` |
| M | `docs/migration-verification.md` |
| M | `docs/portfolio.md` |
| M | `docs/video-site-verification.md` |
| A | `extension/lib/storage.js` |
| M | `extension/sidepanel.js` |
| M | `extension/tests/sidepanel.test.js` |
| A | `extension/tests/storage.test.js` |
| A | `rocketmq/broker.compat.conf` |
| M | `rocketmq/broker.conf` |
| M | `scripts/backup_workspace.py` |
| A | `scripts/check-config-identity.py` |
| A | `scripts/check-identity-runtime.py` |
| M | `scripts/check-media-display-name.py` |
| A | `scripts/check-project-identity.py` |
| M | `scripts/check-project-search-contract.py` |
| M | `scripts/check-reading-outline.py` |
| M | `scripts/check-reading-questions.py` |
| M | `scripts/check-reading-subtitles.py` |
| M | `scripts/check-reading-vision.py` |
| M | `scripts/check-report-database.py` |
| M | `scripts/check-report-review-contract.py` |
| M | `scripts/check-research-contract.py` |
| M | `scripts/check-video-reading.py` |
| M | `scripts/dev-up.sh` |
| M | `scripts/isolated_deployment.py` |
| M | `scripts/local-infra-up.sh` |
| M | `scripts/local_runtime.py` |
| A | `scripts/migrate_redis_namespace.py` |
| M | `server/.gitignore` |
| A | `server/README.md` |
| M | `server/pom.xml` |
| R071 | `server/src/main/java/com/example/server/ServerApplication.java` → `server/src/main/java/io/github/jzcool666/videodesk/VideoDeskApplication.java` |
| R096 | `server/src/main/java/com/example/server/common/ErrorCode.java` → `server/src/main/java/io/github/jzcool666/videodesk/common/ErrorCode.java` |
| R095 | `server/src/main/java/com/example/server/common/Result.java` → `server/src/main/java/io/github/jzcool666/videodesk/common/Result.java` |
| R090 | `server/src/main/java/com/example/server/common/package-info.java` → `server/src/main/java/io/github/jzcool666/videodesk/common/package-info.java` |
| R089 | `server/src/main/java/com/example/server/config/AuthInterceptor.java` → `server/src/main/java/io/github/jzcool666/videodesk/config/AuthInterceptor.java` |
| R097 | `server/src/main/java/com/example/server/config/MinioConfig.java` → `server/src/main/java/io/github/jzcool666/videodesk/config/MinioConfig.java` |
| R088 | `server/src/main/java/com/example/server/config/TaskEventRedisConfig.java` → `server/src/main/java/io/github/jzcool666/videodesk/config/TaskEventRedisConfig.java` |
| R097 | `server/src/main/java/com/example/server/config/ThreadPoolConfig.java` → `server/src/main/java/io/github/jzcool666/videodesk/config/ThreadPoolConfig.java` |
| R097 | `server/src/main/java/com/example/server/config/WebConfig.java` → `server/src/main/java/io/github/jzcool666/videodesk/config/WebConfig.java` |
| R095 | `server/src/main/java/com/example/server/consumer/VideoAnalysisConsumer.java` → `server/src/main/java/io/github/jzcool666/videodesk/consumer/VideoAnalysisConsumer.java` |
| R084 | `server/src/main/java/com/example/server/controller/AdminController.java` → `server/src/main/java/io/github/jzcool666/videodesk/controller/AdminController.java` |
| R089 | `server/src/main/java/com/example/server/controller/AnalysisController.java` → `server/src/main/java/io/github/jzcool666/videodesk/controller/AnalysisController.java` |
| R095 | `server/src/main/java/com/example/server/controller/ApiExceptionHandler.java` → `server/src/main/java/io/github/jzcool666/videodesk/controller/ApiExceptionHandler.java` |
| R073 | `server/src/main/java/com/example/server/controller/HealthController.java` → `server/src/main/java/io/github/jzcool666/videodesk/controller/HealthController.java` |
| R092 | `server/src/main/java/com/example/server/controller/MediaController.java` → `server/src/main/java/io/github/jzcool666/videodesk/controller/MediaController.java` |
| R085 | `server/src/main/java/com/example/server/controller/MediaProcessingController.java` → `server/src/main/java/io/github/jzcool666/videodesk/controller/MediaProcessingController.java` |
| R083 | `server/src/main/java/com/example/server/controller/UserController.java` → `server/src/main/java/io/github/jzcool666/videodesk/controller/UserController.java` |
| R098 | `server/src/main/java/com/example/server/dto/AgentFeedback.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/AgentFeedback.java` |
| R097 | `server/src/main/java/com/example/server/dto/AgentState.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/AgentState.java` |
| R097 | `server/src/main/java/com/example/server/dto/AnalysisMode.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/AnalysisMode.java` |
| R098 | `server/src/main/java/com/example/server/dto/AnalysisResult.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/AnalysisResult.java` |
| R097 | `server/src/main/java/com/example/server/dto/AnalysisTaskMsg.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/AnalysisTaskMsg.java` |
| R088 | `server/src/main/java/com/example/server/dto/AuthData.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/AuthData.java` |
| R097 | `server/src/main/java/com/example/server/dto/AuthRequest.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/AuthRequest.java` |
| R081 | `server/src/main/java/com/example/server/dto/AuthResponse.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/AuthResponse.java` |
| R091 | `server/src/main/java/com/example/server/dto/FailedTaskView.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/FailedTaskView.java` |
| R089 | `server/src/main/java/com/example/server/dto/MediaSummary.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/MediaSummary.java` |
| R094 | `server/src/main/java/com/example/server/dto/ModeClassification.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/ModeClassification.java` |
| R096 | `server/src/main/java/com/example/server/dto/RouteDecision.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/RouteDecision.java` |
| R090 | `server/src/main/java/com/example/server/dto/RouteRequest.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/RouteRequest.java` |
| R090 | `server/src/main/java/com/example/server/dto/TaskEvent.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/TaskEvent.java` |
| R095 | `server/src/main/java/com/example/server/dto/TaskStage.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/TaskStage.java` |
| R096 | `server/src/main/java/com/example/server/dto/TaskStatus.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/TaskStatus.java` |
| R081 | `server/src/main/java/com/example/server/dto/TaskTiming.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/TaskTiming.java` |
| R086 | `server/src/main/java/com/example/server/dto/TranscriptSegment.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/TranscriptSegment.java` |
| R096 | `server/src/main/java/com/example/server/dto/VideoChunk.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/VideoChunk.java` |
| R098 | `server/src/main/java/com/example/server/dto/VideoContext.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/VideoContext.java` |
| R092 | `server/src/main/java/com/example/server/dto/VideoEvidenceHit.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/VideoEvidenceHit.java` |
| R095 | `server/src/main/java/com/example/server/dto/VideoRetrievalIntent.java` → `server/src/main/java/io/github/jzcool666/videodesk/dto/VideoRetrievalIntent.java` |
| R093 | `server/src/main/java/com/example/server/entity/FailedAnalysisTask.java` → `server/src/main/java/io/github/jzcool666/videodesk/entity/FailedAnalysisTask.java` |
| R093 | `server/src/main/java/com/example/server/entity/MediaFile.java` → `server/src/main/java/io/github/jzcool666/videodesk/entity/MediaFile.java` |
| R092 | `server/src/main/java/com/example/server/entity/User.java` → `server/src/main/java/io/github/jzcool666/videodesk/entity/User.java` |
| R087 | `server/src/main/java/com/example/server/exception/BusinessException.java` → `server/src/main/java/io/github/jzcool666/videodesk/exception/BusinessException.java` |
| R072 | `server/src/main/java/com/example/server/exception/package-info.java` → `server/src/main/java/io/github/jzcool666/videodesk/exception/package-info.java` |
| R098 | `server/src/main/java/com/example/server/mapper/AgentCheckpointMapper.java` → `server/src/main/java/io/github/jzcool666/videodesk/mapper/AgentCheckpointMapper.java` |
| R064 | `server/src/main/java/com/example/server/mapper/FailedAnalysisTaskMapper.java` → `server/src/main/java/io/github/jzcool666/videodesk/mapper/FailedAnalysisTaskMapper.java` |
| R063 | `server/src/main/java/com/example/server/mapper/MediaFileMapper.java` → `server/src/main/java/io/github/jzcool666/videodesk/mapper/MediaFileMapper.java` |
| R068 | `server/src/main/java/com/example/server/mapper/UserMapper.java` → `server/src/main/java/io/github/jzcool666/videodesk/mapper/UserMapper.java` |
| R063 | `server/src/main/java/com/example/server/parsing/AnalysisResultReader.java` → `server/src/main/java/io/github/jzcool666/videodesk/parsing/AnalysisResultReader.java` |
| R087 | `server/src/main/java/com/example/server/parsing/CheckpointAnalysisResultReader.java` → `server/src/main/java/io/github/jzcool666/videodesk/parsing/CheckpointAnalysisResultReader.java` |
| R086 | `server/src/main/java/com/example/server/parsing/CheckpointParsedMediaStore.java` → `server/src/main/java/io/github/jzcool666/videodesk/parsing/CheckpointParsedMediaStore.java` |
| R095 | `server/src/main/java/com/example/server/parsing/EvidenceFrameCopier.java` → `server/src/main/java/io/github/jzcool666/videodesk/parsing/EvidenceFrameCopier.java` |
| R093 | `server/src/main/java/com/example/server/parsing/ParsedMedia.java` → `server/src/main/java/io/github/jzcool666/videodesk/parsing/ParsedMedia.java` |
| R095 | `server/src/main/java/com/example/server/parsing/ParsedMediaAssembler.java` → `server/src/main/java/io/github/jzcool666/videodesk/parsing/ParsedMediaAssembler.java` |
| R083 | `server/src/main/java/com/example/server/parsing/ParsedMediaReader.java` → `server/src/main/java/io/github/jzcool666/videodesk/parsing/ParsedMediaReader.java` |
| R087 | `server/src/main/java/com/example/server/parsing/ParsedMediaStore.java` → `server/src/main/java/io/github/jzcool666/videodesk/parsing/ParsedMediaStore.java` |
| R094 | `server/src/main/java/com/example/server/parsing/SourceVersions.java` → `server/src/main/java/io/github/jzcool666/videodesk/parsing/SourceVersions.java` |
| R083 | `server/src/main/java/com/example/server/reading/ReadingDocument.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/ReadingDocument.java` |
| R092 | `server/src/main/java/com/example/server/reading/ReadingFrameImages.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/ReadingFrameImages.java` |
| R091 | `server/src/main/java/com/example/server/reading/ReadingQuestionController.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/ReadingQuestionController.java` |
| R083 | `server/src/main/java/com/example/server/reading/ReadingQuestionModel.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/ReadingQuestionModel.java` |
| R098 | `server/src/main/java/com/example/server/reading/ReadingQuestionModels.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/ReadingQuestionModels.java` |
| R097 | `server/src/main/java/com/example/server/reading/ReadingQuestionRepository.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/ReadingQuestionRepository.java` |
| R094 | `server/src/main/java/com/example/server/reading/ReadingQuestionService.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/ReadingQuestionService.java` |
| R090 | `server/src/main/java/com/example/server/reading/ReadingQuestionValidator.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/ReadingQuestionValidator.java` |
| R097 | `server/src/main/java/com/example/server/reading/ReadingQuestionWorker.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/ReadingQuestionWorker.java` |
| R086 | `server/src/main/java/com/example/server/reading/SubtitleController.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/SubtitleController.java` |
| R096 | `server/src/main/java/com/example/server/reading/SubtitleParser.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/SubtitleParser.java` |
| R093 | `server/src/main/java/com/example/server/reading/SubtitleService.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/SubtitleService.java` |
| R088 | `server/src/main/java/com/example/server/reading/SuggestionController.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/SuggestionController.java` |
| R061 | `server/src/main/java/com/example/server/reading/SuggestionModel.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/SuggestionModel.java` |
| R095 | `server/src/main/java/com/example/server/reading/SuggestionModels.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/SuggestionModels.java` |
| R097 | `server/src/main/java/com/example/server/reading/SuggestionRepository.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/SuggestionRepository.java` |
| R089 | `server/src/main/java/com/example/server/reading/SuggestionService.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/SuggestionService.java` |
| R089 | `server/src/main/java/com/example/server/reading/SuggestionValidator.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/SuggestionValidator.java` |
| R097 | `server/src/main/java/com/example/server/reading/SuggestionWorker.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/SuggestionWorker.java` |
| R088 | `server/src/main/java/com/example/server/reading/TopicOutlineController.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/TopicOutlineController.java` |
| R061 | `server/src/main/java/com/example/server/reading/TopicOutlineModel.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/TopicOutlineModel.java` |
| R096 | `server/src/main/java/com/example/server/reading/TopicOutlineModels.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/TopicOutlineModels.java` |
| R097 | `server/src/main/java/com/example/server/reading/TopicOutlineRepository.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/TopicOutlineRepository.java` |
| R089 | `server/src/main/java/com/example/server/reading/TopicOutlineService.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/TopicOutlineService.java` |
| R096 | `server/src/main/java/com/example/server/reading/TopicOutlineValidator.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/TopicOutlineValidator.java` |
| R097 | `server/src/main/java/com/example/server/reading/TopicOutlineWorker.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/TopicOutlineWorker.java` |
| R097 | `server/src/main/java/com/example/server/reading/TuringReadingQuestionModel.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/TuringReadingQuestionModel.java` |
| R097 | `server/src/main/java/com/example/server/reading/TuringSuggestionModel.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/TuringSuggestionModel.java` |
| R097 | `server/src/main/java/com/example/server/reading/TuringTopicOutlineModel.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/TuringTopicOutlineModel.java` |
| R087 | `server/src/main/java/com/example/server/reading/VideoReadingController.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/VideoReadingController.java` |
| R091 | `server/src/main/java/com/example/server/reading/VideoReadingService.java` → `server/src/main/java/io/github/jzcool666/videodesk/reading/VideoReadingService.java` |
| R097 | `server/src/main/java/com/example/server/repository/AgentCheckpointRepository.java` → `server/src/main/java/io/github/jzcool666/videodesk/repository/AgentCheckpointRepository.java` |
| R090 | `server/src/main/java/com/example/server/research/ResearchController.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/ResearchController.java` |
| R097 | `server/src/main/java/com/example/server/research/ResearchModels.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/ResearchModels.java` |
| R097 | `server/src/main/java/com/example/server/research/ResearchRepository.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/ResearchRepository.java` |
| R090 | `server/src/main/java/com/example/server/research/ResearchService.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/ResearchService.java` |
| R097 | `server/src/main/java/com/example/server/research/report/DeepSeekReportModel.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/report/DeepSeekReportModel.java` |
| R086 | `server/src/main/java/com/example/server/research/report/ReportController.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportController.java` |
| R096 | `server/src/main/java/com/example/server/research/report/ReportHtml.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportHtml.java` |
| R092 | `server/src/main/java/com/example/server/research/report/ReportIdDeserializer.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportIdDeserializer.java` |
| R096 | `server/src/main/java/com/example/server/research/report/ReportMarkdown.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportMarkdown.java` |
| R072 | `server/src/main/java/com/example/server/research/report/ReportModel.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportModel.java` |
| R095 | `server/src/main/java/com/example/server/research/report/ReportModels.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportModels.java` |
| R094 | `server/src/main/java/com/example/server/research/report/ReportRepository.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportRepository.java` |
| R091 | `server/src/main/java/com/example/server/research/report/ReportReviewController.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportReviewController.java` |
| R095 | `server/src/main/java/com/example/server/research/report/ReportReviewRepository.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportReviewRepository.java` |
| R092 | `server/src/main/java/com/example/server/research/report/ReportReviewService.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportReviewService.java` |
| R091 | `server/src/main/java/com/example/server/research/report/ReportService.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportService.java` |
| R092 | `server/src/main/java/com/example/server/research/report/ReportValidator.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportValidator.java` |
| R094 | `server/src/main/java/com/example/server/research/report/ReportWorker.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportWorker.java` |
| R083 | `server/src/main/java/com/example/server/research/search/ProjectSearchController.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/search/ProjectSearchController.java` |
| R084 | `server/src/main/java/com/example/server/research/search/ProjectSearchModels.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/search/ProjectSearchModels.java` |
| R092 | `server/src/main/java/com/example/server/research/search/ProjectSearchService.java` → `server/src/main/java/io/github/jzcool666/videodesk/research/search/ProjectSearchService.java` |
| R095 | `server/src/main/java/com/example/server/service/AgentCheckpointService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/AgentCheckpointService.java` |
| R093 | `server/src/main/java/com/example/server/service/AgentEvaluationService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/AgentEvaluationService.java` |
| R097 | `server/src/main/java/com/example/server/service/AgentExecutionBudget.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/AgentExecutionBudget.java` |
| R098 | `server/src/main/java/com/example/server/service/AgentLoopService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/AgentLoopService.java` |
| R096 | `server/src/main/java/com/example/server/service/AgentTelemetry.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/AgentTelemetry.java` |
| R096 | `server/src/main/java/com/example/server/service/AiService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/AiService.java` |
| R090 | `server/src/main/java/com/example/server/service/AnalysisDispatchService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/AnalysisDispatchService.java` |
| R093 | `server/src/main/java/com/example/server/service/AnalysisStatusService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/AnalysisStatusService.java` |
| R094 | `server/src/main/java/com/example/server/service/AnalysisTaskTimingService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/AnalysisTaskTimingService.java` |
| R095 | `server/src/main/java/com/example/server/service/AudioExportService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/AudioExportService.java` |
| R095 | `server/src/main/java/com/example/server/service/AuthService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/AuthService.java` |
| R095 | `server/src/main/java/com/example/server/service/ChunkUploadService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/ChunkUploadService.java` |
| R094 | `server/src/main/java/com/example/server/service/EvidenceVerificationService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/EvidenceVerificationService.java` |
| R094 | `server/src/main/java/com/example/server/service/FailedAnalysisTaskService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/FailedAnalysisTaskService.java` |
| R095 | `server/src/main/java/com/example/server/service/LongVideoContextService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/LongVideoContextService.java` |
| R090 | `server/src/main/java/com/example/server/service/MediaIngestService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/MediaIngestService.java` |
| R093 | `server/src/main/java/com/example/server/service/MediaService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/MediaService.java` |
| R096 | `server/src/main/java/com/example/server/service/OfflineAgentEvaluationRunner.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/OfflineAgentEvaluationRunner.java` |
| R098 | `server/src/main/java/com/example/server/service/QdrantVectorStore.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/QdrantVectorStore.java` |
| R096 | `server/src/main/java/com/example/server/service/SegmentedTranscriptionService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/SegmentedTranscriptionService.java` |
| R095 | `server/src/main/java/com/example/server/service/TaskEventService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/TaskEventService.java` |
| R093 | `server/src/main/java/com/example/server/service/TranscriptionTaskService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/TranscriptionTaskService.java` |
| R093 | `server/src/main/java/com/example/server/service/VideoChunkingService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/VideoChunkingService.java` |
| R081 | `server/src/main/java/com/example/server/service/VideoContextNotReadyException.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/VideoContextNotReadyException.java` |
| R098 | `server/src/main/java/com/example/server/service/VideoContextService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/VideoContextService.java` |
| R097 | `server/src/main/java/com/example/server/service/VideoEvidenceRetrievalService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/VideoEvidenceRetrievalService.java` |
| R095 | `server/src/main/java/com/example/server/service/VideoTranscriptionService.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/VideoTranscriptionService.java` |
| R093 | `server/src/main/java/com/example/server/service/mode/ModeProfile.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/mode/ModeProfile.java` |
| R097 | `server/src/main/java/com/example/server/service/mode/ModeRegistry.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/mode/ModeRegistry.java` |
| R091 | `server/src/main/java/com/example/server/service/mode/ModeRouter.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/mode/ModeRouter.java` |
| R076 | `server/src/main/java/com/example/server/service/mode/package-info.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/mode/package-info.java` |
| R096 | `server/src/main/java/com/example/server/service/package-info.java` → `server/src/main/java/io/github/jzcool666/videodesk/service/package-info.java` |
| R098 | `server/src/main/java/com/example/server/utils/AliyunAsrUtils.java` → `server/src/main/java/io/github/jzcool666/videodesk/utils/AliyunAsrUtils.java` |
| R085 | `server/src/main/java/com/example/server/utils/AnalysisTaskKeys.java` → `server/src/main/java/io/github/jzcool666/videodesk/utils/AnalysisTaskKeys.java` |
| R098 | `server/src/main/java/com/example/server/utils/DeepSeekUtils.java` → `server/src/main/java/io/github/jzcool666/videodesk/utils/DeepSeekUtils.java` |
| R096 | `server/src/main/java/com/example/server/utils/EmbeddingUtils.java` → `server/src/main/java/io/github/jzcool666/videodesk/utils/EmbeddingUtils.java` |
| R099 | `server/src/main/java/com/example/server/utils/MinioUtils.java` → `server/src/main/java/io/github/jzcool666/videodesk/utils/MinioUtils.java` |
| R098 | `server/src/main/java/com/example/server/utils/OcrUtils.java` → `server/src/main/java/io/github/jzcool666/videodesk/utils/OcrUtils.java` |
| A | `server/src/main/java/io/github/jzcool666/videodesk/utils/RedisKeys.java` |
| R098 | `server/src/main/java/com/example/server/utils/YtDlpUtils.java` → `server/src/main/java/io/github/jzcool666/videodesk/utils/YtDlpUtils.java` |
| M | `server/src/main/resources/application.properties` |
| R098 | `server/src/test/java/com/example/server/config/ModelEndpointConfigurationTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/config/ModelEndpointConfigurationTest.java` |
| A | `server/src/test/java/io/github/jzcool666/videodesk/config/ProjectIdentityConfigurationTest.java` |
| R096 | `server/src/test/java/com/example/server/consumer/VideoAnalysisConsumerTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/consumer/VideoAnalysisConsumerTest.java` |
| R076 | `server/src/test/java/com/example/server/controller/AnalysisControllerTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/controller/AnalysisControllerTest.java` |
| R097 | `server/src/test/java/com/example/server/controller/ApiExceptionHandlerTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/controller/ApiExceptionHandlerTest.java` |
| R086 | `server/src/test/java/com/example/server/reading/ReadingFrameImagesTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/reading/ReadingFrameImagesTest.java` |
| R094 | `server/src/test/java/com/example/server/reading/ReadingQuestionServiceTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/reading/ReadingQuestionServiceTest.java` |
| R092 | `server/src/test/java/com/example/server/reading/ReadingQuestionValidatorTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/reading/ReadingQuestionValidatorTest.java` |
| R090 | `server/src/test/java/com/example/server/reading/ReadingQuestionWorkerTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/reading/ReadingQuestionWorkerTest.java` |
| R097 | `server/src/test/java/com/example/server/reading/SubtitleParserTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/reading/SubtitleParserTest.java` |
| R085 | `server/src/test/java/com/example/server/reading/SuggestionServiceTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/reading/SuggestionServiceTest.java` |
| R092 | `server/src/test/java/com/example/server/reading/SuggestionValidatorTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/reading/SuggestionValidatorTest.java` |
| R088 | `server/src/test/java/com/example/server/reading/TopicOutlineServiceTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/reading/TopicOutlineServiceTest.java` |
| R095 | `server/src/test/java/com/example/server/reading/TopicOutlineValidatorTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/reading/TopicOutlineValidatorTest.java` |
| R090 | `server/src/test/java/com/example/server/reading/TopicOutlineWorkerTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/reading/TopicOutlineWorkerTest.java` |
| R097 | `server/src/test/java/com/example/server/reading/TuringReadingQuestionModelTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/reading/TuringReadingQuestionModelTest.java` |
| R096 | `server/src/test/java/com/example/server/reading/TuringTopicOutlineModelTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/reading/TuringTopicOutlineModelTest.java` |
| R091 | `server/src/test/java/com/example/server/reading/VideoReadingServiceTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/reading/VideoReadingServiceTest.java` |
| R088 | `server/src/test/java/com/example/server/repository/AgentCheckpointRepositoryTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/repository/AgentCheckpointRepositoryTest.java` |
| R087 | `server/src/test/java/com/example/server/research/ResearchServiceTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/research/ResearchServiceTest.java` |
| R096 | `server/src/test/java/com/example/server/research/report/ReportDatabaseProbe.java` → `server/src/test/java/io/github/jzcool666/videodesk/research/report/ReportDatabaseProbe.java` |
| R098 | `server/src/test/java/com/example/server/research/report/ReportModelHttpTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/research/report/ReportModelHttpTest.java` |
| R093 | `server/src/test/java/com/example/server/research/report/ReportReviewDatabaseChecks.java` → `server/src/test/java/io/github/jzcool666/videodesk/research/report/ReportReviewDatabaseChecks.java` |
| R093 | `server/src/test/java/com/example/server/research/report/ReportReviewTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/research/report/ReportReviewTest.java` |
| R094 | `server/src/test/java/com/example/server/research/report/ReportSafetyTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/research/report/ReportSafetyTest.java` |
| R090 | `server/src/test/java/com/example/server/research/search/ProjectSearchControllerTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/research/search/ProjectSearchControllerTest.java` |
| R092 | `server/src/test/java/com/example/server/research/search/ProjectSearchTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/research/search/ProjectSearchTest.java` |
| R088 | `server/src/test/java/com/example/server/service/AgentCheckpointServiceTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/service/AgentCheckpointServiceTest.java` |
| R092 | `server/src/test/java/com/example/server/service/AgentExecutionBudgetTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/service/AgentExecutionBudgetTest.java` |
| R090 | `server/src/test/java/com/example/server/service/AiServicePersistenceTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/service/AiServicePersistenceTest.java` |
| R095 | `server/src/test/java/com/example/server/service/AnalysisDispatchServiceTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/service/AnalysisDispatchServiceTest.java` |
| R095 | `server/src/test/java/com/example/server/service/AnalysisStatusServiceTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/service/AnalysisStatusServiceTest.java` |
| R095 | `server/src/test/java/com/example/server/service/AnalysisTimingDatabaseChecks.java` → `server/src/test/java/io/github/jzcool666/videodesk/service/AnalysisTimingDatabaseChecks.java` |
| R095 | `server/src/test/java/com/example/server/service/ChunkUploadServiceTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/service/ChunkUploadServiceTest.java` |
| R093 | `server/src/test/java/com/example/server/service/EvidenceVerificationServiceTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/service/EvidenceVerificationServiceTest.java` |
| R091 | `server/src/test/java/com/example/server/service/MediaServiceTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/service/MediaServiceTest.java` |
| R095 | `server/src/test/java/com/example/server/service/ProjectRetrievalTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/service/ProjectRetrievalTest.java` |
| A | `server/src/test/java/io/github/jzcool666/videodesk/service/RedisNamespaceProbe.java` |
| R092 | `server/src/test/java/com/example/server/service/TaskEventServiceTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/service/TaskEventServiceTest.java` |
| R083 | `server/src/test/java/com/example/server/service/TranscriptionTaskServiceTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/service/TranscriptionTaskServiceTest.java` |
| R095 | `server/src/test/java/com/example/server/utils/AsrSegmentsTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/utils/AsrSegmentsTest.java` |
| R096 | `server/src/test/java/com/example/server/utils/OcrUtilsTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/utils/OcrUtilsTest.java` |
| R095 | `server/src/test/java/com/example/server/utils/ProjectQueryHttpTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/utils/ProjectQueryHttpTest.java` |
| R095 | `server/src/test/java/com/example/server/utils/YtDlpFailureTest.java` → `server/src/test/java/io/github/jzcool666/videodesk/utils/YtDlpFailureTest.java` |
