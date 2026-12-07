package com.eykon.memory.retrieval

import android.content.Context
import android.util.Log
import com.eykon.memory.video.SpeechEngine
import com.eykon.memory.video.VideoSpeech
import java.io.File

/**
 * EYKO-179: a spoken question written down on the phone, with the same engine as the videos' speech (EYKO-7, 8; ADR 0002):
 * Silero VAD keeps the speech, Moonshine base writes it. No Google recogniser, so it works in airplane mode.
 */
object QuestionSpeech {
    /** The words said in [wav] (16 kHz mono, as `AudioCaptureService` writes it), or "" when nothing was said. Logged under [tag]. */
    fun transcribe(context: Context, wav: File, tag: String = "EykonAsk"): String {
        val started = System.nanoTime()
        val samples = VideoSpeech.readWav(wav)
        try {
            val speech = SpeechEngine.speechSegments(context, samples)
            val text = speech.flatMap { (s, e) ->
                val from = (s * SpeechEngine.RATE).toInt().coerceIn(0, samples.size)
                val to = (e * SpeechEngine.RATE).toInt().coerceIn(from, samples.size)
                if (to - from < SpeechEngine.RATE / 10) emptyList() else SpeechEngine.words(context, samples.copyOfRange(from, to), s)
            }.joinToString(" ") { it.text }.trim()
            Log.i(tag, "voice:${"%.1f".format(samples.size.toDouble() / SpeechEngine.RATE)} s recorded, speech " +
                "${speech.joinToString { (s, e) -> "%.2f-%.2f s".format(s, e) }}, heard \"$text\" in " +
                "${(System.nanoTime() - started) / 1_000_000} ms")
            return text
        } finally {
            SpeechEngine.release() // about 0.8 GB while loaded; the next question or video loads them again
            wav.delete() // the person's voice is not kept
        }
    }
}
