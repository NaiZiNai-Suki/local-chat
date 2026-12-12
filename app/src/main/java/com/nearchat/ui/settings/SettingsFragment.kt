package com.nearchat.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.nearchat.BuildConfig
import com.nearchat.R
import com.nearchat.appContainer
import com.nearchat.core.nav.NavigationHost
import com.nearchat.core.nav.Screen
import com.nearchat.ui.common.colorOf
import com.nearchat.ui.common.dp
import com.nearchat.ui.common.screenColumn
import com.nearchat.ui.common.textOf
import com.nearchat.ui.common.topBar
import kotlinx.coroutines.launch

/** P09 - settings: profile, notifications, vibration, phrases, battery, clear, about. */
class SettingsFragment : Fragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        val nav = (requireActivity() as NavigationHost).navigator
        val prefs = context.appContainer.prefs

        val root = context.screenColumn()
        root.addView(context.topBar("设置") { nav.back() })

        val scroll = ScrollView(context)
        val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        content.addView(
            row("昵称与头像", prefs.nickname) { nav.go(Screen.Profile) }
        )
        content.addView(switchRow("新消息通知", prefs.notificationsEnabled) { checked ->
            prefs.notificationsEnabled = checked
        })
        content.addView(switchRow("震动", prefs.vibrateEnabled) { checked ->
            prefs.vibrateEnabled = checked
        })
        content.addView(row("快捷短语", "6 条") { nav.go(Screen.Phrases) })
        content.addView(row("省电白名单", "去设置") { showBatteryDialog() })
        content.addView(row("关于 Local Chat", "v${BuildConfig.VERSION_NAME}") { showAbout() })

        val clear = context.textOf("清空聊天记录", 13f, context.colorOf(R.color.md_error), true)
        clear.setPadding(0, context.dp(14), 0, context.dp(6))
        clear.setOnClickListener {
            MaterialAlertDialogBuilder(context)
                .setTitle("清空聊天记录？")
                .setMessage("所有会话的消息都会被删除，房间不会退出。")
                .setPositiveButton("清空") { _, _ ->
                    viewLifecycleOwner.lifecycleScope.launch {
                        context.appContainer.chatRepository.clearAllHistory()
                        Toast.makeText(context, "已清空", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("取消", null)
                .show()
        }
        content.addView(clear)

        return root
    }

    private fun row(title: String, value: String, onClick: () -> Unit): LinearLayout {
        val context = requireContext()
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, context.dp(9), 0, context.dp(9))
        }
        row.addView(context.textOf(title, 13f, context.colorOf(R.color.md_on_surface)))
        val valueView = context.textOf(value, 11f, context.colorOf(R.color.md_on_surface_variant))
        valueView.gravity = Gravity.END
        row.addView(valueView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val arrow = context.textOf("›", 13f, context.colorOf(R.color.md_on_surface_variant))
        row.addView(arrow)
        row.setOnClickListener { onClick() }
        return row
    }

    private fun switchRow(title: String, checked: Boolean, onChanged: (Boolean) -> Unit): LinearLayout {
        val context = requireContext()
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, context.dp(5), 0, context.dp(5))
        }
        row.addView(context.textOf(title, 13f, context.colorOf(R.color.md_on_surface)))
        val toggle = MaterialSwitch(context).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, value -> onChanged(value) }
        }
        row.addView(toggle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    private fun showBatteryDialog() {
        val context = requireContext()
        MaterialAlertDialogBuilder(context)
            .setTitle("省电白名单")
            .setMessage(
                "部分手表会在后台清理应用，导致息屏后收不到消息。\n\n" +
                    "请在系统的电池/应用管理里，把 Local Chat 设为「不受限制」。"
            )
            .setPositiveButton("去设置") { _, _ ->
                val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                runCatching { startActivity(intent) }
            }
            .setNegativeButton("知道了", null)
            .show()
    }

    private fun showAbout() {
        val context = requireContext()
        MaterialAlertDialogBuilder(context)
            .setTitle("Local Chat")
            .setMessage(
                "版本 v${BuildConfig.VERSION_NAME}\n" +
                    "蓝牙直连，不用网络。\n\n" +
                    "Material Components for Android（Apache 2.0）"
            )
            .setPositiveButton("好", null)
            .show()
    }
}
