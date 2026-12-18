package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.BrandGold

@Composable
fun GuideAndLimitsScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val s = LocalStrings.current

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text(s.guideLimits, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
        }
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GuideCard(
                title = "Honest Free-Tier Limits (₹0 Firebase Spark Plan)",
                body = "Nothing is claimed to be 'unlimited'. This app syncs using Firebase Firestore (Spark free plan):\n" +
                    "• Stored data: 1 GiB total\n" +
                    "• Reads: 50,000 per day\n" +
                    "• Writes: 20,000 per day\n" +
                    "• Deletes: 20,000 per day\n" +
                    "• Network egress: 10 GiB per month\n" +
                    "• Databases: 1 (no automatic cloud backups or point-in-time recovery)\n" +
                    "• Images: Compressed inside database records (no separate cloud bucket); keep product photos modest.\n" +
                    "• Billing protection: On the Spark plan, if a daily quota is reached, cloud sync simply pauses until reset — no automatic charges occur. Offline billing keeps working on each phone."
            )
            GuideCard(
                title = "How to Set Up 3 Phones",
                body = "1. Export the APK file from AI Studio (Settings → Export / Generate APK) and copy it to all 3 Android phones.\n" +
                    "2. On each phone, allow 'Install unknown apps' once when prompted, then install Shree Sai Steels.\n" +
                    "3. Phone 1 (Owner 1): Sign in with the primary Google account and choose counter ID D1.\n" +
                    "4. On Phone 1, open More → Settings → 3 Authorized Owners, enter Owner 2 and Owner 3's Google emails, and tap Save.\n" +
                    "5. Phone 2 & Phone 3: Sign in with their authorized Google accounts and choose D2 and D3 respectively.\n" +
                    "6. Never assign the same D1/D2/D3 code to two phones — separate series prevent offline bill number collisions."
            )
            GuideCard(
                title = "How Offline Sync & Conflicts Work",
                body = "• Every bill, payment, and stock entry saves immediately to the phone's local SQLite database with a unique UUID and joins the Upload Queue.\n" +
                    "• When internet returns, the queue uploads automatically (retries never duplicate a bill because the UUID is checked first).\n" +
                    "• Stock is an append-only ledger. If two offline phones sell the last item at the same time, both sales are accepted and FLAGGED for owner review under Stock → Flagged.\n" +
                    "• Payments are never edited or deleted. Cancelling a bill records automatic reversal entries and an audit log entry."
            )
            GuideCard(
                title = "UPI Verification Rule",
                body = "Showing or scanning a QR code is NEVER proof of payment. Always confirm money arrived in your bank/UPI app or soundbox, enter the UTR/reference number, and tick the confirmation box."
            )
            GuideCard(
                title = "Weekly Backup (Separate from Sync)",
                body = "Because live sync mirrors deletes/changes and the Spark plan has no automatic backups, export a full JSON backup every 7 days (More → Backup & Restore) and store a copy in Google Drive or on another device."
            )
        }
    }
}

@Composable
private fun GuideCard(title: String, body: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
