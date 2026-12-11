package com.nearchat.net

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameCodecTest {

    private fun frame(type: Int = MsgType.TEXT, payload: ByteArray = "hello".toByteArray()) =
        Frame(type, src = 7, dst = 0, msgId = 42, seq = 0, total = 1, payload = payload)

    @Test
    fun roundTrip_preservesAllFields() {
        val original = frame()
        val encoded = FrameCodec.encode(original)
        assertEquals(FrameCodec.HEADER_SIZE + 5 + FrameCodec.CRC_SIZE, encoded.size)

        val decoded = FrameCodec.decode(encoded) as FrameCodec.Decoded.Ok
        assertEquals(FrameCodec.HEADER_SIZE + 5 + FrameCodec.CRC_SIZE, decoded.consumed)
        assertEquals(original, decoded.frame)
    }

    @Test
    fun roundTrip_chinesePayload() {
        val text = "周末爬山，山脚集合"
        val original = frame(payload = text.toByteArray(Charsets.UTF_8))
        val decoded = FrameCodec.decode(FrameCodec.encode(original)) as FrameCodec.Decoded.Ok
        assertEquals(text, decoded.frame.payload.toString(Charsets.UTF_8))
    }

    @Test
    fun decode_partialHeader_returnsNeedMore() {
        val encoded = FrameCodec.encode(frame())
        assertTrue(FrameCodec.decode(encoded.copyOf(10)) is FrameCodec.Decoded.NeedMore)
    }

    @Test
    fun decode_truncatedPayload_returnsNeedMore() {
        val encoded = FrameCodec.encode(frame())
        assertTrue(FrameCodec.decode(encoded.copyOf(encoded.size - 1)) is FrameCodec.Decoded.NeedMore)
    }

    @Test
    fun decode_corruptedCrc_isRejected() {
        val encoded = FrameCodec.encode(frame())
        encoded[FrameCodec.HEADER_SIZE] = 'X'.code.toByte()
        val result = FrameCodec.decode(encoded)
        assertTrue(result is FrameCodec.Decoded.Bad)
    }

    @Test
    fun decode_badMagic_isRejected() {
        val encoded = FrameCodec.encode(frame())
        encoded[0] = 0
        assertTrue(FrameCodec.decode(encoded) is FrameCodec.Decoded.Bad)
    }

    @Test
    fun crc16_matchesKnownVector() {
        // CRC-16/CCITT-FALSE of "123456789" is 0x29B1.
        assertEquals(0x29B1, FrameCodec.crc16("123456789".toByteArray(), 0, 9))
    }

    @Test
    fun encode_rejectsOversizedPayload() {
        val big = ByteArray(FrameCodec.MAX_PAYLOAD + 1)
        try {
            FrameCodec.encode(frame(payload = big))
            throw AssertionError("expected failure")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("payload too big"))
        }
    }

    @Test
    fun multipleFrames_decodedBackToBack() {
        val first = FrameCodec.encode(frame(payload = "a".toByteArray()))
        val second = FrameCodec.encode(frame(type = MsgType.PING))
        val stream = first + second
        val one = FrameCodec.decode(stream) as FrameCodec.Decoded.Ok
        val two = FrameCodec.decode(stream, one.consumed) as FrameCodec.Decoded.Ok
        assertArrayEquals("a".toByteArray(), one.frame.payload)
        assertEquals(MsgType.PING, two.frame.type)
    }
}
