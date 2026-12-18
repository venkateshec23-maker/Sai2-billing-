package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ShopUiSnapshot
import com.example.domain.*
import com.example.ui.ShopViewModel
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.*
import com.example.util.InvoicePdfGenerator
import com.example.util.ShareHelper

@Composable
fun BillHistoryScreen(
    snapshot: ShopUiSnapshot,
    onOpenInvoice: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val s = LocalStrings.current
    var query by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ALL") } // ALL, ACTIVE, CANCELLED
    var typeFilter by remember { mutableStateOf("ALL") }   // ALL, NORMAL, GST
    var deviceFilter by remember { mutableStateOf("ALL") } // ALL, D1, D2, D3

    val itemsByInvoice = remember(snapshot.invoiceItems) { snapshot.invoiceItems.groupBy { it.invoiceId } }

    val filtered = remember(snapshot.invoices, itemsByInvoice, query, statusFilter, typeFilter, deviceFilter) {
        val q = query.trim().lowercase()
        snapshot.invoices.filter { inv ->
            val stOk = statusFilter == "ALL" || inv.status == statusFilter
            val tpOk = when (typeFilter) {
                "NORMAL" -> inv.billType == BillType.NORMAL.name
                "GST" -> inv.billType != BillType.NORMAL.name
                else -> true
            }
            val dvOk = deviceFilter == "ALL" || inv.deviceId == deviceFilter
            if (!stOk || !tpOk || !dvOk) return@filter false
            if (q.isEmpty()) return@filter true
            val headerMatch = inv.invoiceNumber.lowercase().contains(q) ||
                inv.customerName.lowercase().contains(q) ||
                (inv.customerMobile?.lowercase()?.contains(q) == true)
            if (headerMatch) return@filter true
            itemsByInvoice[inv.id].orEmpty().any { it ->
                it.productName.lowercase().contains(q) ||
                    it.varietyName.lowercase().contains(q) ||
                    (it.serialNumber?.lowercase()?.contains(q) == true)
            }
        }.sortedByDescending { it.issuedAtMillis }
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text("${s.billHistory} (${filtered.size})", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text("Name, mobile, bill no., item, serial no...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("history_search")
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("ALL", "ACTIVE", "CANCELLED").forEach { st ->
                FilterChip(selected = statusFilter == st, onClick = { statusFilter = st }, label = { Text(st) })
            }
            listOf("ALL" to "All Types", "NORMAL" to "Normal", "GST" to "GST/BOS").forEach { (k, lbl) ->
                FilterChip(selected = typeFilter == k, onClick = { typeFilter = k }, label = { Text(lbl) })
            }
            listOf("ALL", "D1", "D2", "D3").forEach { dv ->
                FilterChip(selected = deviceFilter == dv, onClick = { deviceFilter = dv }, label = { Text(dv) })
            }
        }

        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (filtered.isEmpty()) item { EmptyStateCard(s.noRecords) }
            items(filtered, key = { it.id }) { inv ->
                val paid = LedgerReconciler.netPaidForInvoice(inv.id, snapshot.payments)
                val bal = (inv.grandTotalPaise - paid).coerceAtLeast(0L)
                val invItems = itemsByInvoice[inv.id].orEmpty()
                val now = System.currentTimeMillis()
                val hasActiveWarranty = invItems.any { Formatters.warrantyStatus(it.warrantyMonths, it.warrantyExpiryMillis, now) == WarrantyStatus.IN_WARRANTY }
                Card(
                    onClick = { onOpenInvoice(inv.id) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(inv.invoiceNumber, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                if (inv.status == InvoiceStatus.CANCELLED.name) StatusPill(s.cancelled, BrandErrorContainer, BrandOnErrorContainer)
                                if (hasActiveWarranty) StatusPill(s.inWarranty, BrandEmeraldContainer, BrandOnEmeraldContainer)
                            }
                            Text(inv.customerName + (inv.customerMobile?.let { " • $it" } ?: ""), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${ShareHelper.formatDateTime(inv.issuedAtMillis)} • ${inv.createdByName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Formatters.paiseToRupees(inv.grandTotalPaise), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                            if (inv.status == InvoiceStatus.ACTIVE.name && bal > 0L) Text("Due ${Formatters.paiseToRupees(bal)}", style = MaterialTheme.typography.labelSmall, color = BrandError)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InvoiceDetailScreen(
    invoiceId: String,
    snapshot: ShopUiSnapshot,
    viewModel: ShopViewModel,
    onDownloadPdf: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val s = LocalStrings.current
    val context = LocalContext.current
    val invoice = snapshot.invoices.firstOrNull { it.id == invoiceId }
    if (invoice == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TextButton(onClick = onBack) { Text("Invoice not found — Go back") } }
        return
    }
    val items = remember(snapshot.invoiceItems, invoiceId) { snapshot.invoiceItems.filter { it.invoiceId == invoiceId } }
    val payments = remember(snapshot.payments, invoiceId) { snapshot.payments.filter { it.invoiceId == invoiceId } }
    val paid = payments.sumOf { it.amountPaise }
    val bal = (invoice.grandTotalPaise - paid).coerceAtLeast(0L)
    val hasPhone = Formatters.sanitizeMobileDigits(invoice.customerMobile).length >= 10
    val now = System.currentTimeMillis()
    var showCancel by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Column(modifier = Modifier.weight(1f)) {
                Text(invoice.invoiceNumber, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                Text("${ShareHelper.formatDateTime(invoice.issuedAtMillis)} • ${invoice.createdByName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            StatusPill(
                text = if (invoice.status == InvoiceStatus.CANCELLED.name) s.cancelled else s.active,
                containerColor = if (invoice.status == InvoiceStatus.CANCELLED.name) BrandErrorContainer else BrandEmeraldContainer,
                contentColor = if (invoice.status == InvoiceStatus.CANCELLED.name) BrandOnErrorContainer else BrandOnEmeraldContainer
            )
            Spacer(Modifier.width(8.dp))
        }

        LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (invoice.status == InvoiceStatus.CANCELLED.name) {
                item {
                    Surface(color = BrandErrorContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("CANCELLED", style = MaterialTheme.typography.labelLarge, color = BrandOnErrorContainer)
                            Text("Reason: ${invoice.cancelReason ?: "-"}", style = MaterialTheme.typography.bodySmall, color = BrandOnErrorContainer)
                            Text("By: ${invoice.cancelledByName ?: "-"}", style = MaterialTheme.typography.labelSmall, color = BrandOnErrorContainer)
                        }
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(invoice.customerName, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        if (!invoice.customerMobile.isNullOrBlank()) Text("Mobile: ${invoice.customerMobile}", style = MaterialTheme.typography.bodySmall)
                        if (!invoice.buyerGstin.isNullOrBlank()) Text("Buyer GSTIN: ${invoice.buyerGstin}", style = MaterialTheme.typography.bodySmall)
                        Text("Type: ${invoice.billType} • Device: ${invoice.deviceId} • Price List: ${invoice.priceList}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item { Text("Items (${items.size})", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)) }
            items(items, key = { it.id }) { it ->
                val u = AppUnit.from(it.unit)
                val wStatus = Formatters.warrantyStatus(it.warrantyMonths, it.warrantyExpiryMillis, now)
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(if (it.varietyName.isNotBlank()) "${it.productName} (${it.varietyName})" else it.productName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text(Formatters.paiseToRupees(it.lineTotalPaise), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                        }
                        Text(
                            "${Formatters.qtyMilliToString(it.qtyMilli, u)} ${u.code} × ${Formatters.paiseToRupees(it.ratePaise)}" +
                                (if (!it.hsn.isNullOrBlank()) " • HSN ${it.hsn}" else "") +
                                (it.gstBps?.let { b -> " • GST ${Formatters.bpsToPercentString(b)}" } ?: ""),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!it.serialNumber.isNullOrBlank()) Text("S/N: ${it.serialNumber}", style = MaterialTheme.typography.labelSmall)
                        if (wStatus != WarrantyStatus.NONE) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                StatusPill(
                                    text = if (wStatus == WarrantyStatus.IN_WARRANTY) s.inWarranty else s.expired,
                                    containerColor = if (wStatus == WarrantyStatus.IN_WARRANTY) BrandEmeraldContainer else BrandErrorContainer,
                                    contentColor = if (wStatus == WarrantyStatus.IN_WARRANTY) BrandOnEmeraldContainer else BrandOnErrorContainer
                                )
                                it.warrantyExpiryMillis?.let { exp -> Text("Expires ${ShareHelper.formatDate(exp)}", style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        TotalRow(s.subtotal, Formatters.paiseToRupees(invoice.subtotalPaise))
                        if (invoice.itemDiscountPaise > 0L) TotalRow("Item Discount", "-${Formatters.paiseToRupees(invoice.itemDiscountPaise)}")
                        if (invoice.billDiscountPaise > 0L) TotalRow("Bill Discount", "-${Formatters.paiseToRupees(invoice.billDiscountPaise)}")
                        if (invoice.billType == BillType.GST_TAX.name) {
                            TotalRow(s.taxable, Formatters.paiseToRupees(invoice.taxablePaise))
                            if (invoice.interState) TotalRow("IGST", Formatters.paiseToRupees(invoice.igstPaise))
                            else {
                                TotalRow("CGST", Formatters.paiseToRupees(invoice.cgstPaise))
                                TotalRow("SGST", Formatters.paiseToRupees(invoice.sgstPaise))
                            }
                        }
                        if (invoice.roundOffPaise != 0L) TotalRow(s.roundOff, Formatters.paiseToRupees(invoice.roundOffPaise))
                        HorizontalDivider(color = BrandGold)
                        TotalRow(s.grandTotal, Formatters.paiseToRupees(invoice.grandTotalPaise), bold = true)
                        TotalRow(s.paid, Formatters.paiseToRupees(paid))
                        if (invoice.status == InvoiceStatus.ACTIVE.name && bal > 0L) TotalRow(s.balanceDue, Formatters.paiseToRupees(bal))
                    }
                }
            }

            item { Text("Payments (${payments.size})", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)) }
            items(payments, key = { it.id }) { p ->
                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text(p.method + (if (!p.upiRef.isNullOrBlank()) " • Ref: ${p.upiRef}" else ""), style = MaterialTheme.typography.labelLarge)
                            Text("${ShareHelper.formatDateTime(p.paidAtMillis)} • ${p.recordedByName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(Formatters.paiseToRupees(p.amountPaise), style = MaterialTheme.typography.labelLarge, color = if (p.amountPaise >= 0L) BrandEmerald else BrandError)
                    }
                }
            }

            if (invoice.status == InvoiceStatus.ACTIVE.name) {
                item {
                    OutlinedButton(
                        onClick = { showCancel = true },
                        border = BorderStroke(1.dp, BrandError),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cancel_bill_btn")
                    ) { Text(s.cancelBill, color = BrandError) }
                }
            }
        }

        // Action bar: WhatsApp, Share PDF, Download PDF
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp) {
            Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val msg = ShareHelper.buildBillWhatsAppMessage(snapshot.config, invoice, items, payments)
                        ShareHelper.openWhatsAppChat(context, invoice.customerMobile, msg)
                    },
                    enabled = hasPhone,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandEmerald),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("WhatsApp", maxLines = 1)
                }
                Button(
                    onClick = {
                        val file = InvoicePdfGenerator.generateInvoicePdf(context, snapshot.config, invoice, items, payments)
                        ShareHelper.shareFile(context, file, "application/pdf", "Share ${invoice.invoiceNumber}")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Share PDF", maxLines = 1)
                }
                OutlinedButton(onClick = { onDownloadPdf(invoice.id) }, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.Default.Download, contentDescription = s.savePdf)
                }
            }
        }
    }

    if (showCancel) {
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCancel = false },
            title = { Text("Cancel ${invoice.invoiceNumber}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Cancelling adds automatic payment and stock reversal records and writes an audit log entry. Nothing is deleted.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = reason, onValueChange = { reason = it.take(250) }, label = { Text("${s.reason} *") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.cancelInvoice(invoice.id, reason.trim()); showCancel = false },
                    enabled = reason.trim().length >= 2,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandError)
                ) { Text("Confirm Cancel") }
            },
            dismissButton = { TextButton(onClick = { showCancel = false }) { Text(s.cancel) } }
        )
    }
}
