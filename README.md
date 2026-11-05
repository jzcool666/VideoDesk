<div align="center">

# VideoDesk

### 视频智能分析与研究工作台

把视频变成可阅读的资料、可追溯的证据、可核验的报告。

面向课程调研、用户访谈和案例研究的视频阅读与研究工作台。

[开始使用](docs/getting-started.md) · [架构设计](docs/architecture.md) · [演示流程](docs/demo.md) · [命名迁移](docs/identity-migration.md) · [参与贡献](CONTRIBUTING.md)

**Java 21 · Spring Boot · Vue 3 · 自托管**

</div>

> **开发预览**：仓库目前保持私有，整体开源许可尚未确定。当前适用于个人、小规模研究；功能和部署说明持续整理中。

![VideoDesk 图文阅读：原文、句级时间和来源提问](docs/images/videodesk-reading.png)

*当前界面使用自制中文演示资料及隔离接口呈现；截图不代表真实模型验收。示例文字、研究问题及报告均由本项目编写。*

## 从视频到研究成果

**阅读资料 → 对照来源提问 → 采纳证据 → 生成草稿 → 人工核验 → 导出报告**

视频摘要之后，研究工作仍需回答：这句话来自哪里？能否回看原片段？资料更新后，历史报告还能核验吗？VideoDesk 将来源、证据和报告版本保留下来，让 AI 生成的内容可以继续检查和修订。

| 你想做什么 | VideoDesk 提供什么 |
| --- | --- |
| 更快读懂视频 | 按时间组织原文、OCR 与画面，生成主题目录并回看来源 |
| 围绕来源提问 | 对选段原文或单张画面提问，保留问答来源与历史 |
| 整理多份访谈 | 将视频归入项目，在 1–5 份资料中统一检索 |
| 积累研究证据 | 采纳原文、记录批注与标签，确认和更新证据版本 |
| 形成可交付报告 | 使用已确认的证据生成草稿，追加修订，导出指定版本的 Markdown / HTML |
| 管理解析与索引 | 查看索引身份和状态，显式重建索引或重新解析资料；费用操作需要用户主动触发 |

<details>
<summary>了解当前能力边界</summary>

- AI 回答、转写与 OCR 都可能出错；存在引用不代表结论已经得到证明。
- 画面问答目前针对单张图片，视觉解释与逐字引文分开；不表示具备全视频视觉理解。
- 时间精度取决于来源资料。新抽帧记录真实时间，旧解析可能只定位到所属片段。
- 项目搜索目前为 1–5 份视频；报告每次选择 1–20 张已确认卡片。
- 当前面向单机个人使用，尚无生产流量或多实例性能验证。报告确认是当前账户的核验标记。
- 支持版本化字幕与阅读建议；来源发生变化后需重新加载，不能将旧结果套用到新资料。

</details>

## 快速开始

只体验内置 Video Agent 示例界面，需要 Node.js 22+：

```bash
git clone https://github.com/jzcool666/VideoDesk.git
cd VideoDesk/client
npm ci
npm run dev
```

打开 `http://localhost:5173/?demo`。该示例不需要后端或模型，**不包含完整阅读、研究项目和报告持久化流程**。

完整使用需要 Java 21、MySQL、Redis、对象存储、RocketMQ、视频处理工具以及文本/Embedding/ASR 配置；现有编排还包含 Qdrant。模型接口可能产生费用。

请先阅读[安装与配置](docs/getting-started.md)。当前 Compose 主要编排基础设施，不是已经验证的完整一键部署包。

## 设计原则

<details>
<summary>证据工作区与报告交付</summary>

![证据工作区](docs/images/videodesk-evidence.png)

![报告交付](docs/images/videodesk-report.png)

</details>

- **来源可核对**：原文、时间范围和资料归属由服务端核验。
- **历史可追溯**：生成报告时冻结证据，后续编辑不会重写旧报告输入。
- **修订不覆盖**：人工编辑追加版本，过期页面保存时提示冲突。
- **失败可辨认**：任务显示状态与失败原因，搜索说明降级；恢复语义因任务类型而异。

详细机制与取舍见[架构文档](docs/architecture.md)，测试和历史真实链路验收见[验证记录](docs/verification.md)。通过单元测试不等于完成生产验收。

## 项目导航

| 内容 | 入口 |
| --- | --- |
| Vue 工作台 | [client/](client/) |
| Spring Boot API 与任务 | [server/](server/) |
| 浏览器扩展 | [extension/](extension/) |
| 运行与验证脚本 | [scripts/](scripts/) |
| 使用、设计和验证文档 | [docs/](docs/) |
| 项目身份与兼容迁移 | [审查结果](docs/identity-audit.md) · [升级方案](docs/identity-migration.md) |
| 当前架构与整合验证 | [业务边界](docs/architecture.md) · [整合验收](docs/architecture-refactor-verification.md) · [依赖风险](docs/dependency-review.md) |
| 贡献方式与问题反馈 | [CONTRIBUTING.md](CONTRIBUTING.md) |
| 安全报告方式 | [SECURITY.md](SECURITY.md) |
| 计划与变更 | [ROADMAP.md](ROADMAP.md) · [CHANGELOG.md](CHANGELOG.md) |

## 仓库与许可

项目仓库：[jzcool666/VideoDesk](https://github.com/jzcool666/VideoDesk)。

[![CI](https://github.com/jzcool666/VideoDesk/actions/workflows/ci.yml/badge.svg)](https://github.com/jzcool666/VideoDesk/actions/workflows/ci.yml)

VideoDesk 以本地项目文件为迁移基线，使用独立 Git 历史。项目整体保持私有，维护者自有新增代码不授予通用开源许可，见 [LICENSE](LICENSE)。实际依赖适用各自授权，见 [第三方通知](THIRD_PARTY_NOTICES.md)。

维护者：[jzcool666](https://github.com/jzcool666)。
