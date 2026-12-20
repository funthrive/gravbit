[中文](README.md) | [English](README.en.md)

<p align="center">
  <img src="docs/gravbit-hero.svg" width="960" alt="Gravbit · Web, Android, BYOK. The illustration on the right is not a device screenshot.">
</p>

<h1 align="center">Gravbit · AI chat with your own key</h1>

<p align="center">
  <a href="https://chatbot.funthrive.cn/"><strong>Open the hosted site</strong></a> ·
  <a href="https://chatbot.funthrive.cn/byok/app"><strong>Use your key on the web</strong></a> ·
  <a href="https://github.com/funthrive/gravbit/releases/download/byok-v1.3.0/Gravbit-BYOK.apk"><strong>Download BYOK APK</strong></a> ·
  <a href="https://chatbot.funthrive.cn/dl/gravbit"><strong>Download for Android</strong></a> ·
  <a href="docs/BUILD.en.md#self-host-the-web-app"><strong>Self-host the web app</strong></a>
</p>

## Choose a starting point

| What you want | Where to start |
| --- | --- |
| Use the hosted service | The [Gravbit website](https://chatbot.funthrive.cn/) shows available trial or account options. Its hosted services are not part of the open-source web app. |
| Use your own DeepSeek API key | Open the [BYOK web app](https://chatbot.funthrive.cn/byok/app), or select the option to use your own key on the official Android sign-in screen. No Gravbit account is required. |
| Run it on your own domain | Build the [standalone BYOK web app](docs/BUILD.en.md#self-host-the-web-app) from [main](web/). Streaming chat and local conversations do not require a Gravbit server. |
| Install or update the official Android app | Use the signed APK from the [official download page](https://chatbot.funthrive.cn/dl/gravbit). It supports Android 7.0 and later. The download page shows the current version. |

## Keys, language, and conversations

- **Bring your own key (BYOK):** The key stays in your browser or app and is sent directly to DeepSeek when you use it. Gravbit does not receive your BYOK key. Your [DeepSeek account](https://platform.deepseek.com/api_keys) is charged for model usage. You can check the web interface without entering a key or making a model request.
- **Web language:** A new browser uses Simplified Chinese when Chinese is its preferred language, and English otherwise. Change the language on the key setup screen or in Settings. You can return to System at any time. The browser remembers your choice; it does not change existing conversations or the model’s reply language.
- **Keep your data:** Export conversations before clearing browser data or changing modes on the hosted site. The web ZIP includes conversations and any images with local originals. It does not contain drafts, settings, or non-image attachment files. Your data does not move automatically to a new browser, app, or domain.

## Android packages and source

| Version | How it relates to the official app |
| --- | --- |
| [Official signed APK](https://chatbot.funthrive.cn/dl/gravbit) | The installation and update channel. Web and Android release separately. |
| [Android source on main](app/build.gradle.kts) · 1.2.7 (versionCode 3) | Debug builds have the same app ID but are signed differently. Test on a separate device; do not install over the official app. |
| [Download BYOK APK](https://github.com/funthrive/gravbit/releases/download/byok-v1.3.0/Gravbit-BYOK.apk) · [1.3.0 source](https://github.com/funthrive/gravbit/tree/byok-v1.3.0) | Use your own DeepSeek key. Installs alongside the official app and stores conversations separately. |

The official APK is not distributed through GitHub Releases. Similar version numbers do not make two builds interchangeable or guarantee feature parity.

## Source, issues, and license

[Build guide](docs/BUILD.en.md) · [Web client](web/) · [Android client](app/) · [Standalone page templates](web/public-pages/) · [Historical sanitized snapshot](https://github.com/funthrive/gravbit/tree/oss/sanitized-source)

When [reporting an issue](https://github.com/funthrive/gravbit/issues/new?template=bug_report.yml), include the web entry point or branch, app version, and steps to reproduce it. Do not include API keys, cookies, account information, or private conversations.

The source is licensed under [Apache-2.0](LICENSE). The upstream chat-demo retains its [MIT license](web/LICENSE); see [NOTICE](NOTICE) for other attributions.
