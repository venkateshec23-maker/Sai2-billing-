package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.local.*
import com.example.domain.*
import java.io.File
import java.io.FileOutputStream

/**
 * Generates crisp A4 PDF documents (595 x 842 pt) in Shree Sai Steels & Gifts' maroon/gold/white theme.
 * Uses Android's native StaticLayout + bundled Noto Sans Kannada Typeface so Kannada script ligatures
 * (ottakshara) render accurately offline.
 */
object InvoicePdfGenerator {
    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN = 32f
    private const val CONTENT_W = PAGE_W - MARGIN * 2

    private val COLOR_MAROON = Color.parseColor("#A31621")
    private val COLOR_MAROON_DARK = Color.parseColor("#750B14")
    private val COLOR_GOLD = Color.parseColor("#D49200")
    private val COLOR_GOLD_BG = Color.parseColor("#FFF8E6")
    private val COLOR_INK = Color.parseColor("#201012")
    private val COLOR_MUTED = Color.parseColor("#5D4347")
    private val COLOR_LINE = Color.parseColor("#E3C87E")
    private val COLOR_ROW_ALT = Color.parseColor("#FFFDF7")
    private val COLOR_RED = Color.parseColor("#C62828")
    private val COLOR_GREEN = Color.parseColor("#0F7A4D")

    private fun exportsDir(context: Context): File =
        File(context.cacheDir, "exports").apply { mkdirs() }

    private fun loadTypefaces(context: Context): Pair<Typeface, Typeface> {
        val sans = ResourcesCompat.getFont(context, R.font.plus_jakarta_sans) ?: Typeface.SANS_SERIF
        val kn = ResourcesCompat.getFont(context, R.font.noto_sans_kannada) ?: sans
        return sans to kn
    }

    private fun drawStatic(
        canvas: Canvas,
        text: String,
        paint: TextPaint,
        x: Float,
        y: Float,
        width: Int,
        align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL
    ): Float {
        if (text.isEmpty() || width <= 0) return y
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(align)
            .setIncludePad(false)
            .build()
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
        return y + layout.height
    }

    fun generateInvoicePdf(
        context: Context,
        config: ShopConfigEntity,
        invoice: InvoiceEntity,
        items: List<InvoiceItemEntity>,
        payments: List<PaymentEntity>
    ): File {
        val (sans, kn) = loadTypefaces(context)
        val doc = PdfDocument()
        val billType = BillType.from(invoice.billType)
        val isRegularGst = billType == BillType.GST_TAX

        val logoRaw = BitmapFactory.decodeResource(context.resources, R.drawable.shop_logo)
        val logo = if (logoRaw != null) Bitmap.createScaledBitmap(logoRaw, 74, 74, true) else null

        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
        var canvas = page.canvas

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        fun tp(tf: Typeface, size: Float, color: Int, bold: Boolean = false): TextPaint =
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = if (bold) Typeface.create(tf, Typeface.BOLD) else tf
                textSize = size
                this.color = color
            }

