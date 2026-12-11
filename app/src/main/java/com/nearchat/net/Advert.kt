package com.nearchat.net

import java.nio.ByteBuffer

/**
 * Room presence published in the BLE manufacturer data section. The whole
 * payload must stay at 24 bytes so the advertisement fits in the 31-byte limit:
 * room id (4) + flags/count (1) + name length (1) + name (max 18).
 */
data class RoomAdvert(
    val roomId: Int,
    val name: String,
    val relay: Boolean,
    val hasPasscode: Boolean,
    val memberCount: Int,
    val version: Int = 1,
)

object AdvertCodec {

    const val COMPANY_ID = 0x4E43
    const val MAX_NAME_BYTES = 18 // 6 Chinese characters
    const val MAX_SIZE = 24
    const val PAYLOAD_VERSION = 1

    private const val FLAG_RELAY = 0x01
    private const val FLAG_PASSCODE = 0x02
    private const val FLAG_MEMBER = 0x80
    private const val COUNT_SHIFT = 2
    private const val COUNT_MASK = 0x07

    /** A room member advertises its presence so peers can dial it directly. */
    data class MemberAdvert(
        val roomId: Int,
        val handle: Int,
        val host: Boolean,
        val memberCount: Int,
    )

    fun encodeMember(advert: MemberAdvert): ByteArray {
        val buffer = ByteBuffer.allocate(7)
        buffer.putInt(advert.roomId)
        var flags = FLAG_MEMBER
        if (advert.host) flags = flags or 0x01
        flags = flags or ((advert.memberCount and COUNT_MASK) shl COUNT_SHIFT)
        buffer.put(flags.toByte())
        buffer.putShort((advert.handle and 0xFFFF).toShort())
        return buffer.array()
    }

    fun decodeMember(data: ByteArray): MemberAdvert? {
        if (data.size != 7) return null
        val buffer = ByteBuffer.wrap(data)
        val roomId = buffer.int
        val flags = buffer.get().toInt() and 0xFF
        if (flags and FLAG_MEMBER == 0) return null
        val handle = buffer.short.toInt() and 0xFFFF
        return MemberAdvert(
            roomId = roomId,
            handle = handle,
            host = flags and 0x01 != 0,
            memberCount = (flags shr COUNT_SHIFT) and COUNT_MASK,
        )
    }

    fun encode(advert: RoomAdvert): ByteArray {
        val nameBytes = advert.name.toByteArray(Charsets.UTF_8).let {
            if (it.size <= MAX_NAME_BYTES) it else it.copyOf(MAX_NAME_BYTES)
        }
        val buffer = ByteBuffer.allocate(4 + 1 + 1 + nameBytes.size)
        buffer.putInt(advert.roomId)
        var flags = 0
        if (advert.relay) flags = flags or FLAG_RELAY
        if (advert.hasPasscode) flags = flags or FLAG_PASSCODE
        flags = flags or ((advert.memberCount and COUNT_MASK) shl COUNT_SHIFT)
        buffer.put(flags.toByte())
        buffer.put(nameBytes.size.toByte())
        buffer.put(nameBytes)
        return buffer.array()
    }

    fun decode(data: ByteArray): RoomAdvert? {
        if (data.size < 7 || data.size > MAX_SIZE) return null
        val buffer = ByteBuffer.wrap(data)
        val roomId = buffer.int
        val flags = buffer.get().toInt() and 0xFF
        if (flags and FLAG_MEMBER != 0) return null
        val nameLen = buffer.get().toInt() and 0xFF
        if (nameLen > MAX_NAME_BYTES || buffer.remaining() < nameLen) return null
        val name = ByteArray(nameLen).also { buffer.get(it) }.toString(Charsets.UTF_8)
        return RoomAdvert(
            roomId = roomId,
            name = name,
            relay = flags and FLAG_RELAY != 0,
            hasPasscode = flags and FLAG_PASSCODE != 0,
            memberCount = (flags shr COUNT_SHIFT) and COUNT_MASK,
            version = PAYLOAD_VERSION,
        )
    }

    /** The scan list shows at most 6 characters; the full name comes with the join ack. */
    fun shortName(name: String): String =
        if (name.length <= 6) name else name.substring(0, 6) + "…"
}
