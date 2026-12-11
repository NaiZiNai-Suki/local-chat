package com.nearchat.ui.permissions

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.fragment.app.Fragment
import com.nearchat.R
import com.nearchat.appContainer
import com.nearchat.core.nav.NavigationHost
import com.nearchat.core.nav.Screen
import com.nearchat.core.permissions.Permissions
import com.nearchat.ui.common.colorOf
import com.nearchat.ui.common.dp
import com.nearchat.ui.common.primaryButton
import com.nearchat.ui.common.row
import com.nearchat.ui.common.screenColumn
import com.nearchat.ui.common.space
import com.nearchat.ui.common.textOf

/** P01 - first-run permission gate. */
class PermissionsFragment : Fragment() {

    private lateinit var bluetoothStatus: TextView
    private lateinit var locationStatus: TextView
    private lateinit var notificationStatus: TextView
    private var bleAsked = false

    private val requestPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            refresh()
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        val root = context.screenColumn()

        root.addView(context.textOf("开启必要权限", 16f, context.colorOf(R.color.md_on_surface), true))
        root.addView(context.space(heightDp = 4))

        val bluetoothRow = permissionRow("蓝牙", "用来发现附近的房间")
        bluetoothStatus = bluetoothRow.second
        bluetoothRow.first.setOnClickListener {
            if (!Permissions.bluetoothOn(context)) Permissions.openBluetoothSettings(context)
        }
        root.addView(bluetoothRow.first)

        val locationRow = permissionRow("附近设备权限", "仅用于搜索，不读取位置")
        locationStatus = locationRow.second
        locationRow.first.setOnClickListener { askBlePermissions() }
        root.addView(locationRow.first)

        val notificationRow = permissionRow("通知", "接收新消息提醒")
        notificationStatus = notificationRow.second
        notificationRow.first.setOnClickListener { askNotifications() }
        root.addView(notificationRow.first)

        val spacer = View(context)
        root.addView(spacer, LinearLayout.LayoutParams(0, 0, 1f))

        val continueButton = context.primaryButton("继续")
        continueButton.setOnClickListener { onContinue() }
        root.addView(continueButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            context.dp(36)
        ).apply { topMargin = context.dp(4) })

        refresh()
        return root
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun permissionRow(title: String, subtitle: String): Pair<LinearLayout, TextView> {
        val context = requireContext()
        val row = context.row().apply {
            setPadding(0, context.dp(2), 0, context.dp(2))
        }
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        column.addView(context.textOf(title, 13f, context.colorOf(R.color.md_on_surface), true))
        column.addView(context.textOf(subtitle, 9f, context.colorOf(R.color.md_on_surface_variant)))
        row.addView(column, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val status = context.textOf("", 11f, context.colorOf(R.color.md_on_surface_variant), true)
        row.addView(status)
        row.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        return row to status
    }

    private fun refresh() {
        val context = requireContext()
        val ok = context.colorOf(R.color.md_success)
        val warn = context.colorOf(R.color.md_warning)
        val neutral = context.colorOf(R.color.md_on_surface_variant)

        if (!Permissions.bluetoothSupported(context)) {
            bluetoothStatus.text = "不支持"
            bluetoothStatus.setTextColor(warn)
        } else if (Permissions.bluetoothOn(context)) {
            bluetoothStatus.text = "已开启"
            bluetoothStatus.setTextColor(ok)
        } else {
            bluetoothStatus.text = "未开启"
            bluetoothStatus.setTextColor(warn)
        }

        val bleReady = Permissions.hasBlePermissions(context)
        locationStatus.text = when {
            bleReady -> "已授权"
            bleAsked -> "去设置"
            else -> "去授权"
        }
        locationStatus.setTextColor(if (bleReady) ok else warn)

        notificationStatus.text = when {
            Permissions.hasNotifications(context) -> "已开启"
            else -> "去授权"
        }
        notificationStatus.setTextColor(
            if (Permissions.hasNotifications(context)) ok else neutral
        )
    }

    private fun askBlePermissions() {
        val context = requireContext()
        if (Permissions.hasBlePermissions(context)) return
        val activity = requireActivity()
        val anyPermanentlyDenied = Permissions.blePermissions().any { permission ->
            bleAsked && !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
        }
        if (anyPermanentlyDenied) {
            Permissions.openAppSettings(context)
            return
        }
        bleAsked = true
        requestPermissions.launch(Permissions.blePermissions())
    }

    private fun askNotifications() {
        val context = requireContext()
        if (Permissions.hasNotifications(context)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
    }

    private fun onContinue() {
        val context = requireContext()
        when {
            !Permissions.bluetoothOn(context) -> {
                Toast.makeText(context, "先开启蓝牙", Toast.LENGTH_SHORT).show()
                Permissions.openBluetoothSettings(context)
            }
            !Permissions.hasBlePermissions(context) -> {
                Toast.makeText(context, "还需要附近设备权限", Toast.LENGTH_SHORT).show()
                askBlePermissions()
            }
            !Permissions.locationServicesOn(context) -> {
                Toast.makeText(context, "安卓 11 及以下需要打开定位服务", Toast.LENGTH_LONG).show()
                Permissions.openLocationSettings(context)
            }
            else -> {
                val nav = (requireActivity() as NavigationHost).navigator
                if (context.appContainer.prefs.onboardingCompleted) {
                    nav.start(Screen.Home)
                } else {
                    nav.go(Screen.Profile)
                }
            }
        }
    }
}
