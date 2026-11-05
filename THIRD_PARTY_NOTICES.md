# VideoDesk 第三方通知

本清单按实际解析的依赖以及随仓库保存的素材整理。它不将第三方授权扩展为整个仓库的许可。维护者自有部分的授权见 [LICENSE](LICENSE)。

## JavaScript 与 Java 依赖

本次从 `client/package-lock.json` 对应的干净安装、Maven 实际解析的依赖及其本地 POM/JAR 提取通知：

2026-11-05 架构整合后，已按新的 Spring Boot/BOM 与实际解析依赖刷新以下清单和通知；源端的整仓来源声明没有迁入，项目自有代码的许可边界保持不变。

- [依赖清单](licenses/dependencies/inventory.json)：42 个 npm 包及 231 个 Maven 构件，含开发/测试依赖；npm 为本次 Windows 安装的包集合，其他平台可安装相应平台包。
- [npm 许可与通知全文](licenses/dependencies/npm-NOTICES.txt)。
- [Maven JAR 内许可与 NOTICE](licenses/dependencies/maven-NOTICES.txt)。

依赖授权以各包附带文本为准。清单中的多个许可名称不自动意味着同时适用，需结合该构件的完整条款。Vue、Marked、Vite 等前端产物的通知应随前端分发保留；后端可执行 JAR 包含依赖自身的 `META-INF` 声明，不应在打包时剥离。

MySQL Connector/J 使用其 GPLv2 与 Universal FOSS Exception 条款；Logback 和部分测试工具包含 EPL/LGPL 等许可。源码仓库没有重新许可这些依赖。若以后分发安装器、容器或可执行包，应按实际分发组合进一步核对义务。

## 外部服务、容器、媒体工具与模型

当前仓库只含配置及调用代码，不携带下列软件的二进制、镜像、模型权重或第三方视频。安装时由操作者从各发布方获取：

| 组件 | 项目声明的许可或范围 | 核对入口 |
| --- | --- | --- |
| MySQL Server | GPLv2；镜像内其他组件各自授权 | [MySQL](https://github.com/mysql/mysql-server/blob/8.0/LICENSE) |
| Redis 7.4 | RSALv2 / SSPLv1；不得误标为旧版 BSD | [Redis 7.4](https://github.com/redis/redis/blob/7.4.0/COPYING) |
| Qdrant | Apache-2.0 | [Qdrant](https://github.com/qdrant/qdrant/blob/master/LICENSE) |
| RocketMQ | Apache-2.0，保留其 NOTICE | [RocketMQ](https://github.com/apache/rocketmq/blob/master/LICENSE) |
| MinIO | AGPLv3；当前可选镜像适用其完整发布条款 | [MinIO](https://github.com/minio/minio/blob/master/LICENSE) |
| RustFS | Apache-2.0 | [RustFS](https://github.com/rustfs/rustfs/blob/main/LICENSE) |
| Tesseract | Apache-2.0，语言数据另行随包核对 | [Tesseract](https://github.com/tesseract-ocr/tesseract/blob/main/LICENSE) |
| FFmpeg | 构建选项决定 LGPL/GPL/不可再分发状态，不能统一标为 MIT | [FFmpeg 法律说明](https://ffmpeg.org/legal.html) |
| yt-dlp | 主源码 Unlicense；捆绑二进制及依赖可能适用其他许可 | [yt-dlp](https://github.com/yt-dlp/yt-dlp/blob/master/LICENSE) |
| faster-whisper | MIT；CTranslate2、Whisper 模型等独立适用各自许可 | [faster-whisper](https://github.com/SYSTRAN/faster-whisper/blob/master/LICENSE) |

付费模型服务的服务条款、数据处理约定与价格由相应供应商决定，不能由本项目 LICENSE 替代。仓库不分发 API 凭据。

## 素材

- `client/e2e/fixtures/` 内的简短示例视频与画面、`docs/images/videodesk-*.png` 截图使用本地项目编写的演示内容和隔离接口；不是私人访谈或第三方视频，不证明真实模型能力。
- `client/public/brand/videodesk-research.png` 为本地项目提供的 VideoDesk 品牌素材；不作为第三方图标库发布，也不代表商标注册或排他权已获确认。
- 页面使用 CSS 系统字体，不捆绑字体文件。
- `client/public/favicon.svg` 是项目内编写的 VideoDesk 矢量图标，不引用外部图标库。
- 旧截图与未采用的品牌探索材料留在本地迁移备份中，不纳入新仓库。

本清单反映本次源代码迁移，不是对未来二进制分发、公开发布、模型权重或用户自行导入媒体的统一授权。
