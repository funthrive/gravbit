package cn.funthrive.gravbit.voice;

import com.konovalov.vad.webrtc.VadWebRTC;
import com.konovalov.vad.webrtc.config.FrameSize;
import com.konovalov.vad.webrtc.config.Mode;
import com.konovalov.vad.webrtc.config.SampleRate;

/** Own a native detector per microphone session. Endpointing is handled by VoiceSegments. */
public final class WebRtcDetector implements AutoCloseable {
    private final VadWebRTC vad = new VadWebRTC(
        SampleRate.SAMPLE_RATE_16K, FrameSize.FRAME_SIZE_320, Mode.AGGRESSIVE, 0, 0
    );

    public boolean isSpeech(short[] frame) {
        if (frame.length != 320) throw new IllegalArgumentException("Expected a 20 ms frame");
        return vad.isSpeech(frame);
    }

    @Override public void close() {
        vad.close();
    }
}
