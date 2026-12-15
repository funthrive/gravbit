# 本地构建 Gravbit

[返回项目首页](../README.md) · [独立 Android 预览](#独立-android-预览) · [自托管 Web](#自托管-web) · [默认分支开发](#默认分支开发) · [English](#english-quick-start)

只想安装应用？请用[官网下载页](https://chatbot.funthrive.cn/dl/gravbit)。下面三个入口用的是不同源码，示例分别克隆到新目录，避免覆盖已有项目。安装 Git 后，从你希望存放项目的上级目录开始。已有本地改动时，不要在原目录强行切换分支。

## 独立 Android 预览

适合只想用自己的 DeepSeek Key、无需官网账号的人。准备 JDK 17、Android SDK Platform 35 和 **Gradle 8.9**，设置 `ANDROID_HOME` 指向 SDK 目录。本分支没有 Gradle Wrapper 二进制，命令是 `gradle`，不是 `./gradlew`。

```sh
git clone --single-branch --branch byok/android-1.2.16 https://github.com/funthrive/gravbit.git gravbit-byok
cd gravbit-byok
gradle :app:assembleDebug :app:testDebugUnitTest
```

在 `app/build/outputs/apk/debug/app-debug.apk` 找到调试包。用测试设备打开后应直接进入 Key 设置页，无需账号。没有 Key 也可以在这里结束验证。

这是 [`1.2.16-byok` 源码预览](https://github.com/funthrive/gravbit/blob/byok/android-1.2.16/ANDROID-BYOK.md)，应用 ID 是 `cn.funthrive.gravbit.byok`。可以与官网版共存，但不会读取官网版的本地会话，也没有官网试聊、同步、计费或自动更新。后续安装同一应用请保留自己的签名密钥；不要把调试包当作官网更新包。

## 自托管 Web

使用[脱敏源码快照](https://github.com/funthrive/gravbit/tree/oss/sanitized-source)的 BYOK 页面。准备 Node.js 24 和 pnpm（本分支说明使用 11，下面的命令也在 12 上验证过）。

```sh
git clone --single-branch --branch oss/sanitized-source https://github.com/funthrive/gravbit.git gravbit-web
cd gravbit-web/web
pnpm install --frozen-lockfile
pnpm test
pnpm type
pnpm build
pnpm dev
```

**先在本地确认。** 保持开发服务器运行，打开 [http://127.0.0.1:8090/byok/app](http://127.0.0.1:8090/byok/app)。在全新浏览器会话中应看到空的密钥输入框。按 Ctrl+C 停止开发服务器。`pnpm test` 只检查页面模板，不会发送消息或验证模型回复。

### 部署到自己的域名

只把构建出的 `web/dist/` **里面的文件**放到独立 HTTPS 域名根目录。不要上传整个仓库，也不要把开发服务器直接暴露在公网。应用用绝对路径加载脚本和图标，不能只把文件放在 `/byok/app/` 子目录。

在静态托管平台设置两条路由：访问 `/` 时跳转到 `/byok/app`；访问 `/byok/app` 时返回 `/index.html`，**保留地址栏的路径**。其余资源按实际文件提供。例如在已有的 Nginx HTTPS `server` 块中：

```nginx
root /srv/gravbit/dist;  # 改为实际存放 index.html 的目录
location = / { return 302 /byok/app; }
location = /byok/app { try_files /index.html =404; }
location / { try_files $uri =404; }
```

**怎么判断部署成功？** 用新的浏览器会话从域名首页进入，再刷新一次。两次都应停在 `/byok/app` 并显示密钥输入框。如果刷新后出现 404，检查第二条路由；如果出现空白页，检查 `/static/` 是否返回了真正的脚本和样式，而不是 HTML。

页面能打开不代表已经托管了完整官网。真实对话由浏览器直接请求 DeepSeek，需自己的 Key 和可用网络。不要把 Key 写入构建配置、静态文件或截图。快照里的官网域名已换为占位域名，账号、试聊、云同步、充值和更新服务不可用。

更新时先导出重要会话。在没有本地改动的对应分支执行 `git pull --ff-only`，重跑安装、测试和构建，再替换静态文件并复查首页与刷新。更换域名后，原域名下的本地会话不会自动迁移。

## 默认分支开发

已从 GitHub 默认入口下载源码？以下命令仅针对 `main`。默认分支保留了官网服务入口，并非服务端源码。

### Android

需要 JDK 17 和 Android SDK Platform 35。用 Android Studio 打开仓库，或在仓库根目录运行随附的 Gradle Wrapper：

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

Windows PowerShell 使用 `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest`。调试包仍在 `app/build/outputs/apk/debug/app-debug.apk`。默认分支的版本见 [app/build.gradle.kts](../app/build.gradle.kts)，包名与官网版相同。请在模拟器或另一台设备上验证，不要为解决签名冲突直接卸载存有会话的应用。`./gradlew :app:assembleRelease` 可生成启用 R8 的未签名发布包。

### Web

从仓库根目录进入 `web/`，用上面的 Node.js 和 pnpm，按顺序执行 `pnpm install --frozen-lockfile`、`pnpm test`、`pnpm type`、`pnpm build`、`pnpm dev`。用相同的 [本地 BYOK 入口](http://127.0.0.1:8090/byok/app)检查。独立页面模板位于 [web/public-pages/](../web/public-pages/)。

## English quick start

- **Standalone Android:** clone `byok/android-1.2.16` and use the [Gradle commands above](#独立-android-预览) with JDK 17, Android SDK 35 and Gradle 8.9. This build opens on key setup and installs separately from the official APK. The default branch uses the official application ID; test it on a separate device or emulator.
- **Self-hosted Web:** follow the [web commands](#自托管-web) on `oss/sanitized-source` with Node.js 24 and pnpm. Serve the contents of `web/dist/` at the root of a dedicated HTTPS origin. Redirect `/` to `/byok/app` and serve `/index.html` at that path without changing the URL. Open and refresh it in a clean browser. An empty key field is enough to check the UI.
- The snapshot does not include the hosted account, trial, billing or sync services. Real chats use your own DeepSeek key and incur provider charges. Never put a key into source files or the web build.
