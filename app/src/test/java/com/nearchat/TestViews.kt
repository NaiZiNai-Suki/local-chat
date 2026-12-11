package com.nearchat

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import org.robolectric.Shadows.shadowOf

/** Small helpers shared by the Robolectric UI tests. */
object TestViews {

    fun allViews(root: View): List<View> {
        val out = ArrayList<View>()
        fun walk(view: View) {
            out.add(view)
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) walk(view.getChildAt(index))
            }
        }
        walk(root)
        return out
    }

    fun button(root: View, text: String): MaterialButton =
        allViews(root).filterIsInstance<MaterialButton>().first { it.text.toString() == text }

    fun recycler(root: View): RecyclerView? =
        allViews(root).filterIsInstance<RecyclerView>().firstOrNull()

    fun awaitUntil(timeoutMs: Long = 3000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle()
        check(condition()) { "condition not met within $timeoutMs ms" }
    }

    fun clearPrefs(context: Context) {
        context.getSharedPreferences("nearchat_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }
}
