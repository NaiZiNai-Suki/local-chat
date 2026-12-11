package com.nearchat.session

import com.nearchat.net.Frame
import com.nearchat.net.MsgType
import com.nearchat.net.ProtocolCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshSessionTest {

    private val roomKey = "room-1".hashCode()
    private val passHash = "1234".hashCode()

    private fun session(id: Int, name: String, room: Int = roomKey, pass: Int = passHash): MeshSession =
        MeshSession(
            self = ProtocolCodec.MemberInfo(id, name, 0, false, true),
            roomId = room,
            passHash = pass,
        )

    private fun Frame.ackCode(): Int = if (payload.isEmpty()) 0 else payload[0].toInt() and 0xFF

    @Test
    fun helloAddsMemberAndReturnsFullRoster() {
        val host = session(1, "阿杰")
        val guest = session(2, "小雨")

        val reply = host.onFrame(2, guest.helloFrame())

        assertTrue(reply.any { it.type == MsgType.HELLO_ACK })
        assertTrue(reply.any { it.type == MsgType.MEMBER_LIST })
        assertEquals(2, host.members().size)
        assertTrue(host.drainEvents().any { it is MeshSession.Event.Roster && it.members.size == 2 })
    }

    @Test
    fun wrongPasscodeIsRejected() {
        val host = session(1, "阿杰")
        val guest = session(2, "小雨", pass = "9999".hashCode())

        val ack = host.onFrame(2, guest.helloFrame()).first { it.type == MsgType.HELLO_ACK }

        assertEquals(2, ack.ackCode())
        assertEquals(1, host.members().size)
    }

    @Test
    fun textIsFloodedOnceAndEmitted() {
        val a = session(1, "阿杰")
        val b = session(2, "小雨")
        a.onFrame(2, b.helloFrame())

        val text = Frame(MsgType.TEXT, 2, 0, 11, 0, 1, "大家早".toByteArray())
        val first = a.onFrame(2, text)
        val again = a.onFrame(2, text)

        assertEquals(1, first.size)
        assertTrue(again.isEmpty())
        assertTrue(a.drainEvents().any { it is MeshSession.Event.Text && it.text == "大家早" })
    }

    @Test
    fun privateMessageReachesTargetThroughRelay() {
        val a = session(1, "阿杰")
        val b = session(2, "小雨")
        val c = session(3, "老王")
        a.onFrame(2, b.helloFrame())
        a.onFrame(3, c.helloFrame())
        b.onFrame(1, a.helloFrame())
        b.onFrame(3, c.helloFrame())
        c.onFrame(1, a.helloFrame())
        c.onFrame(2, b.helloFrame())

        val (frame, msgId) = a.localPrivate(3, "在吗")
        val toC = b.onFrame(1, frame)
        assertEquals(1, toC.size)

        val toB = c.onFrame(2, toC.first())
        assertEquals(1, toB.size)
        assertTrue(c.drainEvents().any { it is MeshSession.Event.Private && it.text == "在吗" })

        val toA = b.onFrame(3, toB.first())
        assertEquals(1, toA.size)
        a.onFrame(2, toA.first())

        assertTrue(a.drainEvents().any { it is MeshSession.Event.Ack && it.code == 0 && it.msgId == msgId })
    }

    @Test
    fun capacityIncludesSelf() {
        val host = session(1, "阿杰")
        repeat(5) { index ->
            val member = session(2 + index, "成员$index")
            assertEquals(0, host.onFrame(2 + index, member.helloFrame()).first().ackCode())
        }
        val overflow = session(9, "第七人")

        val ack = host.onFrame(9, overflow.helloFrame()).first { it.type == MsgType.HELLO_ACK }

        assertEquals(1, ack.ackCode())
        assertFalse(host.members().any { it.id == 9 })
    }

    @Test
    fun peerDownMarksMemberOffline() {
        val host = session(1, "阿杰")
        val guest = session(2, "小雨")
        host.onFrame(2, guest.helloFrame())
        // drain the roster event emitted by the handshake
        host.drainEvents()

        host.onPeerDown(2)

        val roster = host.drainEvents().first() as MeshSession.Event.Roster
        assertFalse(roster.members.first { it.id == 2 }.online)
    }
}
