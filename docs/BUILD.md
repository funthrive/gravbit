# 构建 Gravbit

[English](BUILD.en.md) · [返回首页](../README.md)

## 独立网页

已经下载 [Gravbit-Web.zip](https://github.com/funthrive/gravbit/releases/latest/download/Gravbit-Web.zip) 时，解压后在目录中运行 `node scripts/serve.mjs`，打开 [http://127.0.0.1:8090/](http://127.0.0.1:8090/)。不需要安装项目依赖。

从源码构建时使用 Node.js 24 和 `web/package.json` 指定的 pnpm 版本。已安装对应版本时可直接使用 `pnpm`。

```sh
cd web
corepack pnpm install --frozen-lockfile
corepack pnpm build
corepack pnpm start
```

静态部署时将 `web/dist-self-hosted/` 的内容发布到独立 HTTPS 站点根目录，保留原有文件结构。首次加载完成后可离线阅读历史。更换域名、端口或浏览器前请先导出 ZIP，浏览器会分别保存每个站点的本地数据。

`pnpm build:service` 用同一份前端源码生成 `web/dist/`，供已部署兼容账户服务的站点使用。公开仓库不含服务端和管理后台。

## Android BYOK

使用 JDK 17、Android SDK 35 和仓库内的 Gradle Wrapper。在仓库根目录运行以下命令。Windows 将 `./gradlew` 换成 `.\gradlew.bat`。

```sh
./gradlew :byok:assembleDebug
./gradlew :byok:testDebugUnitTest
```

调试包位于 `android-byok/app/build/outputs/apk/debug/`。发布构建使用 `:byok:assembleRelease` 和自己的签名。GitHub 独立版使用包名 `cn.funthrive.gravbit.byok`。其他签名不能覆盖原安装，切换前请先导出对话。

`android-shared/src` 同时供服务版和 BYOK 使用。导航、会话、输入框、设置、导入与分享都在这里维护。`android-byok/app` 负责启动、密钥模式和直连模型的适配。

## 校验

网页可执行 `corepack pnpm type` 与 `corepack pnpm test`。完成独立网页构建后，如已安装 Python Playwright 和 Chromium，可在 `web/` 运行 `python tests/standalone-smoke.py` 验证离线导入与导出。

GitHub 发布页附有 SHA-256 清单。Android BYOK 的签名证书 SHA-256 为 `08a80eb96804c744c07c77559d16bfebddb775df7e46106daae14956f2bf2d39`。


### 语音与照片验证

通话使用 DeepSeek [语音识别](https://api-docs.deepseek.com/zh-cn/guides/asr/)和[语音合成](https://api-docs.deepseek.com/zh-cn/guides/tts/)接口。账户服务需支持这两个工具和 PCM 流式音频。断句在本地处理。[Android 依赖说明](../android-shared/libs/README.md)。

在 `web/` 目录用 `python tests/voice-smoke.py path/to/speech.wav` 运行语音测试，输入为 16 kHz、单声道、16 位人声样本。测试使用虚拟麦克风和模拟接口。`python tests/photo-smoke.py` 核对八种 EXIF 方向，额外需要 Pillow。两项测试均需 Python Playwright 和 Chromium。
