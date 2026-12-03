package com.sudiplun.notes.core

import kotlin.math.absoluteValue
import kotlin.math.min

/**
 * The playback waveform of a recorded audio note.
 *
 * Flutter's audio page has no waveform at all; this derives a peak envelope
 * from the PCM WAV the KMP recorder writes. An mp3/m4a note returns null and
 * its page keeps the platform media player, because the app cannot decode
 * those formats in common code.
 */
object WaveformSamples {

    private const val RIFF_HEADER_BYTES = 12
    private const val FMT_CHUNK_BYTES = 16
    private const val DEFAULT_BUCKETS = 96

    /**
     * Peak envelope of [bytes] normalised to 0..1, or null when the file is
     * not a 16-bit PCM WAV (or is too short to draw).
     */
    fun fromWav(bytes: ByteArray?, buckets: Int = DEFAULT_BUCKETS): FloatArray? {
        if (bytes == null || bytes.size < RIFF_HEADER_BYTES + 8) return null
        if (ascii(bytes, 0) != "RIFF" || ascii(bytes, 8) != "WAVE") return null

        var offset = RIFF_HEADER_BYTES
        var channels = 1
        var bitsPerSample = 16
        var dataStart = -1
        var dataSize = 0
        while (offset + 8 <= bytes.size) {
            val id = ascii(bytes, offset)
            val size = readInt(bytes, offset + 4)
            val body = offset + 8
            if (size < 0) return null
            when (id) {
                "fmt " -> {
                    if (size < FMT_CHUNK_BYTES || body + FMT_CHUNK_BYTES > bytes.size) {
                        return null
                    }
                    // 1 = PCM; float/extensible WAVs are not rendered.
                    if (readShort(bytes, body) != 1) return null
                    channels = readShort(bytes, body + 2)
                    bitsPerSample = readShort(bytes, body + 14)
                }
                "data" -> {
                    dataStart = body
                    dataSize = min(size, bytes.size - body)
                }
            }
            if (dataStart >= 0) break
            // Chunks are word-aligned, so an odd body has a pad byte.
            offset = body + size + (size and 1)
        }
        if (dataStart < 0 || bitsPerSample != 16 || channels < 1) return null

        val frameBytes = channels * 2
        if (dataSize < frameBytes) return null
        val frames = dataSize / frameBytes
        val count = min(buckets.coerceAtLeast(1), frames)
        val peaks = FloatArray(count)
        var maxPeak = 0f
        for (i in 0 until count) {
            val start = (i.toLong() * frames / count).toInt()
            val end = (((i + 1).toLong() * frames / count).toInt())
                .coerceAtLeast(start + 1)
                .coerceAtMost(frames)
            var bucketPeak = 0f
            for (frame in start until end) {
                for (channel in 0 until channels) {
                    val at = dataStart + frame * frameBytes + channel * 2
                    if (at + 1 >= bytes.size) break
                    val raw = readShort(bytes, at)
                    val sample = (if (raw >= 32_768) raw - 65_536 else raw) / 32_768f
                    val value = sample.absoluteValue
                    if (value > bucketPeak) bucketPeak = value
                }
            }
            peaks[i] = bucketPeak
            if (bucketPeak > maxPeak) maxPeak = bucketPeak
        }
        if (maxPeak <= 0f) return peaks
        for (i in peaks.indices) peaks[i] = peaks[i] / maxPeak
        return peaks
    }

    private fun ascii(bytes: ByteArray, at: Int): String =
        String(bytes, at, 4, Charsets.US_ASCII)

    /** RIFF integers are little-endian. */
    private fun readInt(bytes: ByteArray, at: Int): Int =
        (bytes[at].toInt() and 0xFF) or
            ((bytes[at + 1].toInt() and 0xFF) shl 8) or
            ((bytes[at + 2].toInt() and 0xFF) shl 16) or
            ((bytes[at + 3].toInt() and 0xFF) shl 24)

    private fun readShort(bytes: ByteArray, at: Int): Int =
        (bytes[at].toInt() and 0xFF) or ((bytes[at + 1].toInt() and 0xFF) shl 8)
}
