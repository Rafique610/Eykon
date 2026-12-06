package com.eykon.memory.video

import java.security.MessageDigest

/**
 * EYKO-152. A video's fingerprint, built while its bytes stream past (no second read, no Android classes).
 *
 * Android hands the app the same file with its recording place zeroed when the app may not read media locations, and untouched when it
 * may (EYKO-127). The place sits in the file's header boxes, never in the picture and sound data, so [sha256] is taken over the data
 * of the `mdat` boxes only and is the same either way. A stream that is not an ISO video file (mp4, mov, m4v, 3gp) or that ends
 * inside a box falls back to the hash of every byte, as before. [fullSha256] is always the hash of every byte, which is what
 * EYKO-71 stored, so videos saved before this card are still found.
 */
class VideoFingerprint {
    private val full = MessageDigest.getInstance("SHA-256")
    private val media = MessageDigest.getInstance("SHA-256")
    private val header = ByteArray(16)
    private var headerLen = 0
    private var remaining = 0L // payload bytes left in the current box; -1 means "to the end of the file"
    private var inBox = false
    private var inMdat = false
    private var first = true
    private var valid = true
    private var mediaBytes = 0L
    private var total = 0L

    val bytes: Long get() = total

    fun update(buffer: ByteArray, offset: Int, length: Int) {
        full.update(buffer, offset, length)
        total += length
        if (valid) walk(buffer, offset, offset + length)
    }

    private fun walk(buffer: ByteArray, from: Int, end: Int) {
        var i = from
        while (i < end && valid) {
            if (!inBox) {
                header[headerLen++] = buffer[i++]
                if (headerLen >= 8) startBox()
            } else {
                val n = if (remaining < 0) end - i else minOf(remaining, (end - i).toLong()).toInt()
                if (inMdat) {
                    media.update(buffer, i, n)
                    mediaBytes += n
                }
                i += n
                if (remaining > 0) {
                    remaining -= n
                    if (remaining == 0L) inBox = false
                }
            }
        }
    }

    /** Called once 8 header bytes are in: read the size (a 16-byte header when the size says 1) and the type, then enter the box. */
    private fun startBox() {
        val size32 = u32(0)
        if (size32 == 1L && headerLen < 16) return // wait for the 64-bit size
        val headerSize = if (size32 == 1L) 16 else 8
        val type = String(header, 4, 4, Charsets.ISO_8859_1)
        if (first && type != "ftyp") valid = false
        first = false
        val size = when (size32) {
            0L -> -1L
            1L -> u64(8)
            else -> size32
        }
        if (size in 0 until headerSize.toLong()) valid = false
        headerLen = 0
        inMdat = type == "mdat"
        remaining = if (size < 0) -1L else size - headerSize
        inBox = remaining != 0L
    }

    private fun u32(at: Int): Long = (0 until 4).fold(0L) { acc, k -> (acc shl 8) or (header[at + k].toLong() and 0xff) }

    private fun u64(at: Int): Long = (0 until 8).fold(0L) { acc, k -> (acc shl 8) or (header[at + k].toLong() and 0xff) }

    private val fullHex: String by lazy { full.digest().joinToString("") { "%02x".format(it) } }

    /** The hash of every byte (what EYKO-71 stored). Call after the last [update]. */
    val fullSha256: String get() = fullHex

    /** The hash of the `mdat` data, or of every byte when the stream is not a clean ISO video file. Call after the last [update]. */
    val sha256: String by lazy {
        val clean = valid && mediaBytes > 0 && headerLen == 0 && (!inBox || remaining < 0)
        if (clean) media.digest().joinToString("") { "%02x".format(it) } else fullHex
    }
}
