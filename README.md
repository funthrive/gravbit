[中文](README.md) | [English](README.en.md)

<p align="center">
  <img src="docs/gravbit-hero.svg" width="960" alt="Gravbit · Web、Android、BYOK。右侧是界面示意，不是实机截图。">
</p>

<h1 align="center">Gravbit · 自带密钥的 AI 对话</h1>

<p align="center">
  <a href="https://chatbot.funthrive.cn/"><strong>打开官网</strong></a> ·
  <a href="https://chatbot.funthrive.cn/byok/app"><strong>网页自带密钥</strong></a> ·
  <a href="https://github.com/funthrive/gravbit/releases/download/byok-v1.3.0/Gravbit-BYOK.apk"><strong>下载独立 BYOK 版</strong></a> ·
  <a href="https://chatbot.funthrive.cn/dl/gravbit"><strong>下载 Android 版</strong></a> ·
  <a href="docs/BUILD.md#自托管-web"><strong>自托管 Web</strong></a>
</p>

## 选一个入口

| 想做什么 | 入口 |
| --- | --- |
| 直接用官网 | [Gravbit 官网](https://chatbot.funthrive.cn/)。首页会显示可用的试聊或账号入口；这套托管服务不是开源 Web 的一部分。 |
| 用自己的 DeepSeek API 密钥 | 打开[网页自带密钥](https://chatbot.funthrive.cn/byok/app)，或在官网 Android 版登录页点「自带 Key」。不用注册 Gravbit。 |
| 在自己的域名部署 | 从 GitHub 的 [main](web/) 构建[独立 BYOK 网页](docs/BUILD.md#自托管-web)。它保留流式对话和本地会话，不需要 Gravbit 的服务器。 |
| 安装或更新正式 Android 应用 | 使用[官网下载页](https://chatbot.funthrive.cn/dl/gravbit)的签名 APK，支持 Android 7.0 及以上。当前版本以下载页为准。 |

## 密钥、语言和会话

- **自带密钥（BYOK）**：密钥保存在当前浏览器或应用中，用于直接向 DeepSeek 发送请求。Gravbit 不接收 BYOK 密钥。模型费用由你的 [DeepSeek 账户](https://platform.deepseek.com/api_keys)结算。只检查网页界面，不需要密钥，也不会发出模型请求。
- **网页语言**：首次使用时跟随浏览器首选语言；中文使用简体中文，其他语言使用英文。可以在密钥页或设置中切换，并可恢复为「跟随系统」。语言选择在当前浏览器记住，不改变对话内容或答复语言。
- **保留数据**：清理浏览器数据或切换官网模式前，先导出要保留的会话。网页 ZIP 含会话及存有本地原件的图片，不含草稿、设置或非图片附件原件。更换浏览器、应用或域名不会自动迁移数据。

## Android 安装包与源码

| 版本 | 与官网版的关系 |
| --- | --- |
| [官网签名 APK](https://chatbot.funthrive.cn/dl/gravbit) | 正式安装与更新，网页和 Android 独立发行。 |
| [main 的 Android 源码](app/build.gradle.kts) · 1.2.7（versionCode 3） | 调试包与官网版包名相同、签名不同，请分别在测试设备验证，不要覆盖安装。 |
| [下载独立 BYOK 版](https://github.com/funthrive/gravbit/releases/download/byok-v1.3.0/Gravbit-BYOK.apk) · [1.3.0 source](https://github.com/funthrive/gravbit/tree/byok-v1.3.0) | 直接使用自己的 DeepSeek API Key，可与官网版并装，会话分别保存在本机。 |

官网安装包不由 GitHub Releases 分发。相近的版本号不意味着同一个安装包，也不保证官网和开源版本的功能完全相同。

## 源码、反馈与许可

[构建指南](docs/BUILD.md) · [Web 客户端](web/) · [Android 客户端](app/) · [独立页面模板](web/public-pages/) · [历史脱敏快照](https://github.com/funthrive/gravbit/tree/oss/sanitized-source)

[反馈问题](https://github.com/funthrive/gravbit/issues/new?template=bug_report.yml)时，请注明网页入口或分支、安装包版本和复现步骤。不要附 API 密钥、Cookie、账户资料或私人会话。

源码采用 [Apache-2.0](LICENSE)。网页使用的上游 chat-demo 保留 [MIT 许可](web/LICENSE)；其他归属见 [NOTICE](NOTICE)。