        fun drawHeader(c: Canvas): Float {
            // Outer crisp gold border
            strokePaint.color = COLOR_GOLD
            strokePaint.strokeWidth = 1.6f
            c.drawRoundRect(RectF(18f, 18f, PAGE_W - 18f, PAGE_H - 18f), 8f, 8f, strokePaint)

            // Top maroon accent banner
            fillPaint.color = COLOR_MAROON
            c.drawRect(19f, 19f, PAGE_W - 19f, 30f, fillPaint)
            fillPaint.color = COLOR_GOLD
            c.drawRect(19f, 30f, PAGE_W - 19f, 33f, fillPaint)

            var y = 42f
            if (logo != null) {
                c.drawBitmap(logo, MARGIN, y, null)
            }
            val textX = if (logo != null) MARGIN + 84f else MARGIN
            val textW = (PAGE_W - MARGIN - textX - 125f).toInt().coerceAtLeast(150)

            var ty = y
            ty = drawStatic(c, config.nameEn, tp(sans, 16f, COLOR_MAROON_DARK, true), textX, ty, textW) + 2f
            if (config.nameKn.isNotBlank()) {
                ty = drawStatic(c, config.nameKn, tp(kn, 12.5f, COLOR_MAROON, true), textX, ty, textW) + 2f
            }
            ty = drawStatic(c, config.addressEn, tp(sans, 8.5f, COLOR_MUTED), textX, ty, textW) + 1f
            if (config.addressKn.isNotBlank()) {
                ty = drawStatic(c, config.addressKn, tp(kn, 8.5f, COLOR_MUTED), textX, ty, textW) + 1f
            }
            val phones = listOf(config.phone1, config.phone2).filter { it.isNotBlank() }.joinToString(", ")
            ty = drawStatic(c, "Mob: $phones   |   GSTIN: ${config.gstin}", tp(sans, 8.5f, COLOR_INK, true), textX, ty, textW)

            // Right badge (bill type + number + date)
            val badgeRect = RectF(PAGE_W - MARGIN - 120f, y, PAGE_W - MARGIN, y + 66f)
            fillPaint.color = COLOR_GOLD_BG
            c.drawRoundRect(badgeRect, 6f, 6f, fillPaint)
            strokePaint.color = COLOR_GOLD
            strokePaint.strokeWidth = 1f
            c.drawRoundRect(badgeRect, 6f, 6f, strokePaint)

            val title = when (billType) {
                BillType.GST_TAX -> "TAX INVOICE"
                BillType.COMPOSITION_BOS -> "BILL OF SUPPLY"
                BillType.NORMAL -> "SALE BILL"
            }
            fillPaint.color = COLOR_MAROON
            c.drawRoundRect(RectF(badgeRect.left, badgeRect.top, badgeRect.right, badgeRect.top + 19f), 5f, 5f, fillPaint)
            drawStatic(c, title, tp(sans, 8.5f, Color.WHITE, true), badgeRect.left + 4f, badgeRect.top + 4f, 112, Layout.Alignment.ALIGN_CENTER)
            var by = badgeRect.top + 24f
            by = drawStatic(c, "No: ${invoice.invoiceNumber}", tp(sans, 8.5f, COLOR_INK, true), badgeRect.left + 6f, by, 108, Layout.Alignment.ALIGN_CENTER) + 2f
            by = drawStatic(c, "Date: ${ShareHelper.formatDate(invoice.issuedAtMillis)}", tp(sans, 8f, COLOR_MUTED), badgeRect.left + 6f, by, 108, Layout.Alignment.ALIGN_CENTER) + 2f
            drawStatic(c, "Counter: ${invoice.deviceId}", tp(sans, 7.5f, COLOR_MUTED), badgeRect.left + 6f, by, 108, Layout.Alignment.ALIGN_CENTER)

            y = maxOf(ty, y + 76f) + 8f

            // Cancelled watermark band
            if (invoice.status == InvoiceStatus.CANCELLED.name) {
                fillPaint.color = Color.parseColor("#FDE2E2")
                c.drawRoundRect(RectF(MARGIN, y, PAGE_W - MARGIN, y + 22f), 4f, 4f, fillPaint)
                drawStatic(
                    c,
                    "CANCELLED BILL — ${invoice.cancelReason ?: ""}",
                    tp(sans, 9.5f, COLOR_RED, true),
                    MARGIN + 8f,
                    y + 5f,
                    (CONTENT_W - 16f).toInt(),
                    Layout.Alignment.ALIGN_CENTER
                )
                y += 28f
            }

            // Composition declaration banner
            if (billType == BillType.COMPOSITION_BOS) {
                fillPaint.color = COLOR_GOLD_BG
                c.drawRect(MARGIN, y, PAGE_W - MARGIN, y + 18f, fillPaint)
                drawStatic(
                    c,
                    ShopConstants.COMPOSITION_DECLARATION,
                    tp(sans, 8f, COLOR_MAROON_DARK, true),
                    MARGIN + 4f,
                    y + 4f,
                    (CONTENT_W - 8f).toInt(),
                    Layout.Alignment.ALIGN_CENTER
                )
                y += 22f
            }

            // Customer box
            strokePaint.color = COLOR_LINE
            strokePaint.strokeWidth = 0.8f
            val custTop = y
            var cy = custTop + 6f
            val leftW = (CONTENT_W * 0.62f).toInt()
            cy = drawStatic(c, "To: ${invoice.customerName}", tp(sans, 9.5f, COLOR_INK, true), MARGIN + 8f, cy, leftW) + 1f
            if (!invoice.customerMobile.isNullOrBlank()) {
                cy = drawStatic(c, "Mobile: ${invoice.customerMobile}", tp(sans, 8.5f, COLOR_MUTED), MARGIN + 8f, cy, leftW)
            }
            if (!invoice.buyerGstin.isNullOrBlank()) {
                drawStatic(c, "Buyer GSTIN: ${invoice.buyerGstin}", tp(sans, 8.5f, COLOR_INK, true), MARGIN + leftW + 8f, custTop + 6f, (CONTENT_W - leftW - 16f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
            }
            if (isRegularGst) {
                val supply = if (invoice.interState) "Supply: Inter-State (IGST)" else "Supply: Karnataka (CGST+SGST)"
                drawStatic(c, supply, tp(sans, 8f, COLOR_MUTED), MARGIN + leftW + 8f, custTop + 18f, (CONTENT_W - leftW - 16f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
            }
            val custBottom = maxOf(cy + 6f, custTop + 34f)
            c.drawRoundRect(RectF(MARGIN, custTop, PAGE_W - MARGIN, custBottom), 4f, 4f, strokePaint)
            return custBottom + 10f
        }

        val colWidths = if (isRegularGst) {
            floatArrayOf(24f, 162f, 48f, 62f, 60f, 42f, 40f, 93f) // sum = 531
        } else {
            floatArrayOf(28f, 224f, 75f, 74f, 50f, 80f) // sum = 531
        }
        val colHeaders = if (isRegularGst) {
            arrayOf("#", "Particulars", "HSN", "Qty/Wt", "Rate", "Disc", "GST", "Amount")
        } else {
            arrayOf("#", "Particulars", "Qty/Wt", "Rate", "Disc", "Amount")
        }

        fun drawTableHeader(c: Canvas, y: Float): Float {
            fillPaint.color = COLOR_MAROON
            c.drawRect(MARGIN, y, PAGE_W - MARGIN, y + 20f, fillPaint)
            var x = MARGIN
            val hPaint = tp(sans, 8f, Color.WHITE, true)
            for (i in colHeaders.indices) {
                val align = if (i <= 1) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_OPPOSITE
                drawStatic(c, colHeaders[i], hPaint, x + 3f, y + 5f, (colWidths[i] - 6f).toInt(), align)
                x += colWidths[i]
            }
            return y + 20f
        }

        var y = drawHeader(canvas)
        y = drawTableHeader(canvas, y)

        items.forEachIndexed { idx, item ->
            val unit = AppUnit.from(item.unit)
            val label = buildString {
                append(item.productName)
                if (item.varietyName.isNotBlank()) append(" (${item.varietyName})")
                if (!item.serialNumber.isNullOrBlank()) append("\nS/N: ${item.serialNumber}")
                if (item.warrantyMonths > 0) {
                    val exp = item.warrantyExpiryMillis?.let { ShareHelper.formatDate(it) } ?: ""
                    append("\nWarranty: ${item.warrantyMonths}m (till $exp)")
                }
            }
            val descLayout = StaticLayout.Builder.obtain(label, 0, label.length, tp(kn, 8.2f, COLOR_INK), (colWidths[1] - 6f).toInt())
                .setIncludePad(false).build()
            val rowH = maxOf(20f, descLayout.height + 8f)

            if (y + rowH > PAGE_H - 180f) {
                drawStatic(canvas, "Page $pageNum", tp(sans, 7.5f, COLOR_MUTED), MARGIN, PAGE_H - 32f, CONTENT_W.toInt(), Layout.Alignment.ALIGN_OPPOSITE)
                doc.finishPage(page)
                pageNum += 1
                page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
                canvas = page.canvas
                y = drawHeader(canvas)
                y = drawTableHeader(canvas, y)
            }

            if (idx % 2 == 1) {
                fillPaint.color = COLOR_ROW_ALT
                canvas.drawRect(MARGIN, y, PAGE_W - MARGIN, y + rowH, fillPaint)
            }
            strokePaint.color = COLOR_LINE
            strokePaint.strokeWidth = 0.5f
            canvas.drawLine(MARGIN, y + rowH, PAGE_W - MARGIN, y + rowH, strokePaint)

            val qtyStr = "${Formatters.qtyMilliToString(item.qtyMilli, unit)} ${unit.code}"
            val rateStr = Formatters.paiseToRupees(item.ratePaise, false)
            val discStr = if (item.discountPaise > 0L) Formatters.paiseToRupees(item.discountPaise, false) else "-"
            val amtStr = Formatters.paiseToRupees(item.lineTotalPaise, false)
            val cellPaint = tp(sans, 8.2f, COLOR_INK)

            var x = MARGIN
            drawStatic(canvas, "${idx + 1}", cellPaint, x + 3f, y + 4f, (colWidths[0] - 6f).toInt())
            x += colWidths[0]
            canvas.save(); canvas.translate(x + 3f, y + 4f); descLayout.draw(canvas); canvas.restore()
            x += colWidths[1]

            if (isRegularGst) {
                drawStatic(canvas, item.hsn ?: "-", cellPaint, x + 3f, y + 4f, (colWidths[2] - 6f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
                x += colWidths[2]
                drawStatic(canvas, qtyStr, cellPaint, x + 3f, y + 4f, (colWidths[3] - 6f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
                x += colWidths[3]
                drawStatic(canvas, rateStr, cellPaint, x + 3f, y + 4f, (colWidths[4] - 6f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
                x += colWidths[4]
                drawStatic(canvas, discStr, cellPaint, x + 3f, y + 4f, (colWidths[5] - 6f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
                x += colWidths[5]
                val gstStr = item.gstBps?.let { Formatters.bpsToPercentString(it) } ?: "0%"
                drawStatic(canvas, gstStr, cellPaint, x + 3f, y + 4f, (colWidths[6] - 6f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
                x += colWidths[6]
                drawStatic(canvas, amtStr, tp(sans, 8.2f, COLOR_INK, true), x + 3f, y + 4f, (colWidths[7] - 6f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
            } else {
                drawStatic(canvas, qtyStr, cellPaint, x + 3f, y + 4f, (colWidths[2] - 6f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
                x += colWidths[2]
                drawStatic(canvas, rateStr, cellPaint, x + 3f, y + 4f, (colWidths[3] - 6f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
                x += colWidths[3]
                drawStatic(canvas, discStr, cellPaint, x + 3f, y + 4f, (colWidths[4] - 6f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
                x += colWidths[4]
                drawStatic(canvas, amtStr, tp(sans, 8.2f, COLOR_INK, true), x + 3f, y + 4f, (colWidths[5] - 6f).toInt(), Layout.Alignment.ALIGN_OPPOSITE)
            }
            y += rowH
        }

        // Totals + Payments block
        y += 12f
        val leftX = MARGIN
        val leftBoxW = 285f
        val rightX = MARGIN + leftBoxW + 16f
        val rightBoxW = CONTENT_W - leftBoxW - 16f

        val paid = payments.sumOf { it.amountPaise }
        val balance = (invoice.grandTotalPaise - paid).coerceAtLeast(0L)

        var ly = y
        ly = drawStatic(canvas, "Payments Recorded", tp(sans, 9f, COLOR_MAROON_DARK, true), leftX, ly, leftBoxW.toInt()) + 4f
        if (payments.isEmpty()) {
            ly = drawStatic(canvas, "No payment recorded at billing (Udari / Credit).", tp(sans, 8.2f, COLOR_MUTED), leftX, ly, leftBoxW.toInt()) + 3f
        } else {
            payments.forEach { p ->
                val ref = if (!p.upiRef.isNullOrBlank()) " (Ref: ${p.upiRef})" else ""
                val line = "• ${p.method}: ${Formatters.paiseToRupees(p.amountPaise)}$ref — ${ShareHelper.formatDate(p.paidAtMillis)}"
                ly = drawStatic(canvas, line, tp(sans, 8f, COLOR_INK), leftX, ly, leftBoxW.toInt()) + 2f
            }
        }
        if (!invoice.notes.isNullOrBlank()) {
            ly += 4f
            ly = drawStatic(canvas, "Note: ${invoice.notes}", tp(sans, 8f, COLOR_MUTED), leftX, ly, leftBoxW.toInt())
        }

        var ry = y
        fun sumRow(label: String, value: String, bold: Boolean = false, color: Int = COLOR_INK) {
            drawStatic(canvas, label, tp(sans, if (bold) 9.5f else 8.4f, color, bold), rightX, ry, (rightBoxW * 0.56f).toInt())
            ry = drawStatic(canvas, value, tp(sans, if (bold) 9.5f else 8.4f, color, bold), rightX + rightBoxW * 0.56f, ry, (rightBoxW * 0.44f).toInt(), Layout.Alignment.ALIGN_OPPOSITE) + 3f
        }
        sumRow("Subtotal", Formatters.paiseToRupees(invoice.subtotalPaise))
        if (invoice.itemDiscountPaise > 0L) sumRow("Item Discount", "-${Formatters.paiseToRupees(invoice.itemDiscountPaise)}")
        if (invoice.billDiscountPaise > 0L) sumRow("Bill Discount", "-${Formatters.paiseToRupees(invoice.billDiscountPaise)}")
        if (isRegularGst) {
            sumRow("Taxable Value", Formatters.paiseToRupees(invoice.taxablePaise))
            if (invoice.interState) {
                sumRow("IGST", Formatters.paiseToRupees(invoice.igstPaise))
            } else {
                sumRow("CGST", Formatters.paiseToRupees(invoice.cgstPaise))
                sumRow("SGST", Formatters.paiseToRupees(invoice.sgstPaise))
            }
        }
        if (invoice.roundOffPaise != 0L) {
            val sign = if (invoice.roundOffPaise > 0) "+" else ""
            sumRow("Round Off", "$sign${Formatters.paiseToRupees(invoice.roundOffPaise)}")
        }
        fillPaint.color = COLOR_GOLD_BG
        canvas.drawRoundRect(RectF(rightX - 4f, ry - 2f, rightX + rightBoxW + 4f, ry + 18f), 4f, 4f, fillPaint)
        sumRow("Grand Total", Formatters.paiseToRupees(invoice.grandTotalPaise), bold = true, color = COLOR_MAROON_DARK)
        ry += 2f
        sumRow("Paid", Formatters.paiseToRupees(paid), bold = true, color = COLOR_GREEN)
        if (balance > 0L && invoice.status == InvoiceStatus.ACTIVE.name) {
            sumRow("Balance Due (Udari)", Formatters.paiseToRupees(balance), bold = true, color = COLOR_RED)
        }

        // Footer (jurisdiction, Kannada thanks, signature)
        val footerY = PAGE_H - 96f
        strokePaint.color = COLOR_GOLD
        strokePaint.strokeWidth = 1f
        canvas.drawLine(MARGIN, footerY, PAGE_W - MARGIN, footerY, strokePaint)
        var fy = footerY + 8f
        if (billType == BillType.COMPOSITION_BOS) {
            fy = drawStatic(canvas, "• ${ShopConstants.COMPOSITION_DECLARATION}", tp(sans, 7.6f, COLOR_MUTED), MARGIN, fy, 330) + 1f
            fy = drawStatic(canvas, "• ${ShopConstants.COMPOSITION_DECLARATION_KN}", tp(kn, 7.6f, COLOR_MUTED), MARGIN, fy, 330) + 1f
        }
        if (config.jurisdiction.isNotBlank()) {
            fy = drawStatic(canvas, "• ${config.jurisdiction}", tp(sans, 7.8f, COLOR_INK), MARGIN, fy, 330) + 2f
        }
        drawStatic(canvas, "ಧನ್ಯವಾದಗಳು! ಮತ್ತೆ ಭೇಟಿ ನೀಡಿ.", tp(kn, 8.5f, COLOR_MAROON), MARGIN, fy, 330)

        drawStatic(canvas, "For ${config.nameEn}", tp(sans, 8.2f, COLOR_INK, true), PAGE_W - MARGIN - 180f, footerY + 8f, 180, Layout.Alignment.ALIGN_OPPOSITE)
        drawStatic(canvas, "Authorised Signatory", tp(sans, 7.8f, COLOR_MUTED), PAGE_W - MARGIN - 180f, footerY + 46f, 180, Layout.Alignment.ALIGN_OPPOSITE)
        drawStatic(canvas, "Page $pageNum  •  Billed by ${invoice.createdByName}", tp(sans, 7f, COLOR_MUTED), MARGIN, PAGE_H - 31f, CONTENT_W.toInt(), Layout.Alignment.ALIGN_CENTER)

        doc.finishPage(page)
        val safeName = invoice.invoiceNumber.replace("/", "_").replace(" ", "_")
        val outFile = File(exportsDir(context), "Bill_$safeName.pdf")
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        return outFile
    }

    fun generateSimpleReportPdf(
        context: Context,
        config: ShopConfigEntity,
        title: String,
        subtitle: String,
        lines: List<String>,
        filePrefix: String
    ): File {
        val (sans, kn) = loadTypefaces(context)
        val doc = PdfDocument()
        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
        var c = page.canvas
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun tp(tf: Typeface, size: Float, color: Int, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = if (bold) Typeface.create(tf, Typeface.BOLD) else tf
            textSize = size; this.color = color
        }

        fun header(): Float {
            paint.color = COLOR_MAROON
            c.drawRect(0f, 0f, PAGE_W.toFloat(), 14f, paint)
            var y = 26f
            y = drawStatic(c, "${config.nameEn}  |  ${config.nameKn}", tp(kn, 12f, COLOR_MAROON_DARK, true), MARGIN, y, CONTENT_W.toInt()) + 2f
            y = drawStatic(c, title, tp(sans, 14f, COLOR_INK, true), MARGIN, y, CONTENT_W.toInt()) + 2f
            y = drawStatic(c, subtitle, tp(sans, 9f, COLOR_MUTED), MARGIN, y, CONTENT_W.toInt()) + 6f
            paint.color = COLOR_GOLD
            c.drawRect(MARGIN, y, PAGE_W - MARGIN, y + 1.5f, paint)
            return y + 10f
        }

        var y = header()
        for (line in lines) {
            val isHeading = line.startsWith("## ")
            val clean = if (isHeading) line.removePrefix("## ") else line
            val tPaint = if (isHeading) tp(sans, 10.5f, COLOR_MAROON_DARK, true) else tp(kn, 8.8f, COLOR_INK)
            val layout = StaticLayout.Builder.obtain(clean, 0, clean.length, tPaint, CONTENT_W.toInt()).setIncludePad(false).build()
            if (y + layout.height + 6f > PAGE_H - 36f) {
                doc.finishPage(page)
                pageNum += 1
                page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
                c = page.canvas
                y = header()
            }
            if (isHeading) y += 4f
            c.save(); c.translate(MARGIN, y); layout.draw(c); c.restore()
            y += layout.height + 4f
        }
        doc.finishPage(page)
        val out = File(exportsDir(context), "${filePrefix}_${System.currentTimeMillis()}.pdf")
        FileOutputStream(out).use { doc.writeTo(it) }
        doc.close()
        return out
    }

    fun writeCsvFile(context: Context, fileName: String, content: String): File {
        val out = File(exportsDir(context), fileName)
        out.writeText(content, Charsets.UTF_8)
        return out
    }
}
