package com.nearchat.session

import com.nearchat.data.model.RoomMode
import com.nearchat.net.AckCode
import com.nearchat.net.Frame
import com.nearchat.net.MsgType
import com.nearchat.net.ProtocolCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupTextTest {

    private fun host(): HostSession = HostSession(
        HostConfig(
            roomId = "room-1",
            roomName = "周末爬山",
            mode = RoomMode.DIRECT,
            passHash = 0,
            host = ProtocolCodec.MemberInfo(1, "房主", 0, true, true),
        )
    )

    private fun hello(id: Int, name: String, roomId: String = "room-1"): Frame =
        Frame(
            type = MsgType.HELLO,
            src = id,
            dst = 0,
            msgId = 1,
            seq = 0,
            total = 1,
            payload = ProtocolCodec.Hello(1, id, 0, name, 0, roomId.hashCode()).encode(),
        )

    private fun joinedHost(vararg ids: Int): HostSession {
        val session = host()
        ids.forEachIndexed { index, id ->
            session.onFrame(id, hello(id, "成员$id"))
        }
        session.drainEvents()
        return session
    }

    @Test
    fun hostRelaysTextToEveryoneExceptSender() {
        val session = joinedHost(2, 3)
        val payload = "马上到".toByteArray()

        val out = session.onFrame(2, Frame(MsgType.TEXT, 2, 0, 7, 0, 1, payload))

        assertEquals(1, out.size)
        assertEquals(3, out[0].dst)
        assertEquals(2, out[0].src)
        assertEquals(7, out[0].msgId)
        assertArrayEquals(payload, out[0].payload)
    }

    @Test
    fun hostEmitsTextEventForPersistence() {
        val session = joinedHost(2)
        session.onFrame(2, Frame(MsgType.TEXT, 2, 0, 9, 0, 1, "在吗".toByteArray()))

        val events = session.drainEvents()
        assertTrue(events.any { it is SessionEvent.Text && it.from == 2 })
    }

    @Test
    fun hostIgnoresTextFromUnknownDevice() {
        val session = host()
        val out = session.onFrame(99, Frame(MsgType.TEXT, 99, 0, 1, 0, 1, "hi".toByteArray()))
        assertTrue(out.isEmpty())
    }

    @Test
    fun guestCollectsIncomingText() {
        val guest = GuestSession(ProtocolCodec.Hello(1, 5, 0, "小雨", 0, "room-1".hashCode()))
        guest.onFrame(Frame(MsgType.TEXT, 2, 5, 11, 0, 1, "你好".toByteArray()))

        val incoming = guest.drainIncoming()
        assertEquals(1, incoming.size)
        assertEquals(2, incoming[0].src)
        assertEquals("你好", String(incoming[0].payload))
        assertTrue(guest.drainIncoming().isEmpty())
    }

    @Test
    fun guestAcksPrivateMessages() {
        val guest = GuestSession(ProtocolCodec.Hello(1, 5, 0, "小雨", 0, "room-1".hashCode()))
        val out = guest.onFrame(Frame(MsgType.PRIVATE, 2, 5, 12, 0, 1, "悄悄话".toByteArray()))

        assertEquals(1, out.size)
        assertEquals(MsgType.ACK, out[0].type)
        assertEquals(2, out[0].dst)
        assertEquals(12, out[0].msgId)
        assertEquals(1, guest.drainIncoming().size)
    }

    @Test
    fun hostIgnoresDuplicateText() {
        val session = joinedHost(2, 3)
        val payload = "在吗".toByteArray()
        val first = session.onFrame(2, Frame(MsgType.TEXT, 2, 0, 21, 0, 1, payload))
        val second = session.onFrame(2, Frame(MsgType.TEXT, 2, 0, 21, 0, 1, payload))

        assertEquals(1, first.size)
        assertTrue(second.isEmpty())
    }

    @Test
    fun guestIgnoresDuplicateText() {
        val guest = GuestSession(ProtocolCodec.Hello(1, 5, 0, "小雨", 0, "room-1".hashCode()))
        val frame = Frame(MsgType.TEXT, 2, 5, 22, 0, 1, "重复".toByteArray())

        guest.onFrame(frame)
        guest.onFrame(frame)

        assertEquals(1, guest.drainIncoming().size)
    }

    @Test
    fun hostAckCodeForFullRoomIsRejection() {
        val session = joinedHost(2, 3, 4, 5, 6)
        val out = session.onFrame(7, hello(7, "第七人"))
        assertEquals(AckCode.FULL, ProtocolCodec.HelloAck.decode(out[0].payload).code)
    }
}
