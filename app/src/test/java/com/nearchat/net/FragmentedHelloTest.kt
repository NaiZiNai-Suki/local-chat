package com.nearchat.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression for the join timeout: HELLO is larger than the default 20-byte
 * chunk, so the host must reassemble the fragments before decoding it.
 */
class FragmentedHelloTest {

    @Test
    fun helloIsFragmentedThenReassemblesToTheOriginalPayload() {
        val hello = ProtocolCodec.Hello(
            version = 1,
            deviceId = 0x12345678,
            avatar = 2,
            name = "手表-ABCD",
            passHash = 0,
            roomId = 0x0BADF00D,
        )
        val frame = Frame(MsgType.HELLO, hello.deviceId, 0, 77, 0, 1, hello.encode())
        val chunks = Frames.split(frame, 20)
        assertTrue("HELLO 在默认 MTU 下必须跨多个分片", chunks.size >= 2)

        val reassembler = Reassembler()
        var payload: ByteArray? = null
        for (chunk in chunks) {
            val decoded = FrameCodec.decode(chunk)
            assertTrue(decoded is FrameCodec.Decoded.Ok)
            payload = reassembler.add((decoded as FrameCodec.Decoded.Ok).frame) ?: payload
        }

        assertNotNull("分片必须能重组成完整 payload", payload)
        assertEquals(hello, ProtocolCodec.Hello.decode(payload!!))
    }
}
