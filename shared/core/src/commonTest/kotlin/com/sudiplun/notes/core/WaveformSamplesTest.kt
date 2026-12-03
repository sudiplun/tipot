package com.sudiplun.notes.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WaveformSamplesTest {

    @Test
    fun aLoudSecondHalfPeaksWhenNormalised() {
        val pcm = ShortArray(200) { if (it < 100) 0 else 20_000 }

        val wave = assertNotNull(WaveformSamples.fromWav(wav(pcm), buckets = 2))

        assertEquals(2, wave.size)
        assertEquals(0f, wave[0])
        assertEquals(1f, wave[1])
    }

    @Test
    fun bucketsCoverTheWholeFile() {
        val pcm = ShortArray(96) { index -> ((index % 4) * 8_000).toShort() }

        val wave = assertNotNull(WaveformSamples.fromWav(wav(pcm), buckets = 8))

        assertEquals(8, wave.size)
        assertTrue(wave.all { it in 0f..1f })
        assertEquals(1f, wave.max())
    }

    @Test
    fun aNonWavFileHasNoWaveform() {
        assertNull(WaveformSamples.fromWav(ByteArray(64) { 7 }))
    }

    @Test
    fun aFloatWavIsNotRendered() {
        val bytes = wav(ShortArray(8), audioFormat = 3)

        assertNull(WaveformSamples.fromWav(bytes))
    }

    @Test
    fun anEmptyFileHasNoWaveform() {
        assertNull(WaveformSamples.fromWav(null))
        assertNull(WaveformSamples.fromWav(ByteArray(0)))
    }

    /** A minimal 16-bit PCM WAV: 44-byte header plus the samples. */
    private fun wav(samples: ShortArray, audioFormat: Int = 1): ByteArray {
        val dataBytes = samples.size * 2
        val out = ByteArray(44 + dataBytes)
        fun ascii(at: Int, value: String) = value.forEachIndexed { i, c ->
            out[at + i] = c.code.toByte()
        }
        fun int(at: Int, value: Int) {
            out[at] = value.toByte()
            out[at + 1] = (value shr 8).toByte()
            out[at + 2] = (value shr 16).toByte()
            out[at + 3] = (value shr 24).toByte()
        }
        fun short(at: Int, value: Int) {
            out[at] = value.toByte()
            out[at + 1] = (value shr 8).toByte()
        }
        ascii(0, "RIFF")
        int(4, 36 + dataBytes)
        ascii(8, "WAVE")
        ascii(12, "fmt ")
        int(16, 16)
        short(20, audioFormat)
        short(22, 1)
        int(24, 16_000)
        int(28, 32_000)
        short(32, 2)
        short(34, 16)
        ascii(36, "data")
        int(40, dataBytes)
        samples.forEachIndexed { i, sample ->
            short(44 + i * 2, sample.toInt() and 0xFFFF)
        }
        return out
    }
}
