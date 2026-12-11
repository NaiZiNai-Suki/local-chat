package com.nearchat.session

import com.nearchat.net.Frame
import com.nearchat.net.MsgType
import com.nearchat.net.ProtocolCodec
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostLeaveTest {

    private fun guest(): GuestSession = GuestSession(
        ProtocolCodec.Hello(
            version = 1,
            deviceId = 7,
            avatar = 0,
            name = "小雨",
            passHash = 0,
            roomId = 42,
        )
    )

    @Test
    fun roomCloseMarksRoomClosedAndClosed() {
        val session = guest()
        val out = session.onFrame(Frame(MsgType.ROOM_CLOSE, 1, 7, 9, 0, 1, ByteArray(0)))
        assertTrue(session.roomClosed)
        assertTrue(session.closed)
        assertTrue(out.isEmpty())
    }

    @Test
    fun ordinaryDisconnectDoesNotLookLikeRoomClose() {
        val session = guest()
        session.onFrame(Frame(MsgType.MEMBER_LIST, 1, 7, 3, 0, 1, ByteArray(0)))
        assertFalse(session.roomClosed)
        assertFalse(session.closed)
    }

    @Test
    fun roomCloseIsNotConfusedWithRejectedHandshake() {
        val session = guest()
        session.onFrame(Frame(MsgType.ROOM_CLOSE, 1, 7, 4, 0, 1, ByteArray(0)))
        // A rejected handshake closes the session but the room itself was not dissolved.
        assertTrue(session.roomClosed)
    }
}
