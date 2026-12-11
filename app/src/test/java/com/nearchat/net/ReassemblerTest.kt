package com.nearchat.net

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReassemblerTest {

    private fun part(msgId: Int, seq: Int, total: Int, text: String) =
        Frame(MsgType.TEXT, src = 9, dst = 0, msgId = msgId, seq = seq, total = total, payload = text.toByteArray())

    @Test
    fun inOrder_piecesAreJoined() {
        val reassembler = Reassembler()
        assertNull(reassembler.add(part(1, 0, 3, "a")))
        assertNull(reassembler.add(part(1, 1, 3, "b")))
        val full = reassembler.add(part(1, 2, 3, "c"))
        assertEquals("abc", full!!.toString(Charsets.UTF_8))
        assertEquals(0, reassembler.pendingCount())
    }

    @Test
    fun outOfOrder_piecesAreJoined() {
        val reassembler = Reassembler()
        assertNull(reassembler.add(part(2, 2, 3, "c")))
        assertNull(reassembler.add(part(2, 0, 3, "a")))
        val full = reassembler.add(part(2, 1, 3, "b"))
        assertEquals("abc", full!!.toString(Charsets.UTF_8))
    }

    @Test
    fun duplicatePiece_isIgnored() {
        val reassembler = Reassembler()
        reassembler.add(part(3, 0, 2, "a"))
        reassembler.add(part(3, 0, 2, "a"))
        val full = reassembler.add(part(3, 1, 2, "b"))
        assertEquals("ab", full!!.toString(Charsets.UTF_8))
    }

    @Test
    fun missingPiece_keepsWaitingThenTimesOut() {
        val reassembler = Reassembler(timeoutMs = 1000)
        reassembler.add(part(4, 0, 2, "a"), now = 0)
        assertEquals(1, reassembler.pendingCount())
        reassembler.prune(now = 5000)
        assertEquals(0, reassembler.pendingCount())
    }

    @Test
    fun differentMessages_doNotMix() {
        val reassembler = Reassembler()
        reassembler.add(part(5, 0, 2, "a"))
        reassembler.add(part(6, 0, 2, "x"))
        val other = reassembler.add(part(6, 1, 2, "y"))
        assertEquals("xy", other!!.toString(Charsets.UTF_8))
        val full = reassembler.add(part(5, 1, 2, "b"))
        assertEquals("ab", full!!.toString(Charsets.UTF_8))
    }

    @Test
    fun multiByteUtf8_splitAcrossPieces_isPreserved() {
        val text = "中文消息"
        val bytes = text.toByteArray(Charsets.UTF_8)
        val reassembler = Reassembler()
        reassembler.add(
            Frame(MsgType.TEXT, 1, 0, 7, 0, 2, bytes.copyOfRange(0, 4))
        )
        val rest = reassembler.add(
            Frame(MsgType.TEXT, 1, 0, 7, 1, 2, bytes.copyOfRange(4, bytes.size))
        )
        assertArrayEquals(bytes, rest)
        assertEquals(text, rest!!.toString(Charsets.UTF_8))
    }
}
