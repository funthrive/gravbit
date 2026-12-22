<p align="center"><img src="docs/images/gravbit-mark.svg" width="72" alt=""></p>

<h1 align="center">Gravbit</h1>

<p align="center">Chat on the web and Android. Sign in to sync across devices, or use your own API key.</p>

<p align="center">
  <a href="https://chatbot.funthrive.cn/">Open web app</a> ·
  <a href="https://chatbot.funthrive.cn/dl/gravbit">Download Android</a> ·
  <a href="docs/BUILD.en.md">Build and deploy</a> ·
  <a href="README.md">简体中文</a>
</p>

| Goal | Get started |
| --- | --- |
| Sync across devices | [Web](https://chatbot.funthrive.cn/) or [Android service edition](https://chatbot.funthrive.cn/dl/gravbit) |
| Use my own API key | [Android BYOK](https://github.com/funthrive/gravbit/releases/latest/download/Gravbit-BYOK.apk) · [Standalone web ZIP](https://github.com/funthrive/gravbit/releases/latest/download/Gravbit-Web.zip) |
| Read an archive | Select **View or import chats without a key** and import a ZIP in Settings |

## Voice calls

With an empty composer, tap the waveform and select **Start call**. Speak, pause to send, and keep talking after each reply. Tap **Interrupt** to take the floor. Backgrounding the app stops the microphone. Voice usage is billed by the service.

## Bring your own API key

1. Open Android BYOK, or unzip the web package, run `node scripts/serve.mjs` and open the [local app](http://127.0.0.1:8090/).
2. Enter your DeepSeek API key. Model requests go directly to the provider, which bills your account.
3. Chats stay in this app or browser. Export them before switching devices or clearing local data.

Both Android editions can be installed together. They use separate storage and share the same chat UI, including the conversation drawer, composer, streaming, math rendering and image sharing.

<details>
<summary>Android and web screenshots</summary>

| Android | Web |
| --- | --- |
| <img src="docs/images/android-chat.png" width="250" alt="Android chat"> | <img src="docs/images/web-chat.png" width="620" alt="Web chat"> |

</details>

## Source

[Web frontend](web) · [Shared Android UI](android-shared/src/main/java/cn/funthrive/gravbit/ui) · [BYOK module](android-byok/app)

This repository covers the web frontend and Android BYOK client. The account service, admin dashboard and account-specific Android implementation are maintained separately.

[Releases and checksums](https://github.com/funthrive/gravbit/releases) · [Issues](https://github.com/funthrive/gravbit/issues) · [Apache-2.0](LICENSE) · [Web license](web/LICENSE) · [Notices](NOTICE)
