package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.OwnerSession
import com.example.data.ShopLedgerRepository
import com.example.data.ShopUiSnapshot
import com.example.data.backup.ShopBackupSnapshot
import com.example.data.local.*
import com.example.data.remote.ShopAccessResult
import com.example.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

sealed interface AccessUiState {
    data object Checking : AccessUiState
    data object Ready : AccessUiState
    data class Denied(val email: String, val reason: String) : AccessUiState
}

enum class PaymentModeChoice { CASH, UPI, UDARI, SPLIT }

data class CartUiState(
    val lines: List<CartLineInput> = emptyList(),
    val customerId: String? = null,
    val customerName: String = "",
    val customerMobile: String = "",
    val buyerGstin: String = "",
    val priceList: PriceList = PriceList.RETAIL,
    val billDiscountType: DiscountType = DiscountType.NONE,
    val billDiscountValue: Long = 0L,
    val interState: Boolean = false,
    val taxInclusive: Boolean = false,
    val roundToRupee: Boolean = false,
    val notes: String = "",
    val paymentMode: PaymentModeChoice = PaymentModeChoice.CASH,
    val paymentDrafts: List<PaymentDraft> = emptyList(),
    val isSaving: Boolean = false
)

class ShopViewModel(
    private val repo: ShopLedgerRepository,
    private val prefs: LocalPrefs,
    private val currentUserId: String
) : ViewModel() {

    val session: OwnerSession? get() = repo.currentSession()

    private val _accessState = MutableStateFlow<AccessUiState>(AccessUiState.Checking)
    val accessState: StateFlow<AccessUiState> = _accessState.asStateFlow()

    val syncState: StateFlow<SyncState> = repo.syncState
    val lastSyncError: StateFlow<String?> = repo.lastSyncError

    val devicePrefs: StateFlow<DevicePrefsState> = repo.devicePrefs.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000L), DevicePrefsState()
    )

    val snapshot: StateFlow<ShopUiSnapshot> = combine(
        combine(repo.shopConfig, repo.categories, repo.subcategories, repo.products, repo.varieties) { cfg, c, sc, p, v ->
            Tuple5(cfg, c, sc, p, v)
        },
        combine(repo.customers, repo.invoices, repo.invoiceItems, repo.payments, repo.stockMovements) { cu, inv, it, pay, sm ->
            Tuple5(cu, inv, it, pay, sm)
        },
        combine(repo.auditLogs, repo.outbox, repo.pendingCount) { al, ob, pc -> Triple(al, ob, pc) }
    ) { a, b, c ->
        ShopUiSnapshot(
            config = a.v1, categories = a.v2, subcategories = a.v3, products = a.v4, varieties = a.v5,
            customers = b.v1, invoices = b.v2, invoiceItems = b.v3, payments = b.v4, stockMovements = b.v5,
            auditLogs = c.first, outbox = c.second, pendingCount = c.third
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ShopUiSnapshot())

    private val _cart = MutableStateFlow(CartUiState())
    val cart: StateFlow<CartUiState> = _cart.asStateFlow()

    private val _snackbar = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbar: SharedFlow<String> = _snackbar.asSharedFlow()

    private val _lastSavedInvoice = MutableStateFlow<InvoiceEntity?>(null)
    val lastSavedInvoice: StateFlow<InvoiceEntity?> = _lastSavedInvoice.asStateFlow()

    init {
        verifyAccess()
    }

    fun verifyAccess() {
        _accessState.value = AccessUiState.Checking
        viewModelScope.launch(Dispatchers.IO) {
            when (val res = repo.authorizeAndStartSync(viewModelScope)) {
                is ShopAccessResult.Authorized -> _accessState.value = AccessUiState.Ready
                is ShopAccessResult.OfflineCached -> {
                    val email = session?.email
                    val allowed = res.config?.memberEmailsList().orEmpty()
                    if (email != null && (email in allowed || email == ShopConstants.BOOTSTRAP_OWNER_EMAIL)) {
                        _accessState.value = AccessUiState.Ready
                        toast("Offline mode: working from saved local shop records.")
                    } else {
                        _accessState.value = AccessUiState.Denied(email.orEmpty(), "Connect to the internet once to verify your owner account.")
                    }
                }
                is ShopAccessResult.Denied -> _accessState.value = AccessUiState.Denied(res.email, res.reason)
            }
        }
    }

    fun prepareSignOut() {
        repo.stopRealtime()
    }

    override fun onCleared() {
        super.onCleared()
        repo.stopRealtime()
    }

    fun toast(message: String) {
        _snackbar.tryEmit(message)
    }

    private fun triggerSync() {
        viewModelScope.launch(Dispatchers.IO) { repo.flushOutbox() }
    }

    fun syncNow() = triggerSync()

    fun retryFailedSync() {
        viewModelScope.launch(Dispatchers.IO) { repo.retryFailedOutbox() }
    }

    fun clearSyncError() = repo.clearSyncError()

    // --- Device Prefs ---

    fun setDeviceSlot(slot: DeviceSlot, startingSeq: Long?) {
        viewModelScope.launch(Dispatchers.IO) { prefs.setDeviceSlot(slot, startingSeq) }
    }

    fun setStartingCounter(slot: DeviceSlot, nextSeq: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            prefs.setStartingCounter(slot, nextSeq)
            toast("Counter updated for ${slot.code}")
        }
    }

    fun toggleLanguage() {
        viewModelScope.launch(Dispatchers.IO) { prefs.toggleLanguage() }
    }

    fun setLanguage(code: String) {
        viewModelScope.launch(Dispatchers.IO) { prefs.setLanguage(code) }
    }

    fun savePin(salt: String, hash: String) {
        viewModelScope.launch(Dispatchers.IO) {
            prefs.savePin(salt, hash)
            toast("PIN lock enabled.")
        }
    }

    fun clearPin() {
        viewModelScope.launch(Dispatchers.IO) {
            prefs.clearPin()
            toast("PIN lock turned off.")
        }
    }

    fun setInactivityMinutes(minutes: Int) {
        viewModelScope.launch(Dispatchers.IO) { prefs.setInactivityMinutes(minutes) }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { prefs.setDarkTheme(enabled) }
    }

    // --- Cart Operations ---

    fun addOrUpdateCartLine(line: CartLineInput) {
        _cart.update { st ->
            val idx = st.lines.indexOfFirst { it.lineId == line.lineId }
            val next = if (idx >= 0) st.lines.toMutableList().apply { set(idx, line) } else st.lines + line
            st.copy(lines = next)
        }
    }

    fun removeCartLine(lineId: String) {
        _cart.update { it.copy(lines = it.lines.filterNot { l -> l.lineId == lineId }) }
    }

    fun selectCustomer(customer: CustomerEntity?) {
        _cart.update { st ->
            val newList = if (customer != null) PriceList.from(customer.priceList) else st.priceList
            val varietiesById = snapshot.value.varieties.associateBy { it.id }
            val repriced = st.lines.map { line ->
                val v = line.varietyId?.let { varietiesById[it] }
                if (v != null && customer != null) line.copy(ratePaise = v.rateFor(newList)) else line
            }
            st.copy(
                customerId = customer?.id,
                customerName = customer?.name ?: "",
                customerMobile = customer?.mobile ?: "",
                buyerGstin = customer?.gstin ?: st.buyerGstin,
                priceList = newList,
                lines = repriced
            )
        }
    }

    fun onCustomerMobileTyped(raw: String) {
        val digits = Formatters.sanitizeMobileDigits(raw).take(15)
        _cart.update { it.copy(customerMobile = digits, customerId = null) }
        if (digits.length >= 10) {
            viewModelScope.launch(Dispatchers.IO) {
                val match = repo.findCustomerByMobile(digits)
                if (match != null) {
                    withContext(Dispatchers.Main) {
                        selectCustomer(match)
                        toast("Loaded customer: ${match.name}")
                    }
                }
            }
        }
    }

    fun updateCustomerFields(name: String? = null, buyerGstin: String? = null) {
        _cart.update {
            it.copy(
                customerName = name ?: it.customerName,
                buyerGstin = buyerGstin ?: it.buyerGstin
            )
        }
    }

    fun setPriceList(list: PriceList) {
        val varietiesById = snapshot.value.varieties.associateBy { it.id }
        _cart.update { st ->
            st.copy(
                priceList = list,
                lines = st.lines.map { l ->
                    val v = l.varietyId?.let { varietiesById[it] }
                    if (v != null) l.copy(ratePaise = v.rateFor(list)) else l
                }
            )
        }
    }

    fun setBillDiscount(type: DiscountType, value: Long) {
        _cart.update { it.copy(billDiscountType = type, billDiscountValue = value.coerceAtLeast(0L)) }
    }

    fun setInterState(value: Boolean) { _cart.update { it.copy(interState = value) } }
    fun setTaxInclusive(value: Boolean) {
        _cart.update { st ->
            st.copy(taxInclusive = value, lines = st.lines.map { it.copy(taxInclusive = value) })
        }
    }
    fun setRoundToRupee(value: Boolean) { _cart.update { it.copy(roundToRupee = value) } }
    fun setBillNotes(notes: String) { _cart.update { it.copy(notes = notes) } }
    fun setPaymentMode(mode: PaymentModeChoice) { _cart.update { it.copy(paymentMode = mode, paymentDrafts = emptyList()) } }
    fun setPaymentDrafts(drafts: List<PaymentDraft>) { _cart.update { it.copy(paymentDrafts = drafts) } }

    fun addPaymentDraft(draft: PaymentDraft) {
        _cart.update { it.copy(paymentDrafts = it.paymentDrafts + draft) }
    }

    fun removePaymentDraft(index: Int) {
        _cart.update { st ->
            if (index !in st.paymentDrafts.indices) st
            else st.copy(paymentDrafts = st.paymentDrafts.toMutableList().apply { removeAt(index) })
        }
    }

    fun clearCart() {
        _cart.value = CartUiState()
    }

    fun dismissLastSavedInvoice() {
        _lastSavedInvoice.value = null
    }

    suspend fun findVarietyByBarcode(code: String): VarietyEntity? =
        withContext(Dispatchers.IO) { repo.findVarietyByBarcode(code) }

    fun saveBill(billType: BillType, onMissingGst: (List<CartLineInput>) -> Unit = {}) {
        val st = _cart.value
        if (st.isSaving) return
        if (st.lines.isEmpty()) { toast("Add at least one item first."); return }
        if (billType == BillType.GST_TAX) {
            val missing = BillingEngine.findLinesMissingGst(st.lines)
            if (missing.isNotEmpty()) { onMissingGst(missing); return }
        }
        val computed = BillingEngine.computeBill(
            st.lines, billType, st.interState, st.billDiscountType, st.billDiscountValue, st.roundToRupee
        )
        val effectiveDrafts = when (st.paymentMode) {
            PaymentModeChoice.CASH -> if (computed.grandTotalPaise > 0L) listOf(PaymentDraft(PaymentMethod.CASH, computed.grandTotalPaise)) else emptyList()
            PaymentModeChoice.UDARI -> emptyList()
            PaymentModeChoice.UPI -> st.paymentDrafts
            PaymentModeChoice.SPLIT -> st.paymentDrafts
        }
        if (st.paymentMode == PaymentModeChoice.UPI && effectiveDrafts.isEmpty() && computed.grandTotalPaise > 0L) {
            toast("Confirm UPI receipt (with UTR/Ref) before saving, or switch to Udari.")
            return
        }
        val payErr = BillingEngine.validatePayments(computed.grandTotalPaise, effectiveDrafts)
        if (payErr != null) { toast(payErr); return }

        _cart.update { it.copy(isSaving = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val res = repo.saveInvoice(
                cartLines = st.lines,
                billType = billType,
                interState = st.interState,
                taxInclusive = st.taxInclusive,
                billDiscountType = st.billDiscountType,
                billDiscountValue = st.billDiscountValue,
                roundToRupee = st.roundToRupee,
                customerId = st.customerId,
                customerName = st.customerName,
                customerMobile = st.customerMobile,
                buyerGstin = st.buyerGstin,
                priceList = st.priceList,
                paymentDrafts = effectiveDrafts,
                notes = st.notes
            )
            res.onSuccess { inv ->
                _cart.value = CartUiState()
                _lastSavedInvoice.value = inv
                toast("Saved ${inv.invoiceNumber}")
                triggerSync()
            }.onFailure { err ->
                _cart.update { it.copy(isSaving = false) }
                toast(err.message ?: "Could not save bill.")
            }
        }
    }

    // --- Other Mutations ---

    fun cancelInvoice(invoiceId: String, reason: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.cancelInvoice(invoiceId, reason)
                .onSuccess { toast("Bill cancelled with reversal records."); triggerSync() }
                .onFailure { toast(it.message ?: "Cancel failed.") }
        }
    }

    fun recordRepayment(
        customerId: String,
        invoiceId: String?,
        method: PaymentMethod,
        amountPaise: Long,
        upiConfirmed: Boolean,
        upiRef: String?,
        upiQrSource: String?,
        note: String?
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.recordUdariRepayment(customerId, invoiceId, method, amountPaise, upiConfirmed, upiRef, upiQrSource, note)
                .onSuccess { toast("Repayment recorded."); triggerSync() }
                .onFailure { toast(it.message ?: "Could not record repayment.") }
        }
    }

    fun saveCategory(id: String?, name: String, nameKn: String, active: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.saveCategory(id, name, nameKn, 0, active)
                .onSuccess { toast("Category saved."); triggerSync() }
                .onFailure { toast(it.message ?: "Failed.") }
        }
    }

    fun deleteCategory(id: String) {
        viewModelScope.launch(Dispatchers.IO) { repo.deleteCategory(id); triggerSync() }
    }

    fun saveSubcategory(id: String?, categoryId: String, name: String, nameKn: String, active: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.saveSubcategory(id, categoryId, name, nameKn, 0, active)
                .onSuccess { toast("Subcategory saved."); triggerSync() }
                .onFailure { toast(it.message ?: "Failed.") }
        }
    }

    fun deleteSubcategory(id: String) {
        viewModelScope.launch(Dispatchers.IO) { repo.deleteSubcategory(id); triggerSync() }
    }

    fun saveProduct(id: String?, categoryId: String, subcategoryId: String, name: String, nameKn: String, brand: String, active: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.saveProduct(id, categoryId, subcategoryId, name, nameKn, brand, active)
                .onSuccess { toast("Product saved."); triggerSync() }
                .onFailure { toast(it.message ?: "Failed.") }
        }
    }

    fun deleteProduct(id: String) {
        viewModelScope.launch(Dispatchers.IO) { repo.deleteProduct(id); triggerSync() }
    }

    fun saveVariety(variety: VarietyEntity, productLabel: String, openingStockMilli: Long? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.saveVariety(variety, productLabel, openingStockMilli)
                .onSuccess { toast("Variety saved."); triggerSync() }
                .onFailure { toast(it.message ?: "Failed.") }
        }
    }

    fun deleteVariety(id: String) {
        viewModelScope.launch(Dispatchers.IO) { repo.deleteVariety(id); triggerSync() }
    }

    fun saveCustomer(
        id: String?, name: String, mobile: String?, address: String?, gstin: String?, priceList: PriceList, notes: String?,
        onSaved: (CustomerEntity) -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.saveCustomer(id, name, mobile, address, gstin, priceList, notes)
                .onSuccess { c ->
                    toast("Customer saved.")
                    triggerSync()
                    withContext(Dispatchers.Main) { onSaved(c) }
                }
                .onFailure { toast(it.message ?: "Failed.") }
        }
    }

    fun recordStockMovement(varietyId: String, label: String, type: StockMovementType, deltaMilli: Long, reason: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.recordStockMovement(varietyId, label, type, deltaMilli, reason)
                .onSuccess { toast("Stock movement logged."); triggerSync() }
                .onFailure { toast(it.message ?: "Failed.") }
        }
    }

    fun markStockReviewed(movement: StockMovementEntity, label: String, note: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.markNegativeStockReviewed(movement, label, note)
                .onSuccess { toast("Marked as reviewed."); triggerSync() }
                .onFailure { toast(it.message ?: "Failed.") }
        }
    }

    fun saveShopSettings(config: ShopConfigEntity, ownersChanged: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.updateShopSettings(config, ownersChanged)
                .onSuccess {
                    toast(if (ownersChanged) "Owners updated. Refreshing shared access..." else "Settings saved.")
                    triggerSync()
                }
                .onFailure { toast(it.message ?: "Failed.") }
        }
    }

    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) { repo.exportBackupJson() }

    fun restoreBackup(snap: ShopBackupSnapshot) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.restoreFromBackup(snap, pushToCloud = true)
                .onSuccess { count -> toast("Restored $count records. Syncing to cloud..."); triggerSync() }
                .onFailure { toast(it.message ?: "Restore failed.") }
        }
    }
}

private data class Tuple5<A, B, C, D, E>(val v1: A, val v2: B, val v3: C, val v4: D, val v5: E)
