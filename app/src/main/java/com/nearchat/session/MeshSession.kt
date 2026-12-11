package com.nearchat.session

import com.nearchat.net.Frame
import com.nearchat.net.MsgType
import com.nearchat.net.ProtocolCodec

/**
 * Pure routing state for a fully connected (mesh) room.
 *
 * Every node relays frames it receives to its other links, so the room works even when
 * the host disappears. The class only deals with frames; the radio layer owns the links.
 */
class MeshSession(
    val self: ProtocolCodec.MemberInfo,
    private val roomId: Int,
    private val passHash: Int,
    private val capacity: Int = 6,
) {

    sealed interface Event {
        data class Roster(val members: List<ProtocolCodec.MemberInfo>) : Event
        data class Text(val from: Int, val msgId: Int, val text: String) : Event
        data class Private(val from: Int, val msgId: Int, val text: String) : Event
        data class Ack(val msgId: Int, val code: Int) : Event
        data object Closed : Event
    }

    private val members = LinkedHashMap<Int, ProtocolCodec.MemberInfo>()
    private val seen = LinkedHashSet<Long>()
    private val events = ArrayList<Event>()
    private var msgSeq = 1

    init {
        members[self.id] = self
    }

    fun members(): List<ProtocolCodec.MemberInfo> = members.values.toList()

    fun drainEvents(): List<Event> {
        val out = events.toList()
        events.clear()
        return out
    }

    fun helloFrame(): Frame = Frame(
        MsgType.HELLO,
        self.id,
        0,
        0,
        0,
        1,
        ProtocolCodec.Hello(1, self.id, self.avatar, self.name, passHash, roomId).encode(),
    )

    fun localText(text: String): Pair<Frame, Int> {
        val msgId = msgSeq++
        return Frame(MsgType.TEXT, self.id, 0, msgId, 0, 1, text.toByteArray(Charsets.UTF_8)) to msgId
    }

    fun localPrivate(dst: Int, text: String): Pair<Frame, Int> {
        val msgId = msgSeq++
        return Frame(MsgType.PRIVATE, self.id, dst, msgId, 0, 1, text.toByteArray(Charsets.UTF_8)) to msgId
    }

    fun resendPrivate(msgId: Int, dst: Int, text: String): Frame =
        Frame(MsgType.PRIVATE, self.id, dst, msgId, 0, 1, text.toByteArray(Charsets.UTF_8))

    /** Handles one inbound frame; returns frames that the radio should flood to other links. */
    fun onFrame(from: Int, frame: Frame): List<Frame> = when (frame.type) {
        MsgType.HELLO -> onHello(from, frame)
        MsgType.HELLO_ACK -> onHelloAck(frame)
        MsgType.MEMBER_LIST -> onMemberList(frame)
        MsgType.TEXT -> onText(from, frame)
        MsgType.PRIVATE -> onPrivate(from, frame)
        MsgType.ACK -> onAck(frame)
        MsgType.PING -> emptyList()
        MsgType.PONG -> emptyList()
        MsgType.BYE -> onBye(frame)
        MsgType.ROOM_CLOSE -> {
            events.add(Event.Closed)
            emptyList()
        }
        else -> emptyList()
    }

    fun onPeerDown(id: Int) {
        val member = members[id] ?: return
        if (id == self.id) return
        members[id] = member.copy(online = false)
        events.add(Event.Roster(members()))
    }

    private fun onHello(from: Int, frame: Frame): List<Frame> {
        val hello = runCatching { ProtocolCodec.Hello.decode(frame.payload) }.getOrNull()
            ?: return emptyList()
        val code = when {
            hello.roomId != roomId -> AckCode.BAD_ROOM
            hello.passHash != passHash -> AckCode.BAD_PASSCODE
            members.size >= capacity && hello.deviceId !in members -> AckCode.FULL
            else -> AckCode.OK
        }
        if (code != AckCode.OK) return listOf(helloAck(code))
        val known = members[hello.deviceId]
        members[hello.deviceId] = ProtocolCodec.MemberInfo(
            id = hello.deviceId,
            name = hello.name,
            avatar = hello.avatar,
            isHost = known?.isHost ?: false,
            online = true,
        )
        events.add(Event.Roster(members()))
        return listOf(helloAck(AckCode.OK), rosterFrame())
    }

    private fun onHelloAck(frame: Frame): List<Frame> {
        val ack = runCatching { ProtocolCodec.HelloAck.decode(frame.payload) }.getOrNull()
            ?: return emptyList()
        if (ack.code != AckCode.OK) events.add(Event.Closed)
        return emptyList()
    }

    private fun onMemberList(frame: Frame): List<Frame> {
        val incoming = runCatching { ProtocolCodec.MemberList.decode(frame.payload) }.getOrNull()
            ?: return emptyList()
        var changed = false
        incoming.forEach { member ->
            if (member.id == self.id) return@forEach
            val old = members[member.id]
            if (old != member) {
                members[member.id] = member
                changed = true
            }
        }
        if (changed) events.add(Event.Roster(members()))
        return emptyList()
    }

    private fun onText(from: Int, frame: Frame): List<Frame> {
        if (members[from] == null) return emptyList()
        if (isDuplicate(from, frame.msgId)) return emptyList()
        events.add(Event.Text(from, frame.msgId, String(frame.payload, Charsets.UTF_8)))
        return listOf(Frame(MsgType.TEXT, from, 0, frame.msgId, 0, 1, frame.payload))
    }

    private fun onPrivate(from: Int, frame: Frame): List<Frame> {
        if (members[from] == null) return emptyList()
        val duplicate = isDuplicate(from, frame.msgId)
        if (frame.dst == self.id) {
            if (!duplicate) {
                events.add(Event.Private(from, frame.msgId, String(frame.payload, Charsets.UTF_8)))
            }
            return listOf(Frame(MsgType.ACK, self.id, frame.src, frame.msgId, 0, 1, ByteArray(0)))
        }
        if (frame.dst != 0 && members[frame.dst] == null) return emptyList()
        return if (duplicate) emptyList() else listOf(frame)
    }

    private fun onAck(frame: Frame): List<Frame> {
        val code = if (frame.payload.isEmpty()) 0 else frame.payload[0].toInt() and 0xFF
        if (frame.dst == self.id) {
            events.add(Event.Ack(frame.msgId, code))
            return emptyList()
        }
        return listOf(frame)
    }

    private fun onBye(frame: Frame): List<Frame> {
        onPeerDown(frame.src)
        return emptyList()
    }

    private fun rosterFrame(): Frame = Frame(
        MsgType.MEMBER_LIST,
        self.id,
        0,
        0,
        0,
        1,
        ProtocolCodec.MemberList.encode(members.values.toList()),
    )

    private fun helloAck(code: Int): Frame = Frame(
        MsgType.HELLO_ACK,
        self.id,
        self.id,
        0,
        0,
        1,
        ProtocolCodec.HelloAck(
            code = code,
            mode = 0,
            memberCount = members.size,
            hostId = self.id,
            roomName = "",
        ).encode(),
    )

    private fun isDuplicate(from: Int, msgId: Int): Boolean {
        val key = (from.toLong() shl 32) or (msgId.toLong() and 0xFFFF_FFFFL)
        if (!seen.add(key)) return true
        if (seen.size > 512) seen.remove(seen.first())
        return false
    }

    private object AckCode {
        const val OK = 0
        const val FULL = 1
        const val BAD_PASSCODE = 2
        const val BAD_ROOM = 3
    }
}
