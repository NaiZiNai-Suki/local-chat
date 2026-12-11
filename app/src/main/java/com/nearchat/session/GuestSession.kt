package com.nearchat.session

import com.nearchat.net.AckCode
import com.nearchat.net.Frame
import com.nearchat.net.MsgType
import com.nearchat.net.ProtocolCodec

/**
 * Member side of the handshake. Feed every frame the host sends; check [ack]
 * for the outcome and [members] for the latest roster.
 */
class GuestSession(private val hello: ProtocolCodec.Hello) {

    var ack: ProtocolCodec.HelloAck? = null
        private set

    var members: List<ProtocolCodec.MemberInfo> = emptyList()
        private set

    var closed: Boolean = false
        private set

    /** True when the host explicitly dissolved the room (as opposed to a broken link). */
    var roomClosed: Boolean = false
        private set

    private var nextMsgId = 1
    private val incoming = ArrayList<Frame>()
    private val acked = ArrayList<Pair<Int, Int>>()
    private val seenText = LinkedHashSet<Long>()

    /** Text/private frames received from the host since the last drain. */
    fun drainIncoming(): List<Frame> {
        val copy = incoming.toList()
        incoming.clear()
        return copy
    }

    /** Delivery acknowledgements for private messages we sent (msgId to code). */
    fun drainAcks(): List<Pair<Int, Int>> {
        val copy = acked.toList()
        acked.clear()
        return copy
    }

    fun helloFrame(): Frame = Frame(
        type = MsgType.HELLO,
        src = hello.deviceId,
        dst = 0,
        msgId = nextMsgId++,
        seq = 0,
        total = 1,
        payload = hello.encode(),
    )

    fun onFrame(frame: Frame): List<Frame> = when (frame.type) {
        MsgType.HELLO_ACK -> {
            val ack = try {
                ProtocolCodec.HelloAck.decode(frame.payload)
            } catch (error: Exception) {
                null
            }
            if (ack != null) {
                this.ack = ack
                if (ack.code != AckCode.OK) closed = true
            }
            emptyList()
        }
        MsgType.MEMBER_LIST -> {
            members = try {
                ProtocolCodec.MemberList.decode(frame.payload)
            } catch (error: Exception) {
                members
            }
            emptyList()
        }
        MsgType.TEXT -> {
            if (!isDuplicate(frame)) incoming.add(frame)
            emptyList()
        }
        MsgType.PRIVATE -> {
            if (!isDuplicate(frame)) incoming.add(frame)
            listOf(
                Frame(MsgType.ACK, hello.deviceId, frame.src, frame.msgId, 0, 1, ByteArray(0))
            )
        }
        MsgType.ACK -> {
            if (frame.dst == hello.deviceId) {
                val code = frame.payload.firstOrNull()?.toInt()?.and(0xFF) ?: 0
                acked.add(frame.msgId to code)
            }
            emptyList()
        }
        MsgType.PING -> listOf(
            Frame(MsgType.PONG, hello.deviceId, frame.src, nextMsgId++, 0, 1, ByteArray(0))
        )
        MsgType.ROOM_CLOSE -> {
            closed = true
            roomClosed = true
            emptyList()
        }
        else -> emptyList()
    }

    fun isAccepted(): Boolean = ack?.code == AckCode.OK

    private fun isDuplicate(frame: Frame): Boolean {
        val key = (frame.src.toLong() shl 32) or (frame.msgId.toLong() and 0xFFFF_FFFFL)
        if (!seenText.add(key)) return true
        if (seenText.size > 512) seenText.remove(seenText.first())
        return false
    }
}
