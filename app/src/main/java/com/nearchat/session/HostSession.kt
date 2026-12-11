package com.nearchat.session

import com.nearchat.data.model.RoomMode
import com.nearchat.net.AckCode
import com.nearchat.net.Frame
import com.nearchat.net.MsgType
import com.nearchat.net.ProtocolCodec

data class HostConfig(
    val roomId: String,
    val roomName: String,
    val mode: RoomMode,
    val passHash: Int,
    val host: ProtocolCodec.MemberInfo,
    val capacity: Int = 6,
    val protocolVersion: Int = 1,
)

sealed interface SessionEvent {
    data class Joined(val member: ProtocolCodec.MemberInfo) : SessionEvent
    data class Left(val member: ProtocolCodec.MemberInfo, val reason: String) : SessionEvent
    data class Rejected(val peer: Int, val code: Int) : SessionEvent
    data class Text(val from: Int, val msgId: Int, val payload: ByteArray) : SessionEvent
    data class Private(val from: Int, val msgId: Int, val payload: ByteArray) : SessionEvent
    data class PrivateAck(val msgId: Int, val code: Int) : SessionEvent
}

/**
 * Host/relay state machine. It is deliberately synchronous: the BLE layer feeds
 * frames in and writes the returned frames out, which makes the handshake easy
 * to unit test without radios.
 */
