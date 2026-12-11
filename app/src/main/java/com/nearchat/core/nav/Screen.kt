package com.nearchat.core.nav

/** Every full screen of the app. Arguments are carried by the data classes. */
sealed class Screen(val tag: String) {

    data object Permissions : Screen("p01_permissions")
    data object Profile : Screen("p02_profile")
    data object Home : Screen("p03_home")
    data object CreateRoom : Screen("p04_create_room")
    data object Scan : Screen("p05_scan")
    data class Passcode(val roomId: String, val roomName: String) : Screen("p06_passcode")
    data class GroupChat(val roomId: String) : Screen("p07_group_chat")
    data class PrivateChat(val roomId: String, val peerId: String) : Screen("p08_private_chat")
    data object Settings : Screen("p09_settings")
    data object Phrases : Screen("p10_phrases")
}
