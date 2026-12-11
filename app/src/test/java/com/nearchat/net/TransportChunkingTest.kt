package com.nearchat.net

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/**
 * The wire format must survive being sliced at the BLE MTU: every physical write/notification
 * is at most mtu-3 bytes, and the receiver must still rebuild the logical frames.
 */
class TransportChunkingTest {

    private fun decodeAll(chunks: List<ByteArray>): List<Frame> {
        val buffer = ByteArrayOutputStream()
        val frames = mutableListOf<Frame>()
        chunks.forEach { chunk ->
            buffer.write(chunk)
            val bytes = buffer.toByteArray()
            var offset = 0
            while (true) {
                when (val decoded = FrameCodec.decode(bytes, offset)) {
                    is FrameCodec.Decoded.Ok -> {
                        frames += decoded.frame
                        offset += decoded.consumed
                    }
                    else -> break
                }
            }
            buffer.reset()
            buffer.write(bytes, offset, bytes.size - offset)
        }
        return frames
    }

    @Test
    fun singleFrameSlicedAtMtuStillDecodes() {
        val payload = ByteArray(60) { it.toByte() }
        val frame = Frame(MsgType.HELLO, 1, 2, 3, 0, 1, payload)

        val encoded = Frames.encodeSegments(frame)
        assertEquals(1, encoded.size)

        val chunks = encoded[0].toList().chunked(20) { it.toByteArray() }
        assertTrue(chunks.all { it.size <= 20 })

        val frames = decodeAll(chunks)
        assertEquals(1, frames.size)
        assertArrayEquals(payload, frames[0].payload)
        assertEquals(frame.msgId, frames[0].msgId)
    }

    @Test
    fun largePayloadIsSegmentedAndEveryChunkFitsMtu() {
        val payload = ByteArray(450) { (it % 251).toByte() }
        val frame = Frame(MsgType.TEXT, 7, 0, 42, 0, 1, payload)

        val segments = Frames.encodeSegments(frame)
        assertEquals(3, segments.size)

        val chunks = segments.flatMap { segment ->
            segment.toList().chunked(20) { it.toByteArray() }
        }
        assertTrue(chunks.all { it.size <= 20 })

        val frames = decodeAll(chunks)
        assertEquals(3, frames.size)
        assertArrayEquals(payload, frames.flatMap { it.payload.toList() }.toByteArray())
    }
}
