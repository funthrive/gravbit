<p align="center">
  <img src="docs/gravbit-hero.svg" width="960" alt="Gravbit · Web、Android、BYOK。右侧为界面示意图，并非实机截图。">
</p>

<h1 align="center">Gravbit · 自带密钥的 AI 对话</h1>

<p align="center">
  <a href="https://chatbot.funthrive.cn/?utm_source=github"><strong>打开网页</strong></a> ·
  <a href="https://chatbot.funthrive.cn/dl/gravbit?utm_source=github"><strong>下载 Android 版</strong></a> ·
  <a href="docs/BUILD.md"><strong>自己搭建</strong></a>
</p>

## 选一个入口

- **先试聊**：打开[网页版](https://chatbot.funthrive.cn/?utm_source=github)，直接输入问题。
- **有自己的 DeepSeek API Key**：网页点「自带 API Key」，或在官网 Android 版登录页底部点「自带 Key」。两种方式都不用注册 Gravbit。
- **想自己部署**：[用自己的域名搭建 Web](docs/BUILD.md#自托管-web) 或 [构建打开即填 Key 的 Android 版](docs/BUILD.md#独立-android-预览)。只检查界面时不用填 Key。

自带密钥（BYOK）模式下，对话请求直接发送到模型服务商，费用由你的 [DeepSeek 账户](https://platform.deepseek.com/api_keys)结算。密钥和会话保存在当前浏览器或应用中。**从网页账号模式切到 BYOK 前，请先导出需要保留的会话**，确认切换会清空原模式的本地数据。

## 下载与源码怎么选

| 想做什么 | 该用哪个版本 |
| --- | --- |
| 日常安装或更新 Android 应用 | [官网下载页](https://chatbot.funthrive.cn/dl/gravbit)上的签名 APK，支持 Android 7.0 及以上。当前版本以下载页为准。 |
| 修改默认分支的 Android 客户端 | [main · 1.2.7，versionCode 3](app/build.gradle.kts)。调试包和官网版包名相同，不要覆盖安装。 |
| 与官网版并排安装，单独使用自己的 Key | [byok/android-1.2.16](https://github.com/funthrive/gravbit/blob/byok/android-1.2.16/ANDROID-BYOK.md) · `1.2.16-byok` 源码预览，包名不同，需要自行构建。 |
| 自托管 Web 的自带 Key 入口 | [oss/sanitized-source](https://github.com/funthrive/gravbit/tree/oss/sanitized-source) · 脱敏源码快照，不含官网账号、试聊、同步或计费服务。 |

官网安装包不是由 GitHub Releases 分发的。**相近的版本号不代表同一个安装包**，也不保证官网和源码功能完全相同。

## 源码、反馈与许可

[Android 客户端](app/) · [React 网页客户端](web/) · [独立页面模板](web/public-pages/) · [构建与验证](docs/BUILD.md)

[反馈问题](https://github.com/funthrive/gravbit/issues/new?template=bug_report.yml)时，请注明入口、分支或安装包版本和复现步骤，不要附 API Key、Cookie 或私人对话。

源码采用 [Apache-2.0](LICENSE)。网页使用的上游 chat-demo 保留 [MIT 许可](web/LICENSE)；其他归属见 [NOTICE](NOTICE)。

**English:** Use your own DeepSeek key without a Gravbit account. [Choose a build or host the web client →](docs/BUILD.md#english-quick-start)
