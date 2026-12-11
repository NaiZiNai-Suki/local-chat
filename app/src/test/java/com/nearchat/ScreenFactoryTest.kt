package com.nearchat

import com.nearchat.core.nav.Screen
import com.nearchat.core.nav.ScreenFactory
import com.nearchat.ui.chat.ChatFragment
import com.nearchat.ui.createroom.CreateRoomFragment
import com.nearchat.ui.home.HomeFragment
import com.nearchat.ui.passcode.PasscodeFragment
import com.nearchat.ui.permissions.PermissionsFragment
import com.nearchat.ui.profile.ProfileFragment
import com.nearchat.ui.scan.ScanFragment
import com.nearchat.ui.settings.PhrasesFragment
import com.nearchat.ui.settings.SettingsFragment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScreenFactoryTest {

    @Test
    fun everyScreenHasItsFragment() {
        assertTrue(ScreenFactory.create(Screen.Permissions) is PermissionsFragment)
        assertTrue(ScreenFactory.create(Screen.Profile) is ProfileFragment)
        assertTrue(ScreenFactory.create(Screen.Home) is HomeFragment)
        assertTrue(ScreenFactory.create(Screen.CreateRoom) is CreateRoomFragment)
        assertTrue(ScreenFactory.create(Screen.Scan) is ScanFragment)
        assertTrue(ScreenFactory.create(Screen.Settings) is SettingsFragment)
        assertTrue(ScreenFactory.create(Screen.Phrases) is PhrasesFragment)
    }

    @Test
    fun passcodeScreen_carriesArguments() {
        val fragment = ScreenFactory.create(Screen.Passcode("r1", "周末爬山")) as PasscodeFragment

        assertEquals("r1", fragment.requireArguments().getString("roomId"))
        assertEquals("周末爬山", fragment.requireArguments().getString("roomName"))
    }

    @Test
    fun chatScreens_areGroupOrPrivate() {
        assertTrue(ScreenFactory.create(Screen.GroupChat("r1")) is ChatFragment)
        assertTrue(ScreenFactory.create(Screen.PrivateChat("r1", "d2")) is ChatFragment)

        val private = ScreenFactory.create(Screen.PrivateChat("r1", "d2")) as ChatFragment
        assertEquals("d2", private.requireArguments().getString("peerId"))
    }
}
