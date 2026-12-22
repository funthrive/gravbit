<p align="center"><img src="docs/images/gravbit-mark.svg" width="72" alt=""></p>

<h1 align="center">Gravbit</h1>

<p align="center">用网页和 Android 聊天。登录后可以同步会话，也可以使用自己的 API Key。</p>

<p align="center">
  <a href="https://chatbot.funthrive.cn/">打开网页版</a> ·
  <a href="https://chatbot.funthrive.cn/dl/gravbit">下载 Android 服务版</a> ·
  <a href="docs/BUILD.md">部署与构建</a> ·
  <a href="README.en.md">English</a>
</p>

## 选择使用方式

| 我想 | 从这里开始 |
| --- | --- |
| 在手机和电脑上同步对话 | 使用[网页版](https://chatbot.funthrive.cn/)或 [Android 服务版](https://chatbot.funthrive.cn/dl/gravbit) |
| 直接使用自己的 API Key | [下载 Android 独立版](https://github.com/funthrive/gravbit/releases/latest/download/Gravbit-BYOK.apk) · [下载独立网页包](https://github.com/funthrive/gravbit/releases/latest/download/Gravbit-Web.zip) |
| 只想查看备份 | 打开独立版，选择「免密钥查看或导入历史」，在设置中导入 ZIP |

## 连续语音

输入框为空时点波形按钮，选择「开始通话」。说完会自动发送，朗读结束后继续听。点「打断」可立即接话。切到后台会停止收音。语音服务按用量计费。

## 自带 API Key

1. 打开 Android 独立版。使用网页包时，解压后运行 `node scripts/serve.mjs`，打开 [本机页面](http://127.0.0.1:8090/)。
2. 输入自己的 DeepSeek API Key，进入对话。模型请求直达服务商，费用由其结算。
3. 会话保存在当前设备或浏览器。更换设备或清除数据前，请先导出历史。

两款 Android 应用可同时安装，数据各自独立。它们共用同一套会话界面，包括侧栏、输入框、流式回答、公式排版和图片分享。

<details>
<summary>查看 Android 和网页截图</summary>

| Android | 网页 |
| --- | --- |
| <img src="docs/images/android-chat.png" width="250" alt="Android 对话"> | <img src="docs/images/web-chat.png" width="620" alt="网页对话"> |

</details>

## 源码

[网页前端](web) · [Android 共用界面](android-shared/src/main/java/cn/funthrive/gravbit/ui) · [BYOK 模块](android-byok/app)

本仓库公开网页前端和 Android BYOK 客户端。账户服务、管理后台及 Android 账户版的专用代码由线上项目维护。

[版本与校验文件](https://github.com/funthrive/gravbit/releases) · [问题反馈](https://github.com/funthrive/gravbit/issues) · [Apache-2.0](LICENSE) · [网页许可](web/LICENSE) · [第三方声明](NOTICE)
