# Build Gravbit

[简体中文](BUILD.md) · [Project home](../README.en.md)

## Standalone web

With [Gravbit-Web.zip](https://github.com/funthrive/gravbit/releases/latest/download/Gravbit-Web.zip), extract the ZIP, run `node scripts/serve.mjs` in that directory, then open [the local app](http://127.0.0.1:8090/). The ZIP contains the built app.

For a source build use Node.js 24 and the pnpm version in `web/package.json`. Use `pnpm` directly if you already have that version.

```sh
cd web
corepack pnpm install --frozen-lockfile
corepack pnpm build
corepack pnpm start
```

To host a static copy, serve the contents of `web/dist-self-hosted/` at the root of a dedicated HTTPS site. Preserve the directory structure. After initial loading, you can read chats offline. Export a ZIP before changing the browser, domain or port. Each origin has separate local storage.

`pnpm build:service` builds the same frontend for a compatible account service in `web/dist/`. Server and admin code are outside this repository.

## Android BYOK

Use JDK 17, Android SDK 35 and the Gradle wrapper. From the repository root, run the following commands. On Windows, use `.\gradlew.bat` in place of `./gradlew`.

```sh
./gradlew :byok:assembleDebug
./gradlew :byok:testDebugUnitTest
```

The debug APK is in `android-byok/app/build/outputs/apk/debug/`. Use `:byok:assembleRelease` and your own certificate for a release build. The GitHub APK uses package ID `cn.funthrive.gravbit.byok`. Export your chats before switching signatures.

Both Android editions use `android-shared/src` for navigation, chat, composer, settings, import and sharing. The `android-byok/app` module provides startup, key handling and direct provider access.

## Checks

Run `corepack pnpm type` and `corepack pnpm test` in `web/`. After building the standalone app, run `python tests/standalone-smoke.py` with Python Playwright and Chromium installed to check offline import and export.

GitHub releases include SHA-256 checksums. The Android BYOK signing certificate has SHA-256 digest `08a80eb96804c744c07c77559d16bfebddb775df7e46106daae14956f2bf2d39`.


### Voice and photo checks

Voice uses the [DeepSeek transcription](https://api-docs.deepseek.com/guides/asr/) and [speech synthesis](https://api-docs.deepseek.com/guides/tts/) endpoints. Account-backed hosts must forward both tools and permit streamed PCM audio. The local detector is bundled. [Android dependency details](../android-shared/libs/README.md).

Run `python tests/voice-smoke.py path/to/speech.wav` from `web/` with a 16 kHz mono 16-bit speech sample. The test uses mock upstream responses and a virtual microphone. `python tests/photo-smoke.py` checks eight EXIF transforms and requires Pillow. Both require Python Playwright and Chromium.
