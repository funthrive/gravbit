[中文](BUILD.md) | [English](BUILD.en.md) · [Project home](../README.en.md)

# Build Gravbit locally

[Self-host the web app](#self-host-the-web-app) · [Standalone Android preview](#standalone-android-preview) · [Default Android source](#default-android-source)

If you just want the Android app, use the [official download page](https://chatbot.funthrive.cn/dl/gravbit). These instructions build your own version, not an update to the official APK.

## Self-host the web app

Build the **standalone bring-your-own-key app** from the default branch. You need Git, Node.js 24, and pnpm 12.21.0 (pinned in web/package.json). Run from web/. If you use Corepack, replace pnpm with corepack pnpm; it reads the version pin.

```sh
git clone --single-branch --branch main https://github.com/funthrive/gravbit.git gravbit-web
cd gravbit-web/web
pnpm install --frozen-lockfile
pnpm test
pnpm type
pnpm build:self-hosted
pnpm dev:self-hosted
```

With the dev server running, open [http://127.0.0.1:8090/](http://127.0.0.1:8090/). In a fresh browser profile, both the homepage and [the direct key-setup URL](http://127.0.0.1:8090/byok/app) should show an empty key field and a language selector with System, English, and Simplified Chinese. Press Ctrl+C to stop the server. No key or paid model request is required to verify this.

### Deploy to your own domain

Copy the **contents** of `web/dist-self-hosted/` to the document root of a dedicated HTTPS origin. Do not upload the repository, include a key in the build, or expose the dev server to the internet. The scripts and icons use root-relative URLs; placing the files only under `/byok/app` will not work.

Serve `/index.html` for / and `/byok/app` without changing the address bar. Serve other paths from the files on disk. For example, add these locations to an existing Nginx HTTPS server block (replace the document root):

```nginx
root /srv/gravbit/dist-self-hosted;
location = / { try_files /index.html =404; }
location = /byok/app { try_files /index.html =404; }
location / { try_files $uri =404; }
```

Open the domain in a clean browser. Navigate directly to `/byok/app` and refresh it. If refresh produces a 404, check the route mapping. If the page is blank, ensure `/static/` returns the requested scripts and styles rather than HTML.

**Offline reopening requires a prior online visit.** Installing the PWA does not precache its entry pages. After the first online page load, reopen or refresh the exact address you plan to use while still online (the homepage and `/byok/app` are cached separately). Test that same address in a new tab while offline; if it fails, reconnect and revisit it. The cache can reopen an already cached interface, but it cannot make offline model requests or guarantee that features you have not loaded will work.

The standalone build includes streaming chat, key setup, and local conversations. It **does not include** the hosted trial, accounts, cloud sync, billing, or APK update services. Sending a message needs network access to the DeepSeek API; DeepSeek bills your account. Self-hosting does not bypass provider network or account requirements.

Before updating, export important conversations and keep the same domain. In a clean checkout, run `git pull --ff-only`, repeat install, test, and build, and verify the homepage and refresh after replacing the published files. Keys and conversations do not move to a new origin automatically. Keep one previous deploy for rollback. Do not place exported conversations in a public document root.

The default `pnpm build` outputs `web/dist/`. It retains the hosted gateway entry points and is not the standalone deployment command. The [historical sanitized snapshot](https://github.com/funthrive/gravbit/tree/oss/sanitized-source) remains available for reference.

## Standalone Android preview

Use this preview if you want to test your own key separately from the official app. Install JDK 17, Android SDK Platform 35, and Gradle 8.9, and set `ANDROID_HOME`. This branch does not include Gradle Wrapper binaries:

```sh
git clone --single-branch --branch byok/android-1.2.16 https://github.com/funthrive/gravbit.git gravbit-byok
cd gravbit-byok
gradle :app:assembleDebug :app:testDebugUnitTest
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. The [1.2.16-byok source preview](https://github.com/funthrive/gravbit/blob/byok/android-1.2.16/ANDROID-BYOK.md) uses the application ID `cn.funthrive.gravbit.byok`. It opens to key setup without a Gravbit account. It does not read the official app’s conversations or include hosted trials, account sync, billing, or automatic updates.

## Default Android source

Use Android Studio or run the included Gradle Wrapper from the root of the default branch. You need JDK 17 and Android SDK Platform 35.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

On Windows PowerShell, run `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest`. The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. The [public Android source](../app/build.gradle.kts) is version 1.2.7 (versionCode 3); it does not reproduce the current official signed APK. Debug and official builds use the same application ID but different signatures. Use an emulator or a separate device; do not uninstall an app that contains your conversations just to resolve a signature mismatch. `./gradlew :app:assembleRelease` builds the unsigned, R8-enabled release variant.
