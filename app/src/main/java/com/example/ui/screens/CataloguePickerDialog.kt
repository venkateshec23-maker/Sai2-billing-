package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.ShopUiSnapshot
import com.example.data.local.*
import com.example.domain.*
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.BrandEmerald
import com.example.ui.theme.BrandMaroon

/**
 * 4-level catalogue drill-down dialog for NewBillScreen:
 * Category > Subcategory > Product > Variety.
 */
@Composable
fun CataloguePickerDialog(
    snapshot: ShopUiSnapshot,
    priceList: PriceList,
    onPickVariety: (VarietyEntity, ProductEntity, CategoryEntity?) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    var cat by remember { mutableStateOf<CategoryEntity?>(null) }
    var sub by remember { mutableStateOf<SubcategoryEntity?>(null) }
    var prod by remember { mutableStateOf<ProductEntity?>(null) }
    val balances = remember(snapshot.stockMovements) { LedgerReconciler.stockBalances(snapshot.stockMovements) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = if (s.isKannada) "ವಸ್ತುಗಳ ಪಟ್ಟಿ" else "Browse Catalogue",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AssistChip(onClick = { cat = null; sub = null; prod = null }, label = { Text("All") })
                    if (cat != null) {
                        Text(">")
                        AssistChip(onClick = { sub = null; prod = null }, label = { Text(cat!!.name) })
                    }
                    if (sub != null) {
                        Text(">")
                        AssistChip(onClick = { prod = null }, label = { Text(sub!!.name) })
                    }
                    if (prod != null) {
                        Text(">")
                        AssistChip(onClick = {}, label = { Text(prod!!.name) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    when {
                        cat == null -> {
                            val list = snapshot.categories.filter { it.active }
                            if (list.isEmpty()) item { Text(s.noRecords, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp)) }
                            items(list, key = { it.id }) { c ->
                                PickerRow(c.name, c.nameKn.takeIf { it.isNotBlank() }) { cat = c }
                            }
                        }
                        sub == null -> {
                            val list = snapshot.subcategories.filter { it.active && it.categoryId == cat!!.id }
                            if (list.isEmpty()) item { Text(s.noRecords, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp)) }
                            items(list, key = { it.id }) { sc ->
                                PickerRow(sc.name, sc.nameKn.takeIf { it.isNotBlank() }) { sub = sc }
                            }
                        }
                        prod == null -> {
                            val list = snapshot.products.filter { it.active && it.subcategoryId == sub!!.id }
                            if (list.isEmpty()) item { Text(s.noRecords, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp)) }
                            items(list, key = { it.id }) { p ->
                                PickerRow(p.name, p.brand.takeIf { it.isNotBlank() }) { prod = p }
                            }
                        }
                        else -> {
                            val list = snapshot.varieties.filter { it.active && it.productId == prod!!.id }
                            if (list.isEmpty()) item { Text(s.noRecords, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp)) }
                            items(list, key = { it.id }) { v ->
                                val unit = AppUnit.from(v.unit)
                                val rate = v.rateFor(priceList)
                                val bal = balances[v.id] ?: 0L
                                val stockTxt = if (v.trackStock) " • Stock: ${Formatters.qtyMilliToString(bal, unit)} ${unit.code}" else ""
                                PickerRow(
                                    title = v.name,
                                    subtitle = "${Formatters.paiseToRupees(rate)} / ${unit.code}$stockTxt"
                                ) {
                                    onPickVariety(v, prod!!, cat)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(s.close) }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(title: String, subtitle: String?, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
    ) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun CustomerPickerDialog(
    customers: List<CustomerEntity>,
    invoices: List<InvoiceEntity>,
    payments: List<PaymentEntity>,
    onSelect: (CustomerEntity?) -> Unit,
    onCreateNew: () -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(customers, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) customers else customers.filter {
            it.name.lowercase().contains(q) || (it.mobile?.contains(q) == true)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(s.customer, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                    TextButton(onClick = onCreateNew, modifier = Modifier.testTag("picker_add_customer")) {
                        Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s.addCustomer)
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = { Text("Name or mobile...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                PickerRow(s.walkIn, "No saved Udari account") { onSelect(null) }
                Spacer(Modifier.height(6.dp))
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(filtered, key = { it.id }) { c ->
                        val due = LedgerReconciler.customerOutstandingPaise(c.id, invoices, payments)
                        val dueStr = if (due > 0L) " • Udari ${Formatters.paiseToRupees(due)}" else ""
                        PickerRow(c.name, "${c.mobile ?: "No mobile"} • ${c.priceList}$dueStr") { onSelect(c) }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(s.close) }
                }
            }
        }
    }
}

@Composable
fun DiscountEditDialog(
    title: String,
    initialType: DiscountType,
    initialValue: Long,
    onConfirm: (DiscountType, Long) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    var type by remember { mutableStateOf(if (initialType == DiscountType.NONE) DiscountType.FLAT else initialType) }
    var text by remember {
        mutableStateOf(
            when (initialType) {
                DiscountType.FLAT -> if (initialValue > 0L) Formatters.paiseToRupees(initialValue, false) else ""
                DiscountType.PERCENT -> if (initialValue > 0L) Formatters.bpsToPercentString(initialValue.toInt()).removeSuffix("%") else ""
                DiscountType.NONE -> ""
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = type == DiscountType.FLAT, onClick = { type = DiscountType.FLAT }, label = { Text("Flat (₹)") })
                    FilterChip(selected = type == DiscountType.PERCENT, onClick = { type = DiscountType.PERCENT }, label = { Text("Percent (%)") })
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(if (type == DiscountType.FLAT) "Amount (₹)" else "Percentage (%)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("discount_value_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val v = when (type) {
                        DiscountType.FLAT -> Formatters.rupeesInputToPaise(text) ?: 0L
                        DiscountType.PERCENT -> (Formatters.percentInputToBps(text) ?: 0).coerceAtMost(10000).toLong()
                        DiscountType.NONE -> 0L
                    }
                    if (v <= 0L) onConfirm(DiscountType.NONE, 0L) else onConfirm(type, v)
                },
                colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon)
            ) { Text(s.save) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onConfirm(DiscountType.NONE, 0L) }) { Text("Clear") }
                TextButton(onClick = onDismiss) { Text(s.cancel) }
            }
        }
    )
}

