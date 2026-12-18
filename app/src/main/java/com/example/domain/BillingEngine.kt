package com.example.domain

import java.math.BigInteger

/**
 * Pure integer billing & GST engine.
 * - All currency values are integer paise (₹1.00 = 100 paise).
 * - All quantities/weights are integer milli-units (1 kg = 1000 g, 1 pcs = 1000).
 * - All percentages are integer basis points (100% = 10000, 18% = 1800, 2.5% = 250).
 * - Never uses Float or Double. Uses BigInteger with half-up rounding for overflow safety.
 */
object BillingEngine {

    private val THOUSAND = BigInteger.valueOf(1000L)
    private val FIVE_HUNDRED = BigInteger.valueOf(500L)
    private val TEN_THOUSAND = BigInteger.valueOf(10000L)
    private val FIVE_THOUSAND = BigInteger.valueOf(5000L)

    /**
     * Exact gross amount: (qtyMilli * ratePaise) / 1000 rounded half-up.
     * Examples:
     * - 2.500 kg (2500) x ₹250.00 (25000) = 62500 (₹625.00)
     * - 0.750 kg (750)  x ₹1200.00 (120000) = 90000 (₹900.00)
     * - 1.350 kg (1350) x ₹950.00 (95000) = 128250 (₹1282.50)
     */
    fun computeGrossPaise(qtyMilli: Long, ratePaise: Long): Long {
        if (qtyMilli <= 0L || ratePaise <= 0L) return 0L
        val prod = BigInteger.valueOf(qtyMilli).multiply(BigInteger.valueOf(ratePaise))
        return prod.add(FIVE_HUNDRED).divide(THOUSAND).longValueExact()
    }

    fun computeDiscountPaise(basePaise: Long, type: DiscountType, value: Long): Long {
        if (basePaise <= 0L || value <= 0L) return 0L
        val raw = when (type) {
            DiscountType.NONE -> 0L
            DiscountType.FLAT -> value
            DiscountType.PERCENT -> {
                BigInteger.valueOf(basePaise)
                    .multiply(BigInteger.valueOf(value))
                    .add(FIVE_THOUSAND)
                    .divide(TEN_THOUSAND)
                    .longValueExact()
            }
        }
        return raw.coerceIn(0L, basePaise)
    }

    /**
     * Allocates [totalDiscountPaise] proportionally across [bases] using the largest-remainder method
     * so that the sum of shares equals [totalDiscountPaise] exactly.
     */
    fun allocateProportional(bases: List<Long>, totalDiscountPaise: Long): List<Long> {
        if (bases.isEmpty()) return emptyList()
        val sum = bases.sum()
        if (sum <= 0L || totalDiscountPaise <= 0L) return List(bases.size) { 0L }
        val target = totalDiscountPaise.coerceAtMost(sum)
        val sumBig = BigInteger.valueOf(sum)
        val targetBig = BigInteger.valueOf(target)
        val floors = LongArray(bases.size)
        val remainders = Array(bases.size) { BigInteger.ZERO }
        var assigned = 0L
        for (i in bases.indices) {
            val num = BigInteger.valueOf(bases[i]).multiply(targetBig)
            val qr = num.divideAndRemainder(sumBig)
            floors[i] = qr[0].longValueExact()
            remainders[i] = qr[1]
            assigned += floors[i]
        }
        var leftover = (target - assigned).toInt()
        if (leftover > 0) {
            val order = bases.indices.sortedWith(
                compareByDescending<Int> { remainders[it] }.thenByDescending { bases[it] }.thenBy { it }
            )
            for (idx in order) {
                if (leftover <= 0) break
                if (floors[idx] < bases[idx]) {
                    floors[idx] += 1L
                    leftover -= 1
                }
            }
        }
        return floors.toList()
    }

