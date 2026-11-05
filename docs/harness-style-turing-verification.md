# Harness材质与Turing接入核对

日期：2026-11-03。基线：9ed159c。

## 界面范围

参考用户指定的[DeepSeek Harness](https://www.deepseek.com/harness/)实际页面：轻字重、留白、中性深灰、细边框及圆角控件。独立编写CSS，未复制站点品牌、文案、图片或脚本。保留本站导航、上传入口、资料分类、视频封面、显示名称及独立工作区，不增加营销说明。没有增加前端依赖。

本轮只更新最终材质层tech.css：标题字重400，白色及中性灰文字；卡片采用22%–36%左右不透明度的深灰底，控件与边框中性化；桌面上传面板圆角24px。保留既有Canvas动效，首页降低到46%层不透明度、其他页面22%，降低饱和度，保持原有隐藏页面停帧、30fps上限及减少动态效果设置。首页彩色短光条继续移除。

## 实际API通道

用户调用Turing平台，非直接向DeepSeek官网发请求。现有本地配置模型为deepseek-flash，Base URL为https://live-turing.cn.llm.tcljd.com/api/v1，密钥只在忽略的.env内，本轮未更改配置或发起新的付费模型请求。

按[Turing API参考](https://live-turing-docs.cn.llm.tcljd.com/api/turing-aigc-platform-api/)及[模型目录](https://live-turing-docs.cn.llm.tcljd.com/panel/chat_completions/)接入：Bearer平台密钥，POST /chat/completions；不要重复拼接/api/v1。

按[Turing多模态输入](https://live-turing-docs.cn.llm.tcljd.com/api-guides/capabilities/multimodal-input/#image-input)核实：

- 平台deepseek-flash原生支持图片，消息content包含text和image_url块；图片优先data:image/png;base64或data:image/jpeg;base64，避免上游无法获取本地/私有地址。按实际帧文件设置MIME。
- 文档所写“DeepSeek官方直连”是平台上游路由说明，不代表用户绕过Turing调用官网。
- deepseek-v4.1-flash及deepseek-v4-flash-vision-exp旧ID已下线，不切换到这些旧别名。
- detail的low/high/auto成本表标注为OpenAI系，不当成DeepSeek计费或分辨率保证；Gemini及Qwen的视频输入示例也不当成DeepSeek直接接收完整MP4的证据。

按[Turing思考参数](https://live-turing-docs.cn.llm.tcljd.com/api-guides/capabilities/thinking/#deepseek)核实：V4默认开启思考，可用thinking.type=disabled关闭；开启时reasoning_effort为high或max。既有视觉探针的关闭思考参数与此约定一致。此处是探针参数核对，没有调整业务分析的推理策略。

## 验收边界

平台文档支持图片输入，与项目实际传图片、上游请求成功是不同结论。既有小图探针遇到SSE内503服务繁忙，尚未得到通过的视觉答案；本轮没有再次重试，也没有把文本分析功能标成已完成原生视觉链路。后续仍需完成Java传图、真实帧与时间绑定、预算与失败降级，再验收真实画面问答。

前端生产构建通过。实际浏览器检查首页、工作区目录与项目19的独立证据页；首页文字为rgb(245,245,245)，标题字重400，装饰短光条的伪元素content为none。首页分类切到工作区、再切回视频资料库，搜索框正确显示；1191×764原评论视口下工具栏位于右侧，未遮挡分类标签。390×844窄屏上传区上下排列、证据页单列，无横向溢出；检查后恢复默认视口。浏览器未捕获到console error。未修改用户视频、证据、报告或数据库。

截图保存于本地outputs中的harness-home.png、harness-workspaces.png、harness-evidence.png和harness-mobile.png；参考站截图仅留在忽略的.local/design-reference目录，不打包进站点、不重复传递参考图。