@Composable
fun CashSplitDialog(
    maxPaise: Long,
    onConfirm: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    var text by remember { mutableStateOf(Formatters.paiseToRupees(maxPaise.coerceAtLeast(0L), false)) }
    val amount = Formatters.rupeesInputToPaise(text) ?: 0L
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Cash Payment") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Cash Amount (₹)") },
                supportingText = { Text("Remaining: ${Formatters.paiseToRupees(maxPaise)}") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("split_cash_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { if (amount > 0L) onConfirm(amount) },
                enabled = amount in 1L..maxPaise,
                colors = ButtonDefaults.buttonColors(containerColor = BrandEmerald)
            ) { Text("Add Cash") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } }
    )
}

@Composable
fun MissingGstDialog(
    lines: List<CartLineInput>,
    onSaveRates: (Map<String, Int>) -> Unit,
    onDismiss: () -> Unit
) {
    val inputs = remember(lines) { mutableStateMapOf<String, String>().apply { lines.forEach { put(it.lineId, "") } } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enter GST % for Items") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Regular GST bills require an explicit GST % per item (no default rates are invented). Enter 0 if exempt.",
                    style = MaterialTheme.typography.bodySmall
                )
                lines.forEach { line ->
                    OutlinedTextField(
                        value = inputs[line.lineId] ?: "",
                        onValueChange = { inputs[line.lineId] = it },
                        label = { Text("${line.productName} GST %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            val parsed = lines.mapNotNull { l -> Formatters.percentInputToBps(inputs[l.lineId].orEmpty())?.let { l.lineId to it.coerceIn(0, 10000) } }.toMap()
            Button(
                onClick = { onSaveRates(parsed) },
                enabled = parsed.size == lines.size,
                colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon)
            ) { Text("Apply & Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
