package com.nearchat.core.service

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoomServiceTest {

    @Test
    fun startingTheServiceShowsAnOngoingNotification() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val intent = Intent(context, RoomService::class.java).putExtra("roomName", "周末爬山")
        val controller = Robolectric.buildService(RoomService::class.java, intent).create()
        val service = controller.get()
        service.onStartCommand(intent, 0, 1)
        val notification = shadowOf(service).lastForegroundNotification
        assertNotNull(notification)
        assertEquals("Local Chat · 在房间里", notification.extras.getCharSequence("android.title"))
        assertEquals("周末爬山", notification.extras.getCharSequence("android.text"))
    }
}
