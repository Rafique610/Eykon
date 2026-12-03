package com.eykon.memory.video

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import com.eykon.memory.assistant.ModelManager
import java.io.File
import java.nio.FloatBuffer
import java.nio.IntBuffer
import kotlin.math.exp
import kotlin.math.max

/** One spoken word: [start] and [end] in seconds of the video, [prob] the model's mean token probability. */
data class Word(val text: String, val start: Double, val end: Double, val prob: Double)

/**
 * The only file that knows the speech engine (EYKO-7, EYKO-8; ADR 0002): Silero VAD v4 finds the speech, Moonshine base
 * (English, int8) writes it down. Both run on the ONNX Runtime the app already ships; no second runtime. The recipe is
 * `src/benchmarks/speech_plain_ort.py`, checked against sherpa-onnx, the engine EYKO-144 measured: the same text on 40
 * of 40 utterances, the same segments within 0.13 s on 8 meeting recordings. Model files go in the models folder
 * (`silero_vad.onnx`, `moonshine-base-en/`), pushed like the other models, never in the APK.
 */
object SpeechEngine {
    const val RATE = 16_000
    const val VAD_FILE = "silero_vad.onnx"
    const val MOONSHINE_DIR = "moonshine-base-en"
    private const val WINDOW = 512
    private const val THRESHOLD = 0.5f
    private const val MIN_SPEECH = (0.25 * RATE).toInt()
    private const val MIN_SILENCE = (0.5 * RATE).toInt()
    private const val MAX_SPEECH = 28 * RATE // Moonshine reads short pieces; sherpa cuts at the next dip after this
    private const val MAX_TOKENS_PER_S = 6 // sherpa's limit for Moonshine: a loop cannot run forever
    private const val BOS = 1
    private const val EOS = 2

