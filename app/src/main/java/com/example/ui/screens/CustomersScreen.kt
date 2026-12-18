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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ShopUiSnapshot
import com.example.data.local.CustomerEntity
import com.example.domain.*
import com.example.ui.ShopViewModel
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.components.UpiPaymentDialog
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.*
import com.example.util.InvoicePdfGenerator
import com.example.util.ShareHelper

@Composable
fun CustomersScreen(
    snapshot: ShopUiSnapshot,
    viewModel: ShopViewModel,
    onOpenCustomer: (String) -> Unit
) {
    val s = LocalStrings.current
    var query by remember { mutableStateOf("") }
    var onlyDue by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }

    val totalUdari = remember(snapshot.invoices, snapshot.payments) {
        LedgerReconciler.totalShopOutstandingPaise(snapshot.invoices, snapshot.payments)
    }

    val balances = remember(snapshot.customers, snapshot.invoices, snapshot.payments) {
        snapshot.customers.associate { c -> c.id to LedgerReconciler.customerOutstandingPaise(c.id, snapshot.invoices, snapshot.payments) }
    }

    val filtered = remember(snapshot.customers, query, onlyDue, balances) {
        val q = query.trim().lowercase()
        snapshot.customers.filter { c ->
            val match = q.isEmpty() || c.name.lowercase().contains(q) || (c.mobile?.contains(q) == true)
            val dueOk = !onlyDue || (balances[c.id] ?: 0L) > 0L
            match && dueOk
        }.sortedByDescending { balances[it.id] ?: 0L }
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Outstanding banner
        Surface(
            color = if (totalUdari > 0L) BrandMaroon else BrandEmerald,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.2.dp, BrandGoldBright)
        ) {
            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(s.totalUdari, style = MaterialTheme.typography.labelLarge, color = Color(0xFFFFECB3))
                    Text(Formatters.paiseToRupees(totalUdari), style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
                }
                Button(
                    onClick = { showAdd = true },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGoldBright, contentColor = BrandGoldOn),
                    modifier = Modifier.height(48.dp).testTag("customers_add_btn")
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = s.addCustomer)
                    Spacer(Modifier.width(6.dp))
                    Text("Add")
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Search name or mobile...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true, modifier = Modifier.weight(1f).testTag("customers_search")
            )
            FilterChip(selected = onlyDue, onClick = { onlyDue = !onlyDue }, label = { Text("Due Only") })
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (filtered.isEmpty()) {
                item { EmptyStateCard("No customers found", "Tap Add or enter a customer's mobile on New Bill.") }
            } else {
                items(filtered, key = { it.id }) { c ->
                    val due = balances[c.id] ?: 0L
                    Card(
                        onClick = { onOpenCustomer(c.id) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(c.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    StatusPill(c.priceList, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                                }
                                Text(c.mobile ?: "No mobile", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    Formatters.paiseToRupees(due),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (due > 0L) BrandError else BrandEmerald
                                )
                                Text(if (due > 0L) "Due" else "Settled", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        CustomerEditorDialog(
            existing = null,
            onSave = { n, m, a, g, pl, notes -> viewModel.saveCustomer(null, n, m, a, g, pl, notes); showAdd = false },
            onDismiss = { showAdd = false }
        )
    }
}

@Composable
fun CustomerDetailScreen(
    customerId: String,
    snapshot: ShopUiSnapshot,
    viewModel: ShopViewModel,
    onOpenInvoice: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val s = LocalStrings.current
    val context = LocalContext.current
    val customer = snapshot.customers.firstOrNull { it.id == customerId }
    if (customer == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            TextButton(onClick = onBack) { Text("Customer not found — Go back") }
        }
        return
    }

    var tab by remember { mutableIntStateOf(0) } // 0 = Bill-wise, 1 = Running ledger
    var showEdit by remember { mutableStateOf(false) }
    var repayInvoiceId by remember { mutableStateOf<String?>(null) }
    var showRepayDialog by remember { mutableStateOf(false) }

    val custInvoices = remember(snapshot.invoices, customerId) {
        snapshot.invoices.filter { it.customerId == customerId }.sortedByDescending { it.issuedAtMillis }
    }
    val custPayments = remember(snapshot.payments, customerId, custInvoices) {
        val invIds = custInvoices.map { it.id }.toSet()
        snapshot.payments.filter { it.customerId == customerId || (it.invoiceId != null && it.invoiceId in invIds) }
            .sortedByDescending { it.paidAtMillis }
    }
    val outstanding = remember(snapshot.invoices, snapshot.payments, customerId) {
        LedgerReconciler.customerOutstandingPaise(customerId, snapshot.invoices, snapshot.payments)
    }

    val runningLedger = remember(custInvoices, custPayments) {
        val raw = mutableListOf<RawLedgerRow>()
        custInvoices.filter { it.status == InvoiceStatus.ACTIVE.name }.forEach { inv ->
            raw += RawLedgerRow(inv.issuedAtMillis, "Bill ${inv.invoiceNumber}", inv.deviceId, inv.grandTotalPaise, 0L)
        }
        custPayments.forEach { p ->
            val ref = if (!p.upiRef.isNullOrBlank()) " (${p.upiRef})" else ""
            if (p.amountPaise >= 0L) {
                raw += RawLedgerRow(p.paidAtMillis, "${p.method} Payment$ref", p.note ?: "", 0L, p.amountPaise)
            } else {
                raw += RawLedgerRow(p.paidAtMillis, "Reversal", p.note ?: "", -p.amountPaise, 0L)
            }
        }
        var bal = 0L
        raw.sortedBy { it.time }.map { r ->
            bal += r.debit - r.credit
            CustomerLedgerEntry(r.time, r.title, r.detail, r.debit, r.credit, bal)
        }.reversed()
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Column(modifier = Modifier.weight(1f)) {
                Text(customer.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(customer.mobile, customer.priceList).joinToString(" • "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { showEdit = true }) { Icon(Icons.Default.Edit, contentDescription = s.edit) }
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(s.balanceDue, style = MaterialTheme.typography.labelLarge)
                    Text(Formatters.paiseToRupees(outstanding), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = if (outstanding > 0L) BrandError else BrandEmerald)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { repayInvoiceId = null; showRepayDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("customer_repay_btn")
                    ) { Text(s.recordRepayment, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    OutlinedButton(
                        onClick = {
                            val lines = buildList {
                                add("## Customer Details")
                                add("Name: ${customer.name}  |  Mobile: ${customer.mobile ?: "-"}")
                                add("Outstanding Balance: ${Formatters.paiseToRupees(outstanding)}")
                                add("## Running Ledger")
                                runningLedger.reversed().forEach { e ->
                                    val dc = if (e.debit > 0L) "Dr ${Formatters.paiseToRupees(e.debit)}" else "Cr ${Formatters.paiseToRupees(e.credit)}"
                                    add("${ShareHelper.formatDate(e.time)}  •  ${e.title}  •  $dc  •  Bal ${Formatters.paiseToRupees(e.runningBal)}")
                                }
                            }
                            val file = InvoicePdfGenerator.generateSimpleReportPdf(context, snapshot.config, "Udari Statement — ${customer.name}", "Generated ${ShareHelper.formatDateTime(System.currentTimeMillis())}", lines, "Statement")
                            ShareHelper.shareFile(context, file, "application/pdf", "Share Statement")
                        },
                        modifier = Modifier.height(48.dp)
                    ) { Icon(Icons.Default.PictureAsPdf, contentDescription = s.statementPdf) }
                    OutlinedButton(
                        onClick = {
                            val msg = "Namaste ${customer.name}, your current balance (Udari) at ${snapshot.config.nameEn} is ${Formatters.paiseToRupees(outstanding.coerceAtLeast(0L))}. Thank you!"
                            ShareHelper.openWhatsAppChat(context, customer.mobile, msg)
                        },
                        enabled = Formatters.sanitizeMobileDigits(customer.mobile).length >= 10,
                        modifier = Modifier.height(48.dp)
                    ) { Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "WhatsApp reminder") }
                }
            }
        }

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            SegmentedButton(selected = tab == 0, onClick = { tab = 0 }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text(s.billWise) }
            SegmentedButton(selected = tab == 1, onClick = { tab = 1 }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text(s.runningAccount) }
        }

        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tab == 0) {
                if (custInvoices.isEmpty()) item { EmptyStateCard(s.noRecords) }
                items(custInvoices, key = { it.id }) { inv ->
                    val paid = LedgerReconciler.netPaidForInvoice(inv.id, snapshot.payments)
                    val due = (inv.grandTotalPaise - paid).coerceAtLeast(0L)
                    Card(
                        onClick = { onOpenInvoice(inv.id) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(inv.invoiceNumber, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                Text("${ShareHelper.formatDate(inv.issuedAtMillis)} • Total ${Formatters.paiseToRupees(inv.grandTotalPaise)}", style = MaterialTheme.typography.bodySmall)
                                if (inv.status == InvoiceStatus.CANCELLED.name) StatusPill(s.cancelled, BrandErrorContainer, BrandOnErrorContainer)
                                else Text("Paid ${Formatters.paiseToRupees(paid)} • Due ${Formatters.paiseToRupees(due)}", style = MaterialTheme.typography.labelSmall, color = if (due > 0L) BrandError else BrandEmerald)
                            }
                            if (inv.status == InvoiceStatus.ACTIVE.name && due > 0L) {
                                TextButton(onClick = { repayInvoiceId = inv.id; showRepayDialog = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text("Pay", color = BrandMaroon, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            } else {
                if (runningLedger.isEmpty()) item { EmptyStateCard(s.noRecords) }
                items(runningLedger.size) { i ->
                    val e = runningLedger[i]
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(e.title, style = MaterialTheme.typography.titleSmall)
                                Text(ShareHelper.formatDateTime(e.time), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (e.detail.isNotBlank()) Text(e.detail, style = MaterialTheme.typography.bodySmall)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                if (e.debit > 0L) Text("+${Formatters.paiseToRupees(e.debit)}", color = BrandError, style = MaterialTheme.typography.labelLarge)
                                else Text("-${Formatters.paiseToRupees(e.credit)}", color = BrandEmerald, style = MaterialTheme.typography.labelLarge)
                                Text("Bal ${Formatters.paiseToRupees(e.runningBal)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEdit) {
        CustomerEditorDialog(
            existing = customer,
            onSave = { n, m, a, g, pl, notes -> viewModel.saveCustomer(customer.id, n, m, a, g, pl, notes); showEdit = false },
            onDismiss = { showEdit = false }
        )
    }
    if (showRepayDialog) {
        RepaymentDialog(
            snapshot = snapshot,
            customerName = customer.name,
            suggestedPaise = outstanding.coerceAtLeast(0L),
            onSaveCash = { amt, note ->
                viewModel.recordRepayment(customer.id, repayInvoiceId, PaymentMethod.CASH, amt, false, null, null, note)
                showRepayDialog = false
            },
            onSaveUpi = { amt, ref, src, note ->
                viewModel.recordRepayment(customer.id, repayInvoiceId, PaymentMethod.UPI, amt, true, ref, src, note)
                showRepayDialog = false
            },
            onDismiss = { showRepayDialog = false }
        )
    }
}

@Composable
private fun RepaymentDialog(
    snapshot: ShopUiSnapshot,
    customerName: String,
    suggestedPaise: Long,
    onSaveCash: (Long, String?) -> Unit,
    onSaveUpi: (Long, String, String, String?) -> Unit,
    onDismiss: () -> Unit
) {
    var mode by remember { mutableStateOf(PaymentMethod.CASH) }
    var amountText by remember { mutableStateOf(Formatters.paiseToRupees(suggestedPaise, false)) }
    var note by remember { mutableStateOf("") }
    var showUpi by remember { mutableStateOf(false) }

    if (showUpi) {
        UpiPaymentDialog(
            config = snapshot.config,
            suggestedAmountPaise = Formatters.rupeesInputToPaise(amountText) ?: suggestedPaise,
            referenceNote = "Udari $customerName",
            onConfirm = { amt, ref, src -> showUpi = false; onSaveUpi(amt, ref, src, note.trim().ifBlank { null }) },
            onDismiss = { showUpi = false }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Udari Repayment") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = mode == PaymentMethod.CASH, onClick = { mode = PaymentMethod.CASH }, label = { Text("Cash") })
                    FilterChip(selected = mode == PaymentMethod.UPI, onClick = { mode = PaymentMethod.UPI }, label = { Text("UPI (Verify)") })
                }
                OutlinedTextField(value = amountText, onValueChange = { amountText = it }, label = { Text("Amount (₹) *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = note, onValueChange = { note = it.take(200) }, label = { Text("Note (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            val amt = Formatters.rupeesInputToPaise(amountText) ?: 0L
            Button(
                onClick = { if (mode == PaymentMethod.CASH) onSaveCash(amt, note.trim().ifBlank { null }) else showUpi = true },
                enabled = amt > 0L,
                colors = ButtonDefaults.buttonColors(containerColor = BrandEmerald)
            ) { Text(if (mode == PaymentMethod.CASH) "Save Cash" else "Verify UPI") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private data class CustomerLedgerEntry(
    val time: Long,
    val title: String,
    val detail: String,
    val debit: Long,
    val credit: Long,
    val runningBal: Long
)

private data class RawLedgerRow(
    val time: Long,
    val title: String,
    val detail: String,
    val debit: Long,
    val credit: Long
)

@Composable
fun CustomerEditorDialog(
    existing: CustomerEntity?,
    initialMobile: String = "",
    onSave: (String, String?, String?, String?, PriceList, String?) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var mobile by remember { mutableStateOf(existing?.mobile ?: initialMobile) }
    var address by remember { mutableStateOf(existing?.address.orEmpty()) }
    var gstin by remember { mutableStateOf(existing?.gstin.orEmpty()) }
    var priceList by remember { mutableStateOf(PriceList.from(existing?.priceList)) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Customer" else "Edit Customer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(120) }, label = { Text("Customer Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("cust_name_input"))
                OutlinedTextField(value = mobile, onValueChange = { mobile = Formatters.sanitizeMobileDigits(it).take(15) }, label = { Text("Mobile Number") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = address, onValueChange = { address = it.take(250) }, label = { Text("Address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = gstin, onValueChange = { gstin = it.uppercase().take(15) }, label = { Text("GSTIN (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PriceList.entries.forEach { pl -> FilterChip(selected = priceList == pl, onClick = { priceList = pl }, label = { Text(pl.name) }) }
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it.take(250) }, label = { Text("Notes") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim(), mobile.ifBlank { null }, address.trim().ifBlank { null }, gstin.trim().ifBlank { null }, priceList, notes.trim().ifBlank { null }) },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon)
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
