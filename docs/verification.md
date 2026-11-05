# 验证索引

验证范围分为自动回归、依赖真实 MySQL / HTTP 的探针，以及使用真实模型和浏览器的阶段验收。它们回答不同问题，不合并为一个“全部通过”的数字。

## 当前架构整理验收

2026-11-05 将源端 `c548eac..9e5245a` 的架构整理合入目标 `829a63a`。目标重验结果见[架构整合验收](architecture-refactor-verification.md)。隔离模型协议夹具与真实供应商调用分别记录；源端的历史真实模型结果不当作目标重验。早期记录保持原日期。

## 历史仓库展示整理

日期：2026-11-03。开始时主分支为 `4df88daace4da8039dcec8a191c26f7cbe830f1a`。本次修改 README、展示文档、来源说明与页面截图，运行结果在提交前核对。

- 前端：`npm test`，47 项通过；`npm run build` 成功。
- 浏览器扩展：`node --test`，54 项通过。
- 后端：本机 Maven 回归停在编译阶段，报 `release version 21 not supported`。现有 WSL 有 Java 21 运行时，但缺少对应 `javac`；本次尚未取得后端通过结果。远端 CI 使用完整 JDK 21，结果以 Actions 为准。
- 实际浏览器读取既有公开访谈证据页和报告修订页并截图；没有新增模型调用、研究核验或报告生成。
- 本次没有重新运行真实 MySQL / HTTP 契约探针、视频转写或整套新机部署。

## 已有阶段验收记录

| 关注点 | 记录 | 记录中的验证范围 |
| --- | --- | --- |
| 视频真实运行基线 | [research-baseline.md](research-baseline.md) | 供应商 / 本地 ASR、真实资料处理与失败边界 |
| 研究项目与证据 | [research-workspace-verification.md](research-workspace-verification.md) | 资料关联、原文采纳、来源回看、权限、刷新恢复 |
| 冻结报告与后台任务 | [research-reports-verification.md](research-reports-verification.md) | 单元测试、真实 MySQL 探针、真实模型生成、重启后读取 |
| 人工修订与确认 | [report-review-verification.md](report-review-verification.md) | 并发保存、历史、指定版本确认、HTTP 契约、实际下载 |
| 多视频统一检索 | [project-search-verification.md](project-search-verification.md) | 5 份范围自动检查、2 份不同内容真实资料的浏览器检索 |
| 网页导航与布局 | [website-ui-verification.md](website-ui-verification.md) | 工作区导航、封面、原文滚动、移动视口 |
| 链接导入 | [video-site-verification.md](video-site-verification.md) | MP4 / YouTube 样本成功及 B站 / 抖音限制 |
| 阅读页问答与画面 | [reading-vision-verification.md](reading-vision-verification.md) | 2026-11-05后端119项、前端67项与构建；真实浏览器选段/画面问答、刷新恢复、采纳、精确时间和窄屏；两次真实图灵调用 |
| 推荐、字幕与逐句定位 | [reading-enhancements-verification.md](reading-enhancements-verification.md) | 后端134项、前端71项、ASR适配器7项；真实中文视频、推荐/字幕问答、来源版本、并发、逐句回看 |
| 部署复现 | [deployment-reproduction-verification.md](deployment-reproduction-verification.md) | 空数据卷、12个迁移、注册/上传/字幕证据和重启持久化；干净前端安装与构建 |

这些是原阶段记录；测试数量和功能状态以各自日期为准。后续功能不反向改变早期验收结论，本次也不将历史记录冒充重新执行结果。

## 自动回归

现有 [CI](../.github/workflows/ci.yml) 包含后端 JDK 21、前端 Node 22 测试及构建、扩展测试、Python ASR HTTP 契约、关键浏览器冒烟，以及使用临时卷与独立端口的 MySQL/Qdrant/部署/备份恢复检查。CI 不调用付费模型。远端 Actions 尚未在本轮推送运行，本机结果见当前验收记录。

## 按需探针

| 命令（仓库根目录） | 前置条件 |
| --- | --- |
| `python3 scripts/check-research-contract.py --run-local-fixtures` | 后端与基础设施运行；使用独立合成资料 |
| `python3 scripts/check-project-search-contract.py --local-fixtures` | 后端运行；校验范围、权限、未就绪状态，不调用真实模型 |
| `python3 scripts/check-report-review-contract.py --local-fixtures` | 后端运行；验证修订、确认和导出 |
| `python3 scripts/check-report-database.py --local-fixtures` | 先完成 Java 打包及测试类编译；停止后端，满足脚本对真实待处理任务的检查 |

执行前阅读对应阶段记录与脚本参数。探针会创建隔离测试记录并清理，不能对尚未理解的真实数据环境直接运行。

## 仍需补齐的证据

已在2026-11-05补做本机空数据卷部署、干净前端依赖安装和真实中文视频链路，详见后续记录；它们不等于全新操作系统或任意机器部署认证。中文转写准确率的系统评估、更多检索样本、规模与延迟测量、多实例运行仍未完成。单张图片问答已验收，跨帧视觉理解仍未实现。
