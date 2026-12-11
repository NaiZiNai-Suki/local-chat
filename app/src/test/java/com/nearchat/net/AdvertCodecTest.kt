package com.nearchat.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvertCodecTest {

    @Test
    fun roundTrip_preservesFlagsAndCount() {
        val advert = RoomAdvert(
            roomId = 0x1234ABCD.toInt(),
            name = "周末爬山",
            relay = true,
            hasPasscode = true,
            memberCount = 3,
        )
        val decoded = AdvertCodec.decode(AdvertCodec.encode(advert))!!
        assertEquals(advert.roomId, decoded.roomId)
        assertEquals("周末爬山", decoded.name)
        assertTrue(decoded.relay)
        assertTrue(decoded.hasPasscode)
        assertEquals(3, decoded.memberCount)
    }

    @Test
    fun shortName_truncatesAfterSixChars() {
        assertEquals("周末爬山", AdvertCodec.shortName("周末爬山"))
        assertEquals("周末爬山看日…", AdvertCodec.shortName("周末爬山看日出"))
        assertEquals("abcdef", AdvertCodec.shortName("abcdef"))
        assertEquals("abcdef…", AdvertCodec.shortName("abcdefg"))
    }

    @Test
    fun decode_rejectsGarbage() {
        assertNull(AdvertCodec.decode(ByteArray(0)))
        assertNull(AdvertCodec.decode(ByteArray(10) { 0x7F }))
    }

    @Test
    fun encode_nameWithMoreThanSixChineseChars_isTruncatedToMaxBytes() {
        val encoded = AdvertCodec.encode(
            RoomAdvert(1, "一二三四五六七八", relay = false, hasPasscode = false, memberCount = 1)
        )
        assertTrue(encoded.size <= AdvertCodec.MAX_SIZE)
        val decoded = AdvertCodec.decode(encoded)!!
        assertTrue(decoded.name.length <= 6)
    }
}
