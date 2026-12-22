package cn.funthrive.gravbit.ui

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener

/**
 * R9-3 朗读：系统 TTS（零依赖），点按朗读/再点停止。
 * R28（令 #031-B）：speaking 态由 TTS 生命周期驱动——开始朗读=绿+动画，onDone/onError/stop 立即回静态。
 */
object TtsHelper {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var listenerBound = false
    private var pending: String? = null

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            android.util.Log.d("GravbitTts", "onStart id=$utteranceId")
        }

        override fun onDone(utteranceId: String?) {
            TtsState.onStop("onDone")
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            TtsState.onStop("onError")
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            TtsState.onStop("onError:$errorCode")
        }
    }

    fun speak(ctx: Context, text: String) {
        TtsState.onStart()
        if (tts == null) {
            pending = text
            tts = TextToSpeech(ctx) { status ->
                ready = status == TextToSpeech.SUCCESS
                bindListener()
                val p = pending
                pending = null
                if (ready && p != null) speakNow(p)
                if (!ready) TtsState.onStop("ttsInitFailed")
            }
        } else if (ready) {
            speakNow(text)
        } else {
            pending = text
        }
    }

    private fun bindListener() {
        if (!listenerBound) {
            tts?.setOnUtteranceProgressListener(listener)
            listenerBound = true
        }
    }

    private fun speakNow(text: String) {
        bindListener()
        tts?.setSpeechRate(1.05f)
        tts?.speak(text.take(1200), TextToSpeech.QUEUE_FLUSH, null, "gravbit_read")
    }

    fun stop() {
        pending = null
        tts?.stop()
        TtsState.onStop("stop")
    }
}
