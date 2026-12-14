<p align="center">
  <img src="web/src/assets/brand/gravbit-mark.svg" width="76" alt="">
</p>

<h1 align="center">Gravbit</h1>

<p align="center">网页和安卓 AI 对话。打开网页即可试聊，也可以用自己的 API Key。</p>

<p align="center">
  <a href="https://chatbot.funthrive.cn/?utm_source=github"><strong>网页试聊</strong></a> ·
  <a href="https://chatbot.funthrive.cn/dl/gravbit?utm_source=github"><strong>安卓下载</strong></a>
  <br><sub>Android 7.0 及以上</sub>
</p>

> 官网 APK 与 GitHub 源码是不同的更新渠道，版本可能不同。官网 APK 的实际版本以安装后显示的版本为准；从本仓库构建的 Android 版本以 [app/build.gradle.kts](app/build.gradle.kts) 为准。

## 自带 API Key

1. 在 [DeepSeek 开放平台](https://platform.deepseek.com/api_keys) 创建 API Key。
2. **网页**点输入框下方的「自带 API Key」，再点「进入」。**安卓**点登录页底部的「自带 Key」。
3. 粘贴 Key，点「进入」，即可发送消息。网页提示清理本地会话时，可先导出备份。

无需注册 Gravbit。Key 和会话保存在本地，模型用量由你的 API 账户结算。

## 界面预览

| 网页试聊 | 安卓会话（模拟器） |
| --- | --- |
| <img src="docs/images/web-chat.png" width="520" alt="网页试聊的提问和回答"> | <img src="docs/images/android-chat.png" width="220" alt="安卓会话中显示公式和表格"> |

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

本地 Key 设置入口为 [`http://127.0.0.1:8090/byok/app`](http://127.0.0.1:8090/byok/app)。保持 `pnpm dev` 运行，在浏览器打开该地址；看到自带 Key 的设置界面，就完成了不需要账号或 API Key 的页面冒烟检查。此检查不验证模型回复、登录、同步或计费；后几项依赖平台服务。

生产构建输出在 `web/dist/`。独立页面模板位于 [web/public-pages/](web/public-pages/)；`pnpm test` 检查这些模板，不替代浏览器冒烟检查。

</details>

Gravbit 源码遵循 [Apache License 2.0](LICENSE)。网页使用的上游 chat-demo 保留 [MIT 许可](web/LICENSE)。第三方声明见 [NOTICE](NOTICE)。

## 技术交流

在 QQ 搜索群号 `1137163217` 加入 Gravbit 技术交流群。也可以在 GitHub 提交[问题反馈](https://github.com/funthrive/gravbit/issues/new)。

提交问题时，请注明是网页还是安卓、浏览器或 Android 版本、可复现的步骤，以及预期与实际结果。公开 Issue 只贴脱敏后的最小示例；不要上传 API Key、Cookie、登录凭据、私密对话或带个人信息的截图。

提交代码改动前，按上面的命令跑一次对应端的构建和测试，并在 Pull Request 里写明验证了哪些步骤。
