package com.nearchat.net

import java.nio.ByteBuffer

/**
 * One BLE frame. The header is fixed at 20 bytes so the peer can validate a
 * fragment before the whole payload arrives.
 */
class Frame(
    val type: Int,
    val src: Int,
    val dst: Int,
    val msgId: Int,
    val seq: Int,
    val total: Int,
    val payload: ByteArray,
) {
    val isLast: Boolean get() = seq == total - 1

    fun withRoute(src: Int, dst: Int): Frame = Frame(type, src, dst, msgId, seq, total, payload)

    override fun equals(other: Any?): Boolean {
        if (other !is Frame) return false
        return type == other.type && src == other.src && dst == other.dst &&
            msgId == other.msgId && seq == other.seq && total == other.total &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = type
        result = 31 * result + src
        result = 31 * result + dst
        result = 31 * result + msgId
        result = 31 * result + seq
        result = 31 * result + total
        result = 31 * result + payload.contentHashCode()
        return result
    }

    override fun toString(): String =
        "Frame(type=$type, src=$src, dst=$dst, msgId=$msgId, seq=$seq/$total, len=${payload.size})"
}

object MsgType {
    const val HELLO = 1
    const val HELLO_ACK = 2
    const val MEMBER_LIST = 3
    const val TEXT = 4
    const val PRIVATE = 5
    const val ACK = 6
    const val PING = 7
    const val PONG = 8
    const val BYE = 9
    const val ROOM_CLOSE = 10
}

object AckCode {
    const val OK = 0
    const val FULL = 1
    const val BAD_PASSCODE = 2
    const val BAD_ROOM = 3
    const val VERSION = 4
}

object FrameCodec {

    const val MAGIC = 0x4E43 // "NC"
    const val VERSION = 1
    const val HEADER_SIZE = 20
    const val CRC_SIZE = 2
    const val MAX_PAYLOAD = 200

    sealed class Decoded {
        class Ok(val frame: Frame, val consumed: Int) : Decoded()
        object NeedMore : Decoded()
        class Bad(val reason: String) : Decoded()
    }

    fun encode(frame: Frame, msgId: Int = frame.msgId): ByteArray {
        require(frame.payload.size <= MAX_PAYLOAD) { "payload too big: ${frame.payload.size}" }
        val buffer = ByteBuffer.allocate(HEADER_SIZE + frame.payload.size + CRC_SIZE)
        buffer.putShort(MAGIC.toShort())
        buffer.put(VERSION.toByte())
        buffer.put(frame.type.toByte())
        buffer.putInt(frame.src)
        buffer.putInt(frame.dst)
        buffer.putInt(msgId)
        buffer.put(frame.seq.toByte())
        buffer.put(frame.total.toByte())
        buffer.putShort(frame.payload.size.toShort())
        buffer.put(frame.payload)
        val crc = crc16(buffer.array(), 0, HEADER_SIZE + frame.payload.size)
        buffer.putShort(crc.toShort())
        return buffer.array()
    }

    fun decode(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Decoded {
        if (length < HEADER_SIZE + CRC_SIZE) return Decoded.NeedMore
        val buffer = ByteBuffer.wrap(data, offset, length)
        val magic = buffer.short.toInt() and 0xFFFF
        if (magic != MAGIC) return Decoded.Bad("bad magic")
        val version = buffer.get().toInt() and 0xFF
        if (version != VERSION) return Decoded.Bad("bad version: $version")
        val type = buffer.get().toInt() and 0xFF
        val src = buffer.int
        val dst = buffer.int
        val msgId = buffer.int
        val seq = buffer.get().toInt() and 0xFF
        val total = buffer.get().toInt() and 0xFF
        val payloadLen = buffer.short.toInt() and 0xFFFF
        if (payloadLen > MAX_PAYLOAD) return Decoded.Bad("payload too big: $payloadLen")
        if (total <= 0 || seq >= total) return Decoded.Bad("bad fragment $seq/$total")
        val consumed = HEADER_SIZE + payloadLen + CRC_SIZE
        if (length < consumed) return Decoded.NeedMore
        val payload = ByteArray(payloadLen)
        buffer.get(payload)
        val expected = buffer.short.toInt() and 0xFFFF
        val actual = crc16(data, offset, HEADER_SIZE + payloadLen)
        if (expected != actual) return Decoded.Bad("bad crc")
        return Decoded.Ok(Frame(type, src, dst, msgId, seq, total, payload), consumed)
    }

    fun crc16(data: ByteArray, offset: Int, length: Int): Int {
        var crc = 0xFFFF
        for (index in offset until offset + length) {
            crc = crc xor ((data[index].toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1
            }
            crc = crc and 0xFFFF
        }
        return crc
    }
}
