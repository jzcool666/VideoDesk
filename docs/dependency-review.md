# 依赖检查与修复记录

日期：2026-11-05。审计针对本次实际安装的 npm 依赖及打包 JAR 内的 Maven 坐标。OSV 候选随后按解析依赖、内嵌/重定位组件及业务入口分别判断；候选数量不能直接等同于可利用漏洞数量。本轮没有执行批量强制自动修复。

目标整合说明：下文保留源端同日公告审查和未关闭候选。本目标已合入相同依赖覆盖，重新解析 Maven、核对打包构件并刷新依赖许可证，重跑 npm production audit 与相关回归；这不表示对目标重新执行了完整 OSV/SBOM 审计。内嵌 Logback、OGNL 和 Undertow 候选继续保留，不能标记为全部修复。

## 已升级的依赖

| 组件 | 原版本 → 本轮版本 | 原因与验证关注点 |
| --- | --- | --- |
| Vue 及关联运行包 | 锁定 3.5.26 → 3.5.44 | 前端审计修复；Node 测试、构建、浏览器操作通过 |
| Spring Boot | 3.5.9 → 3.5.16 | 保持 3.5 系列；更新受管理的 Spring、Data、Logback；检查 HTTP、SQL 事务与 Redis/MQ 启动 |
| Jackson BOM | 2.19.4 → 2.21.7 | [官方 2.21.7 修复说明](https://github.com/FasterXML/jackson/wiki/Jackson-Release-2.21.7)；旧 JSON、模型校验、冻结快照与修订回归 |
| Netty BOM | 4.1.130.Final → 4.1.137.Final | 对齐整组模块，避免单模块漂移；核对 [HTTP 公告](https://github.com/advisories/GHSA-q4f6-jm68-57ww)及 [handler 公告](https://github.com/advisories/GHSA-c653-97m9-rcg9)，验证 Redis、RocketMQ 通信启动 |
| Undertow | 2.3.20.Final → 2.3.25.Final | 修复 [请求走私范围](https://github.com/advisories/GHSA-3gv6-g396-9v4r)；GET multipart 的未关闭候选单列在下文 |
| Log4j2 | 2.24.3 → 2.26.1 | [序列化风险公告](https://github.com/advisories/GHSA-qv9r-c865-cp47)；应用日志启动及异常路径回归 |
| RocketMQ 传递 fastjson 1.x | 1.2.83 → 1.2.84 | [维护者明确的修复版本](https://github.com/alibaba/fastjson2/wiki/Security-Advisory:-Remote-Code-Execution-in-fastjson-1.2.68%E2%80%931.2.83)；保持 1.x API 兼容，不用跨代兼容包替代 |
| Guava | 32.1.3-jre → 33.7.2-jre | [原生反序列化资源消耗公告](https://github.com/google/guava/security/advisories/GHSA-xxph-c9ww-hj94)；S3 客户端上传、复制与读取检查 |
| Protobuf Java / util | 3.20.1 → 3.25.5 | [解析资源消耗公告](https://github.com/advisories/GHSA-735f-pc8j-v9w8)；两包对齐，保留 3.x |
| Commons BeanUtils | 1.9.4 → 1.11.0 | [属性访问公告](https://github.com/advisories/GHSA-wxr5-93ph-8wr9)；维持 1.x API |
| Commons Compress | 1.24.0 → 1.26.0 | [压缩流公告](https://github.com/advisories/GHSA-4g9r-vxhx-9pgx)；对象客户端实际读写回归 |
| Commons Lang3 | 3.17.0 → 3.18.0 | [递归资源消耗公告](https://github.com/advisories/GHSA-j288-q9x7-2f5v)；通用运行回归 |

依赖覆盖写在 `server/pom.xml` 的属性和 dependencyManagement 中。后续移除覆盖前应确认父 BOM 已覆盖对应修复，重新运行依赖解析与检查。基础设施镜像及 OS 包不属于以上 Maven/npm 结果。

## 仍需跟踪的候选

- **Undertow GET multipart，GHSA-3x3v-w654-m28m / CVE-2026-3260**：查询记录没有给出修复版本，2.3.25 仍被命中。新增最高优先级 Servlet Filter，在 MVC 解析之前拒绝 GET/HEAD multipart（415）；真实 HTTP 隔离检查验证该入口及正常上传。此措施只针对已知入口，不能据此宣称 Undertow 没有其他风险。公开前继续追踪[公告](https://github.com/advisories/GHSA-3x3v-w654-m28m)。
- **RocketMQ 日志包内嵌 Logback 1.3.5**：`rocketmq-logback-classic:1.0.1` 含重定位后的 `org.apache.rocketmq.logging.ch.qos.logback` 类。普通 Logback 版本覆盖不能替换它。记录的候选为 GHSA-vmq6-5m68-f53m、GHSA-25qh-j22f-pwp8、GHSA-6v67-2wr5-gvf4、GHSA-jhq6-gfmj-v8fx、GHSA-p47f-322f-whfh、GHSA-pr98-23f8-jwxv、GHSA-qqpg-mvqg-649v。尚未完成完整调用图证明；未发现当前业务 API 允许用户写入其日志配置。公开前评估供应商修复、替换日志实现或可验证的裁剪，不标记为“已修复”。
- **MyBatis 内嵌 OGNL 3.4.2，GHSA-crwc-vw2r-qr6m**：类已重定位至 `org.apache.ibatis.ognl`，添加外部 `ognl` 版本覆盖不起作用。本项目使用仓库内 SQL/Mapper 表达式，未提供用户提交 OGNL 表达式的接口；仍应跟踪 [OGNL 公告及其影响条件](https://github.com/orphan-oss/ognl/security/advisories/GHSA-crwc-vw2r-qr6m)。本轮未为消除扫描数字而升级不兼容的 MyBatis 大版本。

## 检查结果的边界

本机 npm 全量 audit（包含开发依赖）及 production audit 均为 0 条公告。打包 JAR 的嵌套 Maven 元数据共识别 131 个唯一坐标/版本，升级后 OSV 候选集中在上述 4 个坐标/版本（Logback 两项、Undertow、OGNL）；这是包含重定位元数据的检查，不是完整 SBOM，也不包含所有可能没有 Maven 元数据的内容。

解析清单见 [Maven 运行依赖](maven-runtime-dependencies.json)和 [npm 安装清单](npm-dependencies.json)。原始检查保存在本机忽略目录；不将私密配置和供应商凭据放入审计报告。自动更新只提交待评审 PR，不能代替上述兼容验证与风险判断。
