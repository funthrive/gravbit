# Gravbit · source-only snapshot

Gravbit is a Kotlin/Jetpack Compose Android and React web chat client. Set up your own model credential locally using the BYOK screen. This export does not include a hosted service. Account, sync, updater, downloads and billing point to reserved non-resolving example domains and will not work. Do not enter real credentials in shared test environments.

## Android

Install JDK 17, Android SDK 35, and Gradle 8.9 locally (the binary wrapper is not included). Set `ANDROID_HOME` to the SDK directory.

```sh
gradle :app:assembleDebug :app:testDebugUnitTest
```

Output: `app/build/outputs/apk/debug/app-debug.apk`. Try a fresh emulator; do not install over a live, differently signed copy.

## Web

Use Node.js 24 and pnpm 11.

```sh
cd web
pnpm install --frozen-lockfile
pnpm test
pnpm type
pnpm build
pnpm dev
```

Open [`http://127.0.0.1:8090/byok/app`](http://127.0.0.1:8090/byok/app) for a credential-free UI smoke check.

## Scope

This source-only export is based on the public Android and web clients plus a selected Android streaming-cadence improvement. It is not the complete Android 1.2.17 release or an official package. Static launcher/PWA branding and synthetic fixtures are included; user captures, deployment details, keys, local settings, generated binaries and Git history are not.

Gravbit: [Apache-2.0](LICENSE). Web chat-demo upstream: [MIT](web/LICENSE). Third-party attributions: [NOTICE](NOTICE).
