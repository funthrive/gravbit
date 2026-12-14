# Standalone Android BYOK candidate

This Android variation is derived from the public sanitized snapshot and selected local 1.2.16 Android interaction code. It is not the signed official APK and does not reproduce its binary. It uses application ID `cn.funthrive.gravbit.byok`, so it can coexist with the official app.

It opens on the DeepSeek API key screen; no Gravbit account, sync, updater, hosted trial, or billing is offered. A real DeepSeek key is needed to make real requests. Chat and history remain local to this installation. Restore/export is a user action, not a migration of the official app's private storage.

Build with JDK 17, Android SDK 35 and Gradle 8.9:

```sh
gradle clean :app:assembleDebug :app:testDebugUnitTest
```

For controlled QA only, a debug build started with the boolean Intent extra `byok-local-fixture` uses a deterministic, local SSE stream for the next actual Send in BYOK. This never calls a remote provider or uses real credentials; the release build ignores that extra.
