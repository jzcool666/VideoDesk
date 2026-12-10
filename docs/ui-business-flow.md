# 从视频入库到研报交付

走读时可以沿着三个页面操作：在视频资料库入库和转写，在阅读页逐段核验并采纳原文，在研究工作区确认跨视频证据、生成研报并保存人工修订。

下表用 `M` 表示 `/media/{mediaId}`，`P` 表示 `/research/projects/{projectId}`，`R` 表示 `P/reports/{reportId}`。同一行有多次请求时，按触发顺序列出。读取和打开弹窗不会自动生成报告。

## ① 视频资料库：入库与转写

| 页面操作 | 后端 API | 请求字段和业务状态 |
| --- | --- | --- |
| 选择或拖入本地视频 | `POST /media/init-upload` → `POST /media/upload-chunk` → `POST /media/complete-upload` | 初始化提交 `filename、totalChunks`，分片携带 `uploadId、chunkIndex、totalChunks、file`，最后按 `uploadId` 合并并返回媒体记录。 |
| 暂停、继续、放弃上传 | 暂停在浏览器中止当前请求；继续用 `GET /media/upload-status?uploadId=…`；放弃用 `DELETE /media/upload-session?uploadId=…` | 续传按服务端已接收的分片恢复。 |
| 粘贴 Web Link | `POST /media/upload-url` → `GET /media/list` | 表单字段 `url`。成功入库后刷新资料库并打开分析面板；源站拒绝下载时显示原有错误。 |
| 提取文字、下载音频 | `GET /analysis/transcription-status?id=…`，按状态调用 `POST /analysis/transcribe?id=…`；`GET /analysis/transcription-events?id=…`；下载用 `GET /analysis/download?id=…` | 资料库按媒体状态启用按钮。转写恢复已有任务或提交新任务，通过原有事件流更新进度。 |

## ② 单视频阅读：分片核验与证据采纳

| 页面操作 | 后端 API | 请求字段和业务状态 |
| --- | --- | --- |
| 打开图文阅读 | `GET M/reading`、`GET /media/playback?id=…`、`GET /research/projects?mediaId=…` | 读取 `sourceVersion、chapters、subtitles、analysis、legacyAnalysis`。服务端用解析原文版本核对分析检查点。当前分析显示“分析已同步”，只有历史结果时显示“待重新分析”，初次阅读显示“尚无分析”。 |
| 切换分片、摘要、研究记录或书签 | 标签切换、视频定位和书签使用页面状态或按账户与视频隔离的浏览器存储。历史分析展开时 `GET M/reading/history`，打开条目用 `GET M/reading/history/{id}` | 音视频时间使用毫秒与播放器的秒数换算。播放位置联动当前分片。旧书签保留其原文版本。 |
| 生成主题目录或推荐问题 | `GET M/reading/{outline或suggestions}?version=…`、`POST M/reading/{outline或suggestions}` | 提交 `sourceVersion、retry、attempt`，排队或执行中继续查询。推荐问题只在准备提问时显示。点气泡只填入问题，可继续编辑。 |
| 导入或停用字幕 | `POST M/reading/subtitles`，成功后重读阅读文档 | `filename、content、baseRevision` 防止覆盖其他修改；停用提交空文件名和内容。存在有效字幕时可切换外挂字幕，采纳时另外提交 `subtitleVersion`。 |
| 就此段、某句或画面提问 | `GET M/reading/questions?version=…`、`POST M/reading/questions` | 提交 `sourceVersion、chapterId、source、quote、question、requestId、retry、attempt`；画面提问另带 `frameIndex`。运行中沿用轮询，重试沿用请求标识。打开关联画面按 `GET M/reading/frames/{chapterId}/{index}?version=…` 取图，版本冲突提示重新载入。 |
| 采纳为证据 | 已关联工作区用 `POST P/evidence`；新建或首次关联并采纳用 `POST /research/projects/reading-adoptions` | 证据包含 `mediaId、startMs、endMs、source、quote`，字幕另带版本。摘录须为连续原文。首次关联提交 `projectId + evidence` 或 `newProject + creationKey + evidence`；成功得到待人工核验的证据卡。 |
| AI 深度分析 / 生成笔记 | `GET /analysis/analysis-status`；开始时 `POST /analysis/ai`，查询参数均含 `id、goal、mode` | 预设同时填写模式与目标。通用摘要、会议纪要映射到 `GENERAL`，学习笔记映射到 `LEARNING`，深度审查映射到 `REVIEW`。自由指令在提交时先 `POST /analysis/route`，携带 `{goal}` 后以具体模式开始分析，支持路由到 `CREATION`。 |
| 按当前原文重新分析 | 同一状态接口和 `POST /analysis/ai`，以阅读文档的分析目标优先 | 同一任务在排队或运行中时恢复进度。有匹配原文版本的完成检查点可返回 200；新受理为 202，重复执行为 409 后接入现有任务，繁忙时保留原错误处理。 |
| 查看执行进度、调整计划、定位或追问 | `GET /analysis/analysis-events`，`GET /analysis/agent-plan`、`agent-trace`、`agent-evaluation`（均位于 `/analysis` 下）；`POST /analysis/agent-revise?mode=…` | 任务以 `id、goal、mode` 区分。改计划提交 `mediaId、goal、correctedTasks、comment`；阶段、预算终止和检查点由服务端控制。单视频定位用 `GET /analysis/evidence-search?id=…&query=…`，追问用 `POST /analysis/follow-up`，反馈用 `POST /analysis/agent-feedback`。 |
| 查看处理状态、重建索引、重试解析 | `GET M/processing`、`GET M/index`；`POST M/index/rebuild`、`POST M/reparse` 或 `POST /analysis/transcribe?id=…` | “观点与研究记录”中保留维护入口。索引重建携带 `requestId、expectedSourceVersion`；任务进行中沿用状态轮询。 |
| 带入工作区生成研报 | `GET /research/projects`；必要时 `POST /research/projects`、`POST P/media`；随后进入 `#/workspaces/{projectId}/reports` | 选已关联项目可直接进入。新建提交 `name、question`，关联提交 `{mediaId}`。仅带入视频时不会生成证据卡，报告交付页仍需选择已核验的证据。 |

