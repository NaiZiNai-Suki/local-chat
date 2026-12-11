package com.nearchat.core.nav

import androidx.fragment.app.Fragment
import com.nearchat.ui.chat.ChatFragment
import com.nearchat.ui.createroom.CreateRoomFragment
import com.nearchat.ui.home.HomeFragment
import com.nearchat.ui.passcode.PasscodeFragment
import com.nearchat.ui.permissions.PermissionsFragment
import com.nearchat.ui.profile.ProfileFragment
import com.nearchat.ui.scan.ScanFragment
import com.nearchat.ui.settings.PhrasesFragment
import com.nearchat.ui.settings.SettingsFragment

/** Maps a [Screen] to its Fragment instance. */
object ScreenFactory {

    fun create(screen: Screen): Fragment = when (screen) {
        Screen.Permissions -> PermissionsFragment()
        Screen.Profile -> ProfileFragment()
        Screen.Home -> HomeFragment()
        Screen.CreateRoom -> CreateRoomFragment()
        Screen.Scan -> ScanFragment()
        is Screen.Passcode -> PasscodeFragment().apply {
            arguments = PasscodeFragment.arguments(screen.roomId, screen.roomName)
        }
        is Screen.GroupChat -> ChatFragment.group(screen.roomId)
        is Screen.PrivateChat -> ChatFragment.private(screen.roomId, screen.peerId)
        Screen.Settings -> SettingsFragment()
        Screen.Phrases -> PhrasesFragment()
    }
}
