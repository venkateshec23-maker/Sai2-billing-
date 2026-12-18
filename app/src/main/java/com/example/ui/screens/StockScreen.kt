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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ShopUiSnapshot
import com.example.data.local.StockMovementEntity
import com.example.data.local.VarietyEntity
import com.example.domain.*
import com.example.ui.ShopViewModel
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.*
import com.example.util.ShareHelper

@Composable
fun StockStandaloneScreen(
    snapshot: ShopUiSnapshot,
    viewModel: ShopViewModel,
    initialFilter: String,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val s = LocalStrings.current
    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text(s.stock, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
        }
        StockLedgerContent(snapshot, viewModel, initialFilter)
    }
}

@Composable
fun StockLedgerContent(
    snapshot: ShopUiSnapshot,
    viewModel: ShopViewModel,
    initialFilter: String = "ALL"
) {
    val s = LocalStrings.current
    var filter by remember { mutableStateOf(initialFilter) }
    var movementTarget by remember { mutableStateOf<Pair<VarietyEntity, String>?>(null) }
    var ledgerTarget by remember { mutableStateOf<Pair<VarietyEntity, String>?>(null) }
    var reviewTarget by remember { mutableStateOf<Pair<StockMovementEntity, String>?>(null) }

    val productsById = remember(snapshot.products) { snapshot.products.associateBy { it.id } }
    val varietiesById = remember(snapshot.varieties) { snapshot.varieties.associateBy { it.id } }
    val balances = remember(snapshot.stockMovements) { LedgerReconciler.stockBalances(snapshot.stockMovements) }
    val detectedNegIds = remember(snapshot.stockMovements) { LedgerReconciler.detectNegativeStockSaleIds(snapshot.stockMovements) }

    val flaggedMovements = remember(snapshot.stockMovements, detectedNegIds) {
        snapshot.stockMovements.filter { !it.reviewed && (it.flaggedNegative || it.id in detectedNegIds) }
            .sortedByDescending { it.movedAtMillis }
    }
    val trackedVarieties = remember(snapshot.varieties, filter, balances) {
        snapshot.varieties.filter { it.trackStock && it.active }.filter { v ->
            when (filter) {
                "LOW" -> v.lowStockMilli > 0L && (balances[v.id] ?: 0L) <= v.lowStockMilli
                else -> true
            }
        }
    }

    fun labelFor(v: VarietyEntity?): String {
        if (v == null) return "Unknown item"
        val p = productsById[v.productId]
        return if (p != null) "${p.name} — ${v.name}" else v.name
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = filter == "ALL", onClick = { filter = "ALL" }, label = { Text("All Tracked") })
            FilterChip(
                selected = filter == "FLAGGED",
                onClick = { filter = "FLAGGED" },
                label = { Text("${s.flaggedReview} (${flaggedMovements.size})") },
                modifier = Modifier.testTag("stock_filter_flagged")
            )
            FilterChip(selected = filter == "LOW", onClick = { filter = "LOW" }, label = { Text(s.lowStock) })
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (filter == "FLAGGED" || (filter == "ALL" && flaggedMovements.isNotEmpty())) {
                items(flaggedMovements, key = { "flag_${it.id}" }) { m ->
                    val v = varietiesById[m.varietyId]
                    val u = AppUnit.from(v?.unit)
                    val lbl = labelFor(v)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BrandErrorContainer),
                        border = BorderStroke(1.dp, BrandError.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = BrandError)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(lbl, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = BrandOnErrorContainer)
                                Text(
                                    "Sale ${Formatters.qtyMilliToString(m.deltaMilli, u)} ${u.code} pushed stock below 0 (${m.deviceId} • ${m.createdByName})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = BrandOnErrorContainer
                                )
                                Text(ShareHelper.formatDateTime(m.movedAtMillis), style = MaterialTheme.typography.labelSmall, color = BrandOnErrorContainer.copy(alpha = 0.8f))
                            }
                            TextButton(onClick = { reviewTarget = m to lbl }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(s.markReviewed, color = BrandError, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                if (filter == "FLAGGED" && flaggedMovements.isEmpty()) {
                    item { EmptyStateCard("No negative-stock flags", "All tracked sales are within stock.", Icons.Default.CheckCircle) }
                }
            }

            if (filter != "FLAGGED") {
                if (trackedVarieties.isEmpty()) {
                    item { EmptyStateCard("No tracked stock items", "Enable 'Track Stock' when adding or editing a variety.") }
                } else {
                    items(trackedVarieties, key = { it.id }) { v ->
                        val u = AppUnit.from(v.unit)
                        val bal = balances[v.id] ?: 0L
                        val lbl = labelFor(v)
                        val isLow = v.lowStockMilli > 0L && bal <= v.lowStockMilli
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            border = BorderStroke(1.dp, if (bal < 0L) BrandError else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(lbl, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "${Formatters.qtyMilliToString(bal, u)} ${u.code}",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = if (bal < 0L) BrandError else if (isLow) BrandWarning else BrandEmerald
                                        )
                                        if (bal < 0L) StatusPill("NEGATIVE", BrandErrorContainer, BrandOnErrorContainer)
                                        else if (isLow) StatusPill("LOW", BrandWarningContainer, androidx.compose.ui.graphics.Color(0xFF78350F))
                                    }
                                }
                                IconButton(onClick = { ledgerTarget = v to lbl }) { Icon(Icons.Default.History, contentDescription = "Ledger") }
                                IconButton(onClick = { movementTarget = v to lbl }) { Icon(Icons.Default.Add, contentDescription = "Add stock movement", tint = BrandMaroon) }
                            }
                        }
                    }
                }
            }
        }
    }

    movementTarget?.let { (v, lbl) ->
        AddStockMovementDialog(
            variety = v,
            label = lbl,
            onSave = { type, delta, reason ->
                viewModel.recordStockMovement(v.id, lbl, type, delta, reason)
                movementTarget = null
            },
            onDismiss = { movementTarget = null }
        )
    }

    ledgerTarget?.let { (v, lbl) ->
        val u = AppUnit.from(v.unit)
        val moves = snapshot.stockMovements.filter { it.varietyId == v.id }.sortedByDescending { it.movedAtMillis }
        AlertDialog(
            onDismissRequest = { ledgerTarget = null },
            title = { Text("Ledger: $lbl") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (moves.isEmpty()) item { Text(s.noRecords) }
                    items(moves, key = { it.id }) { m ->
                        val sign = if (m.deltaMilli > 0L) "+" else ""
                        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                    Text(m.movementType, style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        "$sign${Formatters.qtyMilliToString(m.deltaMilli, u)} ${u.code}",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = if (m.deltaMilli >= 0L) BrandEmerald else BrandError
                                    )
                                }
                                Text("${ShareHelper.formatDateTime(m.movedAtMillis)} • ${m.deviceId} • ${m.createdByName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (!m.reason.isNullOrBlank()) Text(m.reason, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { ledgerTarget = null }) { Text(s.close) } }
        )
    }

    reviewTarget?.let { (m, lbl) ->
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reviewTarget = null },
            title = { Text("Review Negative Stock") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(lbl, style = MaterialTheme.typography.titleSmall)
                    Text("Confirm you reviewed this flagged sale. Record a stock correction separately if physical stock differed.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = note, onValueChange = { note = it.take(250) }, label = { Text("Review note (optional)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.markStockReviewed(m, lbl, note.trim()); reviewTarget = null },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon)
                ) { Text(s.markReviewed) }
            },
            dismissButton = { TextButton(onClick = { reviewTarget = null }) { Text(s.cancel) } }
        )
    }
}

