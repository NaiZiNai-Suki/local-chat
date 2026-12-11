package com.nearchat.notify

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nearchat.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotificationsTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Notifications.ensureChannels(context)
    }

    private fun manager(): NotificationManager =
        context.getSystemService(NotificationManager::class.java)

    @Test
    fun channelsAreCreatedOnce() {
        assertNotNull(manager().getNotificationChannel(Notifications.CHANNEL_ACTIVE))
        assertNotNull(manager().getNotificationChannel(Notifications.CHANNEL_MESSAGES))
    }

    @Test
    fun messageNotificationCarriesConversationTarget() {
        Notifications.showMessage(context, "n2a", null, "周末爬山", "马上到", 3)
        val shadow = shadowOf(manager())
        assertEquals(1, shadow.size())
        val posted = shadow.allNotifications.first()
        assertEquals(3, posted.number)
        val intent = shadowOf(posted.contentIntent).savedIntent
        assertEquals("n2a", intent.getStringExtra(MainActivity.EXTRA_ROOM_ID))
    }

    @Test
    fun privateNotificationKeepsPeerId() {
        Notifications.showMessage(context, "n2a", "p17", "小雨", "在吗", 1)
        val posted = shadowOf(manager()).allNotifications.first()
        val intent = shadowOf(posted.contentIntent).savedIntent
        assertEquals("p17", intent.getStringExtra(MainActivity.EXTRA_PEER_ID))
    }

    @Test
    fun cancelRemovesNotification() {
        Notifications.showMessage(context, "n2a", null, "周末爬山", "hi", 1)
        Notifications.cancel(context, "n2a")
        assertEquals(0, shadowOf(manager()).size())
    }

    @Test
    fun notificationPermissionGateMatchesPlatform() {
        org.junit.Assert.assertTrue(Notifications.canNotify(context))
    }
}
