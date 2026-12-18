package com.example.domain

import com.example.data.local.*
import java.util.UUID

/**
 * Pure domain helpers for offline 3-device synchronization, UUID idempotency,
 * negative-stock conflict detection, and Udari balance reconciliation.
 */
object LedgerReconciler {

    /**
     * Computes live stock balance (milli-units) for each variety from the append-only ledger.
     */
    fun stockBalances(movements: List<StockMovementEntity>): Map<String, Long> {
        val map = HashMap<String, Long>()
        for (m in movements) {
            map[m.varietyId] = (map[m.varietyId] ?: 0L) + m.deltaMilli
        }
        return map
    }

    /**
     * Walks movements in chronological order per variety and returns the IDs of SALE movements
     * that pushed stock strictly below zero (and were not yet reviewed).
     * Never silently overwrites or drops any sale!
     */
    fun detectNegativeStockSaleIds(movements: List<StockMovementEntity>): Set<String> {
        val flagged = HashSet<String>()
        val byVariety = movements.groupBy { it.varietyId }
        for ((_, list) in byVariety) {
            val sorted = list.sortedWith(compareBy<StockMovementEntity> { it.movedAtMillis }.thenBy { it.id })
            var running = 0L
            for (m in sorted) {
                running += m.deltaMilli
                if (m.movementType == StockMovementType.SALE.name && running < 0L && !m.reviewed) {
                    flagged.add(m.id)
                }
            }
        }
        return flagged
    }

    /**
     * Net paid paise for a single invoice (sum of CASH + UPI + REVERSAL linked to invoiceId).
     */
    fun netPaidForInvoice(invoiceId: String, payments: List<PaymentEntity>): Long =
        payments.asSequence().filter { it.invoiceId == invoiceId }.sumOf { it.amountPaise }

    /**
     * Outstanding balance for a customer across all active invoices minus all payments/repayments
     * linked to that customer (supports both bill-wise and lump-sum running account payments).
     */
    fun customerOutstandingPaise(
        customerId: String,
        invoices: List<InvoiceEntity>,
        payments: List<PaymentEntity>
    ): Long {
        val activeInvoiceIds = HashSet<String>()
        var totalBilled = 0L
        for (inv in invoices) {
            if (inv.customerId == customerId) {
                if (inv.status == InvoiceStatus.ACTIVE.name) {
                    totalBilled += inv.grandTotalPaise
                    activeInvoiceIds.add(inv.id)
                }
            }
        }
        // Only count payments for active invoices OR unlinked customer repayments (cancelled invoice payments are reversed)
        val totalPaid = payments.asSequence()
            .filter { p ->
                if (p.invoiceId != null) p.invoiceId in activeInvoiceIds
                else p.customerId == customerId
            }
            .sumOf { it.amountPaise }
        return totalBilled - totalPaid
    }

    /**
     * Total shop Udari across all active invoices minus linked/unlinked payments.
     */
    fun totalShopOutstandingPaise(
        invoices: List<InvoiceEntity>,
        payments: List<PaymentEntity>
    ): Long {
        val activeIds = invoices.asSequence()
            .filter { it.status == InvoiceStatus.ACTIVE.name }
            .map { it.id }
            .toHashSet()
        val billed = invoices.asSequence()
            .filter { it.status == InvoiceStatus.ACTIVE.name }
            .sumOf { it.grandTotalPaise }
        val paid = payments.asSequence()
            .filter { p -> p.invoiceId == null || p.invoiceId in activeIds }
            .sumOf { it.amountPaise }
        return (billed - paid).coerceAtLeast(0L)
    }
}

/**
 * Pure simulation harness matching ShopLedgerRepository's exact UUID-idempotent outbox protocol.
 * Used by local JVM unit tests to verify 3-device (D1/D2/D3) simultaneous billing, offline reconnect,
 * duplicate retry, and negative-stock conflict flagging.
 */
data class InvoiceBundle(
    val invoice: InvoiceEntity,
    val items: List<InvoiceItemEntity>,
    val payments: List<PaymentEntity>,
    val stockMovements: List<StockMovementEntity>
)

enum class UploadOutcome { CREATED, ALREADY_EXISTS }

class InMemoryCloudLedger {
    val invoices = LinkedHashMap<String, InvoiceEntity>()
    val items = LinkedHashMap<String, InvoiceItemEntity>()
    val payments = LinkedHashMap<String, PaymentEntity>()
    val movements = LinkedHashMap<String, StockMovementEntity>()

    @Synchronized
    fun commitInvoiceIdempotent(bundle: InvoiceBundle): UploadOutcome {
        if (invoices.containsKey(bundle.invoice.id)) {
            // UUID already present: ignore retry so bills, stock, and payments are never duplicated!
            return UploadOutcome.ALREADY_EXISTS
        }
        invoices[bundle.invoice.id] = bundle.invoice
        bundle.items.forEach { items[it.id] = it }
        bundle.payments.forEach { payments[it.id] = it }
        bundle.stockMovements.forEach { mov ->
            val currentBal = movements.values.filter { it.varietyId == mov.varietyId }.sumOf { it.deltaMilli }
            val afterBal = currentBal + mov.deltaMilli
            val flagged = mov.movementType == StockMovementType.SALE.name && afterBal < 0L
            movements[mov.id] = mov.copy(flaggedNegative = mov.flaggedNegative || flagged)
        }
        return UploadOutcome.CREATED
    }

    @Synchronized
    fun addOpeningStock(varietyId: String, qtyMilli: Long, nowMillis: Long) {
        val id = UUID.randomUUID().toString()
        movements[id] = StockMovementEntity(
            id = id, varietyId = varietyId, movementType = StockMovementType.OPENING.name,
            deltaMilli = qtyMilli, deviceId = DeviceSlot.D1.code, movedAtMillis = nowMillis,
            createdByUid = "u1", createdByName = "Owner 1"
        )
    }

    @Synchronized
    fun stockBalance(varietyId: String): Long =
        movements.values.filter { it.varietyId == varietyId }.sumOf { it.deltaMilli }
}