    fun computeBill(
        lines: List<CartLineInput>,
        billType: BillType,
        interState: Boolean,
        billDiscountType: DiscountType = DiscountType.NONE,
        billDiscountValue: Long = 0L,
        roundToRupee: Boolean = false
    ): ComputedBill {
        if (lines.isEmpty()) {
            return ComputedBill(billType, emptyList(), 0, 0, 0, 0, 0, 0, 0, 0, 0)
        }
        val grossList = lines.map { computeGrossPaise(it.qtyMilli, it.ratePaise) }
        val itemDiscList = lines.mapIndexed { idx, line ->
            computeDiscountPaise(grossList[idx], line.discountType, line.discountValue)
        }
        val afterItemList = lines.indices.map { grossList[it] - itemDiscList[it] }
        val subtotal = grossList.sum()
        val totalItemDisc = itemDiscList.sum()
        val baseForBillDisc = afterItemList.sum()
        val totalBillDisc = computeDiscountPaise(baseForBillDisc, billDiscountType, billDiscountValue)
        val billDiscShares = allocateProportional(afterItemList, totalBillDisc)

        val computedLines = lines.mapIndexed { idx, line ->
            val netBase = afterItemList[idx] - billDiscShares[idx]
            val applyGst = billType == BillType.GST_TAX && (line.gstBps ?: 0) > 0
            val gstBps = if (applyGst) (line.gstBps ?: 0) else 0
            val taxable: Long
            val totalTax: Long
            if (!applyGst) {
                taxable = netBase
                totalTax = 0L
            } else if (line.taxInclusive) {
                val denom = BigInteger.valueOf(10000L + gstBps.toLong())
                val halfDenom = denom.divide(BigInteger.TWO)
                taxable = BigInteger.valueOf(netBase)
                    .multiply(TEN_THOUSAND)
                    .add(halfDenom)
                    .divide(denom)
                    .longValueExact()
                totalTax = (netBase - taxable).coerceAtLeast(0L)
            } else {
                taxable = netBase
                totalTax = BigInteger.valueOf(netBase)
                    .multiply(BigInteger.valueOf(gstBps.toLong()))
                    .add(FIVE_THOUSAND)
                    .divide(TEN_THOUSAND)
                    .longValueExact()
            }
            val cgst: Long
            val sgst: Long
            val igst: Long
            if (!applyGst) {
                cgst = 0L; sgst = 0L; igst = 0L
            } else if (interState) {
                cgst = 0L; sgst = 0L; igst = totalTax
            } else {
                cgst = totalTax / 2L
                sgst = totalTax - cgst
                igst = 0L
            }
            val lineTotal = taxable + cgst + sgst + igst
            ComputedLine(
                input = line,
                grossPaise = grossList[idx],
                itemDiscountPaise = itemDiscList[idx],
                afterItemDiscountPaise = afterItemList[idx],
                billDiscountSharePaise = billDiscShares[idx],
                taxablePaise = taxable,
                cgstPaise = cgst,
                sgstPaise = sgst,
                igstPaise = igst,
                lineTotalPaise = lineTotal
            )
        }

        val totalTaxable = computedLines.sumOf { it.taxablePaise }
        val totalCgst = computedLines.sumOf { it.cgstPaise }
        val totalSgst = computedLines.sumOf { it.sgstPaise }
        val totalIgst = computedLines.sumOf { it.igstPaise }
        val rawGrand = computedLines.sumOf { it.lineTotalPaise }
        val roundOff = if (roundToRupee) {
            val rem = rawGrand % 100L
            if (rem == 0L) 0L else if (rem >= 50L) 100L - rem else -rem
        } else 0L

        return ComputedBill(
            billType = billType,
            lines = computedLines,
            subtotalPaise = subtotal,
            itemDiscountPaise = totalItemDisc,
            billDiscountPaise = totalBillDisc,
            taxablePaise = totalTaxable,
            cgstPaise = totalCgst,
            sgstPaise = totalSgst,
            igstPaise = totalIgst,
            roundOffPaise = roundOff,
            grandTotalPaise = (rawGrand + roundOff).coerceAtLeast(0L)
        )
    }

    /**
     * Validates payment drafts before saving an invoice.
     * - Showing/scanning a QR is NEVER proof of payment: UPI requires upiConfirmed == true and ref >= 3 chars.
     * - Total paid may be 0 (full Udari), partial (partial Udari), or exact grandTotalPaise.
     * - Overpayment is rejected so owners explicitly record the exact amount.
     */
    fun validatePayments(grandTotalPaise: Long, drafts: List<PaymentDraft>): String? {
        var total = 0L
        for (p in drafts) {
            if (p.amountPaise <= 0L) return "Payment amount must be greater than ₹0.00"
            when (p.method) {
                PaymentMethod.CASH -> Unit
                PaymentMethod.UPI -> {
                    if (!p.upiConfirmed) return "UPI payment must be manually confirmed after checking money arrived."
                    if (p.upiRef.trim().length < 3) return "Enter the UPI reference / UTR number (at least 3 characters)."
                }
                PaymentMethod.REVERSAL -> return "Reversal payments are only added automatically when cancelling a bill."
            }
            total += p.amountPaise
        }
        if (total > grandTotalPaise) {
            return "Total payment (${Formatters.paiseToRupees(total)}) exceeds bill total (${Formatters.paiseToRupees(grandTotalPaise)})."
        }
        return null
    }

    /**
     * Computes profit strictly for lines that have a purchase cost entered.
     * Uses taxable revenue minus (qtyMilli * purchaseCostPaise / 1000).
     */
    fun computeProfitForLine(qtyMilli: Long, taxablePaise: Long, purchaseCostPaise: Long?): Long? {
        if (purchaseCostPaise == null) return null
        val totalCost = computeGrossPaise(qtyMilli, purchaseCostPaise)
        return taxablePaise - totalCost
    }

    /**
     * Checks if any regular GST bill line is missing a GST rate (we never invent default rates).
     */
    fun findLinesMissingGst(lines: List<CartLineInput>): List<CartLineInput> =
        lines.filter { it.gstBps == null }
}
