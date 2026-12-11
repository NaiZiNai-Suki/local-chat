package com.nearchat.session

import com.nearchat.data.model.RoomMode
import com.nearchat.net.AckCode
import com.nearchat.net.Frame
import com.nearchat.net.MsgType
import com.nearchat.net.ProtocolCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HostSessionTest {

    private fun host(capacity: Int = 6, passHash: Int = 0x1234) = HostSession(
        HostConfig(
            roomId = "room-1",
            roomName = "周末爬山",
            mode = RoomMode.DIRECT,
            passHash = passHash,
            host = ProtocolCodec.MemberInfo(1, "房主", 0, isHost = true, online = true),
            capacity = capacity,
        )
    )

    private fun hello(
        id: Int,
        name: String = "小雨",
        passHash: Int = 0x1234,
        roomId: Int = "room-1".hashCode(),
    ): Frame = Frame(
        type = MsgType.HELLO,
        src = id,
        dst = 0,
        msgId = 100 + id,
        seq = 0,
        total = 1,
        payload = ProtocolCodec.Hello(1, id, 2, name, passHash, roomId).encode(),
    )

    private fun ackOf(frames: List<Frame>): ProtocolCodec.HelloAck =
        ProtocolCodec.HelloAck.decode(frames.first { it.type == MsgType.HELLO_ACK }.payload)

    @Test
    fun correctHello_isAcceptedAndMemberListBroadcast() {
        val session = host()
        val out = session.onFrame(from = 7, frame = hello(7, "小雨"))

        assertEquals(AckCode.OK, ackOf(out).code)
        assertEquals(2, session.memberCount)
        assertEquals(2, out.count { it.type == MsgType.MEMBER_LIST })
        assertTrue(out.filter { it.type == MsgType.MEMBER_LIST }.all { it.dst == 1 || it.dst == 7 })
        assertEquals(listOf(7), session.drainEvents().map { (it as SessionEvent.Joined).member.id })
    }

    @Test
    fun wrongPasscode_isRejected() {
        val session = host()
        val out = session.onFrame(from = 7, frame = hello(7, passHash = 0x9999))

        assertEquals(AckCode.BAD_PASSCODE, ackOf(out).code)
        assertEquals(1, session.memberCount)
        assertEquals(AckCode.BAD_PASSCODE, (session.drainEvents().single() as SessionEvent.Rejected).code)
    }

    @Test
    fun wrongRoom_isRejected() {
        val session = host()
        val out = session.onFrame(from = 7, frame = hello(7, roomId = "other".hashCode()))
        assertEquals(AckCode.BAD_ROOM, ackOf(out).code)
    }

    @Test
    fun capacity_isEnforcedIncludingHost() {
        val session = host(capacity = 2)
        assertEquals(AckCode.OK, ackOf(session.onFrame(7, hello(7, "小雨"))).code)
        val third = session.onFrame(8, hello(8, "老王"))
        assertEquals(AckCode.FULL, ackOf(third).code)
        assertEquals(2, session.memberCount)
        assertEquals(AckCode.FULL, (session.drainEvents().filterIsInstance<SessionEvent.Rejected>().last()).code)
    }

    @Test
    fun duplicateHello_doesNotDuplicateMember() {
        val session = host()
        session.onFrame(7, hello(7, "小雨"))
        val out = session.onFrame(7, hello(7, "小雨二号"))
        assertEquals(AckCode.OK, ackOf(out).code)
        assertEquals(2, session.memberCount)
        assertEquals(1, session.drainEvents().count { it is SessionEvent.Joined })
        assertEquals("小雨二号", session.member(7)!!.name)
    }

    @Test
    fun bye_removesMemberAndNotifiesHost() {
        val session = host()
        session.onFrame(7, hello(7))
        session.drainEvents()
        val out = session.onFrame(7, Frame(MsgType.BYE, 7, 0, 1, 0, 1, ByteArray(0)))

        assertEquals(1, session.memberCount)
        assertEquals(1, out.size)
        assertEquals(1, out[0].dst)
        assertEquals(MsgType.MEMBER_LIST, out[0].type)
        assertEquals("bye", (session.drainEvents().single() as SessionEvent.Left).reason)
    }

    @Test
    fun ping_isAnsweredWithPong() {
        val session = host()
        val out = session.onFrame(7, Frame(MsgType.PING, 7, 0, 5, 0, 1, ByteArray(0)))
        assertEquals(MsgType.PONG, out.single().type)
        assertEquals(7, out.single().dst)
    }

    @Test
    fun memberListPayload_containsHostAndGuest() {
        val session = host()
        val out = session.onFrame(7, hello(7, "小雨"))
        val list = out.filter { it.type == MsgType.MEMBER_LIST && it.dst == 7 }.single()
        val members = ProtocolCodec.MemberList.decode(list.payload)
        assertEquals(2, members.size)
        assertNotNull(members.firstOrNull { it.id == 1 && it.isHost })
        assertNotNull(members.firstOrNull { it.id == 7 && it.name == "小雨" })
    }
}