class HostSession(
    private val config: HostConfig,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val members = LinkedHashMap<Int, ProtocolCodec.MemberInfo>()
    private val pendingEvents = ArrayList<SessionEvent>()
    private var nextMsgId = 1
    private var closed = false
    private val seenText = LinkedHashSet<Long>()

    init {
        members[config.host.id] = config.host.copy(isHost = true, online = true)
    }

    val roomClosed: Boolean get() = closed
    val memberCount: Int get() = members.size

    fun members(): List<ProtocolCodec.MemberInfo> = members.values.toList()

    fun member(id: Int): ProtocolCodec.MemberInfo? = members[id]

    fun drainEvents(): List<SessionEvent> {
        val copy = pendingEvents.toList()
        pendingEvents.clear()
        return copy
    }

    /** Returns the frames that should be written to the peer [from]. */
    fun onFrame(from: Int, frame: Frame): List<Frame> {
        if (closed) return emptyList()
        return when (frame.type) {
            MsgType.HELLO -> onHello(from, frame)
            MsgType.TEXT -> onText(from, frame)
            MsgType.PRIVATE -> onPrivate(from, frame)
            MsgType.ACK -> onAck(from, frame)
            MsgType.PING -> listOf(frame(MsgType.PONG, from, ByteArray(0)))
            MsgType.BYE -> {
                val existing = members.remove(from)
                if (existing != null) {
                    pendingEvents.add(SessionEvent.Left(existing, "bye"))
                    broadcastMemberList()
                } else {
                    emptyList()
                }
            }
            else -> emptyList()
        }
    }

    fun onDisconnected(peerId: Int) {
        val existing = members.remove(peerId)
        if (existing != null) {
            pendingEvents.add(SessionEvent.Left(existing, "disconnected"))
            // The caller still owns the transports; it can push the new list.
        }
    }

    private fun onHello(from: Int, frame: Frame): List<Frame> {
        val hello = try {
            ProtocolCodec.Hello.decode(frame.payload)
        } catch (error: Exception) {
            return listOf(ack(from, AckCode.VERSION))
        }

        if (hello.version != config.protocolVersion) {
            pendingEvents.add(SessionEvent.Rejected(from, AckCode.VERSION))
            return listOf(ack(from, AckCode.VERSION))
        }
        if (hello.roomId != config.roomId.hashCode()) {
            pendingEvents.add(SessionEvent.Rejected(from, AckCode.BAD_ROOM))
            return listOf(ack(from, AckCode.BAD_ROOM))
        }
        if (hello.passHash != config.passHash) {
            pendingEvents.add(SessionEvent.Rejected(from, AckCode.BAD_PASSCODE))
            return listOf(ack(from, AckCode.BAD_PASSCODE))
        }

        val already = members[hello.deviceId]
        if (already == null && members.size >= config.capacity) {
            pendingEvents.add(SessionEvent.Rejected(from, AckCode.FULL))
            return listOf(ack(from, AckCode.FULL))
        }

        val member = ProtocolCodec.MemberInfo(
            id = hello.deviceId,
            name = hello.name,
            avatar = hello.avatar,
            isHost = hello.deviceId == config.host.id,
            online = true,
        )
        val isNew = already == null
        members[hello.deviceId] = member
        if (isNew) pendingEvents.add(SessionEvent.Joined(member))

        val out = ArrayList<Frame>()
        out.add(ack(from, AckCode.OK))
        out.addAll(broadcastMemberList())
        return out
    }

    private fun onText(from: Int, frame: Frame): List<Frame> {
        if (members[from] == null || isDuplicate(from, frame.msgId)) return emptyList()
        pendingEvents.add(SessionEvent.Text(from, frame.msgId, frame.payload))
        // Relay the original sender id and message id so receivers can dedupe.
        return members.keys
            .filter { it != from && it != config.host.id }
            .map { Frame(MsgType.TEXT, from, it, frame.msgId, 0, 1, frame.payload) }
    }

    private fun onPrivate(from: Int, frame: Frame): List<Frame> {
        if (members[from] == null) return emptyList()
        val duplicate = isDuplicate(from, frame.msgId)
        if (frame.dst == config.host.id) {
            if (!duplicate) {
                pendingEvents.add(SessionEvent.Private(from, frame.msgId, frame.payload))
            }
            // Always acknowledge, so retries stop even for duplicates.
            return listOf(deliveryAck(from, frame.msgId, 0))
        }
        if (duplicate) return emptyList()
        members[frame.dst] ?: return listOf(deliveryAck(from, frame.msgId, 1))
        return listOf(Frame(MsgType.PRIVATE, from, frame.dst, frame.msgId, 0, 1, frame.payload))
    }

    private fun onAck(from: Int, frame: Frame): List<Frame> {
        if (frame.dst == config.host.id) {
            pendingEvents.add(SessionEvent.PrivateAck(frame.msgId, ackCode(frame.payload)))
            return emptyList()
        }
        val target = members[frame.dst] ?: return emptyList()
        return listOf(Frame(MsgType.ACK, from, target.id, frame.msgId, 0, 1, frame.payload))
    }

    private fun deliveryAck(to: Int, msgId: Int, code: Int): Frame = Frame(
        MsgType.ACK,
        config.host.id,
        to,
        msgId,
        0,
        1,
        if (code == 0) ByteArray(0) else byteArrayOf(code.toByte()),
    )

    private fun ackCode(payload: ByteArray): Int =
        payload.firstOrNull()?.toInt()?.and(0xFF) ?: 0

    private fun isDuplicate(from: Int, msgId: Int): Boolean {
        val key = (from.toLong() shl 32) or (msgId.toLong() and 0xFFFF_FFFFL)
        if (!seenText.add(key)) return true
        if (seenText.size > 512) seenText.remove(seenText.first())
        return false
    }

    private fun ack(to: Int, code: Int): Frame =
        frame(
            MsgType.HELLO_ACK,
            to,
            ProtocolCodec.HelloAck(
                code = code,
                mode = if (config.mode == RoomMode.RELAY) 1 else 0,
                memberCount = members.size,
                hostId = config.host.id,
                roomName = config.roomName,
            ).encode()
        )

    private fun broadcastMemberList(): List<Frame> {
        val payload = ProtocolCodec.MemberList.encode(members.values.toList())
        return members.keys.map { frame(MsgType.MEMBER_LIST, it, payload) }
    }

    private fun frame(type: Int, dst: Int, payload: ByteArray): Frame =
        Frame(type, config.host.id, dst, nextMsgId++, 0, 1, payload)

    fun closeRoom(reason: String) {
        closed = true
        pendingEvents.add(SessionEvent.Left(config.host, reason))
    }

    fun now(): Long = clock()
}