@Composable
private fun AddStockMovementDialog(
    variety: VarietyEntity,
    label: String,
    onSave: (StockMovementType, Long, String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    val u = AppUnit.from(variety.unit)
    var type by remember { mutableStateOf(StockMovementType.PURCHASE) }
    var qtyText by remember { mutableStateOf("") }
    var isSubtract by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Stock Movement") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = type == StockMovementType.OPENING, onClick = { type = StockMovementType.OPENING; isSubtract = false }, label = { Text(s.openingStock) })
                    FilterChip(selected = type == StockMovementType.PURCHASE, onClick = { type = StockMovementType.PURCHASE; isSubtract = false }, label = { Text(s.purchaseIn) })
                    FilterChip(selected = type == StockMovementType.CORRECTION, onClick = { type = StockMovementType.CORRECTION }, label = { Text(s.correction) })
                }
                if (type == StockMovementType.CORRECTION) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !isSubtract, onClick = { isSubtract = false }, label = { Text("Add (+)") })
                        FilterChip(selected = isSubtract, onClick = { isSubtract = true }, label = { Text("Reduce (-)") })
                    }
                }
                OutlinedTextField(
                    value = qtyText, onValueChange = { qtyText = it },
                    label = { Text("Quantity (${u.code}) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = reason, onValueChange = { reason = it.take(250) },
                    label = { Text(if (type == StockMovementType.CORRECTION) "${s.reason} *" else "${s.reason} (optional)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            val raw = Formatters.qtyInputToMilli(qtyText) ?: 0L
            val delta = if (isSubtract) -kotlin.math.abs(raw) else kotlin.math.abs(raw)
            val reasonOk = type != StockMovementType.CORRECTION || reason.trim().length >= 2
            Button(
                onClick = { onSave(type, delta, reason.trim()) },
                enabled = delta != 0L && reasonOk,
                colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon)
            ) { Text(s.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } }
    )
}
