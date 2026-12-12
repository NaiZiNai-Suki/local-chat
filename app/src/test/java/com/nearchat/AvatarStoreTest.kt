package com.nearchat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.nearchat.data.media.AvatarStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AvatarStoreTest {

    @Test
    fun saveBitmap_centerCropsAndScalesTo512() {
        val context = RuntimeEnvironment.getApplication()
        val source = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888)

        val path = AvatarStore.saveBitmap(context, source)

        assertNotNull(path)
        val saved = BitmapFactory.decodeFile(path)
        assertNotNull(saved)
        assertEquals(512, saved!!.width)
        assertEquals(512, saved.height)
        assertTrue(AvatarStore.load(path) != null)
    }

    @Test
    fun load_missingPathReturnsNull() {
        assertNull(AvatarStore.load(null))
        assertNull(AvatarStore.load("/does/not/exist.png"))
    }
}
