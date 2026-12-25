package io.github.xiiiblue.hivemobile

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceRecorderTest {
    @Test fun clampDurationBounds() {
        assertEquals(5, VoiceAudioFormat.clampDurationSeconds(1))
        assertEquals(60, VoiceAudioFormat.clampDurationSeconds(60))
        assertEquals(60, VoiceAudioFormat.clampDurationSeconds(120))
        assertEquals(1_920_000, VoiceAudioFormat.maxPcmBytes(60))
    }

    @Test fun encodePcm16WavProducesValidHeaderAndBase64() {
        val pcm = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05, 0x06)
        val wav = VoiceAudioFormat.encodePcm16Wav(pcm, 16_000)
        assertEquals(50, wav.size)
        assertEquals("RIFF", String(wav, 0, 4))
        assertEquals("WAVE", String(wav, 8, 4))
        assertEquals("fmt ", String(wav, 12, 4))
        assertEquals("data", String(wav, 36, 4))
        val header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(42, header.getInt(4))
        assertEquals(1.toShort(), header.getShort(20))
        assertEquals(1.toShort(), header.getShort(22))
        assertEquals(16_000, header.getInt(24))
        assertEquals(32_000, header.getInt(28))
        assertEquals(2.toShort(), header.getShort(32))
        assertEquals(16.toShort(), header.getShort(34))
        assertEquals(6, header.getInt(40))
        for (i in pcm.indices) {
            assertEquals(pcm[i], wav[44 + i])
        }
        val decoded = Base64.getDecoder().decode(VoiceAudioFormat.encodePcm16WavBase64(pcm))
        assertEquals(wav.toList(), decoded.toList())
    }

    @Test fun computePcm16LevelHandlesSilenceAndSignal() {
        assertEquals(0f, VoiceAudioFormat.computePcm16Level(ShortArray(0), 0), 0.0001f)
        assertEquals(0f, VoiceAudioFormat.computePcm16Level(ShortArray(128), 128), 0.0001f)
        val loud = ShortArray(128) { 16_000 }
        val level = VoiceAudioFormat.computePcm16Level(loud, loud.size)
        assertTrue(level in 0.9f..1.0f)
    }
}
