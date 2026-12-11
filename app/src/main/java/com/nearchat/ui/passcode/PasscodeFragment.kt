package com.nearchat.ui.passcode

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.nearchat.R
import com.nearchat.appContainer
import com.nearchat.core.ble.RoomManager
import com.nearchat.core.nav.NavigationHost
import com.nearchat.core.nav.Screen
import com.nearchat.ui.common.PasscodePad
import com.nearchat.ui.common.colorOf
import com.nearchat.ui.common.dp
import com.nearchat.ui.common.screenColumn
import com.nearchat.ui.common.textOf
import com.nearchat.ui.common.topBar
import kotlinx.coroutines.launch

/** P06 - 4 digit passcode entry for protected rooms. */
class PasscodeFragment : Fragment() {

    private var failures = 0
    private lateinit var pad: PasscodePad
    private lateinit var subtitle: android.widget.TextView

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        val nav = (requireActivity() as NavigationHost).navigator
        val roomName = requireArguments().getString(ARG_ROOM_NAME).orEmpty()

        val root = context.screenColumn()
        root.addView(context.topBar("输入房间口令") { nav.back() })
        subtitle = context.textOf(
            roomName,
            13f,
            context.colorOf(R.color.md_on_surface_variant)
        ).apply { gravity = android.view.Gravity.CENTER_HORIZONTAL }
        root.addView(subtitle)

        pad = PasscodePad(context)
        pad.onComplete = { code -> submit(code) }
        root.addView(
            pad,
            android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = context.dp(8) }
        )

        observeJoin()
        return root
    }

    private fun observeJoin() {
        val nav = (requireActivity() as NavigationHost).navigator
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                requireContext().appContainer.roomManager.joinState.collect { state ->
                    when (state) {
                        is RoomManager.JoinState.Joined -> {
                            requireContext().appContainer.roomManager.resetJoinState()
                            nav.go(Screen.GroupChat(state.roomId))
                        }
                        is RoomManager.JoinState.Failed -> {
                            failures++
                            subtitle.text = state.message
                            pad.clear()
                            shake()
                            requireContext().appContainer.roomManager.resetJoinState()
                        }
                        else -> Unit
                    }
                }
            }
        }
    }

    private fun submit(code: String) {
        val manager = requireContext().appContainer.roomManager
        val pending = manager.pending
        if (pending == null) {
            subtitle.text = "房间已失效，请重新搜索"
            pad.clear()
            return
        }
        subtitle.text = "正在加入…"
        manager.join(pending, code)
    }

    private fun shake() {
        val view = pad
        view.animate().translationX(10f).setDuration(60).withEndAction {
            view.animate().translationX(-10f).setDuration(60).withEndAction {
                view.animate().translationX(0f).setDuration(60).start()
            }.start()
        }.start()
    }

    companion object {
        private const val ARG_ROOM_ID = "roomId"
        private const val ARG_ROOM_NAME = "roomName"

        fun arguments(roomId: String, roomName: String) = Bundle().apply {
            putString(ARG_ROOM_ID, roomId)
            putString(ARG_ROOM_NAME, roomName)
        }
    }
}
