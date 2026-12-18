package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ShopUiSnapshot
import com.example.data.local.CategoryEntity
import com.example.data.local.ProductEntity
import com.example.data.local.VarietyEntity
import com.example.domain.*
import com.example.ui.CartUiState
import com.example.ui.PaymentModeChoice
import com.example.ui.ShopViewModel
import com.example.ui.components.*
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun NewBillScreen(
    snapshot: ShopUiSnapshot,
    cart: CartUiState,
    viewModel: ShopViewModel,
    openQuickCalcImmediately: Boolean = false,
    onQuickCalcConsumed: () -> Unit = {}
) {
    val s = LocalStrings.current
    val scope = rememberCoroutineScope()
    val config = snapshot.config
    val gstMode = GstMode.from(config.gstMode)
    val gstBillType = if (gstMode == GstMode.REGULAR) BillType.GST_TAX else BillType.COMPOSITION_BOS

    var searchQuery by remember { mutableStateOf("") }
    var showScanner by remember { mutableStateOf(false) }
    var showBrowse by remember { mutableStateOf(false) }
    var showQuickCalc by remember { mutableStateOf(false) }
    var showCustomerPicker by remember { mutableStateOf(false) }
    var showQuickAddCustomer by remember { mutableStateOf(false) }
    var pendingWeightPick by remember { mutableStateOf<Triple<VarietyEntity, ProductEntity, CategoryEntity?>?>(null) }
    var editingQtyLine by remember { mutableStateOf<CartLineInput?>(null) }
    var editingDiscLine by remember { mutableStateOf<CartLineInput?>(null) }
    var showBillDiscount by remember { mutableStateOf(false) }
    var showUpiDialog by remember { mutableStateOf(false) }
    var showCashSplitDialog by remember { mutableStateOf(false) }
    var missingGstLines by remember { mutableStateOf<List<CartLineInput>>(emptyList()) }
    var previewAsGst by remember { mutableStateOf(gstMode == GstMode.REGULAR) }

    LaunchedEffect(openQuickCalcImmediately) {
        if (openQuickCalcImmediately) {
            showQuickCalc = true
            onQuickCalcConsumed()
        }
    }

    val productsById = remember(snapshot.products) { snapshot.products.associateBy { it.id } }
    val categoriesById = remember(snapshot.categories) { snapshot.categories.associateBy { it.id } }
    val balances = remember(snapshot.stockMovements) { LedgerReconciler.stockBalances(snapshot.stockMovements) }

    val activePreviewType = if (previewAsGst && gstMode == GstMode.REGULAR) BillType.GST_TAX else BillType.NORMAL
    val computed = remember(cart.lines, activePreviewType, cart.interState, cart.billDiscountType, cart.billDiscountValue, cart.roundToRupee) {
        BillingEngine.computeBill(cart.lines, activePreviewType, cart.interState, cart.billDiscountType, cart.billDiscountValue, cart.roundToRupee)
    }

    val paidPaise = when (cart.paymentMode) {
        PaymentModeChoice.CASH -> computed.grandTotalPaise
        PaymentModeChoice.UDARI -> 0L
        PaymentModeChoice.UPI, PaymentModeChoice.SPLIT -> cart.paymentDrafts.sumOf { it.amountPaise }
    }
    val remainingPaise = (computed.grandTotalPaise - paidPaise).coerceAtLeast(0L)

    fun startAddVariety(v: VarietyEntity, p: ProductEntity, c: CategoryEntity?) {
        val unit = AppUnit.from(v.unit)
        if (unit.supportsWeightKeypad) {
            pendingWeightPick = Triple(v, p, c)
        } else {
            viewModel.addOrUpdateCartLine(
                CartLineInput(
                    lineId = UUID.randomUUID().toString(),
                    varietyId = v.id,
                    productName = p.name,
                    varietyName = v.name,
                    categoryName = c?.name,
                    hsn = v.hsn,
                    unit = unit,
                    qtyMilli = 1000L,
                    ratePaise = v.rateFor(cart.priceList),
                    gstBps = v.gstBps,
                    taxInclusive = cart.taxInclusive || v.taxInclusive,
                    purchaseCostPaise = v.purchaseCostPaise,
                    warrantyMonths = v.warrantyMonths
                )
            )
        }
    }

    fun handleBarcode(raw: String) {
        val code = raw.trim()
        if (code.isEmpty()) return
        scope.launch {
            val found = viewModel.findVarietyByBarcode(code)
            if (found != null) {
                val prod = productsById[found.productId]
                if (prod != null) {
                    startAddVariety(found, prod, categoriesById[prod.categoryId])
                    searchQuery = ""
                    viewModel.toast("Added ${prod.name} (${found.name})")
                }
            } else {
                viewModel.toast("No item found for barcode: $code")
            }
        }
    }

    val searchResults = remember(searchQuery, snapshot.varieties, productsById) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else snapshot.varieties.filter { v ->
            if (!v.active) return@filter false
            val p = productsById[v.productId] ?: return@filter false
            p.name.lowercase().contains(q) ||
                p.nameKn.lowercase().contains(q) ||
                v.name.lowercase().contains(q) ||
                (v.barcode?.lowercase()?.contains(q) == true) ||
                (v.hsn?.lowercase()?.contains(q) == true)
        }.take(12)
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Search & quick input bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { incoming ->
                        if (incoming.contains('\n')) {
                            val code = incoming.replace("\n", "").replace("\r", "")
                            handleBarcode(code)
                        } else {
                            searchQuery = incoming
                        }
                    },
                    placeholder = { Text(s.searchItems, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { handleBarcode(searchQuery) }),
                    modifier = Modifier.fillMaxWidth().testTag("bill_search_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = { showScanner = true },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("bill_scan_button")
                    ) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s.scanBarcode, maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = { showBrowse = true },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("bill_browse_button")
                    ) {
                        Icon(Icons.Default.Category, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s.browseCatalogue, maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = { showQuickCalc = true },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("bill_quick_calc_button")
                    ) {
                        Icon(Icons.Default.Calculate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s.quickCalc, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Instant search dropdown results
            if (searchResults.isNotEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.5.dp, BrandGold)
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            searchResults.forEach { v ->
                                val p = productsById[v.productId] ?: return@forEach
                                val u = AppUnit.from(v.unit)
                                val bal = balances[v.id] ?: 0L
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            startAddVariety(v, p, categoriesById[p.categoryId])
                                            searchQuery = ""
                                        }
                                        .padding(horizontal = 8.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${p.name} — ${v.name}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${Formatters.paiseToRupees(v.rateFor(cart.priceList))}/${u.code}" +
                                                if (v.trackStock) " • Stock: ${Formatters.qtyMilliToString(bal, u)}" else "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(Icons.Default.AddCircle, contentDescription = "Add", tint = BrandMaroon)
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }

            // Customer & Price List card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(s.customer, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                            TextButton(onClick = { showCustomerPicker = true }, modifier = Modifier.testTag("bill_select_customer")) {
                                Icon(Icons.Default.PersonSearch, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (cart.customerId != null) "Change" else "Select Saved")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = cart.customerMobile,
                                onValueChange = { viewModel.onCustomerMobileTyped(it) },
                                label = { Text(s.mobileNumber) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("bill_customer_mobile")
                            )
                            OutlinedTextField(
                                value = cart.customerName,
                                onValueChange = { viewModel.updateCustomerFields(name = it) },
                                label = { Text("Name") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("bill_customer_name")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PriceList.entries.forEach { pl ->
                                FilterChip(
                                    selected = cart.priceList == pl,
                                    onClick = { viewModel.setPriceList(pl) },
                                    label = { Text(pl.name.lowercase().replaceFirstChar { it.uppercase() }) }
                                )
                            }
                        }
                        if (gstMode == GstMode.REGULAR) {
                            OutlinedTextField(
                                value = cart.buyerGstin,
                                onValueChange = { viewModel.updateCustomerFields(buyerGstin = it.uppercase().take(15)) },
                                label = { Text(s.buyerGstin) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Cart items
            if (cart.lines.isEmpty()) {
                item {
                    EmptyStateCard(title = s.cartEmpty, icon = Icons.Default.ShoppingCart)
                }
            } else {
                items(computed.lines, key = { it.input.lineId }) { cl ->
                    val line = cl.input
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.Top) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        if (line.varietyName.isNotBlank()) "${line.productName} (${line.varietyName})" else line.productName,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        "${Formatters.qtyMilliToString(line.qtyMilli, line.unit)} ${line.unit.code} × ${Formatters.paiseToRupees(line.ratePaise)}" +
                                            if (gstMode == GstMode.REGULAR && line.gstBps != null) " • GST ${Formatters.bpsToPercentString(line.gstBps)}" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (cl.itemDiscountPaise > 0L) {
                                        Text("Disc: -${Formatters.paiseToRupees(cl.itemDiscountPaise)}", style = MaterialTheme.typography.labelSmall, color = BrandEmerald)
                                    }
                                }
                                Text(
                                    Formatters.paiseToRupees(cl.lineTotalPaise),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedButton(onClick = { editingQtyLine = line }, modifier = Modifier.height(48.dp)) {
                                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Qty/Wt")
                                }
                                OutlinedButton(onClick = { editingDiscLine = line }, modifier = Modifier.height(48.dp)) {
                                    Icon(Icons.Default.Percent, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(s.discount)
                                }
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { viewModel.removeCartLine(line.lineId) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = s.delete, tint = BrandError)
                                }
                            }
                            if (line.warrantyMonths > 0) {
                                OutlinedTextField(
                                    value = line.serialNumber.orEmpty(),
                                    onValueChange = { viewModel.addOrUpdateCartLine(line.copy(serialNumber = it.take(80))) },
                                    label = { Text("${s.serialNumber} (${line.warrantyMonths}m warranty)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            // Bill options & totals
            if (cart.lines.isNotEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AssistChip(onClick = { showBillDiscount = true }, label = { Text("${s.discount}: -${Formatters.paiseToRupees(computed.billDiscountPaise)}") })
                                FilterChip(selected = cart.roundToRupee, onClick = { viewModel.setRoundToRupee(!cart.roundToRupee) }, label = { Text(s.roundOff) })
                                if (gstMode == GstMode.REGULAR) {
                                    FilterChip(selected = previewAsGst, onClick = { previewAsGst = !previewAsGst }, label = { Text("Preview GST") })
                                    FilterChip(selected = cart.taxInclusive, onClick = { viewModel.setTaxInclusive(!cart.taxInclusive) }, label = { Text(s.taxInclusive) })
                                    FilterChip(selected = cart.interState, onClick = { viewModel.setInterState(!cart.interState) }, label = { Text(s.interState) })
                                }
                            }
                            TotalRow(s.subtotal, Formatters.paiseToRupees(computed.subtotalPaise))
                            if (computed.itemDiscountPaise > 0L) TotalRow("Item ${s.discount}", "-${Formatters.paiseToRupees(computed.itemDiscountPaise)}")
                            if (computed.billDiscountPaise > 0L) TotalRow("Bill ${s.discount}", "-${Formatters.paiseToRupees(computed.billDiscountPaise)}")
                            if (gstMode == GstMode.REGULAR && previewAsGst) {
                                TotalRow(s.taxable, Formatters.paiseToRupees(computed.taxablePaise))
                                if (cart.interState) TotalRow("IGST", Formatters.paiseToRupees(computed.igstPaise))
                                else {
                                    TotalRow("CGST", Formatters.paiseToRupees(computed.cgstPaise))
                                    TotalRow("SGST", Formatters.paiseToRupees(computed.sgstPaise))
                                }
                            } else if (gstMode == GstMode.COMPOSITION) {
                                Text(ShopConstants.COMPOSITION_DECLARATION, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (computed.roundOffPaise != 0L) {
                                val sign = if (computed.roundOffPaise > 0L) "+" else ""
                                TotalRow(s.roundOff, "$sign${Formatters.paiseToRupees(computed.roundOffPaise)}")
                            }
                            HorizontalDivider(color = BrandGold)
                            TotalRow(s.grandTotal, Formatters.paiseToRupees(computed.grandTotalPaise), bold = true)
                            OutlinedTextField(
                                value = cart.notes,
                                onValueChange = { viewModel.setBillNotes(it.take(250)) },
                                label = { Text("Note (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                // Payment section
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Payment", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                listOf(
                                    PaymentModeChoice.CASH to s.cash,
                                    PaymentModeChoice.UPI to s.upi,
                                    PaymentModeChoice.UDARI to s.udari,
                                    PaymentModeChoice.SPLIT to s.split
                                ).forEach { (mode, lbl) ->
                                    FilterChip(
                                        selected = cart.paymentMode == mode,
                                        onClick = { viewModel.setPaymentMode(mode) },
                                        label = { Text(lbl, maxLines = 1) },
                                        modifier = Modifier.weight(1f).testTag("pay_mode_${mode.name}")
                                    )
                                }
                            }
                            when (cart.paymentMode) {
                                PaymentModeChoice.CASH -> Text("Full ${Formatters.paiseToRupees(computed.grandTotalPaise)} marked as Cash.", style = MaterialTheme.typography.bodySmall, color = BrandEmerald)
                                PaymentModeChoice.UDARI -> Text("Full ${Formatters.paiseToRupees(computed.grandTotalPaise)} saved as Udari (balance due).", style = MaterialTheme.typography.bodySmall, color = BrandError)
                                PaymentModeChoice.UPI -> {
                                    if (cart.paymentDrafts.isEmpty()) {
                                        Button(
                                            onClick = { showUpiDialog = true },
                                            colors = ButtonDefaults.buttonColors(containerColor = BrandGold, contentColor = BrandGoldOn),
                                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_upi_verify_btn")
                                        ) {
                                            Icon(Icons.Default.QrCode2, contentDescription = null)
                                            Spacer(Modifier.width(6.dp))
                                            Text("Show QR & Confirm UPI Receipt")
                                        }
                                    }
                                }
                                PaymentModeChoice.SPLIT -> {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        OutlinedButton(
                                            onClick = { showCashSplitDialog = true },
                                            enabled = remainingPaise > 0L,
                                            modifier = Modifier.weight(1f).height(48.dp)
                                        ) { Text("+ Cash") }
                                        OutlinedButton(
                                            onClick = { showUpiDialog = true },
                                            enabled = remainingPaise > 0L,
                                            modifier = Modifier.weight(1f).height(48.dp)
                                        ) { Text("+ UPI (Verify)") }
                                    }
                                }
                            }
                            cart.paymentDrafts.forEachIndexed { idx, d ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = BrandEmeraldContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "${d.method.name}: ${Formatters.paiseToRupees(d.amountPaise)}" +
                                                if (d.upiRef.isNotBlank()) " • Ref: ${d.upiRef}" else "",
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = BrandOnEmeraldContainer,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(onClick = { viewModel.removePaymentDraft(idx) }) {
                                            Icon(Icons.Default.Close, contentDescription = "Remove payment", tint = BrandOnEmeraldContainer)
                                        }
                                    }
                                }
                            }
                            if (cart.paymentMode == PaymentModeChoice.SPLIT || cart.paymentMode == PaymentModeChoice.UPI) {
                                TotalRow(s.paid, Formatters.paiseToRupees(paidPaise))
                                if (remainingPaise > 0L) {
                                    TotalRow(s.balanceDue, Formatters.paiseToRupees(remainingPaise))
                                }
                            }
                        }
                    }
                }
            }
        }

        // TWO persistent save buttons
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { viewModel.saveBill(BillType.NORMAL) },
                    enabled = cart.lines.isNotEmpty() && !cart.isSaving,
                    border = BorderStroke(1.5.dp, BrandMaroon),
                    modifier = Modifier.weight(1f).height(54.dp).testTag("save_normal_bill_btn")
                ) {
                    Text(s.saveNormalBill, fontWeight = FontWeight.Bold, color = BrandMaroon, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(
                    onClick = {
                        viewModel.saveBill(gstBillType) { missing -> missingGstLines = missing }
                    },
                    enabled = cart.lines.isNotEmpty() && !cart.isSaving,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon),
                    modifier = Modifier.weight(1f).height(54.dp).testTag("save_gst_bill_btn")
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(s.saveGstBill, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (gstMode == GstMode.REGULAR) s.taxInvoiceTag else s.billOfSupplyTag,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFFFECB3),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    // Dialogs
    pendingWeightPick?.let { (v, p, c) ->
        WeightKeypadDialog(
            title = "${p.name} — ${v.name}",
            unit = AppUnit.from(v.unit),
            ratePaise = v.rateFor(cart.priceList),
            onConfirm = { qty ->
                viewModel.addOrUpdateCartLine(
                    CartLineInput(
                        lineId = UUID.randomUUID().toString(),
                        varietyId = v.id,
                        productName = p.name,
                        varietyName = v.name,
                        categoryName = c?.name,
                        hsn = v.hsn,
                        unit = AppUnit.from(v.unit),
                        qtyMilli = qty,
                        ratePaise = v.rateFor(cart.priceList),
                        gstBps = v.gstBps,
                        taxInclusive = cart.taxInclusive || v.taxInclusive,
                        purchaseCostPaise = v.purchaseCostPaise,
                        warrantyMonths = v.warrantyMonths
                    )
                )
                pendingWeightPick = null
            },
            onDismiss = { pendingWeightPick = null }
        )
    }
    editingQtyLine?.let { line ->
        WeightKeypadDialog(
            title = line.productName,
            unit = line.unit,
            ratePaise = line.ratePaise,
            initialQtyMilli = line.qtyMilli,
            onConfirm = { qty ->
                viewModel.addOrUpdateCartLine(line.copy(qtyMilli = qty))
                editingQtyLine = null
            },
            onDismiss = { editingQtyLine = null }
        )
    }
    editingDiscLine?.let { line ->
        DiscountEditDialog(
            title = "Item Discount — ${line.productName}",
            initialType = line.discountType,
            initialValue = line.discountValue,
            onConfirm = { t, v ->
                viewModel.addOrUpdateCartLine(line.copy(discountType = t, discountValue = v))
                editingDiscLine = null
            },
            onDismiss = { editingDiscLine = null }
        )
    }
    if (showBillDiscount) {
        DiscountEditDialog(
            title = "Bill Discount",
            initialType = cart.billDiscountType,
            initialValue = cart.billDiscountValue,
            onConfirm = { t, v ->
                viewModel.setBillDiscount(t, v)
                showBillDiscount = false
            },
            onDismiss = { showBillDiscount = false }
        )
    }
    if (showScanner) {
        BarcodeScannerDialog(
            onScanned = { code ->
                showScanner = false
                handleBarcode(code)
            },
            onDismiss = { showScanner = false }
        )
    }
    if (showBrowse) {
        CataloguePickerDialog(
            snapshot = snapshot,
            priceList = cart.priceList,
            onPickVariety = { v, p, c ->
                showBrowse = false
                startAddVariety(v, p, c)
            },
            onDismiss = { showBrowse = false }
        )
    }
    if (showQuickCalc) {
        QuickCalculatorDialog(
            defaultTaxInclusive = cart.taxInclusive,
            onAddLine = { viewModel.addOrUpdateCartLine(it) },
            onDismiss = { showQuickCalc = false }
        )
    }
    if (showCustomerPicker) {
        CustomerPickerDialog(
            customers = snapshot.customers,
            invoices = snapshot.invoices,
            payments = snapshot.payments,
            onSelect = { c -> viewModel.selectCustomer(c); showCustomerPicker = false },
            onCreateNew = { showCustomerPicker = false; showQuickAddCustomer = true },
            onDismiss = { showCustomerPicker = false }
        )
    }
    if (showQuickAddCustomer) {
        CustomerEditorDialog(
            existing = null,
            initialMobile = cart.customerMobile,
            onSave = { name, mobile, addr, gstin, pl, notes ->
                viewModel.saveCustomer(null, name, mobile, addr, gstin, pl, notes) { saved ->
                    viewModel.selectCustomer(saved)
                }
                showQuickAddCustomer = false
            },
            onDismiss = { showQuickAddCustomer = false }
        )
    }
    if (showUpiDialog) {
        val suggested = if (cart.paymentMode == PaymentModeChoice.UPI) computed.grandTotalPaise else remainingPaise
        UpiPaymentDialog(
            config = config,
            suggestedAmountPaise = suggested,
            referenceNote = "Bill ${cart.customerName.ifBlank { "Sale" }}",
            allowEditAmount = cart.paymentMode == PaymentModeChoice.SPLIT,
            onConfirm = { amt, ref, src ->
                val draft = PaymentDraft(PaymentMethod.UPI, amt, upiConfirmed = true, upiRef = ref, upiQrSource = src)
                if (cart.paymentMode == PaymentModeChoice.UPI) viewModel.setPaymentDrafts(listOf(draft))
                else viewModel.addPaymentDraft(draft)
                showUpiDialog = false
            },
            onDismiss = { showUpiDialog = false }
        )
    }
    if (showCashSplitDialog) {
        CashSplitDialog(
            maxPaise = remainingPaise,
            onConfirm = { amt ->
                viewModel.addPaymentDraft(PaymentDraft(PaymentMethod.CASH, amt))
                showCashSplitDialog = false
            },
            onDismiss = { showCashSplitDialog = false }
        )
    }
    if (missingGstLines.isNotEmpty()) {
        MissingGstDialog(
            lines = missingGstLines,
            onSaveRates = { map ->
                cart.lines.forEach { l ->
                    map[l.lineId]?.let { bps -> viewModel.addOrUpdateCartLine(l.copy(gstBps = bps)) }
                }
                missingGstLines = emptyList()
                viewModel.saveBill(BillType.GST_TAX)
            },
            onDismiss = { missingGstLines = emptyList() }
        )
    }
}

@Composable
internal fun TotalRow(label: String, value: String, bold: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            label,
            style = if (bold) MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold) else MaterialTheme.typography.bodyMedium,
            color = if (bold) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            style = if (bold) MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold) else MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (bold) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}
