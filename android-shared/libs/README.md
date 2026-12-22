# WebRTC voice detection

The six Kotlin adapter sources under `src/main/java/com/konovalov/vad/webrtc` are from [Android VAD 2.0.10](https://github.com/gkonovalov/android-vad/tree/2.0.10/webrtc/src/main/java/com/konovalov/vad/webrtc), commit `1b006d0aaf8fa269986a8c95a196055550c9b877`. Both applications compile them with the Kotlin version of the host project.

The four ABI-specific libraries under `src/main/jniLibs` are unchanged from [the matching Android VAD release](https://github.com/gkonovalov/android-vad/releases/tag/2.0.10). The SHA-256 of `android-vad-webrtc-v2.0.10-release.aar` is `e4e575614772cbe27c711752d90771b594de601a9c52f69cca7b07c7da1f75e7`. Compare the extracted libraries with `webrtc-sha256.json`. [Source for the native component](https://github.com/gkonovalov/android-vad/tree/2.0.10/webrtc/src/main/jni).

License notices are in [android-vad-LICENSE.md](android-vad-LICENSE.md) and [webrtc-vad-LICENSE.txt](webrtc-vad-LICENSE.txt).
