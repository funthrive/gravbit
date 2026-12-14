<p align="center">
  <img src="docs/gravbit-hero.svg" width="960" alt="Gravbit · Web、Android、BYOK。右侧为界面示意图，并非实机截图。">
</p>

<h1 align="center">自带密钥的 AI 对话</h1>

<p align="center">
  <a href="https://chatbot.funthrive.cn/?utm_source=github"><strong>打开网页</strong></a> ·
  <a href="https://chatbot.funthrive.cn/dl/gravbit?utm_source=github"><strong>下载 Android 版</strong></a> ·
  <a href="docs/BUILD.md"><strong>本地构建</strong></a>
</p>

## 开始对话

- **先试聊**：打开网页，直接使用试聊入口。
- **用自己的 DeepSeek API Key**：网页点「自带 API Key」；Android 在登录页底部点「自带 Key」。
- **在手机上使用**：下载安装 Android 版，支持 Android 7.0 及以上。

自带密钥（BYOK）不需要注册 Gravbit。到 [DeepSeek 开放平台](https://platform.deepseek.com/api_keys) 创建 API Key，填入后即可对话。密钥和会话保存在本地，请求直接发送给模型服务商，费用由你的 API 账户结算。清除应用数据或浏览器站点数据前，记得先导出会话。

## 下载与源码版本

想在 Android 上只用自己的 Key、不要官网账号？查看 [Android 1.2.16 BYOK 源码预览](https://github.com/funthrive/gravbit/blob/byok/android-1.2.16/ANDROID-BYOK.md)。它可与官网 APK 共存，不是官网安装包或更新。

[官方下载页](https://chatbot.funthrive.cn/dl/gravbit)显示当前 Android 安装包的版本。GitHub 的默认分支是公开源码，不保证与官网下载的 APK 对应；也不要把本地调试包当作官方更新包。想了解该选哪个版本，见[安装与构建说明](docs/BUILD.md)。

## 看源码

- [Android 客户端](app/)：Kotlin 和 Jetpack Compose。
- [网页客户端](web/)：React；[独立页面模板](web/public-pages/)也在仓库里。
- [脱敏源码快照](https://github.com/funthrive/gravbit/tree/oss/sanitized-source)：不连正式服务，适合本地查看。正式账号、同步、试用和计费依赖托管服务，不在快照里。

## 反馈与许可

找到可复现的问题？欢迎[填写问题反馈](https://github.com/funthrive/gravbit/issues/new?template=bug_report.yml)。请使用脱敏示例，不要提交 API Key、Cookie 或私人对话。

源码采用 [Apache-2.0](LICENSE)。网页使用的上游 chat-demo 保留 [MIT 许可](web/LICENSE)；其他归属见 [NOTICE](NOTICE)。
