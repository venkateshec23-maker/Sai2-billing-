package com.example.data

import com.example.data.backup.JsonBackupCodec
import com.example.data.backup.ShopBackupSnapshot
import com.example.data.local.*
import com.example.data.remote.ShopAccessResult
import com.example.data.remote.ShopFirestoreClient
import com.example.data.remote.friendlyFirestoreMessage
import com.example.domain.*
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

data class OwnerSession(
    val uid: String,
    val email: String,
    val displayName: String
)

data class ShopUiSnapshot(
    val config: ShopConfigEntity = ShopConfigEntity(),
    val categories: List<CategoryEntity> = emptyList(),
    val subcategories: List<SubcategoryEntity> = emptyList(),
    val products: List<ProductEntity> = emptyList(),
    val varieties: List<VarietyEntity> = emptyList(),
    val customers: List<CustomerEntity> = emptyList(),
    val invoices: List<InvoiceEntity> = emptyList(),
    val invoiceItems: List<InvoiceItemEntity> = emptyList(),
    val payments: List<PaymentEntity> = emptyList(),
    val stockMovements: List<StockMovementEntity> = emptyList(),
    val auditLogs: List<AuditLogEntity> = emptyList(),
    val outbox: List<OutboxEntity> = emptyList(),
    val pendingCount: Int = 0
)

/**
 * Single offline-first write gateway.
 * - Every mutation commits atomically to Room first (with a UUID outbox entry) so the app works 100% offline.
 * - Outbox sync flushes automatically whenever connectivity is restored or when an owner taps Sync Now.
 * - Remote Firestore snapshot listeners merge updates from the other two phones into Room in real time.
 */
