package com.example.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.local.InvoiceEntity
import com.example.data.local.InvoiceItemEntity
import com.example.data.local.PaymentEntity
import com.example.data.local.ShopConfigEntity
import com.example.domain.AppUnit
import com.example.domain.BillType
import com.example.domain.Formatters
import java.io.File
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ShareHelper {

    fun formatDate(millis: Long): String =
        SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Date(millis))

    fun formatDateTime(millis: Long): String =
        SimpleDateFormat("dd-MM-yyyy hh:mm a", Locale.getDefault()).format(Date(millis))

    fun buildBillWhatsAppMessage(
        config: ShopConfigEntity,
        invoice: InvoiceEntity,
        items: List<InvoiceItemEntity>,
        payments: List<PaymentEntity>
    ): String {
        val paid = payments.sumOf { it.amountPaise }
        val bal = (invoice.grandTotalPaise - paid).coerceAtLeast(0L)
        val typeLabel = when (BillType.from(invoice.billType)) {
            BillType.GST_TAX -> "TAX INVOICE"
            BillType.COMPOSITION_BOS -> "BILL OF SUPPLY"
            BillType.NORMAL -> "SALE BILL"
        }
        val sb = StringBuilder()
        sb.appendLine("*${config.nameEn}*")
        if (config.nameKn.isNotBlank()) sb.appendLine(config.nameKn)
        sb.appendLine(config.addressEn)
        val phones = listOf(config.phone1, config.phone2).filter { it.isNotBlank() }.joinToString(", ")
        sb.appendLine("Ph: $phones")
        if (config.gstin.isNotBlank()) sb.appendLine("GSTIN: ${config.gstin}")
        sb.appendLine("------------------------")
        sb.appendLine("$typeLabel: *${invoice.invoiceNumber}*")
        sb.appendLine("Date: ${formatDate(invoice.issuedAtMillis)}")
        sb.appendLine("Customer: ${invoice.customerName}")
        if (invoice.status == "CANCELLED") sb.appendLine("*STATUS: CANCELLED*")
        sb.appendLine("------------------------")
        items.forEachIndexed { i, it ->
            val unit = AppUnit.from(it.unit)
            val qty = Formatters.qtyMilliToString(it.qtyMilli, unit)
            val label = if (it.varietyName.isNotBlank()) "${it.productName} (${it.varietyName})" else it.productName
            sb.appendLine("${i + 1}. $label — $qty ${unit.code} x ${Formatters.paiseToRupees(it.ratePaise)} = ${Formatters.paiseToRupees(it.lineTotalPaise)}")
            if (!it.serialNumber.isNullOrBlank()) sb.appendLine("   S/N: ${it.serialNumber}")
        }
        sb.appendLine("------------------------")
        val disc = invoice.itemDiscountPaise + invoice.billDiscountPaise
        if (disc > 0L) sb.appendLine("Discount: -${Formatters.paiseToRupees(disc)}")
        if (invoice.billType == BillType.GST_TAX.name) {
            sb.appendLine("Taxable: ${Formatters.paiseToRupees(invoice.taxablePaise)}")
            if (invoice.interState) {
                sb.appendLine("IGST: ${Formatters.paiseToRupees(invoice.igstPaise)}")
            } else {
                sb.appendLine("CGST: ${Formatters.paiseToRupees(invoice.cgstPaise)} | SGST: ${Formatters.paiseToRupees(invoice.sgstPaise)}")
            }
        }
        sb.appendLine("*Total: ${Formatters.paiseToRupees(invoice.grandTotalPaise)}*")
        sb.appendLine("Paid: ${Formatters.paiseToRupees(paid)}")
        if (bal > 0L) sb.appendLine("*Balance (Udari): ${Formatters.paiseToRupees(bal)}*")
        sb.appendLine("Thank you for visiting! / ಧನ್ಯವಾದಗಳು!")
        return sb.toString()
    }

    /**
     * Button 1: Opens customer's WhatsApp chat via https://wa.me/ with pre-filled message.
     * Never sends silently — the owner taps Send in WhatsApp.
     */
    fun openWhatsAppChat(context: Context, rawMobile: String?, message: String): Boolean {
        val digits = Formatters.sanitizeMobileDigits(rawMobile)
        if (digits.length < 10) {
            Toast.makeText(context, "Customer mobile number is missing or incomplete.", Toast.LENGTH_SHORT).show()
            return false
        }
        val phone = when {
            digits.length == 10 -> "91$digits"
            digits.startsWith("0") && digits.length == 11 -> "91${digits.substring(1)}"
            else -> digits
        }
        val encoded = URLEncoder.encode(message, "UTF-8")
        val uri = Uri.parse("https://wa.me/$phone?text=$encoded")
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No browser or WhatsApp app found to open chat.", Toast.LENGTH_SHORT).show()
            false
        }
    }

    /**
     * Button 2: Shares a generated A4 PDF or CSV through Android's native Share Sheet via FileProvider.
     */
    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, chooserTitle)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
