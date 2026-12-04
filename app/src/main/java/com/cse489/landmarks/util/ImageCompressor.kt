package com.cse489.landmarks.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

object ImageMath {
    /** Largest power-of-two sample size that keeps the longest side >= [maxSide]. */
    fun sampleSize(width: Int, height: Int, maxSide: Int): Int {
        if (width <= 0 || height <= 0 || maxSide <= 0) return 1
        var sample = 1
        var longest = maxOf(width, height)
        while (longest / 2 >= maxSide) {
            longest /= 2
            sample *= 2
        }
        return sample
    }
}

/** Decodes, rotates, downscales and JPEG-compresses a picked image to fit the server's 2 MB limit. */
class ImageCompressor(private val context: Context) {

    suspend fun compress(uri: Uri, maxSide: Int = 1280, maxBytes: Int = 1_800_000): File =
        withContext(Dispatchers.IO) {
            // Read the picker Uri's bytes exactly once: re-opening a content:// stream
            // (e.g. from the Photo Picker) multiple times can intermittently fail.
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IOException("Can't open the selected image")

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("The selected file is not a readable image")

            val opts = BitmapFactory.Options().apply { inSampleSize = ImageMath.sampleSize(bounds.outWidth, bounds.outHeight, maxSide) }
            var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                ?: throw IOException("The selected file is not a readable image")

            val rotation = runCatching {
                when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }.getOrDefault(0f)

            val longest = maxOf(bitmap.width, bitmap.height)
            val scale = if (longest > maxSide) maxSide.toFloat() / longest else 1f
            if (rotation != 0f || scale < 1f) {
                val m = Matrix().apply { postRotate(rotation); postScale(scale, scale) }
                bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
            }

            var quality = 90
            val out = ByteArrayOutputStream()
            while (true) {
                out.reset()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                if (out.size() <= maxBytes || quality <= 40) break
                quality -= 10
            }
            if (out.size() > maxBytes) throw IOException("Image is still larger than 2 MB after compression")

            File(context.cacheDir, "upload_${System.currentTimeMillis()}.jpg").also { it.writeBytes(out.toByteArray()) }
        }
}
