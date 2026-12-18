[中文](BUILD.md) | [English](BUILD.en.md) · [返回项目首页](../README.md)

# 本地构建 Gravbit

[自托管 Web](#自托管-web) · [独立 Android 预览](#独立-android-预览) · [默认 Android 源码](#默认-android-源码)

只想安装应用？请用[官网下载页](https://chatbot.funthrive.cn/dl/gravbit)。源码用来构建自己的版本，不是官网 APK 的更新包。

## 自托管 Web

从默认分支构建**独立自带密钥版本**。准备 Git、Node.js 24 和 pnpm 12.21.0（已固定在 web/package.json）。请在 web/ 目录运行命令。使用 Corepack 时，把 pnpm 写成 corepack pnpm 即可按固定版本执行。

```sh
git clone --single-branch --branch main https://github.com/funthrive/gravbit.git gravbit-web
cd gravbit-web/web
pnpm install --frozen-lockfile
pnpm test
pnpm type
pnpm build:self-hosted
pnpm dev:self-hosted
```

开发服务器运行时，打开 [http://127.0.0.1:8090/](http://127.0.0.1:8090/)。在干净的浏览器会话中，首页和 [直接进入密钥页](http://127.0.0.1:8090/byok/app)都应显示空的密钥框，并可切换中文、English 和跟随系统。按 Ctrl+C 停止开发服务器。不用输入 Key 便可完成这项核验；测试不会发送付费模型请求。

### 部署到自己的域名

将 `web/dist-self-hosted/` **里面的文件**放到独立 HTTPS 域名的静态文件根目录。不要上传整个仓库、写入密钥，或将开发服务器暴露在公网。图标与脚本从域名根目录解析，不能只把发布文件放进 `/byok/app` 子目录。

为 / 和 `/byok/app` 返回 `/index.html`，直接进入 `/byok/app` 时**保留地址栏的路径**。其余资源依路径提供。示例放在已配置 HTTPS 的 Nginx server 块中（目录自行替换）：

```nginx
root /srv/gravbit/dist-self-hosted;
location = / { try_files /index.html =404; }
location = /byok/app { try_files /index.html =404; }
location / { try_files $uri =404; }
```

用新浏览器会话从域名首页进入，再直接访问和刷新 `/byok/app`。若刷新后出现 404，检查路径映射；若界面空白，确认 `/static/` 返回真正的脚本和样式，而不是 HTML。

**离线重开有前提。** 安装 PWA 不会预缓存网页入口。首次联网打开后，待页面加载完成，再联网重新打开或刷新你实际使用的网址（首页和 `/byok/app` 分别缓存）。建议断网后在新标签复验同一个地址；若无法打开，先恢复网络并重新访问。缓存仅能帮助打开已缓存的界面，不能离线请求模型，也不保证未曾加载的功能可用。

独立安装包含浏览器内的流式对话、密钥设置和本地会话。它**不包含**官网的试聊、账号、云同步、计费、APK 更新通道。发出对话需访问 DeepSeek API，并由你的 DeepSeek 账户结算模型费用。自托管 Web 不会绕过服务商的网络或账户条件。

更新前先导出重要会话，保持域名不变。在无本地改动的仓库执行 `git pull --ff-only`，重复安装、测试和构建，更新静态文件并复查首页与刷新。换域名不会自动带走原地址下的密钥或会话。保留一个上一版本目录以便回退，不要把导出的历史 zip 放到公开根目录。

默认 `pnpm build` 生成的是 `web/dist/`，保留官网网关入口，适合开发托管 UI，并不是独立发布命令。[历史脱敏快照](https://github.com/funthrive/gravbit/tree/oss/sanitized-source)仅用于查阅旧版本。

## 独立 Android 预览

适合只用自己的 DeepSeek 密钥、且想把测试包与官网版分开的人。准备 JDK 17、Android SDK Platform 35 和 Gradle 8.9，并设置 `ANDROID_HOME`。本分支不带 Gradle Wrapper 二进制：

```sh
git clone --single-branch --branch byok/android-1.2.16 https://github.com/funthrive/gravbit.git gravbit-byok
cd gravbit-byok
gradle :app:assembleDebug :app:testDebugUnitTest
```

调试包在 `app/build/outputs/apk/debug/app-debug.apk`。[1.2.16-byok 源码预览](https://github.com/funthrive/gravbit/blob/byok/android-1.2.16/ANDROID-BYOK.md)的应用 ID 是 `cn.funthrive.gravbit.byok`，无需账号，打开后进入密钥设置。它不会读取官网版会话，没有官网试聊、同步、计费或自动更新。

## 默认 Android 源码

用 Android Studio 打开仓库，或在默认分支的仓库根目录用随附 Gradle Wrapper。需要 JDK 17 与 Android SDK Platform 35。

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

Windows PowerShell 运行 `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest`。调试包仍位于 `app/build/outputs/apk/debug/app-debug.apk`。[公开 Android 源码](../app/build.gradle.kts)为 1.2.7（versionCode 3），不能复现当前官网的正式签名 APK。调试包与官网包的应用 ID 相同，但签名不同。请用模拟器或单独的设备，不要为处理签名冲突而卸载仍有会话的应用。`./gradlew :app:assembleRelease` 产生启用 R8 的未签名发布包。


## English quick start

See the complete [English build and deployment guide](BUILD.en.md).
