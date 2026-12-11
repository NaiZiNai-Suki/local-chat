package com.nearchat.session

import com.nearchat.data.model.RoomMode
import com.nearchat.net.Frame
import com.nearchat.net.MsgType
import com.nearchat.net.ProtocolCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateRouteTest {

    private fun host(): HostSession = HostSession(
        HostConfig(
            roomId = "room-1",
            roomName = "周末爬山",
            mode = RoomMode.DIRECT,
            passHash = 0,
            host = ProtocolCodec.MemberInfo(1, "房主", 0, true, true),
        )
    )

    private fun hello(id: Int): Frame = Frame(
        type = MsgType.HELLO,
        src = id,
        dst = 0,
        msgId = 1,
        seq = 0,
        total = 1,
        payload = ProtocolCodec.Hello(1, id, 0, "成员$id", 0, "room-1".hashCode()).encode(),
    )

    private fun joinedHost(vararg ids: Int): HostSession {
        val session = host()
        ids.forEach { session.onFrame(it, hello(it)) }
        session.drainEvents()
        return session
    }

    @Test
    fun hostRelaysPrivateToTarget() {
        val session = joinedHost(2, 3)
        val payload = "悄悄话".toByteArray()

        val out = session.onFrame(2, Frame(MsgType.PRIVATE, 2, 3, 7, 0, 1, payload))

        assertEquals(1, out.size)
        assertEquals(MsgType.PRIVATE, out[0].type)
        assertEquals(2, out[0].src)
        assertEquals(3, out[0].dst)
        assertEquals(7, out[0].msgId)
        assertArrayEquals(payload, out[0].payload)
    }

    @Test
    fun hostDeliversToItselfAndAcks() {
        val session = joinedHost(2)

        val out = session.onFrame(2, Frame(MsgType.PRIVATE, 2, 1, 8, 0, 1, "给房主".toByteArray()))

        assertEquals(1, out.size)
        assertEquals(MsgType.ACK, out[0].type)
        assertEquals(2, out[0].dst)
        assertEquals(8, out[0].msgId)
        val events = session.drainEvents()
        assertTrue(events.any { it is SessionEvent.Private && it.from == 2 && it.msgId == 8 })
    }

    @Test
    fun hostAcksUnknownTargetWithFailureCode() {
        val session = joinedHost(2)

        val out = session.onFrame(2, Frame(MsgType.PRIVATE, 2, 9, 10, 0, 1, "没人".toByteArray()))

        assertEquals(1, out.size)
        assertEquals(MsgType.ACK, out[0].type)
        assertEquals(10, out[0].msgId)
        assertEquals(1, out[0].payload.first().toInt())
    }

    @Test
    fun hostForwardsAckToSender() {
        val session = joinedHost(2, 3)

        val out = session.onFrame(3, Frame(MsgType.ACK, 3, 2, 12, 0, 1, ByteArray(0)))

        assertEquals(1, out.size)
        assertEquals(MsgType.ACK, out[0].type)
        assertEquals(2, out[0].dst)
        assertEquals(12, out[0].msgId)
        assertTrue(out[0].payload.isEmpty())
    }

    @Test
    fun duplicatePrivateIsStillAcked() {
        val session = joinedHost(2)
        val frame = Frame(MsgType.PRIVATE, 2, 1, 13, 0, 1, "重发".toByteArray())

        session.onFrame(2, frame)
        val second = session.onFrame(2, frame)

        assertEquals(1, second.size)
        assertEquals(MsgType.ACK, second[0].type)
    }

    @Test
    fun guestDrainsAckForSelf() {
        val guest = GuestSession(ProtocolCodec.Hello(1, 5, 0, "小雨", 0, "room-1".hashCode()))

        guest.onFrame(Frame(MsgType.ACK, 1, 5, 12, 0, 1, ByteArray(0)))

        assertEquals(listOf(12 to 0), guest.drainAcks())
        assertTrue(guest.drainAcks().isEmpty())
    }

    @Test
    fun guestIgnoresAckForOtherDevice() {
        val guest = GuestSession(ProtocolCodec.Hello(1, 5, 0, "小雨", 0, "room-1".hashCode()))

        guest.onFrame(Frame(MsgType.ACK, 1, 6, 12, 0, 1, ByteArray(0)))

        assertTrue(guest.drainAcks().isEmpty())
    }
}
