package com.nearchat

import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.nearchat.data.db.MessageEntity
import com.nearchat.data.model.MessageKind
import com.nearchat.data.model.MessageStatus
import com.nearchat.ui.chat.ChatAdapter
import com.nearchat.ui.chat.ChatItemBuilder
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatAdapterLayoutTest {

    private val zone: TimeZone = TimeZone.getTimeZone("Asia/Shanghai")

    private fun message(outgoing: Boolean) = MessageEntity(
        id = if (outgoing) "m-out" else "m-in",
        roomId = "r1",
        conversationId = "g:r1",
        kind = MessageKind.TEXT.name,
        senderId = if (outgoing) "me" else "p2",
        senderName = if (outgoing) "我" else "对方",
        text = if (outgoing) "我方消息" else "对方消息",
        createdAt = 1_700_000_000_000L,
        outgoing = outgoing,
        status = MessageStatus.SENT.name
    )

    private fun layout(adapter: ChatAdapter, position: Int, width: Int): LinearLayout {
        val parent = FrameLayout(RuntimeEnvironment.getApplication())
        val holder = adapter.onCreateViewHolder(parent, adapter.getItemViewType(position))
        adapter.onBindViewHolder(holder, position)
        val view = holder.itemView as LinearLayout
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, width, view.measuredHeight)
        return view
    }

    @Test
    fun outgoingBubbleSitsOnTheRight() {
        val items = ChatItemBuilder.build(listOf(message(true)), zone)
        val adapter = ChatAdapter(true, "我", {}, {})
        adapter.submit(items, emptyMap())

        val view = layout(adapter, 1, 300)
        val column = view.getChildAt(1)
        val bubble = view.findViewWithTag<android.widget.TextView>("bubble")!!
        assertTrue("outgoing column should start right of centre, left=${column.left}", column.left > 150)
        assertTrue("outgoing bubble should stay inside the row, right=${bubble.right}", bubble.right <= column.width)
    }

    @Test
    fun incomingBubbleSitsOnTheLeft() {
        val items = ChatItemBuilder.build(listOf(message(false)), zone)
        val adapter = ChatAdapter(true, "我", {}, {})
        adapter.submit(items, emptyMap())

        val view = layout(adapter, 1, 300)
        val column = view.getChildAt(0)
        assertTrue("incoming column should start at the left, left=${column.left}", column.left < 60)
    }
}
