package com.nearchat

import android.os.Looper
import com.google.android.material.materialswitch.MaterialSwitch
import com.nearchat.core.nav.NavigationHost
import com.nearchat.core.nav.Screen
import com.nearchat.ui.settings.SettingsFragment
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsTest {

    @Test
    fun notificationSwitch_persistsImmediately() {
        val context = RuntimeEnvironment.getApplication()
        TestViews.clearPrefs(context)

        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        (activity as NavigationHost).navigator.go(Screen.Settings)
        shadowOf(Looper.getMainLooper()).idle()

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.nav_container) as SettingsFragment
        val switches = TestViews.allViews(fragment.requireView())
            .filterIsInstance<MaterialSwitch>()
        assertEquals(2, switches.size)

        val before = switches[0].isChecked
        switches[0].performClick()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(!before, context.appContainer.prefs.notificationsEnabled)
        assertEquals(!before, switches[0].isChecked)
    }
}