## ③ 跨视频工作区：核验证据、生成与修订研报

| 页面操作 | 后端 API | 请求字段和业务状态 |
| --- | --- | --- |
| 新建、搜索、设置或归档工作区 | `GET /research/projects`、`POST /research/projects`、`PATCH P` | 搜索和归档筛选在已读取的列表中完成。新建提交 `name、question`；修改提交 `details、archived、version`。 |
| 关联视频、跨视频查找片段 | `GET/POST P/media`、`DELETE P/media/{mediaId}`；`POST P/search` | 关联指定 `mediaId`；检索传 `query、mediaIds`。命中结果可回看，再按原文来源采纳。 |
| 批注、核验或删除证据 | `GET P/evidence`、`POST P/evidence/{id}/edit`、`DELETE P/evidence/{id}?version=…` | 编辑提交 `note、tag、confirmed、version`。409 时读取最新卡片并保留本地草稿，404 表示卡片已移除。报告选择器只接受 `confirmed=true` 的证据。 |
| 对照多条证据，生成报告 | 选择与对照在页面完成；提交用 `POST P/reports` | `requestKey` 和 `evidence:[{id,version}]`。可选 1–20 张，证据摘录与批注合计不超过 40,000 字。服务端复核确认状态和卡片版本后冻结研究问题及证据快照。 |
| 查看生成进度、重试、回看报告引用 | `GET P/reports`、`GET R`、`POST R/retry`；`GET /media/playback?id=…` | 活跃报告页轮询任务与详情。`QUEUED → RUNNING → COMPLETED / FAILED`。重试传任务 `version`，引用按冻结快照中的媒体和时间定位。 |
| 编辑并保存人工版本、确认核验、导出 | `POST R/revisions`、`GET R/revisions`、`GET R/revisions/{number}`、`POST R/confirm`；`GET R/{markdown或html}` 或 `GET R/revisions/{number}/{markdown或html}` | 保存提交 `baseRevision、content、note`；确认提交 `baseRevision、checked、note`。确认针对当前显示的具体修订号。可分别导出 AI 原稿和指定人工版本。 |

### 代码入口

- 入库、分片上传与转写见 [useMediaUpload.js](../client/src/features/media/useMediaUpload.js)、[chunkUpload.js](../client/src/chunkUpload.js) 和 [MediaController.java](../server/src/main/java/io/github/jzcool666/videodesk/media/MediaController.java)。
- 阅读状态和证据采纳见 [VideoReader.vue](../client/src/VideoReader.vue)、[useVideoReader.js](../client/src/useVideoReader.js) 和 [VideoReadingService.java](../server/src/main/java/io/github/jzcool666/videodesk/reading/VideoReadingService.java)。
- 模式、进度与检查点见 [useAnalysisWorkspace.js](../client/src/features/analysis/useAnalysisWorkspace.js)、[AnalysisController.java](../server/src/main/java/io/github/jzcool666/videodesk/analysis/AnalysisController.java) 和 [AgentCheckpointService.java](../server/src/main/java/io/github/jzcool666/videodesk/analysis/AgentCheckpointService.java)。
- 跨视频证据、报告快照与修订见 [ResearchWorkspace.vue](../client/src/ResearchWorkspace.vue)、[ReportWorkspace.vue](../client/src/ReportWorkspace.vue)、[useReportReview.js](../client/src/useReportReview.js) 和 [ReportService.java](../server/src/main/java/io/github/jzcool666/videodesk/research/report/ReportService.java)。
