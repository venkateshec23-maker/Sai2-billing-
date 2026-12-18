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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.OwnerSession
import com.example.data.ShopUiSnapshot
import com.example.domain.*
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiCard
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.*
import com.example.util.InvoicePdfGenerator
import com.example.util.ShareHelper
import java.util.Calendar

private data class MoreMenuItem(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tag: String,
    val onClick: () -> Unit
)

@Composable
fun MoreHubScreen(
    session: OwnerSession?,
    pendingCount: Int,
    onOpenHistory: () -> Unit,
    onOpenStock: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenAudit: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenQueue: () -> Unit,
    onSignOut: () -> Unit
) {
    val s = LocalStrings.current
    val menu = listOf(
        MoreMenuItem(s.billHistory, "Search bills offline, serial numbers & warranty", Icons.AutoMirrored.Filled.ReceiptLong, "more_history", onOpenHistory),
        MoreMenuItem(s.stock, "Append-only stock ledger, low & flagged alerts", Icons.Default.Inventory, "more_stock", onOpenStock),
        MoreMenuItem(s.reports, "Daily/weekly/monthly/yearly, GST & profit", Icons.Default.BarChart, "more_reports", onOpenReports),
        MoreMenuItem(s.auditLog, "Who changed prices, cancelled bills or stock", Icons.Default.FactCheck, "more_audit", onOpenAudit),
        MoreMenuItem(s.backupRestore, "Export/import full JSON (separate from sync)", Icons.Default.Backup, "more_backup", onOpenBackup),
        MoreMenuItem(s.settings, "Shop info, GST mode, UPI QR, 3 owners, PIN, language", Icons.Default.Settings, "more_settings", onOpenSettings),
        MoreMenuItem(s.guideLimits, "Free Spark limits & 3-phone install steps", Icons.Default.Info, "more_guide", onOpenGuide),
        MoreMenuItem("${s.syncQueue} ($pendingCount)", "Pending offline uploads & retry failed items", Icons.Default.CloudSync, "more_queue", onOpenQueue)
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (session != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AccountCircle, contentDescription = null, tint = BrandMaroon, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(session.displayName, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                            Text(session.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        items(menu, key = { it.tag }) { item ->
            Card(
                onClick = item.onClick,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().testTag(item.tag)
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(item.icon, contentDescription = null, tint = BrandMaroon, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = onSignOut,
                border = BorderStroke(1.dp, BrandError),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("more_sign_out_btn")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = BrandError)
                Spacer(Modifier.width(8.dp))
                Text(s.signOut, color = BrandError, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private enum class ReportPeriod { DAILY, WEEKLY, MONTHLY, YEARLY }

private data class ReportSummary(
    val totalSales: Long,
    val normalSales: Long,
    val compositionSales: Long,
    val gstTaxSales: Long,
    val cash: Long,
    val upi: Long,
    val reversals: Long,
    val creditIssued: Long,
    val discounts: Long,
    val cgst: Long,
    val sgst: Long,
    val igst: Long,
    val profit: Long,
    val costCoveredLines: Int,
    val totalLines: Int,
    val categoryTotals: List<Pair<String, Long>>,
    val itemTotals: List<Pair<String, Long>>,
    val invoiceCount: Int
)

@Composable
fun ReportsScreen(
    snapshot: ShopUiSnapshot,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val s = LocalStrings.current
    val context = LocalContext.current
    var period by remember { mutableStateOf(ReportPeriod.DAILY) }

    val startMillis = remember(period) {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        when (period) {
            ReportPeriod.DAILY -> cal.timeInMillis
            ReportPeriod.WEEKLY -> { cal.add(Calendar.DAY_OF_YEAR, -6); cal.timeInMillis }
            ReportPeriod.MONTHLY -> { cal.set(Calendar.DAY_OF_MONTH, 1); cal.timeInMillis }
            ReportPeriod.YEARLY -> { cal.set(Calendar.DAY_OF_YEAR, 1); cal.timeInMillis }
        }
    }

    val summary = remember(snapshot.invoices, snapshot.invoiceItems, snapshot.payments, startMillis) {
        val active = snapshot.invoices.filter { it.status == InvoiceStatus.ACTIVE.name && it.issuedAtMillis >= startMillis }
        val activeIds = active.map { it.id }.toSet()
        val lines = snapshot.invoiceItems.filter { it.invoiceId in activeIds }
        val pays = snapshot.payments.filter { it.paidAtMillis >= startMillis }

        val cash = pays.filter { it.method == PaymentMethod.CASH.name }.sumOf { it.amountPaise }
        val upi = pays.filter { it.method == PaymentMethod.UPI.name }.sumOf { it.amountPaise }
        val rev = pays.filter { it.method == PaymentMethod.REVERSAL.name }.sumOf { it.amountPaise }

        val totalSales = active.sumOf { it.grandTotalPaise }
        val normalSales = active.filter { it.billType == BillType.NORMAL.name }.sumOf { it.grandTotalPaise }
        val compSales = active.filter { it.billType == BillType.COMPOSITION_BOS.name }.sumOf { it.grandTotalPaise }
        val gstSales = active.filter { it.billType == BillType.GST_TAX.name }.sumOf { it.grandTotalPaise }
        val paidAgainstPeriod = snapshot.payments.filter { it.invoiceId != null && it.invoiceId in activeIds }.sumOf { it.amountPaise }
        val creditIssued = (totalSales - paidAgainstPeriod).coerceAtLeast(0L)
        val discounts = active.sumOf { it.itemDiscountPaise + it.billDiscountPaise }
        val cgst = active.filter { it.billType == BillType.GST_TAX.name }.sumOf { it.cgstPaise }
        val sgst = active.filter { it.billType == BillType.GST_TAX.name }.sumOf { it.sgstPaise }
        val igst = active.filter { it.billType == BillType.GST_TAX.name }.sumOf { it.igstPaise }

        var profit = 0L
        var covered = 0
        lines.forEach { l ->
            val p = BillingEngine.computeProfitForLine(l.qtyMilli, l.taxablePaise, l.purchaseCostPaise)
            if (p != null) { profit += p; covered++ }
        }
        val catMap = lines.groupBy { it.categoryName ?: "Uncategorized / Manual" }.mapValues { (_, v) -> v.sumOf { it.lineTotalPaise } }
            .entries.sortedByDescending { it.value }.map { it.key to it.value }
        val itemMap = lines.groupBy { if (it.varietyName.isNotBlank()) "${it.productName} (${it.varietyName})" else it.productName }
            .mapValues { (_, v) -> v.sumOf { it.lineTotalPaise } }
            .entries.sortedByDescending { it.value }.map { it.key to it.value }

        ReportSummary(totalSales, normalSales, compSales, gstSales, cash, upi, rev, creditIssued, discounts, cgst, sgst, igst, profit, covered, lines.size, catMap, itemMap, active.size)
    }

    fun exportCsv() {
        val sb = StringBuilder()
        sb.appendLine("Period,${period.name}")
        sb.appendLine("Active Bills,${summary.invoiceCount}")
        sb.appendLine("Total Sales,${Formatters.paiseToRupees(summary.totalSales, false)}")
        sb.appendLine("Normal Sales,${Formatters.paiseToRupees(summary.normalSales, false)}")
        sb.appendLine("Composition BOS Sales,${Formatters.paiseToRupees(summary.compositionSales, false)}")
        sb.appendLine("Regular GST Sales,${Formatters.paiseToRupees(summary.gstTaxSales, false)}")
        sb.appendLine("Cash Collected,${Formatters.paiseToRupees(summary.cash, false)}")
        sb.appendLine("UPI Collected,${Formatters.paiseToRupees(summary.upi, false)}")
        sb.appendLine("Reversals,${Formatters.paiseToRupees(summary.reversals, false)}")
        sb.appendLine("Credit (Udari) Issued,${Formatters.paiseToRupees(summary.creditIssued, false)}")
        sb.appendLine("Discounts,${Formatters.paiseToRupees(summary.discounts, false)}")
        sb.appendLine("CGST,${Formatters.paiseToRupees(summary.cgst, false)}")
        sb.appendLine("SGST,${Formatters.paiseToRupees(summary.sgst, false)}")
        sb.appendLine("IGST,${Formatters.paiseToRupees(summary.igst, false)}")
        sb.appendLine("Profit (where cost exists),${Formatters.paiseToRupees(summary.profit, false)}")
        sb.appendLine("Cost Coverage,${summary.costCoveredLines} of ${summary.totalLines} items")
        sb.appendLine()
        sb.appendLine("Category,Sales")
        summary.categoryTotals.forEach { (k, v) -> sb.appendLine("\"${k.replace("\"", "\"\"")}\",${Formatters.paiseToRupees(v, false)}") }
        sb.appendLine()
        sb.appendLine("Item,Sales")
        summary.itemTotals.forEach { (k, v) -> sb.appendLine("\"${k.replace("\"", "\"\"")}\",${Formatters.paiseToRupees(v, false)}") }
        val file = InvoicePdfGenerator.writeCsvFile(context, "Report_${period.name}_${System.currentTimeMillis()}.csv", sb.toString())
        ShareHelper.shareFile(context, file, "text/csv", "Export Report CSV")
    }

    fun exportPdf() {
        val lines = buildList {
            add("## Summary (${period.name} — from ${ShareHelper.formatDate(startMillis)})")
            add("Active Bills: ${summary.invoiceCount}  |  Total Sales: ${Formatters.paiseToRupees(summary.totalSales)}")
            add("Normal: ${Formatters.paiseToRupees(summary.normalSales)}  |  Composition BOS: ${Formatters.paiseToRupees(summary.compositionSales)}  |  Regular GST: ${Formatters.paiseToRupees(summary.gstTaxSales)}")
            add("Cash: ${Formatters.paiseToRupees(summary.cash)}  |  UPI: ${Formatters.paiseToRupees(summary.upi)}  |  Udari Issued: ${Formatters.paiseToRupees(summary.creditIssued)}")
            add("Discounts: ${Formatters.paiseToRupees(summary.discounts)}  |  Reversals: ${Formatters.paiseToRupees(summary.reversals)}")
            add("GST Totals — CGST: ${Formatters.paiseToRupees(summary.cgst)}  |  SGST: ${Formatters.paiseToRupees(summary.sgst)}  |  IGST: ${Formatters.paiseToRupees(summary.igst)}")
            add("Profit (cost entered on ${summary.costCoveredLines}/${summary.totalLines} lines): ${Formatters.paiseToRupees(summary.profit)}")
            add("## Category Sales")
            summary.categoryTotals.forEach { (k, v) -> add("• $k — ${Formatters.paiseToRupees(v)}") }
            add("## Item Sales")
            summary.itemTotals.take(50).forEach { (k, v) -> add("• $k — ${Formatters.paiseToRupees(v)}") }
        }
        val file = InvoicePdfGenerator.generateSimpleReportPdf(context, snapshot.config, "Sales Report (${period.name})", "Generated ${ShareHelper.formatDateTime(System.currentTimeMillis())}", lines, "Report_${period.name}")
        ShareHelper.shareFile(context, file, "application/pdf", "Export Report PDF")
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text(s.reports, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                ReportPeriod.DAILY to s.daily,
                ReportPeriod.WEEKLY to s.weekly,
                ReportPeriod.MONTHLY to s.monthly,
                ReportPeriod.YEARLY to s.yearly
            ).forEach { (p, lbl) ->
                FilterChip(selected = period == p, onClick = { period = p }, label = { Text(lbl) })
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = ::exportCsv, modifier = Modifier.weight(1f).height(48.dp)) { Text(s.exportCsv) }
            Button(onClick = ::exportPdf, colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon), modifier = Modifier.weight(1f).height(48.dp)) { Text(s.exportPdf) }
        }

        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiCard("Sales (${summary.invoiceCount})", Formatters.paiseToRupees(summary.totalSales), Icons.Default.TrendingUp, BrandMaroon, modifier = Modifier.weight(1f))
                    KpiCard("Udari Issued", Formatters.paiseToRupees(summary.creditIssued), Icons.Default.AccountBalanceWallet, BrandError, modifier = Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiCard(s.cash, Formatters.paiseToRupees(summary.cash), Icons.Default.Payments, BrandEmerald, modifier = Modifier.weight(1f))
                    KpiCard(s.upi, Formatters.paiseToRupees(summary.upi), Icons.Default.QrCode2, BrandGold, modifier = Modifier.weight(1f))
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Breakdown", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                        TotalRow("Normal Bills", Formatters.paiseToRupees(summary.normalSales))
                        TotalRow("Composition Bills of Supply", Formatters.paiseToRupees(summary.compositionSales))
                        TotalRow("Regular GST Tax Invoices", Formatters.paiseToRupees(summary.gstTaxSales))
                        TotalRow("Total Discounts", Formatters.paiseToRupees(summary.discounts))
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        TotalRow("CGST", Formatters.paiseToRupees(summary.cgst))
                        TotalRow("SGST", Formatters.paiseToRupees(summary.sgst))
                        TotalRow("IGST", Formatters.paiseToRupees(summary.igst))
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        TotalRow("Profit (${summary.costCoveredLines}/${summary.totalLines} items)", Formatters.paiseToRupees(summary.profit), bold = true)
                        Text(s.profitCostNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item { Text("Category Sales", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)) }
            if (summary.categoryTotals.isEmpty()) item { EmptyStateCard(s.noRecords) }
            else items(summary.categoryTotals, key = { "cat_${it.first}" }) { (k, v) ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(k, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Formatters.paiseToRupees(v), fontWeight = FontWeight.Bold)
                }
            }
            item { Text("Top Item Sales", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)) }
            items(summary.itemTotals.take(25), key = { "item_${it.first}" }) { (k, v) ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(k, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Formatters.paiseToRupees(v), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
