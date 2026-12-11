package com.nearchat

import android.os.Looper
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.nearchat.core.nav.NavigationHost
import com.nearchat.core.nav.Screen
import com.nearchat.data.model.RoomMode
import com.nearchat.data.model.groupConversationId
import com.nearchat.ui.chat.InputSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatScreenTest {

    @Test
    fun chatScreen_rendersMessagesAndSendsThroughInputSheet() {
        val context = RuntimeEnvironment.getApplication()
        TestViews.clearPrefs(context)
        context.appContainer.prefs.onboardingCompleted = true

        val room = runBlocking(Dispatchers.IO) {
            context.appContainer.chatRepository.createRoom("周末爬山", RoomMode.DIRECT, null)
        }
        val conversation = groupConversationId(room.id)

        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        (activity as NavigationHost).navigator.go(Screen.GroupChat(room.id))
        shadowOf(Looper.getMainLooper()).idle()

        TestViews.awaitUntil {
            val recycler = TestViews.recycler(activity.window.decorView)
            recycler != null && recycler.adapter!!.itemCount >= 1
        }

        val recycler = TestViews.recycler(activity.window.decorView) as RecyclerView
        assertEquals(1, recycler.adapter!!.itemCount)

        val hint = TestViews.allViews(activity.window.decorView)
            .filterIsInstance<TextView>()
            .first { it.text.toString() == "说点什么…" }
        hint.performClick()
        shadowOf(Looper.getMainLooper()).idle()

        val sheet = activity.supportFragmentManager.fragments
            .filterIsInstance<InputSheet>()
            .firstOrNull()
        assertTrue("input sheet should be shown", sheet != null)

        val edit = TestViews.allViews(sheet!!.requireView())
            .filterIsInstance<EditText>()
            .first()
        edit.setText("在吗")
        shadowOf(Looper.getMainLooper()).idle()

        val send = TestViews.allViews(sheet.requireView())
            .filterIsInstance<MaterialButton>()
            .first { it.text.toString() == "发送" }
        send.performClick()

        TestViews.awaitUntil {
            runBlocking(Dispatchers.IO) {
                context.appContainer.chatRepository.messages(conversation)
            }.any { it.text == "在吗" }
        }

        val messages = runBlocking(Dispatchers.IO) {
            context.appContainer.chatRepository.messages(conversation)
        }
        assertTrue(messages.any { it.text == "在吗" && it.outgoing })
    }
}
