package com.fittrack.data.repo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/** Meal photos in app storage. They're downscaled once, used for the estimate, and kept with the meal. */
class PhotoStore(private val context: Context) {
    private val dir: File get() = File(context.filesDir, "meal_photos").apply { mkdirs() }

    /** A file the camera app can write into (shared through the app's FileProvider). */
    fun captureFile(): File = File(context.cacheDir, "camera").apply { mkdirs() }.let { File(it, "capture.jpg") }

    /**
     * Reads [uri], fixes the rotation, scales the long side to [maxSide] px and stores it as JPEG.
     * Returns the stored path and the bytes sent to the model, or null if it isn't a readable image.
     */
    suspend fun importPhoto(uri: Uri, maxSide: Int = 1280): Pair<String, ByteArray>? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // A bounds-only decode always returns null; the size lands in [bounds].
        val probe = resolver.openInputStream(uri) ?: return@withContext null
        probe.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return@withContext null
        val rotation = runCatching {
            resolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        }.getOrNull()
        val degrees = when (rotation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val scale = maxSide.toFloat() / max(decoded.width, decoded.height)
        val m = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (degrees != 0f) postRotate(degrees)
        }
        val bmp = if (m.isIdentity) decoded else Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
        val bytes = ByteArrayOutputStream().use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 85, out); out.toByteArray() }
        val file = File(dir, "${UUID.randomUUID()}.jpg")
        file.writeBytes(bytes)
        file.absolutePath to bytes
    }

    /** A small bitmap for thumbnails, or null if the file is gone (e.g. after restoring a backup on another phone). */
    suspend fun thumbnail(path: String, maxSide: Int = 480): Bitmap? = withContext(Dispatchers.IO) {
        val f = File(path)
        if (!f.exists()) return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    fun delete(path: String?) { path?.let { runCatching { File(it).takeIf { f -> f.parentFile == dir }?.delete() } } }

    /** Removes photos no meal refers to (e.g. an estimate that was never saved), once they're a day old. */
    fun cleanup(referenced: Set<String>) {
        val cutoff = System.currentTimeMillis() - 24 * 3600_000L
        dir.listFiles()?.forEach { f -> if (f.absolutePath !in referenced && f.lastModified() < cutoff) f.delete() }
    }

    fun sizeLabel(bytes: Int): String = if (bytes < 1024 * 1024) "${(bytes / 1024.0).roundToInt()} KB" else "%.1f MB".format(bytes / 1048576.0)
}
