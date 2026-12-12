package com.nearchat.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

/** Stores the user avatar as a square PNG in app-private storage. */
object AvatarStore {

    private const val FILE_NAME = "avatar.png"
    private const val SIZE = 512

    /**
     * Reads [uri] from the system picker, center-crops it to a square, scales it
     * down and writes it to internal storage. Returns the saved path or null.
     */
    fun save(context: Context, uri: Uri): String? = runCatching {
        val input = context.contentResolver.openInputStream(uri) ?: return null
        val original = input.use { BitmapFactory.decodeStream(it) } ?: return null
        val path = saveBitmap(context, original)
        original.recycle()
        path
    }.getOrNull()

    /** Center-crops [original] to a square, scales to 512 and stores it. */
    fun saveBitmap(context: Context, original: Bitmap): String? = runCatching {
        val side = min(original.width, original.height)
        if (side <= 0) return null
        val square = Bitmap.createBitmap(
            original,
            (original.width - side) / 2,
            (original.height - side) / 2,
            side,
            side
        )
        val scaled = Bitmap.createScaledBitmap(square, SIZE, SIZE, true)
        val file = File(context.filesDir, FILE_NAME)
        FileOutputStream(file).use { out ->
            scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        if (square !== original) square.recycle()
        if (scaled !== square) scaled.recycle()
        file.absolutePath
    }.getOrNull()

    fun load(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        return runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
    }
}
