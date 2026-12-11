package com.nearchat

import android.content.Context
import androidx.fragment.app.Fragment
import com.nearchat.core.nav.Screen
import com.nearchat.ui.home.HomeFragment
import com.nearchat.ui.permissions.PermissionsFragment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityTest {

    @Test
    fun firstLaunch_landsOnPermissions() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()

        val fragment: Fragment? = activity.supportFragmentManager
            .findFragmentById(R.id.nav_container)

        assertNotNull(fragment)
        assertTrue(fragment is PermissionsFragment)
        assertEquals(Screen.Permissions.tag, fragment!!.tag)
    }

    @Test
    fun completedOnboarding_landsOnHome() {
        val context: Context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("nearchat_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("onboarding_completed", true)
            .commit()

        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()

        val fragment: Fragment? = activity.supportFragmentManager
            .findFragmentById(R.id.nav_container)

        assertNotNull(fragment)
        assertTrue(fragment is HomeFragment)
        assertEquals(Screen.Home.tag, fragment!!.tag)
    }
}
