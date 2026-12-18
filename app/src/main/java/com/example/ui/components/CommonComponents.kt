package com.example.ui.components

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
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.OutboxEntity
import com.example.domain.DeviceSlot
import com.example.domain.SyncState
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.*
import com.example.util.ImageCodec
import com.example.util.ShareHelper

@Composable
fun TopStatusStrip(
    shopName: String,
    ownerName: String,
    deviceSlot: DeviceSlot,
    syncState: SyncState,
    pendingCount: Int,
    onPendingClick: () -> Unit,
    onToggleLanguage: () -> Unit
) {
    val s = LocalStrings.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.horizontalGradient(listOf(BrandMaroonDeep, BrandMaroon, BrandMaroonBright)))
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(R.drawable.shop_logo),
                contentDescription = shopName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, BrandGoldBright, CircleShape)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = shopName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${deviceSlot.code} • $ownerName",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFFECB3),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Status + pending count chip (minimum 48.dp touch target)
            val (bg, fg, icon, label) = when (syncState) {
                SyncState.ONLINE -> Quad(BrandEmerald, Color.White, Icons.Default.CloudDone, s.online)
                SyncState.SYNCING -> Quad(BrandGoldBright, BrandGoldOn, Icons.Default.CloudSync, s.syncing)
                SyncState.OFFLINE -> Quad(Color(0xFF4A151B), Color(0xFFFFCDD2), Icons.Default.CloudOff, s.offline)
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onPendingClick)
                    .testTag("sync_status_pill"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(bg)
                        .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (pendingCount > 0) "$label • $pendingCount" else label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = fg
                    )
                }
            }

            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onToggleLanguage)
                    .testTag("top_lang_toggle"),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BrandGoldBright,
                    contentColor = BrandGoldOn
                ) {
                    Text(
                        text = if (s.isKannada) "EN" else "ಕನ್ನಡ",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(Brush.horizontalGradient(listOf(BrandGold, BrandGoldBright, BrandGold)))
        )
    }
}

private data class Quad<A, B, C, D>(val v1: A, val v2: B, val v3: C, val v4: D)

@Composable
fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = containerColor,
        contentColor = contentColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            maxLines = 1
        )
    }
}

@Composable
fun KpiCard(
    title: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Card(
        modifier = if (onClick != null) modifier.clickable(onClick = onClick) else modifier,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accent.copy(alpha = 0.14f),
                    modifier = Modifier.size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun EmptyStateCard(
    title: String,
    subtitle: String? = null,
    icon: ImageVector = Icons.Default.Inbox,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = null, tint = BrandGold, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(8.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun Base64Image(
    base64: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val bmp = remember(base64) { ImageCodec.decodeBase64(base64) }
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier
        )
    }
}

@Composable
fun OutboxQueueDialog(
    syncState: SyncState,
    outbox: List<OutboxEntity>,
    lastError: String?,
    onSyncNow: () -> Unit,
    onRetryFailed: () -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${s.syncQueue} (${outbox.size})")
                StatusPill(
                    text = syncState.name,
                    containerColor = when (syncState) {
                        SyncState.ONLINE -> BrandEmeraldContainer
                        SyncState.SYNCING -> BrandGoldContainer
                        SyncState.OFFLINE -> BrandErrorContainer
                    },
                    contentColor = when (syncState) {
                        SyncState.ONLINE -> BrandOnEmeraldContainer
                        SyncState.SYNCING -> BrandOnGoldContainer
                        SyncState.OFFLINE -> BrandOnErrorContainer
                    }
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                if (!lastError.isNullOrBlank()) {
                    Surface(color = BrandErrorContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        Text(lastError, style = MaterialTheme.typography.bodySmall, color = BrandOnErrorContainer, modifier = Modifier.padding(10.dp))
                    }
                }
                if (outbox.isEmpty()) {
                    Text(
                        text = if (s.isKannada) "ಎಲ್ಲಾ ದಾಖಲೆಗಳು ಕ್ಲೌಡ್‌ನೊಂದಿಗೆ ಸಿಂಕ್ ಆಗಿವೆ." else "All records are synced with the cloud.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BrandEmerald
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(outbox, key = { it.id }) { item ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                        Text(item.opType, style = MaterialTheme.typography.labelLarge)
                                        StatusPill(
                                            text = item.status,
                                            containerColor = if (item.status == "FAILED") BrandErrorContainer else BrandGoldContainer,
                                            contentColor = if (item.status == "FAILED") BrandOnErrorContainer else BrandOnGoldContainer
                                        )
                                    }
                                    Text(ShareHelper.formatDateTime(item.createdAtMillis), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (!item.lastError.isNullOrBlank()) {
                                        Text(item.lastError, style = MaterialTheme.typography.bodySmall, color = BrandError)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (outbox.any { it.status == "FAILED" }) {
                    TextButton(onClick = onRetryFailed) { Text(s.retryFailed) }
                }
                Button(onClick = onSyncNow, colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon)) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(s.syncNow)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.close) }
        }
    )
}
