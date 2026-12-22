# PdfBox-Android treats JP2Android as optional. Local PDF splitting copies pages without decoding JPX images.
-dontwarn com.gemalto.jp2.JP2Decoder
-dontwarn com.gemalto.jp2.JP2Encoder

# Keep the release JNI names for WebRTC VAD.
-keep class com.konovalov.vad.webrtc.VadWebRTC { *; }
