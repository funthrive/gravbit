<p align="center">
  <img src="web/src/assets/brand/gravbit-mark.svg" width="76" alt="">
</p>

<h1 align="center">Gravbit</h1>

<p align="center">网页和安卓 AI 对话。打开网页即可试聊，也可以用自己的 API Key。</p>

<p align="center">
  <a href="https://chatbot.funthrive.cn/?utm_source=github"><strong>网页试聊</strong></a> ·
  <a href="https://chatbot.funthrive.cn/dl/gravbit?utm_source=github"><strong>安卓下载</strong></a> ·
  <a href="https://github.com/funthrive/gravbit/issues/new">问题反馈</a>
  <br><sub>Android 7.0 及以上</sub>
</p>

## 使用方式

- **网页试聊**　免登录发送第一条消息。注册后可以跨端同步会话和按用量付费。
- **自带 API Key**　在网页或安卓选择「自带 Key」，填入自己的 DeepSeek API Key。聊天请求由设备直连 API，Key 和会话保存在本地，调用费用由 API 账户结算。
- **聊完可以继续用**　导入历史对话，阅读 Markdown、公式、表格和代码，或选几组问答导出图片。

## 源码

| 目录 | 内容 |
| --- | --- |
| [app/](app/) | 日常发布的原生安卓客户端，使用 Kotlin 和 Jetpack Compose |
| [web/](web/) | React 网页客户端及访客、登录、注册、找回、分享、下载和协议页面模板 |

账号、同步、试用和计费由平台服务提供。登录等页面模板由服务端传入展示数据。自带 Key 模式的对话直接使用模型服务商的 API。

<details>
<summary>本地构建</summary>

**Android** 需要 JDK 17 和 Android SDK 35。用 Android Studio 打开仓库，或运行以下命令。Windows 使用 `gradlew.bat`。

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

调试包位于 `app/build/outputs/apk/debug/app-debug.apk`。如果设备上装有官方包，请在模拟器或另一台设备安装调试包，避免签名冲突影响现有会话数据。

运行 `./gradlew :app:assembleRelease` 可构建启用 R8 的未签名发布包。

**Web** 需要 Node.js 24 和 pnpm 11。

```sh
cd web
pnpm install --frozen-lockfile
pnpm dev
pnpm test
pnpm type
pnpm build
```

本地 Key 设置入口为 `http://127.0.0.1:8090/byok/app`。生产构建输出在 `web/dist/`。独立页面模板位于 [web/public-pages/](web/public-pages/)。

</details>

Gravbit 源码遵循 [Apache License 2.0](LICENSE)。网页使用的上游 chat-demo 保留 [MIT 许可](web/LICENSE)。第三方声明见 [NOTICE](NOTICE)。
