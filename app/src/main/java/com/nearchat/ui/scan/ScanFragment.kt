package com.nearchat.ui.scan

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.nearchat.R
import com.nearchat.appContainer
import com.nearchat.core.ble.RoomManager
import com.nearchat.core.nav.NavigationHost
import com.nearchat.core.nav.Screen
import com.nearchat.core.permissions.Permissions
import com.nearchat.ui.common.RadarView
import com.nearchat.ui.common.card
import com.nearchat.ui.common.colorOf
import com.nearchat.ui.common.dp
import com.nearchat.ui.common.screenColumn
import com.nearchat.ui.common.textOf
import com.nearchat.ui.common.topBar
import kotlinx.coroutines.launch

/** P05 - scan for nearby rooms advertised over BLE. */
class ScanFragment : Fragment() {

    private lateinit var listContainer: LinearLayout
    private lateinit var status: TextView
    private lateinit var fixButton: TextView

    private val manager: RoomManager
        get() = requireContext().appContainer.roomManager

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        val nav = (requireActivity() as NavigationHost).navigator

        val root = context.screenColumn()
        val top = context.topBar("加入房间") { nav.back() }
        val refresh = context.textOf("刷新", 12f, context.colorOf(R.color.md_primary), true)
        refresh.setPadding(context.dp(6), context.dp(6), 0, context.dp(6))
        refresh.setOnClickListener {
            status.text = ""
            manager.startScan()
        }
        top.addView(refresh)
        root.addView(top)

        val radar = RadarView(context)
        val radarRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
        }
        radarRow.addView(radar, LinearLayout.LayoutParams(context.dp(56), context.dp(56)))
        root.addView(radarRow)

        status = context.textOf("", 11f, context.colorOf(R.color.md_on_surface_variant))
        status.gravity = android.view.Gravity.CENTER_HORIZONTAL
        root.addView(status)

        fixButton = context.textOf("去处理", 12f, context.colorOf(R.color.md_primary), true)
        fixButton.gravity = android.view.Gravity.CENTER_HORIZONTAL
        fixButton.setPadding(0, context.dp(2), 0, context.dp(2))
        fixButton.visibility = View.GONE
        fixButton.setOnClickListener { fixBlocker() }
        root.addView(fixButton)

        listContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        root.addView(
            listContainer,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        val hint = context.textOf(
            "没看到？让对方先创建房间，并保持 10 米内。",
            10f,
            context.colorOf(R.color.md_on_surface_variant)
        )
        hint.gravity = android.view.Gravity.CENTER_HORIZONTAL
        root.addView(hint)

        render(emptyList())
        return root
    }

    override fun onResume() {
        super.onResume()
        val blocker = Permissions.scanBlocker(requireContext())
        if (blocker != null) {
            renderBlocker(blocker)
            return
        }
        fixButton.visibility = View.GONE
        observe()
        manager.startScan()
    }

    private fun renderBlocker(message: String) {
        listContainer.removeAllViews()
        listContainer.addView(
            requireContext().textOf(message, 12f, requireContext().colorOf(R.color.md_warning))
        )
        fixButton.visibility = View.VISIBLE
    }

    private fun fixBlocker() {
        val context = requireContext()
        val nav = (requireActivity() as NavigationHost).navigator
        when {
            !Permissions.bluetoothOn(context) -> Permissions.openBluetoothSettings(context)
            !Permissions.hasBlePermissions(context) -> nav.go(Screen.Permissions)
            !Permissions.locationServicesOn(context) -> Permissions.openLocationSettings(context)
            else -> manager.startScan()
        }
    }

    override fun onPause() {
        manager.stopScan()
        super.onPause()
    }

    private fun observe() {
        val nav = (requireActivity() as NavigationHost).navigator
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    manager.results.collect { rooms -> render(rooms) }
                }
                launch {
                    manager.scanning.collect { scanning ->
                        if (scanning) status.text = "正在搜索附近房间…"
                    }
                }
                launch {
                    manager.rawScanCount.collect { raw ->
                        if (raw > 0 && manager.results.value.isEmpty() && manager.scanning.value) {
                            status.text = "已扫到 $raw 个蓝牙设备，暂无 Local Chat 房间"
                        }
                    }
                }
                launch {
                    manager.scanError.collect { error ->
                        if (error != null) {
                            status.text = error
                            fixButton.visibility = View.VISIBLE
                        } else {
                            fixButton.visibility = View.GONE
                        }
                    }
                }
                launch {
                    manager.joinStage.collect { stage ->
                        if (stage != null) status.text = stage
                    }
                }
                launch {
                    manager.joinState.collect { state ->
                        when (state) {
                            is RoomManager.JoinState.Joined -> {
                                manager.resetJoinState()
                                nav.go(Screen.GroupChat(state.roomId))
                            }
                            is RoomManager.JoinState.Failed -> {
                                status.text = state.message
                                manager.resetJoinState()
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }

    private fun renderPermissionMissing() {
        val context = requireContext()
        val nav = (requireActivity() as NavigationHost).navigator
        listContainer.removeAllViews()
        listContainer.addView(
            context.textOf(
                "需要定位/附近设备权限才能搜索房间",
                12f,
                context.colorOf(R.color.md_on_surface_variant)
            )
        )
        val go = context.textOf("去开启", 13f, context.colorOf(R.color.md_primary), true)
        go.setPadding(0, context.dp(6), 0, 0)
        go.setOnClickListener { nav.go(Screen.Permissions) }
        listContainer.addView(go)
    }

    private fun render(rooms: List<RoomManager.FoundRoom>) {
        if (!isAdded) return
        val context = requireContext()
        val nav = (requireActivity() as NavigationHost).navigator
        listContainer.removeAllViews()
        if (rooms.isEmpty()) {
            listContainer.addView(
                context.textOf("附近没有房间", 13f, context.colorOf(R.color.md_on_surface), true)
            )
            listContainer.addView(
                context.textOf(
                    "1. 让对方先创建房间\n2. 保持在 10 米内\n3. 确认蓝牙已开启",
                    11f,
                    context.colorOf(R.color.md_on_surface_variant)
                ).apply { setPadding(0, context.dp(4), 0, 0) }
            )
            return
        }
        rooms.forEach { room ->
            val advert = room.advert
            val card = context.card()
            val inner = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(context.dp(12), context.dp(9), context.dp(12), context.dp(9))
            }
            inner.addView(
                context.textOf(advert.name, 14f, context.colorOf(R.color.md_on_surface), true)
            )
            inner.addView(
                context.textOf(
                    "${advert.memberCount}/6 人 · ${if (advert.relay) "中转" else "直连"}" +
                        if (advert.hasPasscode) " · 有口令" else "",
                    11f,
                    context.colorOf(R.color.md_on_surface_variant)
                )
            )
            card.addView(inner)
            card.setOnClickListener {
                manager.select(room)
                if (advert.hasPasscode) {
                    nav.go(Screen.Passcode(advert.roomId.toString(), advert.name))
                } else {
                    status.text = "正在加入…"
                    manager.join(room, "")
                }
            }
            listContainer.addView(
                card,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = context.dp(6) }
            )
        }
    }
}