class ShopLedgerRepository(
    private val dao: ShopDao,
    private val prefs: LocalPrefs,
    private val remote: ShopFirestoreClient,
    private val network: NetworkMonitor,
    private val auth: FirebaseAuth,
    private val projectId: String = "",
    private val databaseId: String = ""
) {
    private val syncMutex = Mutex()
    private val listeners = mutableListOf<ListenerRegistration>()
    private var connectivityJob: Job? = null

    private val _syncState = MutableStateFlow(SyncState.OFFLINE)
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    val devicePrefs: Flow<DevicePrefsState> = prefs.state
    val shopConfig: Flow<ShopConfigEntity> = dao.observeShopConfig(ShopConstants.SHOP_ID).map { it ?: ShopConfigEntity() }
    val categories: Flow<List<CategoryEntity>> = dao.observeCategories()
    val subcategories: Flow<List<SubcategoryEntity>> = dao.observeSubcategories()
    val products: Flow<List<ProductEntity>> = dao.observeProducts()
    val varieties: Flow<List<VarietyEntity>> = dao.observeVarieties()
    val customers: Flow<List<CustomerEntity>> = dao.observeCustomers()
    val invoices: Flow<List<InvoiceEntity>> = dao.observeInvoices()
    val invoiceItems: Flow<List<InvoiceItemEntity>> = dao.observeInvoiceItems()
    val payments: Flow<List<PaymentEntity>> = dao.observePayments()
    val stockMovements: Flow<List<StockMovementEntity>> = dao.observeStockMovements()
    val auditLogs: Flow<List<AuditLogEntity>> = dao.observeAuditLogs()
    val outbox: Flow<List<OutboxEntity>> = dao.observeOutbox()
    val pendingCount: Flow<Int> = dao.observePendingCount()

    fun currentSession(): OwnerSession? {
        val u = auth.currentUser ?: return null
        val email = u.email?.trim()?.lowercase(Locale.ROOT) ?: return null
        return OwnerSession(
            uid = u.uid,
            email = email,
            displayName = u.displayName?.trim()?.ifBlank { email.substringBefore("@") } ?: email.substringBefore("@")
        )
    }

    private suspend fun activeMemberEmails(session: OwnerSession): List<String> {
        val cfg = dao.getShopConfig(ShopConstants.SHOP_ID)
        val list = cfg?.memberEmailsList().orEmpty()
        return if (session.email in list) list else (list + session.email).distinct().take(ShopConstants.MAX_OWNERS)
    }

    suspend fun authorizeAndStartSync(scope: CoroutineScope): ShopAccessResult {
        val cached = dao.getShopConfig(ShopConstants.SHOP_ID)
        if (cached == null) {
            // Seed local default shop config (not mock data — strictly user's prompt & paper bill details)
            dao.upsertShopConfig(ShopConfigEntity())
        }
        val result = remote.verifyOrBootstrapShop(cached)
        when (result) {
            is ShopAccessResult.Authorized -> {
                dao.upsertShopConfig(result.config)
                startRealtimeAndConnectivity(scope, currentSession()?.email ?: return result)
            }
            is ShopAccessResult.OfflineCached -> {
                val session = currentSession()
                if (session != null && cached != null && session.email in cached.memberEmailsList()) {
                    startRealtimeAndConnectivity(scope, session.email)
                }
            }
            is ShopAccessResult.Denied -> stopRealtime()
        }
        return result
    }

    private fun startRealtimeAndConnectivity(scope: CoroutineScope, email: String) {
        stopRealtime()
        listeners += remote.attachListeners(
            ownerEmail = email,
            onShopConfig = { cfg -> scope.launch(Dispatchers.IO) { dao.upsertShopConfig(cfg) } },
            onCategories = { list -> scope.launch(Dispatchers.IO) { dao.upsertCategories(list) } },
            onSubcategories = { list -> scope.launch(Dispatchers.IO) { dao.upsertSubcategories(list) } },
            onProducts = { list -> scope.launch(Dispatchers.IO) { dao.upsertProducts(list) } },
            onVarieties = { list -> scope.launch(Dispatchers.IO) { dao.upsertVarieties(list) } },
            onCustomers = { list -> scope.launch(Dispatchers.IO) { dao.upsertCustomers(list) } },
            onInvoices = { list -> scope.launch(Dispatchers.IO) { dao.upsertInvoices(list) } },
            onInvoiceItems = { list -> scope.launch(Dispatchers.IO) { dao.upsertInvoiceItems(list) } },
            onPayments = { list -> scope.launch(Dispatchers.IO) { dao.upsertPayments(list) } },
            onStockMovements = { list ->
                scope.launch(Dispatchers.IO) {
                    dao.upsertStockMovements(list)
                    recheckNegativeStockFlags()
                }
            },
            onAuditLogs = { list -> scope.launch(Dispatchers.IO) { dao.upsertAuditLogs(list) } },
            onError = { err ->
                _lastSyncError.value = friendlyFirestoreMessage(err, projectId, databaseId)
            }
        )

        connectivityJob = scope.launch(Dispatchers.IO) {
            network.isOnline.collect { online ->
                if (online) {
                    _syncState.value = SyncState.ONLINE
                    flushOutbox()
                } else {
                    _syncState.value = SyncState.OFFLINE
                }
            }
        }
    }

    fun stopRealtime() {
        listeners.forEach { try { it.remove() } catch (_: Exception) {} }
        listeners.clear()
        connectivityJob?.cancel()
        connectivityJob = null
    }

    /**
     * Marks any local SALE movement that became negative after merging offline sales from another phone.
     */
    private suspend fun recheckNegativeStockFlags() {
        val all = dao.getAllStockMovements()
        val flaggedIds = LedgerReconciler.detectNegativeStockSaleIds(all)
        val updates = all.filter { it.id in flaggedIds && !it.flaggedNegative && !it.reviewed }
            .map { it.copy(flaggedNegative = true) }
        if (updates.isNotEmpty()) {
            dao.upsertStockMovements(updates)
        }
    }

    fun clearSyncError() {
        _lastSyncError.value = null
    }

    suspend fun retryFailedOutbox() {
        dao.resetFailedOutbox()
        flushOutbox()
    }

    // --- Catalogue Mutations ---

    suspend fun saveCategory(id: String?, name: String, nameKn: String, sortOrder: Int = 0, active: Boolean = true): Result<CategoryEntity> = runCatching {
        val session = requireNotNull(currentSession()) { "Sign in required." }
        require(name.trim().isNotEmpty()) { "Category name is required." }
        val now = System.currentTimeMillis()
        val entity = CategoryEntity(
            id = id ?: UUID.randomUUID().toString(),
            name = name.trim().take(120),
            nameKn = nameKn.trim().take(160),
            sortOrder = sortOrder,
            active = active,
            createdByUid = session.uid,
            updatedAtMillis = now
        )
        dao.upsertCategory(entity)
        enqueue("UPSERT_CATEGORY", entity.id, JSONObject().put("id", entity.id).toString(), now)
        entity
    }

    suspend fun deleteCategory(id: String): Result<Unit> = runCatching {
        requireNotNull(currentSession()) { "Sign in required." }
        dao.deleteCategory(id)
        enqueue("DELETE_DOC", id, JSONObject().put("col", "categories").put("id", id).toString(), System.currentTimeMillis())
    }

    suspend fun saveSubcategory(id: String?, categoryId: String, name: String, nameKn: String, sortOrder: Int = 0, active: Boolean = true): Result<SubcategoryEntity> = runCatching {
        val session = requireNotNull(currentSession()) { "Sign in required." }
        require(name.trim().isNotEmpty()) { "Subcategory name is required." }
        val now = System.currentTimeMillis()
        val entity = SubcategoryEntity(
            id = id ?: UUID.randomUUID().toString(),
            categoryId = categoryId,
            name = name.trim().take(120),
            nameKn = nameKn.trim().take(160),
            sortOrder = sortOrder,
            active = active,
            createdByUid = session.uid,
            updatedAtMillis = now
        )
        dao.upsertSubcategory(entity)
        enqueue("UPSERT_SUBCATEGORY", entity.id, JSONObject().put("id", entity.id).toString(), now)
        entity
    }

    suspend fun deleteSubcategory(id: String): Result<Unit> = runCatching {
        requireNotNull(currentSession()) { "Sign in required." }
        dao.deleteSubcategory(id)
        enqueue("DELETE_DOC", id, JSONObject().put("col", "subcategories").put("id", id).toString(), System.currentTimeMillis())
    }

    suspend fun saveProduct(id: String?, categoryId: String, subcategoryId: String, name: String, nameKn: String, brand: String, active: Boolean = true): Result<ProductEntity> = runCatching {
        val session = requireNotNull(currentSession()) { "Sign in required." }
        require(name.trim().isNotEmpty()) { "Product name is required." }
        val now = System.currentTimeMillis()
        val entity = ProductEntity(
            id = id ?: UUID.randomUUID().toString(),
            categoryId = categoryId,
            subcategoryId = subcategoryId,
            name = name.trim().take(160),
            nameKn = nameKn.trim().take(200),
            brand = brand.trim().take(100),
            active = active,
            createdByUid = session.uid,
            updatedAtMillis = now
        )
        dao.upsertProduct(entity)
        enqueue("UPSERT_PRODUCT", entity.id, JSONObject().put("id", entity.id).toString(), now)
        entity
    }

    suspend fun deleteProduct(id: String): Result<Unit> = runCatching {
        requireNotNull(currentSession()) { "Sign in required." }
        dao.deleteProduct(id)
        enqueue("DELETE_DOC", id, JSONObject().put("col", "products").put("id", id).toString(), System.currentTimeMillis())
    }

    suspend fun saveVariety(variety: VarietyEntity, productLabel: String, openingStockMilli: Long? = null): Result<VarietyEntity> = runCatching {
        val session = requireNotNull(currentSession()) { "Sign in required." }
        require(variety.name.trim().isNotEmpty()) { "Variety name is required." }
        val now = System.currentTimeMillis()
        val slot = prefs.state.first().deviceSlot
        val existing = dao.getVariety(variety.id)
        val clean = variety.copy(
            name = variety.name.trim().take(160),
            nameKn = variety.nameKn.trim().take(200),
            barcode = variety.barcode?.trim()?.take(80)?.ifBlank { null },
            hsn = variety.hsn?.trim()?.take(20)?.ifBlank { null },
            createdByUid = existing?.createdByUid?.ifBlank { session.uid } ?: session.uid,
            updatedByUid = session.uid,
            updatedAtMillis = now
        )

        val priceChanged = existing != null && (
            existing.retailPaise != clean.retailPaise ||
                existing.wholesalePaise != clean.wholesalePaise ||
                existing.regularPaise != clean.regularPaise ||
                existing.specialPaise != clean.specialPaise
            )
        val audit = if (priceChanged && existing != null) {
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                action = AuditAction.PRICE_CHANGE.name,
                entityType = "VARIETY",
                entityId = clean.id,
                entityLabel = "$productLabel — ${clean.name}",
                beforeSummary = "R:${Formatters.paiseToRupees(existing.retailPaise)} W:${Formatters.paiseToRupees(existing.wholesalePaise)} Reg:${Formatters.paiseToRupees(existing.regularPaise)} Sp:${Formatters.paiseToRupees(existing.specialPaise)}",
                afterSummary = "R:${Formatters.paiseToRupees(clean.retailPaise)} W:${Formatters.paiseToRupees(clean.wholesalePaise)} Reg:${Formatters.paiseToRupees(clean.regularPaise)} Sp:${Formatters.paiseToRupees(clean.specialPaise)}",
                reason = "Price updated",
                deviceId = slot.code,
                actorUid = session.uid,
                actorName = session.displayName,
                actorEmail = session.email,
                occurredAtMillis = now,
                updatedAtMillis = now
            )
        } else null

        val outboxPayload = JSONObject().apply {
            put("varietyId", clean.id)
            audit?.let { put("auditId", it.id) }
        }.toString()
        val outbox = OutboxEntity(UUID.randomUUID().toString(), "UPSERT_VARIETY", clean.id, outboxPayload, "PENDING", 0, null, now)
        dao.commitVarietyWithAudit(clean, audit, outbox)

        if (existing == null && openingStockMilli != null && openingStockMilli > 0L && clean.trackStock) {
            recordStockMovement(clean.id, "$productLabel — ${clean.name}", StockMovementType.OPENING, openingStockMilli, "Opening stock")
        }
        clean
    }

    suspend fun deleteVariety(id: String): Result<Unit> = runCatching {
        requireNotNull(currentSession()) { "Sign in required." }
        dao.deleteVariety(id)
        enqueue("DELETE_DOC", id, JSONObject().put("col", "varieties").put("id", id).toString(), System.currentTimeMillis())
    }

    // --- Customers ---

    suspend fun findCustomerByMobile(mobile: String): CustomerEntity? {
        val digits = Formatters.sanitizeMobileDigits(mobile)
        if (digits.length < 5) return null
        return dao.findCustomerByMobile(digits) ?: dao.getAllCustomers().firstOrNull {
            Formatters.sanitizeMobileDigits(it.mobile) == digits
        }
    }

    suspend fun findVarietyByBarcode(barcode: String): VarietyEntity? =
        dao.findVarietyByBarcode(barcode.trim())

    suspend fun saveCustomer(
        id: String?,
        name: String,
        mobile: String?,
        address: String?,
        gstin: String?,
        priceList: PriceList,
        notes: String?
    ): Result<CustomerEntity> = runCatching {
        val session = requireNotNull(currentSession()) { "Sign in required." }
        require(name.trim().isNotEmpty()) { "Customer name is required." }
        val now = System.currentTimeMillis()
        val digits = Formatters.sanitizeMobileDigits(mobile).take(15).ifBlank { null }
        val entity = CustomerEntity(
            id = id ?: UUID.randomUUID().toString(),
            name = name.trim().take(160),
            mobile = digits,
            address = address?.trim()?.take(300)?.ifBlank { null },
            gstin = gstin?.trim()?.uppercase(Locale.ROOT)?.take(30)?.ifBlank { null },
            priceList = priceList.name,
            notes = notes?.trim()?.take(500)?.ifBlank { null },
            createdByUid = session.uid,
            updatedAtMillis = now
        )
        dao.upsertCustomer(entity)
        enqueue("UPSERT_CUSTOMER", entity.id, JSONObject().put("id", entity.id).toString(), now)
        entity
    }

    // --- Billing (Single Atomic Write Gateway) ---

    suspend fun saveInvoice(
        cartLines: List<CartLineInput>,
        billType: BillType,
        interState: Boolean,
        taxInclusive: Boolean,
        billDiscountType: DiscountType,
        billDiscountValue: Long,
        roundToRupee: Boolean,
        customerId: String?,
        customerName: String,
        customerMobile: String?,
        buyerGstin: String?,
        priceList: PriceList,
        paymentDrafts: List<PaymentDraft>,
        notes: String?
    ): Result<InvoiceEntity> = runCatching {
        val session = requireNotNull(currentSession()) { "Sign in required." }
        require(cartLines.isNotEmpty()) { "Add at least one item to save a bill." }
        if (billType == BillType.GST_TAX) {
            val missing = BillingEngine.findLinesMissingGst(cartLines)
            require(missing.isEmpty()) {
                "Enter GST % for: ${missing.joinToString { it.productName }} (no default GST rates)."
            }
        }
        val computed = BillingEngine.computeBill(
            lines = cartLines,
            billType = billType,
            interState = interState,
            billDiscountType = billDiscountType,
            billDiscountValue = billDiscountValue,
            roundToRupee = roundToRupee
        )
        val payError = BillingEngine.validatePayments(computed.grandTotalPaise, paymentDrafts)
        require(payError == null) { payError ?: "Invalid payment." }

        val paidTotal = paymentDrafts.sumOf { it.amountPaise }
        val balance = computed.grandTotalPaise - paidTotal
        if (balance > 0L) {
            require(!customerId.isNullOrBlank() || customerName.trim().isNotEmpty()) {
                "Select or enter a customer name when saving with Udari balance."
            }
        }

        val now = System.currentTimeMillis()
        val slot = prefs.state.first().deviceSlot
        val fy = Formatters.financialYearCode(now)
        val maxKnown = dao.getMaxSeqForDevice(slot.code, fy)
        val seq = prefs.nextInvoiceSequence(slot, fy, maxKnown)
        val invoiceNumber = Formatters.formatInvoiceNumber(slot, fy, seq)
        val invoiceId = UUID.randomUUID().toString()
        val cleanCustName = customerName.trim().ifBlank { "Walk-in Customer" }.take(160)
        val cleanMobile = Formatters.sanitizeMobileDigits(customerMobile).take(15).ifBlank { null }

        // If balance > 0 and no customerId yet, auto-create customer so Udari ledger tracks cleanly
        val resolvedCustomerId = if (customerId.isNullOrBlank() && balance > 0L) {
            val created = saveCustomer(null, cleanCustName, cleanMobile, null, buyerGstin, priceList, null).getOrThrow()
            created.id
        } else customerId

        val invoice = InvoiceEntity(
            id = invoiceId,
            invoiceNumber = invoiceNumber,
            deviceId = slot.code,
            financialYear = fy,
            seqNumber = seq,
            billType = billType.name,
            interState = interState,
            taxInclusive = taxInclusive,
            customerId = resolvedCustomerId,
            customerName = cleanCustName,
            customerMobile = cleanMobile,
            buyerGstin = buyerGstin?.trim()?.uppercase(Locale.ROOT)?.take(30)?.ifBlank { null },
            priceList = priceList.name,
            subtotalPaise = computed.subtotalPaise,
            itemDiscountPaise = computed.itemDiscountPaise,
            billDiscountPaise = computed.billDiscountPaise,
            billDiscountType = billDiscountType.name,
            billDiscountValue = billDiscountValue,
            taxablePaise = computed.taxablePaise,
            cgstPaise = computed.cgstPaise,
            sgstPaise = computed.sgstPaise,
            igstPaise = computed.igstPaise,
            roundOffPaise = computed.roundOffPaise,
            grandTotalPaise = computed.grandTotalPaise,
            status = InvoiceStatus.ACTIVE.name,
            notes = notes?.trim()?.take(500)?.ifBlank { null },
            issuedAtMillis = now,
            createdByUid = session.uid,
            createdByName = session.displayName,
            updatedAtMillis = now
        )

        val itemEntities = computed.lines.map { cl ->
            val inp = cl.input
            val expiry = if (inp.warrantyMonths > 0) Formatters.addMonths(now, inp.warrantyMonths) else null
            InvoiceItemEntity(
                id = UUID.randomUUID().toString(),
                invoiceId = invoiceId,
                varietyId = inp.varietyId,
                productName = inp.productName.trim().take(200),
                varietyName = inp.varietyName.trim().take(200),
                categoryName = inp.categoryName?.take(120),
                hsn = inp.hsn?.trim()?.take(20)?.ifBlank { null },
                unit = inp.unit.code,
                qtyMilli = inp.qtyMilli,
                ratePaise = inp.ratePaise,
                discountType = inp.discountType.name,
                discountValue = inp.discountValue,
                discountPaise = cl.itemDiscountPaise,
                billDiscountSharePaise = cl.billDiscountSharePaise,
                gstBps = inp.gstBps,
                taxInclusive = inp.taxInclusive,
                taxablePaise = cl.taxablePaise,
                cgstPaise = cl.cgstPaise,
                sgstPaise = cl.sgstPaise,
                igstPaise = cl.igstPaise,
                lineTotalPaise = cl.lineTotalPaise,
                purchaseCostPaise = inp.purchaseCostPaise,
                serialNumber = inp.serialNumber?.trim()?.take(120)?.ifBlank { null },
                warrantyMonths = inp.warrantyMonths,
                warrantyExpiryMillis = expiry,
                createdByUid = session.uid,
                updatedAtMillis = now
            )
        }

        val paymentEntities = paymentDrafts.map { pd ->
            PaymentEntity(
                id = UUID.randomUUID().toString(),
                invoiceId = invoiceId,
                customerId = resolvedCustomerId,
                method = pd.method.name,
                amountPaise = pd.amountPaise,
                upiConfirmed = pd.method == PaymentMethod.UPI && pd.upiConfirmed,
                upiRef = if (pd.method == PaymentMethod.UPI) pd.upiRef.trim().take(80) else null,
                upiQrSource = if (pd.method == PaymentMethod.UPI) pd.upiQrSource.ifBlank { null } else null,
                note = "Bill $invoiceNumber",
                paidAtMillis = now,
                deviceId = slot.code,
                recordedByUid = session.uid,
                recordedByName = session.displayName,
                updatedAtMillis = now
            )
        }

        // Track cumulative deduction within this same bill if the same variety appears on 2 lines
        val runningStockDelta = HashMap<String, Long>()
        val stockEntities = mutableListOf<StockMovementEntity>()
        for (item in itemEntities) {
            val vid = item.varietyId ?: continue
            val variety = dao.getVariety(vid) ?: continue
            if (!variety.trackStock) continue
            val currentBal = dao.getStockBalanceMilli(vid) + (runningStockDelta[vid] ?: 0L)
            val afterBal = currentBal - item.qtyMilli
            runningStockDelta[vid] = (runningStockDelta[vid] ?: 0L) - item.qtyMilli
            stockEntities += StockMovementEntity(
                id = UUID.randomUUID().toString(),
                varietyId = vid,
                invoiceId = invoiceId,
                movementType = StockMovementType.SALE.name,
                deltaMilli = -item.qtyMilli,
                reason = "Sale $invoiceNumber",
                flaggedNegative = afterBal < 0L,
                reviewed = false,
                deviceId = slot.code,
                movedAtMillis = now,
                createdByUid = session.uid,
                createdByName = session.displayName,
                updatedAtMillis = now
            )
        }

        val outboxPayload = JSONObject().put("invoiceId", invoiceId).toString()
        val outbox = OutboxEntity(UUID.randomUUID().toString(), "CREATE_INVOICE", invoiceId, outboxPayload, "PENDING", 0, null, now)
        dao.commitInvoice(invoice, itemEntities, paymentEntities, stockEntities, outbox)
        invoice
    }

    suspend fun cancelInvoice(invoiceId: String, reason: String): Result<Unit> = runCatching {
        val session = requireNotNull(currentSession()) { "Sign in required." }
        val cleanReason = reason.trim()
        require(cleanReason.length >= 2) { "Please enter a cancellation reason." }
        val inv = requireNotNull(dao.getInvoice(invoiceId)) { "Invoice not found." }
        require(inv.status == InvoiceStatus.ACTIVE.name) { "Invoice is already cancelled." }
        val now = System.currentTimeMillis()
        val slot = prefs.state.first().deviceSlot

        val existingPayments = dao.getPaymentsForInvoice(invoiceId)
        val netPaid = existingPayments.sumOf { it.amountPaise }
        val reversals = if (netPaid > 0L) {
            listOf(
                PaymentEntity(
                    id = UUID.randomUUID().toString(),
                    invoiceId = invoiceId,
                    customerId = inv.customerId,
                    method = PaymentMethod.REVERSAL.name,
                    amountPaise = -netPaid,
                    upiConfirmed = false,
                    note = "Reversal for cancelled bill ${inv.invoiceNumber}: $cleanReason".take(300),
                    paidAtMillis = now,
                    deviceId = slot.code,
                    recordedByUid = session.uid,
                    recordedByName = session.displayName,
                    updatedAtMillis = now
                )
            )
        } else emptyList()

        val saleMovements = dao.getStockMovementsForInvoice(invoiceId)
            .filter { it.movementType == StockMovementType.SALE.name }
        val reversalMovements = saleMovements.map { sm ->
            StockMovementEntity(
                id = UUID.randomUUID().toString(),
                varietyId = sm.varietyId,
                invoiceId = invoiceId,
                movementType = StockMovementType.SALE_REVERSAL.name,
                deltaMilli = -sm.deltaMilli, // positive restoration
                reason = "Cancelled ${inv.invoiceNumber}: $cleanReason".take(300),
                flaggedNegative = false,
                reviewed = false,
                deviceId = slot.code,
                movedAtMillis = now,
                createdByUid = session.uid,
                createdByName = session.displayName,
                updatedAtMillis = now
            )
        }

        val audit = AuditLogEntity(
            id = UUID.randomUUID().toString(),
            action = AuditAction.BILL_CANCEL.name,
            entityType = "INVOICE",
            entityId = invoiceId,
            entityLabel = "${inv.invoiceNumber} (${inv.customerName})",
            beforeSummary = "ACTIVE • ${Formatters.paiseToRupees(inv.grandTotalPaise)}",
            afterSummary = "CANCELLED • Reversed ${Formatters.paiseToRupees(netPaid)}",
            reason = cleanReason.take(300),
            deviceId = slot.code,
            actorUid = session.uid,
            actorName = session.displayName,
            actorEmail = session.email,
            occurredAtMillis = now,
            updatedAtMillis = now
        )

        val cancelled = inv.copy(
            status = InvoiceStatus.CANCELLED.name,
            cancelReason = cleanReason.take(300),
            cancelledByUid = session.uid,
            cancelledByName = session.displayName,
            cancelledAtMillis = now,
            updatedAtMillis = now
        )

        val payload = JSONObject().apply {
            put("invoiceId", invoiceId)
            put("reason", cleanReason.take(300))
            put("cancelledByName", session.displayName)
            put("cancelledAtMillis", now)
            put("reversalPaymentIds", JSONArray(reversals.map { it.id }))
            put("reversalMovementIds", JSONArray(reversalMovements.map { it.id }))
            put("auditId", audit.id)
        }.toString()
        val outbox = OutboxEntity(UUID.randomUUID().toString(), "CANCEL_INVOICE", invoiceId, payload, "PENDING", 0, null, now)
        dao.commitInvoiceCancellation(cancelled, reversals, reversalMovements, audit, outbox)
    }

    suspend fun recordUdariRepayment(
        customerId: String,
        invoiceId: String?,
        method: PaymentMethod,
        amountPaise: Long,
        upiConfirmed: Boolean,
        upiRef: String?,
        upiQrSource: String?,
        note: String?
    ): Result<PaymentEntity> = runCatching {
        val session = requireNotNull(currentSession()) { "Sign in required." }
        require(amountPaise > 0L) { "Amount must be greater than ₹0.00." }
        if (method == PaymentMethod.UPI) {
            require(upiConfirmed) { "Confirm that UPI money arrived before saving." }
            require((upiRef?.trim()?.length ?: 0) >= 3) { "Enter UPI reference / UTR number." }
        }
        val now = System.currentTimeMillis()
        val slot = prefs.state.first().deviceSlot
        val payment = PaymentEntity(
            id = UUID.randomUUID().toString(),
            invoiceId = invoiceId?.ifBlank { null },
            customerId = customerId,
            method = method.name,
            amountPaise = amountPaise,
            upiConfirmed = method == PaymentMethod.UPI && upiConfirmed,
            upiRef = if (method == PaymentMethod.UPI) upiRef?.trim()?.take(80) else null,
            upiQrSource = if (method == PaymentMethod.UPI) upiQrSource?.ifBlank { null } else null,
            note = note?.trim()?.take(300)?.ifBlank { "Udari repayment" },
            paidAtMillis = now,
            deviceId = slot.code,
            recordedByUid = session.uid,
            recordedByName = session.displayName,
            updatedAtMillis = now
        )
        val outbox = OutboxEntity(UUID.randomUUID().toString(), "CREATE_PAYMENT", payment.id, JSONObject().put("id", payment.id).toString(), "PENDING", 0, null, now)
        dao.commitPayment(payment, outbox)
        payment
    }

    suspend fun recordStockMovement(
        varietyId: String,
        varietyLabel: String,
        type: StockMovementType,
        deltaMilli: Long,
        reason: String
    ): Result<StockMovementEntity> = runCatching {
        val session = requireNotNull(currentSession()) { "Sign in required." }
        require(deltaMilli != 0L) { "Quantity cannot be zero." }
        if (type == StockMovementType.CORRECTION) {
            require(reason.trim().length >= 2) { "Please provide a reason for the stock correction." }
        }
        val now = System.currentTimeMillis()
        val slot = prefs.state.first().deviceSlot
        val prevBal = dao.getStockBalanceMilli(varietyId)
        val afterBal = prevBal + deltaMilli
        val mov = StockMovementEntity(
            id = UUID.randomUUID().toString(),
            varietyId = varietyId,
            movementType = type.name,
            deltaMilli = deltaMilli,
            reason = reason.trim().take(300).ifBlank { type.name },
            flaggedNegative = type == StockMovementType.SALE && afterBal < 0L,
            reviewed = false,
            deviceId = slot.code,
            movedAtMillis = now,
            createdByUid = session.uid,
            createdByName = session.displayName,
            updatedAtMillis = now
        )
        val audit = if (type == StockMovementType.CORRECTION) {
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                action = AuditAction.STOCK_CORRECTION.name,
                entityType = "VARIETY",
                entityId = varietyId,
                entityLabel = varietyLabel,
                beforeSummary = "Bal: $prevBal milli",
                afterSummary = "Bal: $afterBal milli (delta $deltaMilli)",
                reason = reason.trim().take(300),
                deviceId = slot.code,
                actorUid = session.uid,
                actorName = session.displayName,
                actorEmail = session.email,
                occurredAtMillis = now,
                updatedAtMillis = now
            )
        } else null
        val payload = JSONObject().apply {
            put("movementId", mov.id)
            audit?.let { put("auditId", it.id) }
        }.toString()
        val outbox = OutboxEntity(UUID.randomUUID().toString(), "CREATE_STOCK_MOVEMENT", mov.id, payload, "PENDING", 0, null, now)
        dao.commitStockMovement(mov, audit, outbox)
        mov
    }

    suspend fun markNegativeStockReviewed(movement: StockMovementEntity, varietyLabel: String, note: String): Result<Unit> = runCatching {
        val session = requireNotNull(currentSession()) { "Sign in required." }
        val now = System.currentTimeMillis()
        val slot = prefs.state.first().deviceSlot
        val cleanNote = note.trim().ifBlank { "Reviewed and acknowledged" }.take(300)
        val updated = movement.copy(
            reviewed = true,
            reviewedByUid = session.uid,
            reviewedByName = session.displayName,
            reviewedAtMillis = now,
            reviewNote = cleanNote,
            updatedAtMillis = now
        )
        val audit = AuditLogEntity(
            id = UUID.randomUUID().toString(),
            action = AuditAction.STOCK_REVIEW.name,
            entityType = "STOCK_MOVEMENT",
            entityId = movement.id,
            entityLabel = varietyLabel,
            beforeSummary = "Flagged negative (${movement.deltaMilli} milli)",
            afterSummary = "Reviewed",
            reason = cleanNote,
            deviceId = slot.code,
            actorUid = session.uid,
            actorName = session.displayName,
            actorEmail = session.email,
            occurredAtMillis = now,
            updatedAtMillis = now
        )
        val payload = JSONObject().apply {
            put("movementId", movement.id)
            put("reviewerName", session.displayName)
            put("reviewedAtMillis", now)
            put("note", cleanNote)
            put("auditId", audit.id)
        }.toString()
        val outbox = OutboxEntity(UUID.randomUUID().toString(), "REVIEW_STOCK", movement.id, payload, "PENDING", 0, null, now)
        dao.commitStockMovement(updated, audit, outbox)
    }

    suspend fun updateShopSettings(updated: ShopConfigEntity, ownersChanged: Boolean): Result<Unit> = runCatching {
        val session = requireNotNull(currentSession()) { "Sign in required." }
        val emails = updated.memberEmailsList()
        require(emails.isNotEmpty() && emails.size <= ShopConstants.MAX_OWNERS) { "Must have 1 to 3 owner emails." }
        require(session.email in emails) { "You cannot remove your own currently signed-in email." }
        val now = System.currentTimeMillis()
        val slot = prefs.state.first().deviceSlot
        val existing = dao.getShopConfig(ShopConstants.SHOP_ID)
        val clean = updated.copy(
            id = ShopConstants.SHOP_ID,
            updatedByUid = session.uid,
            updatedByName = session.displayName,
            updatedAtMillis = now
        )
        dao.upsertShopConfig(clean)
        val audit = AuditLogEntity(
            id = UUID.randomUUID().toString(),
            action = if (ownersChanged) AuditAction.OWNER_UPDATE.name else AuditAction.SETTINGS_CHANGE.name,
            entityType = "SHOP_CONFIG",
            entityId = ShopConstants.SHOP_ID,
            entityLabel = clean.nameEn,
            beforeSummary = if (ownersChanged) existing?.memberEmailsCsv else "GST:${existing?.gstMode}",
            afterSummary = if (ownersChanged) clean.memberEmailsCsv else "GST:${clean.gstMode}",
            reason = if (ownersChanged) "Updated owner allowlist" else "Updated shop settings",
            deviceId = slot.code,
            actorUid = session.uid,
            actorName = session.displayName,
            actorEmail = session.email,
            occurredAtMillis = now,
            updatedAtMillis = now
        )
        dao.upsertAuditLog(audit)
        val payload = JSONObject().apply {
            put("ownersChanged", ownersChanged)
            put("auditId", audit.id)
        }.toString()
        enqueue("UPDATE_SHOP_CONFIG", ShopConstants.SHOP_ID, payload, now)
    }

    // --- Backup & Restore ---

    suspend fun exportBackupJson(): String {
        val now = System.currentTimeMillis()
        val snap = ShopBackupSnapshot(
            exportedAtMillis = now,
            shopConfig = dao.getShopConfig(ShopConstants.SHOP_ID) ?: ShopConfigEntity(),
            categories = dao.getAllCategories(),
            subcategories = dao.getAllSubcategories(),
            products = dao.getAllProducts(),
            varieties = dao.getAllVarieties(),
            customers = dao.getAllCustomers(),
            invoices = dao.getAllInvoices(),
            invoiceItems = dao.getAllInvoiceItems(),
            payments = dao.getAllPayments(),
            stockMovements = dao.getAllStockMovements(),
            auditLogs = dao.getAllAuditLogs()
        )
        prefs.markBackupCompleted(now)
        return JsonBackupCodec.encode(snap)
    }

    suspend fun restoreFromBackup(snapshot: ShopBackupSnapshot, pushToCloud: Boolean = true): Result<Int> = runCatching {
        val session = requireNotNull(currentSession()) { "Sign in required." }
        val now = System.currentTimeMillis()
        val slot = prefs.state.first().deviceSlot
        val existingEmails = activeMemberEmails(session)
        val mergedEmails = (existingEmails + snapshot.shopConfig.memberEmailsList()).distinct().take(ShopConstants.MAX_OWNERS)
        val safeConfig = snapshot.shopConfig.copy(
            id = ShopConstants.SHOP_ID,
            memberEmailsCsv = if (session.email in mergedEmails) mergedEmails.joinToString("|") else existingEmails.joinToString("|"),
            updatedByUid = session.uid,
            updatedByName = session.displayName,
            updatedAtMillis = now
        )

        dao.clearAllShopData()
        dao.upsertShopConfig(safeConfig)
        dao.upsertCategories(snapshot.categories)
        dao.upsertSubcategories(snapshot.subcategories)
        dao.upsertProducts(snapshot.products)
        dao.upsertVarieties(snapshot.varieties)
        dao.upsertCustomers(snapshot.customers)
        dao.upsertInvoices(snapshot.invoices)
        dao.upsertInvoiceItems(snapshot.invoiceItems)
        dao.upsertPayments(snapshot.payments)
        dao.upsertStockMovements(snapshot.stockMovements)
        dao.upsertAuditLogs(snapshot.auditLogs)

        val audit = AuditLogEntity(
            id = UUID.randomUUID().toString(),
            action = AuditAction.BACKUP_RESTORE.name,
            entityType = "SHOP",
            entityId = ShopConstants.SHOP_ID,
            entityLabel = "Manual JSON Restore",
            afterSummary = "Restored ${snapshot.totalRecords} records",
            reason = "Manual backup restore",
            deviceId = slot.code,
            actorUid = session.uid,
            actorName = session.displayName,
            actorEmail = session.email,
            occurredAtMillis = now,
            updatedAtMillis = now
        )
        dao.upsertAuditLog(audit)

        if (pushToCloud) {
            enqueue("UPDATE_SHOP_CONFIG", ShopConstants.SHOP_ID, JSONObject().put("ownersChanged", false).put("auditId", audit.id).toString(), now)
            snapshot.categories.forEach { enqueue("UPSERT_CATEGORY", it.id, JSONObject().put("id", it.id).toString(), now) }
            snapshot.subcategories.forEach { enqueue("UPSERT_SUBCATEGORY", it.id, JSONObject().put("id", it.id).toString(), now) }
            snapshot.products.forEach { enqueue("UPSERT_PRODUCT", it.id, JSONObject().put("id", it.id).toString(), now) }
            snapshot.varieties.forEach { enqueue("UPSERT_VARIETY", it.id, JSONObject().put("varietyId", it.id).toString(), now) }
            snapshot.customers.forEach { enqueue("UPSERT_CUSTOMER", it.id, JSONObject().put("id", it.id).toString(), now) }
            snapshot.invoices.forEach { enqueue("CREATE_INVOICE", it.id, JSONObject().put("invoiceId", it.id).toString(), now) }
            snapshot.payments.filter { it.invoiceId == null || it.method == PaymentMethod.REVERSAL.name }.forEach {
                enqueue("CREATE_PAYMENT", it.id, JSONObject().put("id", it.id).toString(), now)
            }
            snapshot.stockMovements.filter { it.invoiceId == null || it.movementType == StockMovementType.SALE_REVERSAL.name }.forEach {
                enqueue("CREATE_STOCK_MOVEMENT", it.id, JSONObject().put("movementId", it.id).toString(), now)
            }
        }
        snapshot.totalRecords
    }

    // --- Outbox Flush ---

    private suspend fun enqueue(opType: String, entityId: String, payloadJson: String, now: Long) {
        dao.enqueueOutbox(OutboxEntity(UUID.randomUUID().toString(), opType, entityId, payloadJson, "PENDING", 0, null, now))
    }

    suspend fun flushOutbox() {
        val session = currentSession() ?: return
        if (!network.isCurrentlyOnline()) {
            _syncState.value = SyncState.OFFLINE
            return
        }
        syncMutex.withLock {
            val batch = dao.getPendingOutbox(50)
            if (batch.isEmpty()) {
                _syncState.value = SyncState.ONLINE
                return
            }
            _syncState.value = SyncState.SYNCING
            val memberEmails = activeMemberEmails(session)
            for (item in batch) {
                val res = processOutboxItem(item, session, memberEmails)
                if (res.isSuccess) {
                    dao.deleteOutbox(item.id)
                } else {
                    val err = res.exceptionOrNull()
                    if (err is CancellationException) throw err
                    val msg = err?.let { friendlyFirestoreMessage(it, projectId, databaseId) } ?: "Sync failed"
                    val nextRetry = item.retryCount + 1
                    dao.updateOutboxStatus(item.id, if (nextRetry >= 5) "FAILED" else "PENDING", nextRetry, msg.take(300))
                    _lastSyncError.value = msg
                    if (!network.isCurrentlyOnline()) break
                }
            }
            _syncState.value = if (network.isCurrentlyOnline()) SyncState.ONLINE else SyncState.OFFLINE
        }
    }

    private suspend fun processOutboxItem(item: OutboxEntity, session: OwnerSession, memberEmails: List<String>): Result<Unit> {
        val payload = JSONObject(item.payloadJson)
        return when (item.opType) {
            "UPDATE_SHOP_CONFIG" -> {
                val cfg = dao.getShopConfig(ShopConstants.SHOP_ID) ?: return Result.success(Unit)
                val targetEmails = cfg.memberEmailsList()
                val res = remote.updateShopConfig(cfg, targetEmails, session.displayName)
                if (res.isFailure) return res
                if (payload.optBoolean("ownersChanged", false)) {
                    val refRes = remote.refreshMemberEmailsAcrossShop(session.email, targetEmails)
                    if (refRes.isFailure) return refRes
                }
                val auditId = payload.optString("auditId")
                if (auditId.isNotBlank()) {
                    dao.getAllAuditLogs().firstOrNull { it.id == auditId }?.let { remote.uploadAuditLog(it, targetEmails) }
                }
                Result.success(Unit)
            }
            "UPSERT_CATEGORY" -> {
                val c = dao.getAllCategories().firstOrNull { it.id == item.entityId } ?: return Result.success(Unit)
                remote.upsertCategory(c, memberEmails)
            }
            "UPSERT_SUBCATEGORY" -> {
                val s = dao.getAllSubcategories().firstOrNull { it.id == item.entityId } ?: return Result.success(Unit)
                remote.upsertSubcategory(s, memberEmails)
            }
            "UPSERT_PRODUCT" -> {
                val p = dao.getAllProducts().firstOrNull { it.id == item.entityId } ?: return Result.success(Unit)
                remote.upsertProduct(p, memberEmails)
            }
            "UPSERT_VARIETY" -> {
                val vid = payload.getString("varietyId")
                val v = dao.getVariety(vid) ?: return Result.success(Unit)
                val auditId = payload.optString("auditId")
                val audit = if (auditId.isNotBlank()) dao.getAllAuditLogs().firstOrNull { it.id == auditId } else null
                remote.upsertVarietyWithAudit(v, audit, memberEmails)
            }
            "UPSERT_CUSTOMER" -> {
                val c = dao.getCustomer(item.entityId) ?: return Result.success(Unit)
                remote.upsertCustomer(c, memberEmails)
            }
            "DELETE_DOC" -> {
                remote.deleteDoc(payload.getString("col"), payload.getString("id"))
            }
            "CREATE_INVOICE" -> {
                val invId = payload.getString("invoiceId")
                val inv = dao.getInvoice(invId) ?: return Result.success(Unit)
                val items = dao.getItemsForInvoice(invId)
                val pays = dao.getPaymentsForInvoice(invId).filter { it.method != PaymentMethod.REVERSAL.name }
                val movs = dao.getStockMovementsForInvoice(invId).filter { it.movementType == StockMovementType.SALE.name }
                remote.uploadInvoiceBundle(inv, items, pays, movs, memberEmails).map { Unit }
            }
            "CANCEL_INVOICE" -> {
                val invId = payload.getString("invoiceId")
                val reason = payload.getString("reason")
                val byName = payload.getString("cancelledByName")
                val atMillis = payload.getLong("cancelledAtMillis")
                val payIds = payload.optJSONArray("reversalPaymentIds")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
                val movIds = payload.optJSONArray("reversalMovementIds")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
                val auditId = payload.getString("auditId")
                val pays = dao.getAllPayments().filter { it.id in payIds }
                val movs = dao.getAllStockMovements().filter { it.id in movIds }
                val audit = dao.getAllAuditLogs().firstOrNull { it.id == auditId }
                    ?: return Result.success(Unit)
                remote.uploadInvoiceCancellation(invId, reason, byName, atMillis, pays, movs, audit, memberEmails)
            }
            "CREATE_PAYMENT" -> {
                val p = dao.getAllPayments().firstOrNull { it.id == item.entityId } ?: return Result.success(Unit)
                remote.uploadPaymentIdempotent(p, memberEmails)
            }
            "CREATE_STOCK_MOVEMENT" -> {
                val movId = payload.getString("movementId")
                val m = dao.getAllStockMovements().firstOrNull { it.id == movId } ?: return Result.success(Unit)
                val auditId = payload.optString("auditId")
                val audit = if (auditId.isNotBlank()) dao.getAllAuditLogs().firstOrNull { it.id == auditId } else null
                remote.uploadStockMovementIdempotent(m, audit, memberEmails)
            }
            "REVIEW_STOCK" -> {
                val movId = payload.getString("movementId")
                val auditId = payload.getString("auditId")
                val audit = dao.getAllAuditLogs().firstOrNull { it.id == auditId } ?: return Result.success(Unit)
                remote.uploadStockReview(
                    movId,
                    payload.getString("reviewerName"),
                    payload.getLong("reviewedAtMillis"),
                    payload.getString("note"),
                    audit,
                    memberEmails
                )
            }
            else -> Result.success(Unit)
        }
    }
}
