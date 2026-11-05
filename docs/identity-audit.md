# VideoDesk 全仓库身份审查与修复报告

日期：2026-11-05。基线为 `6f25b9b`；以现有本地 VideoDesk 干净工作区为准。初次扫描覆盖390个受Git管理文件，检查源码/依赖、112个外部URL主机、6个二进制素材及Git/GitHub元信息；结合运行链路判定用途，没有把所有字符串命中都当成问题。

本次确认并解决 **18类遗留问题**，其中包含191个Java文件的统一目录迁移。问题按独立影响面计数，未将重复import行或每个包名出现次数膨胀为独立缺陷。完整位置、具体匹配内容、处理方式和剩余分类见 [问题清单JSON](identity-findings.json)，具体修改路径见 [文件清单](identity-changed-files.md)。

## 问题与处理

| 编号 | 问题 | 主要位置 | 处理 | 影响 |
| --- | --- | --- | --- | --- |
| I01 | Java模板根包 | server/src/main/java/、server/src/test/java/ | 统一 package/import、目录和 Mapper 扫描为 io.github.jzcool666.videodesk；191个原有Java文件迁移 | 全部后端及测试 |
| I02 | 通用启动类名 | server/src/main/java/.../ServerApplication.java | 改为 VideoDeskApplication，保持原Spring Boot启动方式 | 启动扫描与入口 |
| I03 | Maven模板坐标 | server/pom.xml | groupId=io.github.jzcool666，artifactId=videodesk-server，补仓库URL和项目描述 | 构建坐标及元信息 |
| I04 | 旧JAR和反射类路径 | scripts/、docs/、server/README.md | 启动、进程检查、PropertiesLauncher探针同步使用新JAR和根包 | 打包、部署和数据库探针 |
| I05 | 未隔离的Redis业务键 | server/src/main/java/.../{service,utils,parsing}/ | 通过RedisKeys统一videodesk:前缀，覆盖会话、检查点、上传、分析、跟踪、限流、锁和缓存；提供停机复制工具 | 分布式协调与已有缓存 |
| I06 | 旧Redis事件频道 | .../service/TaskEventService.java、.../config/TaskEventRedisConfig.java | 发布和订阅统一videodesk:task-events，真实Redis连通验证 | 任务SSE事件 |
| I07 | 网页登录与用户存储键 | client/src/{api,storage}.js、app/、features/auth/ | 使用videodesk:authToken和videodesk:user；先复制再移除旧键，退出清理两代会话 | 浏览器登录状态 |
| I08 | 分析草稿旧品牌前缀 | client/src/features/analysis/useAnalysisWorkspace.js | 写入videodesk:goal/mode；旧名仅保留于集中兼容映射和迁移测试 | 既有分析目标和模式 |
| I09 | 上传续传键未隔离 | client/src/chunkUpload.js | 写入videodesk:upload:；兼容账户范围的旧键，匿名旧记录保持服务端归属核验 | 上传续传与跨账户边界 |
| I10 | 扩展存储键未隔离 | extension/{sidepanel.js,lib/storage.js} | chrome.storage.local使用videodesk:authToken，兼容旧值和存储失败 | 浏览器扩展登录 |
| I11 | 通用默认数据库及硬编码探针 | docker-compose.yml、.env.example、scripts/、application.properties | 新装默认videodesk，已有DB_URL/MYSQL_DATABASE显式沿用；备份/SQL探针读取容器数据库配置 | MySQL、备份与Flyway |
| I12 | Compose项目名隐式/硬编码 | docker-compose.yml、scripts/local-infra-up.sh | 显式默认videodesk，尊重COMPOSE_PROJECT_NAME，不停止其他项目 | 容器、网络与项目隔离 |
| I13 | 存储卷旧逻辑名称 | compose.local-storage.yml | 默认videodesk_*，提供四个VIDEODESK_*_VOLUME映射旧卷，配置渲染验证 | 已有持久化数据 |
| I14 | 消息服务默认资源名 | rocketmq/、application.properties、scripts/、.env.example | 新默认VideoDeskCluster/videodesk-broker及videodesk-analysis-*；旧broker身份和消息资源显式兼容 | RocketMQ路由与历史消息 |
| I15 | 对象桶与向量集合默认名 | application.properties、.env.example | 默认videodesk-media和videodesk_video_chunks；保留环境变量覆盖，不复制/重建既有数据 | 对象存储及检索索引 |
| I16 | 定位、元信息及favicon不完整 | client/index.html、App.vue、public/favicon.svg、README.md、docs/images/ | 统一视频智能分析与研究工作台定位，新增自制SVG favicon，核对Logo并重拍三张自制资料截图 | 品牌和仓库展示 |
| I17 | 模板帮助及过时命名说明 | server/HELP.md、server/README.md、docs/ | 替换Initializr帮助；修正当前运行文档，为历史验收加版本说明；同步所有源码链接 | 开发文档和历史证据 |
| I18 | GitHub介绍及当前提交者身份 | GitHub仓库元信息、仓库本地Git配置 | 仓库定位更新；按已认证GitHub账号设置本仓库作者jzcool666及对应noreply邮箱，历史不改写 | 仓库展示和新提交归属 |

## 兼容措施

实施前已制定[迁移方案](identity-migration.md)。浏览器和扩展采用新值优先、先复制成功再移除旧键的策略；存储不可用时保留原始值，退出登录清理新旧会话，防止旧登录复活。匿名续传记录仍须服务端校验账户归属。

