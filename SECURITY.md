# 安全报告

## 当前状态

VideoDesk 当前为开源开发预览版，尚未提供稳定版本的安全支持周期或响应 SLA。当前不承诺适用于公网不可信用户、多租户或生产敏感数据。

## 报告方式

请勿在公开 Issue、PR 或讨论中张贴漏洞利用细节、密钥、Cookie、私人视频或用户数据。

请通过 GitHub 仓库的 **Private Vulnerability Reporting（私密漏洞报告）** 提交安全问题。如果该入口暂不可用，请先通过维护者提供的公开联系途径请求建立私密沟通渠道，切勿在公开页面附带敏感细节。

报告请包含受影响提交/版本、运行方式、影响范围、最小复现、期望与实际结果。若发现凭据，只报告文件和提交位置，不复制其值，也不尝试验证权限。

## 使用边界

- 本地 `.env`、运行日志、数据卷、下载 Cookie 和模型权重不提交到仓库。
- 使用自己的凭据与获授权资料；模型接口可能向第三方传送原文或图片。
- 在线视频下载需要额外网络出口隔离；首次 URL 校验不能覆盖外部工具的全部后续请求。
- 定期备份数据库和对象存储，并验证恢复；AI 输出须人工核验。

GitHub 配置参考：[私密漏洞报告](https://docs.github.com/en/code-security/how-tos/report-and-fix-vulnerabilities/configure-vulnerability-reporting/configure-for-a-repository)。
