package com.nearchat

import com.nearchat.data.db.MessageEntity
import com.nearchat.data.model.MessageKind
import com.nearchat.data.model.MessageStatus
import com.nearchat.ui.chat.ChatItem
import com.nearchat.ui.chat.ChatItemBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class ChatItemBuilderTest {

    private val zone: ZoneId = ZoneId.systemDefault()
    private val timeZone: java.util.TimeZone = java.util.TimeZone.getTimeZone(zone)

    private fun at(daysAgo: Long, hour: Int, minute: Int): Long =
        LocalDate.now(zone).minusDays(daysAgo)
            .atTime(LocalTime.of(hour, minute))
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

    private fun message(
        id: String,
        createdAt: Long,
        kind: MessageKind = MessageKind.TEXT,
        text: String = "hi"
    ) = MessageEntity(
        id = id,
        roomId = "r1",
        conversationId = "g:r1",
        kind = kind.name,
        senderId = "d1",
        senderName = "阿杰",
        text = text,
        createdAt = createdAt,
        outgoing = false,
        status = MessageStatus.SENT.name
    )

    @Test
    fun dayChange_insertsDateSeparators() {
        val items = ChatItemBuilder.build(
            listOf(
                message("m1", at(1, 23, 50)),
                message("m2", at(0, 0, 10))
            ),
            timeZone
        )

        assertEquals(
            listOf("昨天", "m1", "今天", "m2"),
            labels(items)
        )
    }

    @Test
    fun tenMinuteGap_insertsTimeSeparator() {
        val items = ChatItemBuilder.build(
            listOf(
                message("m1", at(0, 10, 0)),
                message("m2", at(0, 10, 5)),
                message("m3", at(0, 10, 25))
            ),
            timeZone
        )

        assertEquals(listOf("今天", "m1", "m2", "10:25", "m3"), labels(items))
    }

    @Test
    fun systemMessage_hasNoBubble() {
        val items = ChatItemBuilder.build(
            listOf(
                message("m1", at(0, 10, 0)),
                message("s1", at(0, 10, 1), MessageKind.SYSTEM, "阿杰 加入了房间")
            ),
            timeZone
        )

        assertTrue(items[0] is ChatItem.Separator)
        assertTrue(items[1] is ChatItem.Bubble)
        assertTrue(items[2] is ChatItem.System)
    }

    private fun labels(items: List<ChatItem>): List<String> = items.map { item ->
        when (item) {
            is ChatItem.Separator -> item.label
            is ChatItem.System -> item.text
            is ChatItem.Bubble -> item.message.id
        }
    }
}
