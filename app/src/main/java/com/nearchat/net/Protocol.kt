package com.nearchat.net

import java.nio.ByteBuffer

/** Payload codecs for the room protocol. Multi-byte values are big-endian. */
object ProtocolCodec {

    const val MAX_NAME_CHARS = 12
    const val MAX_ROOM_NAME_CHARS = 16

    class BadPayload(message: String) : IllegalArgumentException(message)

    data class Hello(
        val version: Int,
        val deviceId: Int,
        val avatar: Int,
        val name: String,
        val passHash: Int,
        val roomId: Int,
    ) {
        fun encode(): ByteArray {
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            val buffer = ByteBuffer.allocate(1 + 4 + 1 + 1 + nameBytes.size + 4 + 4)
            buffer.put(version.toByte())
            buffer.putInt(deviceId)
            buffer.put(avatar.toByte())
            putString(buffer, nameBytes)
            buffer.putInt(passHash)
            buffer.putInt(roomId)
            return buffer.array()
        }

        companion object {
            fun decode(payload: ByteArray): Hello {
                val buffer = ByteBuffer.wrap(payload)
                val version = buffer.get().toInt() and 0xFF
                val deviceId = buffer.int
                val avatar = buffer.get().toInt() and 0xFF
                val name = readString(buffer, MAX_NAME_CHARS)
                val passHash = buffer.int
                val roomId = buffer.int
                return Hello(version, deviceId, avatar, name, passHash, roomId)
            }
        }
    }

    data class HelloAck(
        val code: Int,
        val mode: Int,
        val memberCount: Int,
        val hostId: Int,
        val roomName: String,
    ) {
        fun encode(): ByteArray {
            val nameBytes = roomName.toByteArray(Charsets.UTF_8)
            val buffer = ByteBuffer.allocate(1 + 1 + 1 + 4 + 1 + nameBytes.size)
            buffer.put(code.toByte())
            buffer.put(mode.toByte())
            buffer.put(memberCount.toByte())
            buffer.putInt(hostId)
            putString(buffer, nameBytes)
            return buffer.array()
        }

        companion object {
            fun decode(payload: ByteArray): HelloAck {
                val buffer = ByteBuffer.wrap(payload)
                val code = buffer.get().toInt() and 0xFF
                val mode = buffer.get().toInt() and 0xFF
                val count = buffer.get().toInt() and 0xFF
                val hostId = buffer.int
                val roomName = readString(buffer, MAX_ROOM_NAME_CHARS)
                return HelloAck(code, mode, count, hostId, roomName)
            }
        }
    }

    data class MemberInfo(
        val id: Int,
        val name: String,
        val avatar: Int,
        val isHost: Boolean,
        val online: Boolean,
    )

    object MemberList {
        fun encode(members: List<MemberInfo>): ByteArray {
            var size = 1
            val encodedNames = members.map { it.name.toByteArray(Charsets.UTF_8) }
            encodedNames.forEach { size += 1 + it.size }
            size += members.size * 6
            val buffer = ByteBuffer.allocate(size)
            buffer.put(members.size.toByte())
            members.forEachIndexed { index, member ->
                buffer.putInt(member.id)
                buffer.put(member.avatar.toByte())
                var flags = 0
                if (member.isHost) flags = flags or 1
                if (member.online) flags = flags or 2
                buffer.put(flags.toByte())
                putString(buffer, encodedNames[index])
            }
            return buffer.array()
        }

        fun decode(payload: ByteArray): List<MemberInfo> {
            val buffer = ByteBuffer.wrap(payload)
            val count = buffer.get().toInt() and 0xFF
            val out = ArrayList<MemberInfo>(count)
            repeat(count) {
                val id = buffer.int
                val avatar = buffer.get().toInt() and 0xFF
                val flags = buffer.get().toInt() and 0xFF
                val name = readString(buffer, MAX_NAME_CHARS)
                out.add(
                    MemberInfo(
                        id = id,
                        name = name,
                        avatar = avatar,
                        isHost = flags and 1 != 0,
                        online = flags and 2 != 0,
                    )
                )
            }
            return out
        }
    }

    private fun putString(buffer: ByteBuffer, bytes: ByteArray) {
        require(bytes.size <= 255) { "string too long" }
        buffer.put(bytes.size.toByte())
        buffer.put(bytes)
    }

    private fun readString(buffer: ByteBuffer, maxChars: Int): String {
        if (buffer.remaining() < 1) throw BadPayload("missing string length")
        val length = buffer.get().toInt() and 0xFF
        if (buffer.remaining() < length) throw BadPayload("truncated string")
        val bytes = ByteArray(length)
        buffer.get(bytes)
        val text = bytes.toString(Charsets.UTF_8)
        if (text.length > maxChars) throw BadPayload("string too long: ${text.length}")
        return text
    }
}