    private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }
    private var vad: OrtSession? = null
    private var moon: Array<OrtSession>? = null
    private var pieces: List<String>? = null

    private fun open(file: File, threads: Int): OrtSession {
        if (!file.exists()) throw IllegalStateException("speech model missing: push ${file.name} to ${file.parent}")
        return env.createSession(file.absolutePath, OrtSession.SessionOptions().apply { setIntraOpNumThreads(threads) })
    }

    @Synchronized
    private fun vad(context: Context): OrtSession =
        vad ?: open(File(ModelManager.getPreferredDirectory(context), VAD_FILE), 1).also { vad = it }

    @Synchronized
    private fun moonshine(context: Context): Array<OrtSession> = moon ?: run {
        val dir = File(ModelManager.getPreferredDirectory(context), MOONSHINE_DIR)
        pieces = File(dir, "tokens.txt").takeIf { it.exists() }?.readLines()?.map { it.substringBeforeLast('\t').substringBeforeLast(' ') }
            ?: throw IllegalStateException("speech model missing: push tokens.txt to $dir")
        arrayOf("preprocess.onnx", "encode.int8.onnx", "uncached_decode.int8.onnx", "cached_decode.int8.onnx")
            .map { open(File(dir, it), 4) }.toTypedArray().also { moon = it }
    }

    /** Frees the speech models (about 0.8 GB while loaded); the next video loads them again. */
    @Synchronized
    fun release() {
        vad?.close(); vad = null
        moon?.forEach { it.close() }; moon = null; pieces = null
    }

    /**
     * Speech segments in seconds, with sherpa-onnx's own rules: speech starts once p > 0.5 has lasted 0.25 s, continues
     * while p > 0.35, ends after 0.5 s below 0.5; a segment starts 2 windows + 0.25 s before the trigger and ends where
     * the silence began; past 28 s the threshold goes to 0.9 and the silence to 0.1 s until it ends.
     */
    @Synchronized // one user at a time: release() must never close a session another thread is running (crash seen 30 Nov)
    fun speechSegments(context: Context, samples: FloatArray): List<Pair<Double, Double>> {
        val session = vad(context)
        var h = FloatArray(128)
        var c = FloatArray(128)
        val state = longArrayOf(2, 1, 64)
        var thr = THRESHOLD
        var minSilence = MIN_SILENCE
        var cur = 0; var tempStart = 0; var tempEnd = 0
        var triggered = false
        var segStart = -1
        val segs = mutableListOf<Pair<Int, Int>>()
        for (i in 0 until samples.size / WINDOW) {
            val p = OnnxTensor.createTensor(env, FloatBuffer.wrap(samples, i * WINDOW, WINDOW).slice(), longArrayOf(1, WINDOW.toLong())).use { x ->
                OnnxTensor.createTensor(env, FloatBuffer.wrap(h), state).use { ht ->
                    OnnxTensor.createTensor(env, FloatBuffer.wrap(c), state).use { ct ->
                        session.run(mapOf("x" to x, "h" to ht, "c" to ct)).use { r ->
                            h = (r.get(1) as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also { b.get(it) } }
                            c = (r.get(2) as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also { b.get(it) } }
                            (r.get(0) as OnnxTensor).floatBuffer.get(0)
                        }
                    }
                }
            }
            cur += WINDOW
            if (p > thr && tempEnd != 0) tempEnd = 0
            val speech: Boolean
            if (p > thr && tempStart == 0) {
                tempStart = cur; speech = false
            } else if (p > thr && !triggered) {
                speech = cur - tempStart >= MIN_SPEECH; triggered = speech
            } else if (p < thr && !triggered) {
                tempStart = 0; tempEnd = 0; speech = false
            } else if (p > thr - 0.15f && triggered) {
                speech = true
            } else if (p < thr && triggered) {
                if (tempEnd == 0) tempEnd = cur
                speech = cur - tempEnd < minSilence
                if (!speech) { tempStart = 0; tempEnd = 0; triggered = false }
            } else {
                speech = false
            }
            if (speech && segStart < 0) segStart = max(cur - 2 * WINDOW - MIN_SPEECH, 0)
            if (segStart >= 0 && !speech) {
                segs += segStart to cur - minSilence; segStart = -1
                thr = THRESHOLD; minSilence = MIN_SILENCE
            } else if (segStart >= 0 && cur - segStart > MAX_SPEECH) {
                thr = 0.9f; minSilence = (0.1 * RATE).toInt()
            }
        }
        if (segStart >= 0) segs += segStart to cur
        return segs.map { (s, e) -> s.toDouble() / RATE to e.toDouble() / RATE }
    }

    /**
     * The words spoken in [samples] (one speech segment, 16 kHz), times in seconds of the video from [startS].
     * Moonshine gives no word times, so the segment's time is shared out evenly between its words (segments are
     * short, so a word is off by a few seconds at most). [Word.prob] is the mean probability of its tokens.
     */
    @Synchronized
    fun words(context: Context, samples: FloatArray, startS: Double): List<Word> {
        val (pre, enc, first, next) = moonshine(context)
        val tokens = mutableListOf<Pair<Int, Float>>()
        OnnxTensor.createTensor(env, FloatBuffer.wrap(samples), longArrayOf(1, samples.size.toLong())).use { audio ->
            pre.run(mapOf("args_0" to audio)).use { feats ->
                val f = feats.get(0) as OnnxTensor
                val frames = f.info.shape[1].toInt()
                length(frames).use { flen ->
                    enc.run(mapOf("args_0" to f, "args_1" to flen)).use { encoded ->
                        val e = encoded.get(0) as OnnxTensor
                        val limit = max(1, (samples.size.toDouble() / RATE * MAX_TOKENS_PER_S).toInt())
                        var out: OrtSession.Result = token(BOS).use { tok -> length(1).use { len -> first.run(mapOf("args_0" to tok, "args_1" to e, "args_2" to len)) } }
                        try {
                            while (true) {
                                val (best, prob) = argmaxSoftmax(out.get(0) as OnnxTensor)
                                if (best == EOS || tokens.size >= limit) break
                                tokens += best to prob
                                val inputs = HashMap<String, OnnxTensor>()
                                val tok = token(best); val len = length(tokens.size + 1)
                                inputs["args_0"] = tok; inputs["args_1"] = e; inputs["args_2"] = len
                                for (k in 1 until out.size()) inputs["args_${k + 2}"] = out.get(k) as OnnxTensor
                                val nextOut = next.run(inputs)
                                tok.close(); len.close(); out.close()
                                out = nextOut
                            }
                        } finally {
                            out.close()
                        }
                    }
                }
            }
        }
        return toWords(tokens, pieces.orEmpty(), startS, startS + samples.size.toDouble() / RATE)
    }

    /** A token id as the decoder reads it: shape [1, 1]. */
    private fun token(v: Int) = OnnxTensor.createTensor(env, IntBuffer.wrap(intArrayOf(v)), longArrayOf(1, 1))

    /** A length as the encoder and decoder read it: shape [1]. */
    private fun length(v: Int) = OnnxTensor.createTensor(env, IntBuffer.wrap(intArrayOf(v)), longArrayOf(1))

    /** The best token of the last step and its probability (softmax of the logits). */
    private fun argmaxSoftmax(logits: OnnxTensor): Pair<Int, Float> {
        val b = logits.floatBuffer
        val n = b.remaining()
        var best = 0; var top = Float.NEGATIVE_INFINITY
        for (i in 0 until n) { val v = b.get(i); if (v > top) { top = v; best = i } }
        var sum = 0.0
        for (i in 0 until n) sum += exp((b.get(i) - top).toDouble())
        return best to (1.0 / sum).toFloat()
    }

    /** Tokens to words: a piece starting with '▁' begins a word; byte pieces (<0xNN>) are joined as UTF-8. */
    internal fun toWords(tokens: List<Pair<Int, Float>>, names: List<String>, startS: Double, endS: Double): List<Word> {
        val texts = mutableListOf<Pair<java.io.ByteArrayOutputStream, MutableList<Float>>>()
        for ((id, p) in tokens) {
            val piece = names.getOrElse(id) { "" }
            val bytes = if (piece.startsWith("<0x") && piece.endsWith(">")) byteArrayOf(piece.substring(3, 5).toInt(16).toByte())
                else piece.replace('▁', ' ').toByteArray(Charsets.UTF_8)
            if (texts.isEmpty() || piece.startsWith("▁")) texts += java.io.ByteArrayOutputStream() to mutableListOf()
            texts.last().first.write(bytes); texts.last().second += p
        }
        val words = texts.map { (b, ps) -> String(b.toByteArray(), Charsets.UTF_8).trim() to ps.average() }.filter { it.first.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val step = (endS - startS) / words.size
        return words.mapIndexed { i, (t, p) -> Word(t, startS + i * step, startS + (i + 1) * step, p) }
    }
}