Redis业务键由 `RedisKeys` 集中加前缀；`migrate_redis_namespace.py` 默认只读，明确停机后才复制已知前缀，保留剩余TTL和原键，改写两个索引集合的键引用，不覆盖冲突目标。事件发布与订阅同时使用新频道；本次按单机维护窗口迁移，不声称支持新旧版本混跑。

数据库表、字段、已执行Flyway迁移、HTTP路径与JSON数据契约保持不变。已有数据库、卷、桶、集合及MQ资源通过配置显式保留；新装使用VideoDesk默认名。没有访问或改名真实用户数据，也没有清除旧资源。

## 验证命令与结果

| 命令/检查 | 实际结果 |
| --- | --- |
| `cd server && ./mvnw -B clean test package`（本机使用mvnw.cmd、JDK21及受限堆参数） | 后端134项回归通过，0失败、0跳过；生成videodesk-server可执行JAR |
| `cd server && ./mvnw -B -Dtest=ProjectIdentityConfigurationTest test package` | 新增1项MQ注解与配置默认值一致性检查通过，重新打包成功 |
| 新JAR的Start-Class及自有类目录 | VideoDeskApplication与io/github/jzcool666/videodesk，旧包目录不存在 |
| `cd client && npm test && npm run build` | 前端77项通过，生产构建成功 |
| `cd client && npm run test:browser` | 4项通过；真实页面验证旧登录键迁移、页面标题和功能，重拍3张展示截图 |
| `cd extension && node --test` | 扩展56项通过，含登录存储兼容 |
| `python3 scripts/check-project-identity.py` | 包路径、Maven/前端/扩展身份、存储写入和文档相对链接通过 |
| `python3 scripts/check-config-identity.py` | 新默认和旧数据库/项目/卷/broker覆盖配置均通过，不启动服务 |
| `bash -n scripts/dev-up.sh scripts/local-infra-up.sh`、基础及override Compose渲染 | 通过 |
| `python3 scripts/check-identity-runtime.py` | 临时Redis验证预览、TTL、哈希/集合/列表、索引引用、重放、冲突、迁移后登录和实际Pub/Sub均通过 |
| `python3 scripts/check-clean-deployment.py --local-clean-fixture` | 新根包Spring Boot实际启动，13个Flyway迁移、注册、上传、字幕证据、数据库契约、备份恢复和重启读取通过 |
| ASR HTTP契约7项及Python语法检查 | 通过；无模型下载、无付费调用 |
| 提交范围、第三方许可和历史检查 | 许可证正文Git内容未修改；不重建历史、不强推、不改旧仓库 |

CI加入身份/配置检查和Redis兼容探针；远端结果见 [VideoDesk Actions](https://github.com/jzcool666/VideoDesk/actions)。本机验证使用Windows JDK21/Node24/Chrome和Ubuntu-22.04 WSL2；CI使用JDK21/Node22/Python3.11/Chromium。

## 再次扫描后保留的内容

| 内容 | 保留原因 |
| --- | --- |
| storage适配器中的旧草稿键、旧登录键、旧续传键，以及对应单元/浏览器测试 | 兼容已存在的浏览器数据；新写入均加videodesk: |
| 迁移文档和broker.compat.conf中的旧数据库、卷和broker资源名 | 明确的部署兼容选项，不是新装默认值 |
| 文档中注明日期的旧界面名称和旧Git SHA | 真实历史验收证据；不冒充当前产品状态 |
| 身份检查脚本中被禁止的旧根包字符串 | 防止回归的断言，不是实际类路径 |
| example.com、example.test、your-provider.example | 测试保留域名或安全配置占位符，不是别人的实际部署/联系方式，不应伪装为未拥有的VideoDesk域名 |
| Vue/Vite、Spring、MyBatis、Redis、RocketMQ、MinIO/RustFS、Qdrant、媒体工具和模型供应商名称 | 实际第三方技术、协议或可配置服务，不是VideoDesk项目身份 |
| licenses/dependencies/中的作者、项目名、URL和许可正文 | 实际依赖的原始归属与授权，不修改或据为项目自有；原3个许可证/清单文件Git内容保持一致 |
| research等业务包/表名、media等领域字段、默认技术服务名 | 表达研究/媒体业务或容器角色，并非外来品牌；避免无意义的破坏性数据/接口重命名 |
| 7个dependabot/*远端分支及PR | 对当前仓库的有效依赖更新，基于main；包名为真实依赖，未导入旧仓库PR |

二次扫描的逐行命中全部已分类，无未归类的外来品牌运行引用。原Logo显示VideoDesk；自制示例视频元数据仅含MP4格式和FFmpeg编码器，新增favicon为项目内SVG，未新增外部字体或图标依赖。

## Git与剩余事项

仓库为Private、非Fork，只有VideoDesk的origin，默认main，根提交无父节点；旧仓库基线提交对象不存在，也无继承的旧标签。现有历史保留；以前的作者别名属于历史记录，新提交使用已认证GitHub用户jzcool666对应的本仓库noreply身份，不改变全局Git配置。

没有待修复的身份问题。实际已有部署的停机切换尚未执行：使用者需按迁移文档选择自己的数据库/卷/MQ配置，再运行Redis迁移工具；本次只在隔离资源验证，避免擅自修改用户数据。兼容映射暂保留，待已有数据确认迁完后再另行决定移除。未进行付费模型效果、生产容量或多实例认证。

最终提交SHA和该提交的远端CI结果在交付消息及仓库外的最终验收记录中提供，避免将提交自身SHA写入文件造成循环更新。
