package com.example.util

import android.graphics.Bitmap
import android.graphics.Color
import com.example.domain.Formatters
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.net.URLEncoder

object QrGenerator {
    private val UPI_REGEX = Regex("^[a-zA-Z0-9.\\-_]{2,100}@[a-zA-Z]{2,64}$")

    fun isValidUpiId(vpa: String): Boolean = UPI_REGEX.matches(vpa.trim())

    fun buildUpiUri(upiId: String, payeeName: String, amountPaise: Long, note: String): String {
        val pa = URLEncoder.encode(upiId.trim(), "UTF-8")
        val pn = URLEncoder.encode(payeeName.trim().ifBlank { "Shree Sai Steels" }, "UTF-8")
        val tn = URLEncoder.encode(note.trim().take(60), "UTF-8")
        val am = Formatters.paiseToRupees(amountPaise.coerceAtLeast(0L), withSymbol = false)
        return "upi://pay?pa=$pa&pn=$pn&am=$am&cu=INR&tn=$tn"
    }

    fun generateQrBitmap(content: String, sizePx: Int = 520): Bitmap? {
        return try {
            val hints = mapOf(EncodeHintType.MARGIN to 1)
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val pixels = IntArray(sizePx * sizePx)
            for (y in 0 until sizePx) {
                val offset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
            }
        } catch (_: Exception) {
            null
        }
    }
}
