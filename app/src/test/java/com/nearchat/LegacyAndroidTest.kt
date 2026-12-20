package com.nearchat

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.Looper
import android.provider.Settings
import android.widget.EditText
import com.nearchat.core.nav.Screen
import com.nearchat.core.permissions.Permissions
import com.nearchat.data.db.MessageEntity
import com.nearchat.data.model.MessageKind
import com.nearchat.data.model.MessageStatus
import com.nearchat.ui.chat.ChatItem
import com.nearchat.ui.chat.ChatItemBuilder
import com.nearchat.ui.permissions.PermissionsFragment
import com.nearchat.ui.profile.ProfileFragment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.TimeZone

/**
 * Regression coverage for older watches: OPPO Watch 2 (Android 8.1, API 27)
 * crashed when the onboarding screen called LocationManager.isLocationEnabled()
 * (API 28+). Keep the onboarding path and time formatting working on API 27
 * and on the new minimum of Android 6.0 (API 23).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27])
class LegacyApi27Test {

    private fun enableBluetoothAndLocation(app: Context) {
        val adapter = app.getSystemService(BluetoothManager::class.java).adapter
        shadowOf(adapter).setEnabled(true)
        Settings.Secure.putInt(
            app.contentResolver,
            Settings.Secure.LOCATION_MODE,
            Settings.Secure.LOCATION_MODE_HIGH_ACCURACY
        )
    }

    @Test
    fun locationServicesOn_readsSecureSettingOnApi27() {
        val app = RuntimeEnvironment.getApplication()
        Settings.Secure.putInt(
            app.contentResolver,
            Settings.Secure.LOCATION_MODE,
            Settings.Secure.LOCATION_MODE_OFF
        )
        assertFalse(Permissions.locationServicesOn(app))

        Settings.Secure.putInt(
            app.contentResolver,
            Settings.Secure.LOCATION_MODE,
            Settings.Secure.LOCATION_MODE_HIGH_ACCURACY
        )
        assertTrue(Permissions.locationServicesOn(app))
    }

    @Test
    fun onboarding_continuesToProfileThenHome_onApi27() {
        val app = RuntimeEnvironment.getApplication()
        TestViews.clearPrefs(app)
        enableBluetoothAndLocation(app)
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)

        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val first = activity.supportFragmentManager.findFragmentById(R.id.nav_container)
        assertTrue(first is PermissionsFragment)

        // The old build crashed here with NoSuchMethodError on API 27.
        TestViews.button(first!!.requireView(), "继续").performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val second = activity.supportFragmentManager.findFragmentById(R.id.nav_container)
        assertTrue("expected profile, was ${second?.tag}", second is ProfileFragment)

        val edit = TestViews.allViews(second!!.requireView())
            .filterIsInstance<EditText>()
            .first()
        edit.setText("阿杰")
        shadowOf(Looper.getMainLooper()).idle()
        TestViews.button(second.requireView(), "下一步").performClick()

        TestViews.awaitUntil {
            val current = activity.supportFragmentManager.findFragmentById(R.id.nav_container)
            current?.tag == Screen.Home.tag
        }
        assertTrue(app.appContainer.prefs.onboardingCompleted)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class LegacyApi23Test {

    @Test
    fun locationServicesOn_readsSecureSettingOnApi23() {
        val app = RuntimeEnvironment.getApplication()
        Settings.Secure.putInt(
            app.contentResolver,
            Settings.Secure.LOCATION_MODE,
            Settings.Secure.LOCATION_MODE_HIGH_ACCURACY
        )
        assertTrue(Permissions.locationServicesOn(app))

        Settings.Secure.putInt(
            app.contentResolver,
            Settings.Secure.LOCATION_MODE,
            Settings.Secure.LOCATION_MODE_OFF
        )
        assertFalse(Permissions.locationServicesOn(app))
    }

    @Test
    fun chatItems_buildWithoutJavaTime_onApi23() {
        val now = System.currentTimeMillis()
        val message = MessageEntity(
            id = "m1",
            roomId = "r1",
            conversationId = "g:r1",
            kind = MessageKind.TEXT.name,
            senderId = "p1",
            senderName = "小周",
            text = "在吗",
            createdAt = now,
            outgoing = false,
            status = MessageStatus.SENT.name
        )
        val items = ChatItemBuilder.build(listOf(message), TimeZone.getTimeZone("Asia/Shanghai"))
        assertEquals(2, items.size)
        assertTrue(items[0] is ChatItem.Separator)
        assertEquals("今天", (items[0] as ChatItem.Separator).label)
        assertEquals("m1", (items[1] as ChatItem.Bubble).message.id)
    }
}
