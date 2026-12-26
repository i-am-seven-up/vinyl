package com.vinyl.library

import android.content.ContentResolver
import android.content.ContentUris
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import com.vinyl.personalization.CropRect
import com.vinyl.personalization.renderGeneratedArtworkJpeg
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Buffer
import kotlin.math.max
import kotlin.math.roundToInt

internal data class ArtworkRequest(
    val songUri: String,
    val version: Long,
    val relativePath: String?,
    val volumeName: String,
    val customArtPath: String? = null,
    val useGeneratedArt: Boolean = false,
    val fallbackTitle: String = "",
)

internal class ArtworkStore(private val contentResolver: ContentResolver) {
    suspend fun findArtwork(request: ArtworkRequest): ByteArray? = withContext(Dispatchers.IO) {
        if (request.useGeneratedArt && request.fallbackTitle.isNotBlank()) {
            return@withContext renderGeneratedArtworkJpeg(request.fallbackTitle, 512)
        }
        val customPath = request.customArtPath
        if (!customPath.isNullOrBlank()) {
            val file = File(customPath)
            if (file.isFile && file.canRead()) {
                try {
                    return@withContext file.readBytes()
                } catch (error: IOException) {
                    Log.d("ArtworkStore", "Custom artwork unreadable", error)
                }
            }
        }
        if (request.songUri.isBlank()) return@withContext null
        val embedded = try {
            val retriever = MediaMetadataRetriever()
            try {
                contentResolver.openAssetFileDescriptor(Uri.parse(request.songUri), "r")?.use { descriptor ->
                    if (descriptor.declaredLength >= 0) {
                        retriever.setDataSource(descriptor.fileDescriptor, descriptor.startOffset, descriptor.declaredLength)
                    } else {
                        retriever.setDataSource(descriptor.fileDescriptor)
                    }
                    retriever.embeddedPicture
                }
            } finally {
                retriever.release()
            }
        } catch (error: IOException) {
            Log.d("ArtworkStore", "Embedded cover unavailable", error)
            null
        } catch (error: RuntimeException) {
            Log.d("ArtworkStore", "Embedded cover unreadable", error)
            null
        }
        if (embedded != null) return@withContext embedded
        if (Build.VERSION.SDK_INT < 29 || request.relativePath == null) return@withContext null
        // Scoped storage may hide sibling images. Only open content URIs already accessible.
        try {
            val collection = MediaStore.Files.getContentUri(request.volumeName)
            contentResolver.query(
                collection, arrayOf(MediaStore.Files.FileColumns._ID),
                "relative_path = ? AND display_name = ?", arrayOf(request.relativePath, "cover.jpg"), null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val uri = ContentUris.withAppendedId(collection, cursor.getLong(0))
                    return@withContext contentResolver.openInputStream(uri)?.use { it.readCoverBytes() }
                }
            }
            null
        } catch (error: IOException) {
            Log.d("ArtworkStore", "Sibling cover unavailable", error)
            null
        } catch (error: RuntimeException) {
            Log.d("ArtworkStore", "Sibling cover inaccessible", error)
            null
        }
    }

    suspend fun saveCroppedImage(
        directory: File,
        fileKey: String,
        sourceUri: Uri,
        cropRect: CropRect,
    ): String = withContext(Dispatchers.IO) {
        val orientation = readExifOrientation(sourceUri)
        val decoded = decodeSampledBitmap(sourceUri, maxDimension = 2048)
            ?: throw IOException("Không đọc được ảnh đã chọn")
        val oriented = applyExifOrientation(decoded, orientation)
        val cropped = run {
            val rect = cropRect.normalized()
            val x = (rect.left * oriented.width).roundToInt().coerceIn(0, (oriented.width - 1).coerceAtLeast(0))
            val y = (rect.top * oriented.height).roundToInt().coerceIn(0, (oriented.height - 1).coerceAtLeast(0))
            val w = ((rect.right - rect.left) * oriented.width).roundToInt().coerceIn(1, oriented.width - x)
            val h = ((rect.bottom - rect.top) * oriented.height).roundToInt().coerceIn(1, oriented.height - y)
            val cut = Bitmap.createBitmap(oriented, x, y, w, h)
            val targetSize = minOf(1024, max(cut.width, cut.height)).coerceAtLeast(64)
            val scaled = Bitmap.createScaledBitmap(cut, targetSize, targetSize, true)
            // Android returns the same bitmap when nothing changes, so never recycle the result.
            if (cut !== oriented && cut !== scaled) cut.recycle()
            if (oriented !== scaled) oriented.recycle()
            scaled
        }
        try {
            if (!directory.exists()) directory.mkdirs()
            val safeName = fileKey.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val targetFile = File(directory, "${safeName}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(targetFile).use { out ->
                if (!cropped.compress(Bitmap.CompressFormat.JPEG, 90, out)) {
                    throw IOException("Không lưu được ảnh bìa")
                }
            }
            targetFile.absolutePath
        } finally {
            cropped.recycle()
        }
    }

    private fun readExifOrientation(uri: Uri): Int {
        return try {
            contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun decodeSampledBitmap(uri: Uri, maxDimension: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private fun java.io.InputStream.readCoverBytes(): ByteArray? {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = read(buffer)
            if (count < 0) return output.toByteArray()
            if (output.size() + count > 8 * 1024 * 1024) return null
            output.write(buffer, 0, count)
        }
    }
}

internal class ArtworkKeyer : Keyer<ArtworkRequest> {
    override fun key(data: ArtworkRequest, options: Options): String {
        return "${data.songUri}:${data.version}:${data.customArtPath.orEmpty()}:${data.useGeneratedArt}:${data.fallbackTitle}"
    }
}

internal class ArtworkFetcherFactory(private val artworkStore: ArtworkStore) : Fetcher.Factory<ArtworkRequest> {
    override fun create(data: ArtworkRequest, options: Options, imageLoader: ImageLoader): Fetcher {
        return Fetcher {
            val bytes = artworkStore.findArtwork(data) ?: throw IOException("No readable album cover")
            SourceFetchResult(
                source = ImageSource(Buffer().write(bytes), options.fileSystem),
                mimeType = null,
                dataSource = DataSource.DISK,
            )
        }
    }
}
