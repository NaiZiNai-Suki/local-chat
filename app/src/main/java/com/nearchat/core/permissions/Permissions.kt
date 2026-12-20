package com.nearchat.core.permissions

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

/** Runtime permission and Bluetooth state checks used across the app. */
object Permissions {

    fun scanPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Manifest.permission.BLUETOOTH_SCAN
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }

    fun connectPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Manifest.permission.BLUETOOTH_CONNECT
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }

    fun advertisePermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Manifest.permission.BLUETOOTH_ADVERTISE
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }

    /** Everything that must be granted before scanning/hosting can work. */
    fun blePermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE,
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun hasScan(context: Context): Boolean = granted(context, scanPermission())

    fun hasConnect(context: Context): Boolean = granted(context, connectPermission())

    fun hasAdvertise(context: Context): Boolean = granted(context, advertisePermission())

    fun hasBlePermissions(context: Context): Boolean =
        hasScan(context) && hasConnect(context) && hasAdvertise(context)

    fun hasNotifications(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            granted(context, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }

    /** Android 11 and below silently return no scan results when location is off. */
    fun locationServicesOn(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return true
        val manager = context.getSystemService(LocationManager::class.java) ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return manager.isLocationEnabled
        }
        // LocationManager.isLocationEnabled() only exists on API 28+; older
        // watches (e.g. Android 8.1 / OPPO Watch 2) crash with NoSuchMethodError.
        val mode = runCatching {
            Settings.Secure.getInt(
                context.contentResolver,
                Settings.Secure.LOCATION_MODE,
                Settings.Secure.LOCATION_MODE_OFF
            )
        }.getOrDefault(Settings.Secure.LOCATION_MODE_OFF)
        if (mode != Settings.Secure.LOCATION_MODE_OFF) return true
        return runCatching {
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)
    }

    /** Human-readable reason why scanning cannot work, or null when it can. */
    fun scanBlocker(context: Context): String? = when {
        !bluetoothSupported(context) -> "这台设备不支持蓝牙"
        !bluetoothOn(context) -> "请先开启蓝牙"
        !hasBlePermissions(context) -> "缺少蓝牙权限，请回到权限页开启"
        !locationServicesOn(context) -> "安卓 11 及以下扫描蓝牙必须打开定位服务"
        else -> null
    }

    fun bluetoothOn(context: Context): Boolean {
        val manager = context.getSystemService(BluetoothManager::class.java) ?: return false
        val adapter = manager.adapter ?: return false
        return adapter.isEnabled
    }

    fun bluetoothSupported(context: Context): Boolean =
        context.getSystemService(BluetoothManager::class.java)?.adapter != null

    fun openBluetoothSettings(context: Context) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        }
    }

    fun openAppSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:" + context.packageName)
        )
        runCatching { context.startActivity(intent) }
    }

    fun openLocationSettings(context: Context) {
        runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
    }

    private fun granted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
