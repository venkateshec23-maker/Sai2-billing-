package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ShopUiSnapshot
import com.example.data.local.DevicePrefsState
import com.example.domain.*
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiCard
import com.example.ui.components.StatusPill
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.*
import com.example.util.ShareHelper
import java.util.Calendar

@Composable
fun HomeScreen(
    snapshot: ShopUiSnapshot,
    prefs: DevicePrefsState,
    onNewBill: () -> Unit,
    onQuickCalc: () -> Unit,
    onOpenCustomers: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenStock: (initialFilter: String) -> Unit,
    onOpenReports: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenInvoice: (String) -> Unit
) {
    val s = LocalStrings.current
    val config = snapshot.config
    val gstMode = GstMode.from(config.gstMode)

    val todayStart = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    val metrics = remember(snapshot.invoices, snapshot.payments, snapshot.stockMovements, snapshot.varieties, todayStart) {
        val todaySales = snapshot.invoices
            .filter { it.status == InvoiceStatus.ACTIVE.name && it.issuedAtMillis >= todayStart }
            .sumOf { it.grandTotalPaise }
        val cashToday = snapshot.payments
            .filter { it.paidAtMillis >= todayStart && it.method == PaymentMethod.CASH.name }
            .sumOf { it.amountPaise }
        val upiToday = snapshot.payments
            .filter { it.paidAtMillis >= todayStart && it.method == PaymentMethod.UPI.name }
            .sumOf { it.amountPaise }
        val totalUdari = LedgerReconciler.totalShopOutstandingPaise(snapshot.invoices, snapshot.payments)
        val balances = LedgerReconciler.stockBalances(snapshot.stockMovements)
        val detectedNegIds = LedgerReconciler.detectNegativeStockSaleIds(snapshot.stockMovements)
        val flaggedCount = snapshot.stockMovements.count { !it.reviewed && (it.flaggedNegative || it.id in detectedNegIds) }
        val lowStockCount = snapshot.varieties.count { v ->
            v.active && v.trackStock && v.lowStockMilli > 0L && (balances[v.id] ?: 0L) <= v.lowStockMilli
        }
        HomeMetrics(todaySales, cashToday, upiToday, totalUdari, flaggedCount, lowStockCount)
    }

    val backupDue = remember(prefs.lastBackupMillis) {
        val now = System.currentTimeMillis()
        val weekMs = ShopConstants.BACKUP_REMINDER_DAYS * 24L * 60L * 60L * 1000L
        prefs.lastBackupMillis == 0L || (now - prefs.lastBackupMillis) > weekMs
    }

    val recentInvoices = remember(snapshot.invoices) {
        snapshot.invoices.sortedByDescending { it.issuedAtMillis }.take(5)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Branded hero card
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.5.dp, BrandGoldBright),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(BrandMaroonDeep, BrandMaroon, Color(0xFFB91D29))
                            )
                        )
                        .padding(18.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = Color.White,
                            border = BorderStroke(2.5.dp, BrandGoldBright),
                            shadowElevation = 4.dp,
                            modifier = Modifier.size(68.dp)
                        ) {
                            Image(
                                painter = painterResource(R.drawable.shop_logo),
                                contentDescription = config.nameEn,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CircleShape)
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = config.nameEn,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (config.nameKn.isNotBlank()) {
                                Text(
                                    text = config.nameKn,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = KannadaFont),
                                    color = Color(0xFFFFECB3),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPill(
                                    text = if (gstMode == GstMode.COMPOSITION) s.compositionMode else s.regularGstMode,
                                    containerColor = BrandGoldBright,
                                    contentColor = BrandGoldOn
                                )
                                StatusPill(
                                    text = prefs.deviceSlot.code,
                                    containerColor = Color.White.copy(alpha = 0.2f),
                                    contentColor = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        // Alert banners
        if (metrics.flaggedCount > 0) {
            item {
                AlertBannerCard(
                    title = "${s.negativeStockAlert} (${metrics.flaggedCount})",
                    body = if (s.isKannada) "ಆಫ್‌ಲೈನ್ ಮಾರಾಟದಿಂದ ಸ್ಟಾಕ್ ಸೊನ್ನೆಗಿಂತ ಕಡಿಮೆಯಾಗಿದೆ. ಪರಿಶೀಲಿಸಿ."
                    else "Offline sales pushed stock below zero. Sales are kept safely — please review.",
                    containerColor = BrandErrorContainer,
                    contentColor = BrandOnErrorContainer,
                    icon = Icons.Default.Warning,
                    actionLabel = s.reviewNow,
                    testTag = "home_flagged_stock_banner",
                    onClick = { onOpenStock("FLAGGED") }
                )
            }
        }

        if (metrics.lowStockCount > 0) {
            item {
                AlertBannerCard(
                    title = "${s.lowStockAlert} (${metrics.lowStockCount})",
                    body = if (s.isKannada) "ಕೆಲವು ವಸ್ತುಗಳು ಕಡಿಮೆ ಸ್ಟಾಕ್ ಮಟ್ಟದಲ್ಲಿವೆ."
                    else "Some tracked items are at or below their low-stock alert threshold.",
                    containerColor = BrandWarningContainer,
                    contentColor = Color(0xFF78350F),
                    icon = Icons.Default.Inventory2,
                    actionLabel = s.reviewNow,
                    testTag = "home_low_stock_banner",
                    onClick = { onOpenStock("LOW") }
                )
            }
        }

        if (backupDue) {
            item {
                AlertBannerCard(
                    title = s.backupReminderTitle,
                    body = s.backupReminderBody,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    icon = Icons.Default.Backup,
                    actionLabel = s.backupNow,
                    testTag = "home_backup_banner",
                    onClick = onOpenBackup
                )
            }
        }

        // 4 KPI Cards (2x2)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiCard(
                        title = s.todaysSales,
                        value = Formatters.paiseToRupees(metrics.todaySales),
                        icon = Icons.Default.TrendingUp,
                        accent = BrandMaroon,
                        modifier = Modifier.weight(1f).testTag("kpi_today_sales"),
                        onClick = onOpenReports
                    )
                    KpiCard(
                        title = s.cashCollected,
                        value = Formatters.paiseToRupees(metrics.cashToday),
                        icon = Icons.Default.Payments,
                        accent = BrandEmerald,
                        modifier = Modifier.weight(1f).testTag("kpi_cash_today"),
                        onClick = onOpenReports
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiCard(
                        title = s.upiCollected,
                        value = Formatters.paiseToRupees(metrics.upiToday),
                        icon = Icons.Default.QrCode2,
                        accent = BrandGold,
                        modifier = Modifier.weight(1f).testTag("kpi_upi_today"),
                        onClick = onOpenReports
                    )
                    KpiCard(
                        title = s.totalUdari,
                        value = Formatters.paiseToRupees(metrics.totalUdari),
                        icon = Icons.Default.AccountBalanceWallet,
                        accent = if (metrics.totalUdari > 0L) BrandError else BrandEmerald,
                        modifier = Modifier.weight(1f).testTag("kpi_total_udari"),
                        onClick = onOpenCustomers
                    )
                }
            }
        }

        // Quick Actions (6 large tiles in 2 rows x 3 cols)
        item {
            Text(
                text = s.quickActions,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    QuickActionTile(s.navNewBill, Icons.Default.AddShoppingCart, BrandMaroon, Color.White, "qa_new_bill", Modifier.weight(1f), onNewBill)
                    QuickActionTile(s.quickCalc, Icons.Default.Calculate, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer, "qa_quick_calc", Modifier.weight(1f), onQuickCalc)
                    QuickActionTile(s.collectUdari, Icons.Default.CurrencyRupee, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer, "qa_collect_udari", Modifier.weight(1f), onOpenCustomers)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    QuickActionTile(s.billHistory, Icons.AutoMirrored.Filled.ReceiptLong, MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.colorScheme.onSurface, "qa_history", Modifier.weight(1f), onOpenHistory)
                    QuickActionTile(s.stock, Icons.Default.Inventory, MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.colorScheme.onSurface, "qa_stock", Modifier.weight(1f)) { onOpenStock("ALL") }
                    QuickActionTile(s.reports, Icons.Default.BarChart, MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.colorScheme.onSurface, "qa_reports", Modifier.weight(1f), onOpenReports)
                }
            }
        }

        // Recent bills
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (s.isKannada) "ಇತ್ತೀಚಿನ ಬಿಲ್‌ಗಳು" else "Recent Bills",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground
                )
                TextButton(onClick = onOpenHistory, modifier = Modifier.testTag("home_view_all_bills")) {
                    Text(if (s.isKannada) "ಎಲ್ಲಾ ನೋಡಿ" else "View All", color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        if (recentInvoices.isEmpty()) {
            item {
                EmptyStateCard(
                    title = if (s.isKannada) "ಇನ್ನೂ ಯಾವುದೇ ಬಿಲ್ ಇಲ್ಲ" else "No bills created yet",
                    subtitle = if (s.isKannada) "ಮೊದಲ ಬಿಲ್ ರಚಿಸಲು 'ಹೊಸ ಬಿಲ್' ಒತ್ತಿ." else "Tap New Bill to create your first sale bill."
                )
            }
        } else {
            items(recentInvoices, key = { it.id }) { inv ->
                val paid = remember(snapshot.payments, inv.id) {
                    LedgerReconciler.netPaidForInvoice(inv.id, snapshot.payments)
                }
                val bal = (inv.grandTotalPaise - paid).coerceAtLeast(0L)
                Card(
                    onClick = { onOpenInvoice(inv.id) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().testTag("home_bill_${inv.invoiceNumber}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(inv.invoiceNumber, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                if (inv.status == InvoiceStatus.CANCELLED.name) {
                                    StatusPill(s.cancelled, BrandErrorContainer, BrandOnErrorContainer)
                                } else {
                                    val tag = when (BillType.from(inv.billType)) {
                                        BillType.GST_TAX -> "GST"
                                        BillType.COMPOSITION_BOS -> "BOS"
                                        BillType.NORMAL -> "Normal"
                                    }
                                    StatusPill(tag, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                                }
                            }
                            Text(inv.customerName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${ShareHelper.formatDateTime(inv.issuedAtMillis)} • ${inv.createdByName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                Formatters.paiseToRupees(inv.grandTotalPaise),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (inv.status == InvoiceStatus.ACTIVE.name && bal > 0L) {
                                Text("Due ${Formatters.paiseToRupees(bal)}", style = MaterialTheme.typography.labelSmall, color = BrandError)
                            } else if (inv.status == InvoiceStatus.ACTIVE.name) {
                                Text(s.paid, style = MaterialTheme.typography.labelSmall, color = BrandEmerald)
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class HomeMetrics(
    val todaySales: Long,
    val cashToday: Long,
    val upiToday: Long,
    val totalUdari: Long,
    val flaggedCount: Int,
    val lowStockCount: Int
)

@Composable
private fun AlertBannerCard(
    title: String,
    body: String,
    containerColor: Color,
    contentColor: Color,
    icon: ImageVector,
    actionLabel: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = contentColor)
                Text(body, style = MaterialTheme.typography.bodySmall, color = contentColor.copy(alpha = 0.9f))
            }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(actionLabel, color = contentColor, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 1.dp,
        modifier = modifier.height(84.dp).testTag(tag)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = label, tint = contentColor, modifier = Modifier.size(26.dp))
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
