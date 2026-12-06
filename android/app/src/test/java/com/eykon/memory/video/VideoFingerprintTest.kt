package com.eykon.memory.video

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * EYKO-152: the same video read with its recording place zeroed and untouched gets one fingerprint,
 * and anything that is not a clean ISO video file keeps the hash of every byte.
 */
class VideoFingerprintTest {

    private fun box(type: String, payload: ByteArray): ByteArray =
        ByteBuffer.allocate(8 + payload.size).putInt(8 + payload.size).put(type.toByteArray(Charsets.ISO_8859_1)).put(payload).array()

    private fun largeBox(type: String, payload: ByteArray): ByteArray =
        ByteBuffer.allocate(16 + payload.size).putInt(1).put(type.toByteArray(Charsets.ISO_8859_1)).putLong(16L + payload.size).put(payload).array()

    private fun file(vararg boxes: ByteArray) = ByteArrayOutputStream().also { out -> boxes.forEach { out.write(it) } }.toByteArray()

    private val ftyp = box("ftyp", "isom0000".toByteArray())
    private val pictures = ByteArray(200_000) { (it * 31 % 251).toByte() }
    private val place = "+33.6562+73.0172/".toByteArray()
    private val zeroedPlace = ByteArray(place.size)

    private fun sha(data: ByteArray) = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    /** Feeds the bytes in uneven pieces, as a stream would. */
    private fun fingerprint(data: ByteArray, piece: Int = 7_001): VideoFingerprint {
        val fp = VideoFingerprint()
        var at = 0
        while (at < data.size) {
            val n = minOf(piece, data.size - at)
            fp.update(data, at, n)
            at += n
        }
        return fp
    }

    @Test fun placeZeroedOrNotGivesTheSameFingerprint() {
        val withPlace = file(ftyp, box("moov", place), box("mdat", pictures))
        val withoutPlace = file(ftyp, box("moov", zeroedPlace), box("mdat", pictures))
        assertNotEquals(sha(withPlace), sha(withoutPlace)) // the old whole-file hash told them apart
        assertEquals(fingerprint(withPlace).sha256, fingerprint(withoutPlace).sha256)
    }

    @Test fun theSameResultWhateverTheReadSize() {
        val data = file(ftyp, box("moov", place), box("mdat", pictures))
        assertEquals(fingerprint(data, 1).sha256, fingerprint(data, 65_536).sha256)
    }

    @Test fun mdatAfterOrBeforeMoovBothWork() {
        val moovFirst = file(ftyp, box("moov", place), box("mdat", pictures))
        val mdatFirst = file(ftyp, box("mdat", pictures), box("moov", zeroedPlace))
        assertEquals(fingerprint(moovFirst).sha256, fingerprint(mdatFirst).sha256)
    }

    @Test fun aDifferentPictureStreamGivesADifferentFingerprint() {
        val one = file(ftyp, box("moov", place), box("mdat", pictures))
        val other = file(ftyp, box("moov", place), box("mdat", pictures.copyOf().also { it[123_456] = 9 }))
        assertNotEquals(fingerprint(one).sha256, fingerprint(other).sha256)
    }

    @Test fun aBoxWithA64BitSizeIsRead() {
        val normal = file(ftyp, box("moov", place), box("mdat", pictures))
        val large = file(ftyp, box("moov", zeroedPlace), largeBox("mdat", pictures))
        assertEquals(fingerprint(normal).sha256, fingerprint(large).sha256)
    }

    @Test fun fullHashIsAlwaysTheHashOfEveryByte() {
        val data = file(ftyp, box("moov", place), box("mdat", pictures))
        assertEquals(sha(data), fingerprint(data).fullSha256)
    }

    @Test fun aFileThatIsNotIsoKeepsTheHashOfEveryByte() {
        val data = ByteArray(50_000) { (it % 200).toByte() }
        val fp = fingerprint(data)
        assertEquals(sha(data), fp.sha256)
        assertEquals(sha("abc".toByteArray()), fingerprint("abc".toByteArray()).sha256)
    }

    @Test fun aFileCutInsideABoxKeepsTheHashOfEveryByte() {
        val whole = file(ftyp, box("moov", place), box("mdat", pictures))
        val cut = whole.copyOf(whole.size - 5_000)
        assertEquals(sha(cut), fingerprint(cut).sha256)
    }

    @Test fun anIsoFileWithNoPictureDataKeepsTheHashOfEveryByte() {
        val data = file(ftyp, box("moov", place))
        assertEquals(sha(data), fingerprint(data).sha256)
    }

    @Test fun anEmptyFileIsHandled() {
        val fp = VideoFingerprint()
        assertEquals(sha(ByteArray(0)), fp.sha256)
        assertEquals(0L, fp.bytes)
    }

    @Test fun hashOnlyUsesTheFingerprint() {
        val withPlace = file(ftyp, box("moov", place), box("mdat", pictures))
        val withoutPlace = file(ftyp, box("moov", zeroedPlace), box("mdat", pictures))
        val a = VideoCopy.hashOnly(ByteArrayInputStream(withPlace))
        val b = VideoCopy.hashOnly(ByteArrayInputStream(withoutPlace))
        assertEquals(a.sha256, b.sha256)
        assertNotEquals(a.fullSha256, b.fullSha256)
        assertEquals(sha(withPlace), a.fullSha256)
    }
}
