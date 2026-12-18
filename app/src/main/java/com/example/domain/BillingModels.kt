package com.example.domain

import java.util.Calendar
import java.util.Locale

enum class GstMode { COMPOSITION, REGULAR;
    companion object { fun from(raw: String?): GstMode = entries.firstOrNull { it.name == raw } ?: COMPOSITION }
}

enum class BillType { NORMAL, GST_TAX, COMPOSITION_BOS;
    companion object { fun from(raw: String?): BillType = entries.firstOrNull { it.name == raw } ?: NORMAL }
}

enum class PriceList { RETAIL, WHOLESALE, REGULAR, SPECIAL;
    companion object { fun from(raw: String?): PriceList = entries.firstOrNull { it.name == raw } ?: RETAIL }
}

enum class DiscountType { NONE, FLAT, PERCENT;
    companion object { fun from(raw: String?): DiscountType = entries.firstOrNull { it.name == raw } ?: NONE }
}

enum class PaymentMethod { CASH, UPI, REVERSAL;
    companion object { fun from(raw: String?): PaymentMethod = entries.firstOrNull { it.name == raw } ?: CASH }
}

enum class StockMovementType { OPENING, PURCHASE, SALE, SALE_REVERSAL, CORRECTION;
    companion object { fun from(raw: String?): StockMovementType = entries.firstOrNull { it.name == raw } ?: CORRECTION }
}

enum class InvoiceStatus { ACTIVE, CANCELLED;
    companion object { fun from(raw: String?): InvoiceStatus = entries.firstOrNull { it.name == raw } ?: ACTIVE }
}

enum class AuditAction {
    PRICE_CHANGE, BILL_CANCEL, STOCK_CORRECTION, OWNER_UPDATE,
    SETTINGS_CHANGE, STOCK_REVIEW, BACKUP_RESTORE;
    companion object { fun from(raw: String?): AuditAction = entries.firstOrNull { it.name == raw } ?: SETTINGS_CHANGE }
}

enum class AppUnit(val code: String, val supportsWeightKeypad: Boolean) {
    KG("kg", true),
    G("g", true),
    PCS("pcs", false),
    SET("set", false),
    BOX("box", false),
    LITRE("litre", true);

    companion object {
        fun from(raw: String?): AppUnit = entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: PCS
    }
}

enum class DeviceSlot(val code: String) {
    D1("D1"), D2("D2"), D3("D3");
    companion object { fun from(raw: String?): DeviceSlot = entries.firstOrNull { it.code == raw } ?: D1 }
}

enum class WarrantyStatus { NONE, IN_WARRANTY, EXPIRED }

enum class SyncState { ONLINE, OFFLINE, SYNCING }

data class CartLineInput(
    val lineId: String,
    val varietyId: String? = null,
    val productName: String,
    val varietyName: String = "",
    val categoryName: String? = null,
    val hsn: String? = null,
    val unit: AppUnit = AppUnit.PCS,
    /** Integer milli-units: 1 kg = 1000, 750 g = 750, 1 pcs = 1000, 2.500 kg = 2500 */
    val qtyMilli: Long,
    /** Rate per 1 whole unit (1000 milli-units) in integer paise (₹250.00 = 25000) */
    val ratePaise: Long,
    val discountType: DiscountType = DiscountType.NONE,
    /** For FLAT: integer paise. For PERCENT: basis points (e.g., 10% = 1000, 2.5% = 250) */
    val discountValue: Long = 0L,
    /** GST rate in basis points (e.g., 18% = 1800, 12% = 1200, 5% = 500). Null = not entered (no default!). */
    val gstBps: Int? = null,
    val taxInclusive: Boolean = false,
    val purchaseCostPaise: Long? = null,
    val serialNumber: String? = null,
    val warrantyMonths: Int = 0
)

data class ComputedLine(
    val input: CartLineInput,
    val grossPaise: Long,
    val itemDiscountPaise: Long,
    val afterItemDiscountPaise: Long,
    val billDiscountSharePaise: Long,
    val taxablePaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long,
    val igstPaise: Long,
    val lineTotalPaise: Long
)

data class ComputedBill(
    val billType: BillType,
    val lines: List<ComputedLine>,
    val subtotalPaise: Long,
    val itemDiscountPaise: Long,
    val billDiscountPaise: Long,
    val taxablePaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long,
    val igstPaise: Long,
    val roundOffPaise: Long,
    val grandTotalPaise: Long
)

