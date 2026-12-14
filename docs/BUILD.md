# 本地构建 Gravbit

[返回项目首页](../README.md)

## Android

需要 JDK 17 和 Android SDK 35。用 Android Studio 打开仓库，或在仓库根目录运行：

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

Windows 使用 `gradlew.bat`。调试包位于 `app/build/outputs/apk/debug/app-debug.apk`。请用模拟器或另一台设备安装调试包，避免官方包的签名冲突影响现有会话。运行 `./gradlew :app:assembleRelease` 可构建启用 R8 的未签名发布包。

## Web

需要 Node.js 24 和 pnpm 11。

```sh
cd web
pnpm install --frozen-lockfile
pnpm test
pnpm type
pnpm build
pnpm dev
```

保持开发服务器运行，打开 [本地自带 Key 页面](http://127.0.0.1:8090/byok/app)。能看到密钥输入界面即完成基本检查，无需输入真实密钥。这个检查不验证模型回复、账号、同步或计费。

生产构建输出在 `web/dist/`。独立页面模板位于 [web/public-pages/](../web/public-pages/)；`pnpm test` 检查的是模板，不替代浏览器验证。

## 贡献

提交改动前，运行相应客户端的构建和测试，并在 Pull Request 中说明验证步骤。
