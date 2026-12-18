package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ShopUiSnapshot
import com.example.data.backup.JsonBackupCodec
import com.example.data.backup.ShopBackupSnapshot
import com.example.data.local.DevicePrefsState
import com.example.domain.AuditAction
import com.example.domain.ShopConstants
import com.example.ui.ShopViewModel
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.*
import com.example.util.InvoicePdfGenerator
import com.example.util.ShareHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AuditLogScreen(
    snapshot: ShopUiSnapshot,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val s = LocalStrings.current
    var filter by remember { mutableStateOf("ALL") }
    val filtered = remember(snapshot.auditLogs, filter) {
        snapshot.auditLogs.filter { filter == "ALL" || it.action == filter }
            .sortedByDescending { it.occurredAtMillis }
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text("${s.auditLog} (${filtered.size})", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(selected = filter == "ALL", onClick = { filter = "ALL" }, label = { Text("All") })
            AuditAction.entries.forEach { a ->
                FilterChip(selected = filter == a.name, onClick = { filter = a.name }, label = { Text(a.name.replace("_", " ")) })
            }
        }
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (filtered.isEmpty()) item { EmptyStateCard(s.noRecords) }
            items(filtered, key = { it.id }) { log ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            StatusPill(log.action.replace("_", " "), MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                            Text(log.deviceId, style = MaterialTheme.typography.labelSmall)
                        }
                        Text(log.entityLabel, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        if (!log.beforeSummary.isNullOrBlank()) Text("Before: ${log.beforeSummary}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!log.afterSummary.isNullOrBlank()) Text("After: ${log.afterSummary}", style = MaterialTheme.typography.bodySmall)
                        if (!log.reason.isNullOrBlank()) Text("Reason: ${log.reason}", style = MaterialTheme.typography.bodySmall, color = BrandMaroon)
                        Text("${log.actorName} (${log.actorEmail}) • ${ShareHelper.formatDateTime(log.occurredAtMillis)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun BackupRestoreScreen(
    snapshot: ShopUiSnapshot,
    prefs: DevicePrefsState,
    viewModel: ShopViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val s = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingRestore by remember { mutableStateOf<ShopBackupSnapshot?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    val json = viewModel.exportBackupJson()
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    withContext(Dispatchers.Main) { viewModel.toast("JSON backup saved successfully.") }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { viewModel.toast("Backup failed: ${e.message}") }
                }
            }
        }
    }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                    val decoded = JsonBackupCodec.decode(text)
                    withContext(Dispatchers.Main) {
                        decoded.onSuccess { pendingRestore = it }
                            .onFailure { viewModel.toast(it.message ?: "Invalid backup file.") }
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { viewModel.toast("Could not read file: ${e.message}") }
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text(s.backupRestore, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
        }
        Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(color = BrandWarningContainer, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(12.dp)) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = BrandWarning)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Backup is separate from live cloud sync. The free Firebase Spark tier has no automatic backups, so export a JSON file every ${ShopConstants.BACKUP_REMINDER_DAYS} days and keep a copy in Google Drive or another phone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF78350F)
                    )
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Backup Status", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Text(
                        if (prefs.lastBackupMillis > 0L) "Last backup: ${ShareHelper.formatDateTime(prefs.lastBackupMillis)}" else "No backup exported on this phone yet.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Current DB: ${snapshot.categories.size} categories, ${snapshot.varieties.size} varieties, ${snapshot.customers.size} customers, ${snapshot.invoices.size} bills, ${snapshot.payments.size} payments, ${snapshot.stockMovements.size} stock moves.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Button(
                onClick = { saveLauncher.launch("ShreeSai_Backup_${ShareHelper.formatDate(System.currentTimeMillis())}.json") },
                colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon),
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("backup_export_btn")
            ) {
                Icon(Icons.Default.Download, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Save Full JSON Backup")
            }

            OutlinedButton(
                onClick = {
                    scope.launch {
                        val json = viewModel.exportBackupJson()
                        val file = InvoicePdfGenerator.writeCsvFile(context, "ShreeSai_Backup_${System.currentTimeMillis()}.json", json)
                        ShareHelper.shareFile(context, file, "application/json", "Share JSON Backup")
                    }
                },
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Icon(Icons.Default.Share, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Share Backup (Drive / WhatsApp)")
            }

            HorizontalDivider()

            OutlinedButton(
                onClick = { openLauncher.launch(arrayOf("application/json", "*/*")) },
                border = BorderStroke(1.2.dp, BrandError),
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("backup_restore_btn")
            ) {
                Icon(Icons.Default.Restore, contentDescription = null, tint = BrandError)
                Spacer(Modifier.width(8.dp))
                Text("Restore from JSON Backup", color = BrandError)
            }
        }
    }

    pendingRestore?.let { snap ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Restore Backup?") },
            text = {
                Text(
                    "Exported: ${ShareHelper.formatDateTime(snap.exportedAtMillis)}\n" +
                        "Total records: ${snap.totalRecords}\n" +
                        "(${snap.categories.size} categories, ${snap.varieties.size} varieties, ${snap.customers.size} customers, ${snap.invoices.size} bills, ${snap.payments.size} payments, ${snap.stockMovements.size} stock entries).\n\n" +
                        "This replaces local data on this phone and uploads restored records to the shared cloud database (your current owner account remains authorized)."
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.restoreBackup(snap); pendingRestore = null },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandError)
                ) { Text("Confirm Restore") }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text(s.cancel) } }
        )
    }
}
