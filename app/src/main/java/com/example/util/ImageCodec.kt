package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream

/**
 * Compresses images chosen via the zero-permission Android Photo Picker into compact Base64 strings
 * so product thumbnails and Shop/Owner UPI QR images sync inside Firestore documents on the free Spark tier
 * (without Firebase Storage and well below the 1 MiB document cap).
 */
object ImageCodec {
    fun encodeUriToBase64(context: Context, uri: Uri, maxDimPx: Int = 420, maxBase64Chars: Int = 180_000): String? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (bounds.outWidth / sample > maxDimPx * 2 || bounds.outHeight / sample > maxDimPx * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return null

            val scale = minOf(1f, maxDimPx.toFloat() / maxOf(raw.width, raw.height).toFloat())
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    raw,
                    (raw.width * scale).toInt().coerceAtLeast(1),
                    (raw.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else raw

            var quality = 80
            var result: String
            do {
                val baos = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                result = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                quality -= 12
            } while (result.length > maxBase64Chars && quality >= 30)

            if (scaled !== raw) raw.recycle()
            if (result.length <= maxBase64Chars) result else null
        } catch (_: Exception) {
            null
        }
    }

    fun decodeBase64(data: String?): Bitmap? {
        if (data.isNullOrBlank()) return null
        return try {
            val bytes = Base64.decode(data, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }
}
