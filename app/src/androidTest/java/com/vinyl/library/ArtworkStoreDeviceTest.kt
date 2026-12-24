package com.vinyl.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.vinyl.personalization.CropRect
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

internal class ArtworkStoreDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun saveCroppedImage_uncroppedSquareKeepsSize() {
        assertEquals(600, saveCover(600, 600, CropRect()))
        assertEquals(1024, saveCover(1024, 1024, CropRect()))
    }

    @Test fun saveCroppedImage_resizesLargeAndCroppedImages() {
        assertEquals(1024, saveCover(1500, 1500, CropRect()))
        assertEquals(600, saveCover(900, 600, CropRect(left = 1f / 6, right = 5f / 6)))
    }

    private fun saveCover(width: Int, height: Int, cropRect: CropRect): Int {
        val directory = File(context.cacheDir, "artwork-test-${System.nanoTime()}").apply { mkdirs() }
        try {
            val source = File(directory, "source.jpg")
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            val path = runBlocking {
                ArtworkStore(context.contentResolver).saveCroppedImage(directory, "cover", Uri.fromFile(source), cropRect)
            }
            val saved = checkNotNull(BitmapFactory.decodeFile(path))
            assertEquals(saved.width, saved.height)
            return saved.width
        } finally {
            directory.deleteRecursively()
        }
    }
}