data class PaymentDraft(
    val method: PaymentMethod,
    val amountPaise: Long,
    val upiConfirmed: Boolean = false,
    val upiRef: String = "",
    val upiQrSource: String = ""
)

data class MoneyFormat(val formatted: String)

object Formatters {
    fun paiseToRupees(paise: Long, withSymbol: Boolean = true): String {
        val neg = paise < 0
        val abs = if (neg) -paise else paise
        val rupees = abs / 100L
        val rem = abs % 100L
        val sign = if (neg) "-" else ""
        val sym = if (withSymbol) "₹" else ""
        return String.format(Locale.US, "%s%s%d.%02d", sign, sym, rupees, rem)
    }

    fun rupeesInputToPaise(raw: String): Long? {
        val cleaned = raw.trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        val neg = cleaned.startsWith("-")
        val body = if (neg) cleaned.substring(1) else cleaned
        if (body.isEmpty()) return null
        val parts = body.split(".")
        if (parts.size > 2) return null
        val whole = if (parts[0].isEmpty()) 0L else parts[0].toLongOrNull() ?: return null
        val frac = if (parts.size == 2) {
            val f = parts[1].take(2).padEnd(2, '0')
            f.toLongOrNull() ?: return null
        } else 0L
        val total = whole * 100L + frac
        return if (neg) -total else total
    }

    fun percentInputToBps(raw: String): Int? {
        val cleaned = raw.trim().replace("%", "")
        if (cleaned.isEmpty()) return null
        val parts = cleaned.split(".")
        if (parts.size > 2) return null
        val whole = if (parts[0].isEmpty()) 0 else parts[0].toIntOrNull() ?: return null
        val frac = if (parts.size == 2) parts[1].take(2).padEnd(2, '0').toIntOrNull() ?: return null else 0
        return whole * 100 + frac
    }

    fun bpsToPercentString(bps: Int): String {
        val whole = bps / 100
        val frac = bps % 100
        return if (frac == 0) "$whole%" else String.format(Locale.US, "%d.%02d", whole, frac).trimEnd('0').trimEnd('.') + "%"
    }

    fun qtyMilliToString(qtyMilli: Long, unit: AppUnit): String {
        val neg = qtyMilli < 0
        val abs = if (neg) -qtyMilli else qtyMilli
        val sign = if (neg) "-" else ""
        val whole = abs / 1000L
        val rem = abs % 1000L
        return if (unit.supportsWeightKeypad) {
            String.format(Locale.US, "%s%d.%03d", sign, whole, rem)
        } else if (rem == 0L) {
            "$sign$whole"
        } else {
            val trimmed = String.format(Locale.US, "%03d", rem).trimEnd('0')
            "$sign$whole.$trimmed"
        }
    }

    fun qtyInputToMilli(raw: String): Long? {
        val cleaned = raw.trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        val neg = cleaned.startsWith("-")
        val body = if (neg) cleaned.substring(1) else cleaned
        if (body.isEmpty()) return null
        val parts = body.split(".")
        if (parts.size > 2) return null
        val whole = if (parts[0].isEmpty()) 0L else parts[0].toLongOrNull() ?: return null
        val frac = if (parts.size == 2) parts[1].take(3).padEnd(3, '0').toLongOrNull() ?: return null else 0L
        val total = whole * 1000L + frac
        return if (neg) -total else total
    }

    fun financialYearCode(timeMillis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = timeMillis }
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) // 0 = Jan, 3 = April
        val startYear = if (month >= Calendar.APRIL) year else year - 1
        val endYear = startYear + 1
        return String.format(Locale.US, "%02d-%02d", startYear % 100, endYear % 100)
    }

    fun formatInvoiceNumber(deviceSlot: DeviceSlot, financialYear: String, seqNumber: Long): String {
        return String.format(Locale.US, "%s/%s/%04d", deviceSlot.code, financialYear, seqNumber)
    }

    fun addMonths(startMillis: Long, months: Int): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = startMillis }
        cal.add(Calendar.MONTH, months)
        return cal.timeInMillis
    }

    fun warrantyStatus(warrantyMonths: Int, expiryMillis: Long?, nowMillis: Long): WarrantyStatus {
        if (warrantyMonths <= 0 || expiryMillis == null) return WarrantyStatus.NONE
        return if (nowMillis <= expiryMillis) WarrantyStatus.IN_WARRANTY else WarrantyStatus.EXPIRED
    }

    fun sanitizeMobileDigits(raw: String?): String =
        raw.orEmpty().filter { it.isDigit() }
}
