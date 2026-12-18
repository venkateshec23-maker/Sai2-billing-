package com.example

import com.example.data.local.*
import com.example.domain.*
import com.example.security.PinHasher
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class BillingAndSyncUnitTest {

    // --- 1. Exact Weight / Quantity Math (integer milli-units & paise, zero float) ---

    @Test
    fun weightBillingExamplesExact() {
        // 2.500 kg x 250.00 = 625.00
        assertEquals(62500L, BillingEngine.computeGrossPaise(2500L, 25000L))
        // 0.750 kg (750 g) x 1200.00 = 900.00
        assertEquals(90000L, BillingEngine.computeGrossPaise(750L, 120000L))
        // 1.350 kg x 950.00 = 1282.50
        assertEquals(128250L, BillingEngine.computeGrossPaise(1350L, 95000L))
        // Half-up rounding: 0.005 kg x 100.00 = 0.50 (50 paise), 0.001 kg x 333.33 -> 0.33 (33 paise)
        assertEquals(50L, BillingEngine.computeGrossPaise(5L, 10000L))
        assertEquals(33L, BillingEngine.computeGrossPaise(1L, 33333L))
        // Zero / negative safety
        assertEquals(0L, BillingEngine.computeGrossPaise(0L, 50000L))
        assertEquals(0L, BillingEngine.computeGrossPaise(-10L, 50000L))
    }

    @Test
    fun formattersRoundTripAndPercent() {
        assertEquals("₹1282.50", Formatters.paiseToRupees(128250L))
        assertEquals(128250L, Formatters.rupeesInputToPaise("1282.50"))
        assertEquals(750L, Formatters.qtyInputToMilli("0.750"))
        assertEquals("0.750", Formatters.qtyMilliToString(750L, AppUnit.KG))
        assertEquals("2", Formatters.qtyMilliToString(2000L, AppUnit.PCS))
        assertEquals(250, Formatters.percentInputToBps("2.5"))
        assertEquals("2.5%", Formatters.bpsToPercentString(250))
        assertEquals("18%", Formatters.bpsToPercentString(1800))
    }

    // --- 2. Discounts & Largest-Remainder Allocation ---

    @Test
    fun itemAndBillDiscountsReconcileExactly() {
        // Three equal items of ₹100.00; ₹10.00 flat bill discount (1000 paise) -> shares must sum to 1000 (334, 333, 333)
        val lines = (1..3).map {
            CartLineInput(lineId = "l$it", productName = "Item $it", qtyMilli = 1000L, ratePaise = 10000L)
        }
        val bill = BillingEngine.computeBill(lines, BillType.NORMAL, interState = false, DiscountType.FLAT, 1000L)
        assertEquals(30000L, bill.subtotalPaise)
        assertEquals(1000L, bill.billDiscountPaise)
        assertEquals(1000L, bill.lines.sumOf { it.billDiscountSharePaise })
        assertEquals(29000L, bill.grandTotalPaise)

        // Item 10% discount + 5% bill discount
        val discounted = CartLineInput(
            lineId = "d1", productName = "Cooker", qtyMilli = 1000L, ratePaise = 100000L,
            discountType = DiscountType.PERCENT, discountValue = 1000L // 10% = ₹100
        )
        val b2 = BillingEngine.computeBill(listOf(discounted), BillType.NORMAL, false, DiscountType.PERCENT, 500L) // 5% of 900 = ₹45
        assertEquals(10000L, b2.itemDiscountPaise)
        assertEquals(4500L, b2.billDiscountPaise)
        assertEquals(85500L, b2.grandTotalPaise)
    }

    // --- 3. GST (Exclusive, Inclusive, CGST+SGST, IGST, Composition, Missing GST) ---

    @Test
    fun regularGstExclusiveIntraAndInterState() {
        val line = CartLineInput(lineId = "g1", productName = "Mixer", qtyMilli = 1000L, ratePaise = 100000L, gstBps = 1800, taxInclusive = false)
        val intra = BillingEngine.computeBill(listOf(line), BillType.GST_TAX, interState = false)
        assertEquals(100000L, intra.taxablePaise)
        assertEquals(9000L, intra.cgstPaise)
        assertEquals(9000L, intra.sgstPaise)
        assertEquals(0L, intra.igstPaise)
        assertEquals(118000L, intra.grandTotalPaise)

        val inter = BillingEngine.computeBill(listOf(line), BillType.GST_TAX, interState = true)
        assertEquals(0L, inter.cgstPaise)
        assertEquals(0L, inter.sgstPaise)
        assertEquals(18000L, inter.igstPaise)
        assertEquals(118000L, inter.grandTotalPaise)
    }

    @Test
    fun regularGstInclusiveBackCalculatesTaxable() {
        // ₹1180.00 inclusive of 18% GST -> ₹1000.00 taxable + ₹90 CGST + ₹90 SGST
        val line = CartLineInput(lineId = "g2", productName = "Flask", qtyMilli = 1000L, ratePaise = 118000L, gstBps = 1800, taxInclusive = true)
        val bill = BillingEngine.computeBill(listOf(line), BillType.GST_TAX, interState = false)
        assertEquals(100000L, bill.taxablePaise)
        assertEquals(9000L, bill.cgstPaise)
        assertEquals(9000L, bill.sgstPaise)
        assertEquals(118000L, bill.grandTotalPaise)
    }

    @Test
    fun compositionBillNeverChargesSeparateTaxAndMissingGstDetected() {
        val lineWithGst = CartLineInput(lineId = "c1", productName = "Plate", qtyMilli = 1000L, ratePaise = 50000L, gstBps = 1200)
        val bos = BillingEngine.computeBill(listOf(lineWithGst), BillType.COMPOSITION_BOS, interState = false)
        assertEquals(0L, bos.cgstPaise)
        assertEquals(0L, bos.sgstPaise)
        assertEquals(0L, bos.igstPaise)
        assertEquals(50000L, bos.grandTotalPaise)

        val lineNoGst = CartLineInput(lineId = "c2", productName = "Gift Box", qtyMilli = 1000L, ratePaise = 20000L, gstBps = null)
        assertEquals(1, BillingEngine.findLinesMissingGst(listOf(lineWithGst, lineNoGst)).size)
    }

    // --- 4. Payments, UPI Confirmation Guard, Split & Udari ---

    @Test
    fun upiGuardAndSplitPayments() {
        // Unconfirmed UPI rejected
        val err1 = BillingEngine.validatePayments(50000L, listOf(PaymentDraft(PaymentMethod.UPI, 50000L, upiConfirmed = false, upiRef = "UTR123")))
        assertNotNull(err1)
        // Missing/short UTR rejected
        val err2 = BillingEngine.validatePayments(50000L, listOf(PaymentDraft(PaymentMethod.UPI, 50000L, upiConfirmed = true, upiRef = "12")))
        assertNotNull(err2)
        // Overpayment rejected
        val err3 = BillingEngine.validatePayments(50000L, listOf(PaymentDraft(PaymentMethod.CASH, 60000L)))
        assertNotNull(err3)
        // Valid split: ₹200 cash + ₹200 confirmed UPI on ₹500 bill (₹100 Udari)
        val ok = BillingEngine.validatePayments(
            50000L,
            listOf(
                PaymentDraft(PaymentMethod.CASH, 20000L),
                PaymentDraft(PaymentMethod.UPI, 20000L, upiConfirmed = true, upiRef = "432198765432")
            )
        )
        assertNull(ok)
    }

    @Test
    fun udariPartialRepaymentAndCancellationReversal() {
        val inv1 = sampleInvoice("inv1", "D1/26-27/0001", "D1", 100000L, customerId = "cust1")
        val inv2 = sampleInvoice("inv2", "D2/26-27/0001", "D2", 50000L, customerId = "cust1", status = InvoiceStatus.CANCELLED)
        val p1 = samplePayment("p1", "inv1", "cust1", PaymentMethod.CASH, 30000L)
        val p2 = samplePayment("p2", "inv1", "cust1", PaymentMethod.UPI, 25000L, upiConfirmed = true, upiRef = "UTR9988")
        val pUnlinked = samplePayment("p3", null, "cust1", PaymentMethod.CASH, 10000L) // running-account lump-sum
        val pCancelled = samplePayment("p4", "inv2", "cust1", PaymentMethod.CASH, 50000L)
        val pReversal = samplePayment("p5", "inv2", "cust1", PaymentMethod.REVERSAL, -50000L)
        val allPays = listOf(p1, p2, pUnlinked, pCancelled, pReversal)

        assertEquals(55000L, LedgerReconciler.netPaidForInvoice("inv1", allPays))
        assertEquals(0L, LedgerReconciler.netPaidForInvoice("inv2", allPays))
        // Customer outstanding: 100000 - (30000 + 25000 + 10000) = 35000
        assertEquals(35000L, LedgerReconciler.customerOutstandingPaise("cust1", listOf(inv1, inv2), allPays))
        assertEquals(35000L, LedgerReconciler.totalShopOutstandingPaise(listOf(inv1, inv2), allPays))
    }

    // --- 5. Profit & Warranty & PIN ---

    @Test
    fun profitOnlyWhenCostExistsAndWarrantyAndPin() {
        assertNull(BillingEngine.computeProfitForLine(1000L, 50000L, null))
        // 2.000 kg sold at ₹600 taxable total, purchase cost ₹220/kg -> profit ₹160 (16000 paise)
        assertEquals(16000L, BillingEngine.computeProfitForLine(2000L, 60000L, 22000L))

        val now = 1_700_000_000_000L
        assertEquals(WarrantyStatus.NONE, Formatters.warrantyStatus(0, null, now))
        assertEquals(WarrantyStatus.IN_WARRANTY, Formatters.warrantyStatus(12, now + 1000L, now))
        assertEquals(WarrantyStatus.EXPIRED, Formatters.warrantyStatus(12, now - 1000L, now))

        val hashed = PinHasher.hashPin("4829")
        assertTrue(PinHasher.verifyPin("4829", hashed.saltHex, hashed.hashHex))
        assertFalse(PinHasher.verifyPin("1234", hashed.saltHex, hashed.hashHex))
        assertNotEquals("4829", hashed.hashHex)
    }

    // --- 6. Simulated 3-Device Sync Tests (D1, D2, D3) ---

    @Test
    fun threeDevicesSimultaneousBillsOfflineReconnectDuplicateRetryAndStockConflict() {
        val cloud = InMemoryCloudLedger()
        val varId = "var_steel_plate"
        cloud.addOpeningStock(varId, 5000L, 1000L) // 5 pcs opening stock

        // Offline bills created on D1, D2, D3 with separate per-phone series (never collide!)
        val d1Bundle = sampleBundle(DeviceSlot.D1, 1L, varId, -3000L, 2000L) // sells 3 -> 2 left
        val d2Bundle = sampleBundle(DeviceSlot.D2, 1L, varId, -4000L, 3000L) // sells 4 -> -2 (CONFLICT!)
        val d3Bundle = sampleBundle(DeviceSlot.D3, 1L, varId, -1000L, 4000L) // sells 1 -> -3 (CONFLICT!)

        // Distinct bill numbers
        val numbers = setOf(d1Bundle.invoice.invoiceNumber, d2Bundle.invoice.invoiceNumber, d3Bundle.invoice.invoiceNumber)
        assertEquals(3, numbers.size)
        assertTrue(d1Bundle.invoice.invoiceNumber.startsWith("D1/"))
        assertTrue(d2Bundle.invoice.invoiceNumber.startsWith("D2/"))
        assertTrue(d3Bundle.invoice.invoiceNumber.startsWith("D3/"))

        // Reconnect & upload
        assertEquals(UploadOutcome.CREATED, cloud.commitInvoiceIdempotent(d1Bundle))
        assertEquals(UploadOutcome.CREATED, cloud.commitInvoiceIdempotent(d2Bundle))
        assertEquals(UploadOutcome.CREATED, cloud.commitInvoiceIdempotent(d3Bundle))

        // Duplicate retry after timeout/network drop: must NOT duplicate bill, payment, or stock!
        assertEquals(UploadOutcome.ALREADY_EXISTS, cloud.commitInvoiceIdempotent(d1Bundle))
        assertEquals(UploadOutcome.ALREADY_EXISTS, cloud.commitInvoiceIdempotent(d2Bundle))
        assertEquals(3, cloud.invoices.size)
        assertEquals(3, cloud.payments.size)
        // Stock: 5 - 3 - 4 - 1 = -3 (never silently dropped or overwritten)
        assertEquals(-3000L, cloud.stockBalance(varId))

        // Negative-stock detection flags the two sales that pushed stock below zero (d2 & d3)
        val flagged = LedgerReconciler.detectNegativeStockSaleIds(cloud.movements.values.toList())
        assertEquals(2, flagged.size)
        assertFalse(d1Bundle.stockMovements.first().id in flagged)
        assertTrue(d2Bundle.stockMovements.first().id in flagged)
        assertTrue(d3Bundle.stockMovements.first().id in flagged)
    }

    private fun sampleInvoice(
        id: String, num: String, device: String, total: Long,
        customerId: String? = null, status: InvoiceStatus = InvoiceStatus.ACTIVE
    ) = InvoiceEntity(
        id = id, invoiceNumber = num, deviceId = device, financialYear = "26-27", seqNumber = 1L,
        billType = BillType.NORMAL.name, interState = false, taxInclusive = false,
        customerId = customerId, customerName = "Test", subtotalPaise = total,
        itemDiscountPaise = 0L, billDiscountPaise = 0L, billDiscountType = DiscountType.NONE.name,
        billDiscountValue = 0L, taxablePaise = total, cgstPaise = 0L, sgstPaise = 0L, igstPaise = 0L,
        roundOffPaise = 0L, grandTotalPaise = total, status = status.name,
        issuedAtMillis = 1000L, createdByUid = "u1", createdByName = "Owner 1"
    )

    private fun samplePayment(
        id: String, invId: String?, custId: String?, method: PaymentMethod,
        amount: Long, upiConfirmed: Boolean = false, upiRef: String? = null
    ) = PaymentEntity(
        id = id, invoiceId = invId, customerId = custId, method = method.name,
        amountPaise = amount, upiConfirmed = upiConfirmed, upiRef = upiRef,
        paidAtMillis = 1000L, deviceId = "D1", recordedByUid = "u1", recordedByName = "Owner 1"
    )

    private fun sampleBundle(slot: DeviceSlot, seq: Long, varId: String, deltaMilli: Long, time: Long): InvoiceBundle {
        val invId = UUID.randomUUID().toString()
        val num = Formatters.formatInvoiceNumber(slot, "26-27", seq)
        val inv = sampleInvoice(invId, num, slot.code, 10000L).copy(seqNumber = seq, issuedAtMillis = time)
        val item = InvoiceItemEntity(
            id = UUID.randomUUID().toString(), invoiceId = invId, varietyId = varId,
            productName = "Plate", unit = "pcs", qtyMilli = -deltaMilli, ratePaise = 10000L,
            taxablePaise = 10000L, cgstPaise = 0L, sgstPaise = 0L, igstPaise = 0L, lineTotalPaise = 10000L
        )
        val pay = samplePayment(UUID.randomUUID().toString(), invId, null, PaymentMethod.CASH, 10000L)
        val mov = StockMovementEntity(
            id = UUID.randomUUID().toString(), varietyId = varId, invoiceId = invId,
            movementType = StockMovementType.SALE.name, deltaMilli = deltaMilli,
            deviceId = slot.code, movedAtMillis = time, createdByUid = "u1", createdByName = "Owner 1"
        )
        return InvoiceBundle(inv, listOf(item), listOf(pay), listOf(mov))
    }
}
