package com.nearchat.session

import com.nearchat.data.model.RoomMode
import com.nearchat.net.AckCode
import com.nearchat.net.Frame
import com.nearchat.net.FrameCodec
import com.nearchat.net.MsgType
import com.nearchat.net.ProtocolCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end handshake over the real byte format: encode a frame, decode it and
 * hand it to the state machine.
 */
class HandshakeWireTest {

    private val host = HostSession(
        HostConfig(
            roomId = "room-77",
            roomName = "周末爬山",
            mode = RoomMode.RELAY,
            passHash = 0xABCD,
            host = ProtocolCodec.MemberInfo(1, "房主", 0, isHost = true, online = true),
        )
    )

    private fun wire(frame: Frame): Frame {
        val encoded = FrameCodec.encode(frame)
        val decoded = FrameCodec.decode(encoded) as FrameCodec.Decoded.Ok
        return decoded.frame
    }

    private fun deliver(frames: List<Frame>, guests: Map<Int, GuestSession>) {
        frames.forEach { frame ->
            guests[frame.dst]?.onFrame(wire(frame))
        }
    }

    @Test
    fun guestHandshake_overWire_isAccepted() {
        val guest = GuestSession(
            ProtocolCodec.Hello(
                version = 1,
                deviceId = 7,
                avatar = 3,
                name = "小雨",
                passHash = 0xABCD,
                roomId = "room-77".hashCode(),
            )
        )

        val outbound = host.onFrame(7, wire(guest.helloFrame()))
        assertTrue(outbound.isNotEmpty())
        outbound.forEach { guest.onFrame(wire(it)) }

        assertTrue(guest.isAccepted())
        assertEquals(AckCode.OK, guest.ack!!.code)
        assertEquals(2, guest.members.size)
        assertEquals("周末爬山", guest.ack!!.roomName)
        assertEquals(2, host.memberCount)
    }

    @Test
    fun guestHandshake_badPasscode_closesGuest() {
        val guest = GuestSession(
            ProtocolCodec.Hello(1, 8, 1, "老王", 0x0000, "room-77".hashCode())
        )
        host.onFrame(8, wire(guest.helloFrame())).forEach { guest.onFrame(wire(it)) }

        assertEquals(AckCode.BAD_PASSCODE, guest.ack!!.code)
        assertTrue(guest.closed)
        assertTrue(!guest.isAccepted())
        assertEquals(1, host.memberCount)
    }

    @Test
    fun threeDevices_seeEachOtherInMemberList() {
        val guests = (7..8).map { id ->
            GuestSession(ProtocolCodec.Hello(1, id, id - 6, "成员$id", 0xABCD, "room-77".hashCode()))
        }.associateBy { it.helloFrame().src }

        guests.forEach { (id, guest) ->
            deliver(host.onFrame(id, wire(guest.helloFrame())), guests)
        }

        assertEquals(3, host.memberCount)
        guests.values.forEach { guest ->
            assertEquals(3, guest.members.size)
            assertTrue(guest.members.any { it.name == "房主" })
        }
    }

    @Test
    fun roomClose_isPropagated() {
        val guest = GuestSession(ProtocolCodec.Hello(1, 7, 0, "小雨", 0xABCD, "room-77".hashCode()))
        host.onFrame(7, wire(guest.helloFrame())).forEach { guest.onFrame(wire(it)) }
        assertEquals(2, guest.members.size)

        guest.onFrame(Frame(MsgType.ROOM_CLOSE, 1, 7, 99, 0, 1, ByteArray(0)))
        assertTrue(guest.closed)
    }
}
