package com.nearchat.data.prefs

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID
import kotlin.math.abs

/**
 * Small key/value store for device identity and user settings. The active room
 * itself lives in Room, not here.
 */
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("nearchat_prefs", Context.MODE_PRIVATE)

    val deviceId: String
        get() {
            val existing = prefs.getString(KEY_DEVICE_ID, null)
            if (existing != null) return existing
            val created = UUID.randomUUID().toString().replace("-", "").take(16)
            prefs.edit().putString(KEY_DEVICE_ID, created).apply()
            return created
        }

    var nickname: String
        get() = prefs.getString(KEY_NICKNAME, null) ?: defaultNickname()
        set(value) = prefs.edit().putString(KEY_NICKNAME, value).apply()

    var avatarColor: Int
        get() = prefs.getInt(KEY_AVATAR_COLOR, abs(deviceId.hashCode()) % AVATAR_COLOR_COUNT)
        set(value) = prefs.edit().putInt(KEY_AVATAR_COLOR, value).apply()

    /** Absolute path of a locally stored, already cropped avatar image, if any. */
    var avatarPath: String?
        get() = prefs.getString(KEY_AVATAR_PATH, null)
        set(value) = prefs.edit().putString(KEY_AVATAR_PATH, value).apply()

    var onboardingCompleted: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING, value).apply()

    var notificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFICATIONS, value).apply()

    var vibrateEnabled: Boolean
        get() = prefs.getBoolean(KEY_VIBRATE, true)
        set(value) = prefs.edit().putBoolean(KEY_VIBRATE, value).apply()

    var lastSeenRoomId: String?
        get() = prefs.getString(KEY_LAST_ROOM, null)
        set(value) = prefs.edit().putString(KEY_LAST_ROOM, value).apply()

    fun defaultNickname(): String = "手表-" + deviceId.takeLast(4).uppercase()

    companion object {
        const val AVATAR_COLOR_COUNT = 6
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_NICKNAME = "nickname"
        private const val KEY_AVATAR_COLOR = "avatar_color"
        private const val KEY_AVATAR_PATH = "avatar_path"
        private const val KEY_ONBOARDING = "onboarding_completed"
        private const val KEY_NOTIFICATIONS = "notifications_enabled"
        private const val KEY_VIBRATE = "vibrate_enabled"
        private const val KEY_LAST_ROOM = "last_room_id"
    }
}
