package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.ShopUiSnapshot
import com.example.data.local.DevicePrefsState
import com.example.domain.DeviceSlot
import com.example.domain.GstMode
import com.example.domain.ShopConstants
import com.example.security.PinHasher
import com.example.ui.ShopViewModel
import com.example.ui.components.Base64Image
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.*
import com.example.util.ImageCodec
import com.example.util.QrGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    snapshot: ShopUiSnapshot,
    prefs: DevicePrefsState,
    viewModel: ShopViewModel,
    onLockNow: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val s = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cfg = snapshot.config
    val currentEmail = viewModel.session?.email.orEmpty()

    var nameEn by remember(cfg) { mutableStateOf(cfg.nameEn) }
    var nameKn by remember(cfg) { mutableStateOf(cfg.nameKn) }
    var addressEn by remember(cfg) { mutableStateOf(cfg.addressEn) }
    var addressKn by remember(cfg) { mutableStateOf(cfg.addressKn) }
    var phone1 by remember(cfg) { mutableStateOf(cfg.phone1) }
    var phone2 by remember(cfg) { mutableStateOf(cfg.phone2) }
    var gstin by remember(cfg) { mutableStateOf(cfg.gstin) }
    var jurisdiction by remember(cfg) { mutableStateOf(cfg.jurisdiction) }
    var gstMode by remember(cfg) { mutableStateOf(GstMode.from(cfg.gstMode)) }
    var upiId by remember(cfg) { mutableStateOf(cfg.upiId) }
    var upiPayee by remember(cfg) { mutableStateOf(cfg.upiPayeeName) }
    var upiVerified by remember(cfg) { mutableStateOf(cfg.upiVerified) }
    var shopQr by remember(cfg) { mutableStateOf(cfg.shopQrBase64) }
    var ownerQr by remember(cfg) { mutableStateOf(cfg.ownerQrBase64) }

    val initEmails = remember(cfg) { cfg.memberEmailsList() }
    val initNames = remember(cfg) { cfg.ownerNamesList() }
    var o1Email by remember(cfg) { mutableStateOf(initEmails.getOrElse(0) { ShopConstants.BOOTSTRAP_OWNER_EMAIL }) }
    var o1Name by remember(cfg) { mutableStateOf(initNames.getOrElse(0) { "Owner 1" }) }
    var o2Email by remember(cfg) { mutableStateOf(initEmails.getOrElse(1) { "" }) }
    var o2Name by remember(cfg) { mutableStateOf(initNames.getOrElse(1) { "Owner 2" }) }
    var o3Email by remember(cfg) { mutableStateOf(initEmails.getOrElse(2) { "" }) }
    var o3Name by remember(cfg) { mutableStateOf(initNames.getOrElse(2) { "Owner 3" }) }

    var startCounterText by remember { mutableStateOf("") }
    var showPinDialog by remember { mutableStateOf(false) }

    val shopQrPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            val enc = ImageCodec.encodeUriToBase64(context, uri, maxDimPx = 480, maxBase64Chars = 220_000)
            withContext(Dispatchers.Main) { if (enc != null) shopQr = enc else viewModel.toast("Image too large.") }
        }
    }
    val ownerQrPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            val enc = ImageCodec.encodeUriToBase64(context, uri, maxDimPx = 480, maxBase64Chars = 220_000)
            withContext(Dispatchers.Main) { if (enc != null) ownerQr = enc else viewModel.toast("Image too large.") }
        }
    }

    fun saveAllSettings() {
        val rawPairs = listOf(o1Email to o1Name, o2Email to o2Name, o3Email to o3Name)
            .map { (e, n) -> e.trim().lowercase() to n.trim().ifBlank { "Owner" } }
            .filter { it.first.isNotBlank() }
            .distinctBy { it.first }
            .take(ShopConstants.MAX_OWNERS)
        val emails = rawPairs.map { it.first }
        val names = rawPairs.map { it.second }
        if (emails.isEmpty() || (currentEmail.isNotBlank() && currentEmail !in emails)) {
            viewModel.toast("Keep your own Google email ($currentEmail) in the 3-owner list.")
            return
        }
        val cleanPhone1 = phone1.trim()
        if (cleanPhone1.isNotEmpty() && cleanPhone1.length < 5) {
            viewModel.toast("Phone 1 must be at least 5 digits.")
            return
        }
        val ownersChanged = emails != initEmails
        val verifiedOk = upiVerified && QrGenerator.isValidUpiId(upiId)
        viewModel.saveShopSettings(
            cfg.copy(
                nameEn = nameEn.trim().ifBlank { ShopConstants.DEFAULT_NAME_EN },
                nameKn = nameKn.trim(),
                addressEn = addressEn.trim().ifBlank { ShopConstants.DEFAULT_ADDRESS_EN },
                addressKn = addressKn.trim(),
                phone1 = phone1.trim().ifBlank { ShopConstants.DEFAULT_PHONE_1 },
                phone2 = phone2.trim(),
                gstin = gstin.trim().uppercase(),
                jurisdiction = jurisdiction.trim(),
                gstMode = gstMode.name,
                upiId = upiId.trim(),
                upiPayeeName = upiPayee.trim(),
                upiVerified = verifiedOk,
                shopQrBase64 = shopQr,
                ownerQrBase64 = ownerQr,
                memberEmailsCsv = emails.joinToString("|"),
                ownerNamesCsv = names.joinToString("|")
            ),
            ownersChanged = ownersChanged
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text(s.settings, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
        }
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionHeader("Shop Details (printed on bills & PDF)")
            OutlinedTextField(value = nameEn, onValueChange = { nameEn = it.take(150) }, label = { Text("Shop Name (English)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = nameKn, onValueChange = { nameKn = it.take(180) }, label = { Text("Shop Name (Kannada)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = addressEn, onValueChange = { addressEn = it.take(280) }, label = { Text("Address (English)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = addressKn, onValueChange = { addressKn = it.take(280) }, label = { Text("Address (Kannada)") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = phone1, onValueChange = { phone1 = it.take(20) }, label = { Text("Phone 1 *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = phone2, onValueChange = { phone2 = it.take(20) }, label = { Text("Phone 2 (opt)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.weight(1f))
            }
            OutlinedTextField(value = gstin, onValueChange = { gstin = it.uppercase().take(15) }, label = { Text("GSTIN") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = jurisdiction, onValueChange = { jurisdiction = it.take(140) }, label = { Text("Jurisdiction Footer") }, singleLine = true, modifier = Modifier.fillMaxWidth())

            SectionHeader("GST Billing Mode")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = gstMode == GstMode.COMPOSITION, onClick = { gstMode = GstMode.COMPOSITION }, label = { Text("Composition (Bill of Supply)") })
                FilterChip(selected = gstMode == GstMode.REGULAR, onClick = { gstMode = GstMode.REGULAR }, label = { Text("Regular GST (Tax Invoice)") })
            }

            SectionHeader("UPI ID & QR Images")
            OutlinedTextField(value = upiId, onValueChange = { upiId = it.take(100); if (!QrGenerator.isValidUpiId(it)) upiVerified = false }, label = { Text("Shop UPI ID (e.g. name@bank)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = upiPayee, onValueChange = { upiPayee = it.take(100) }, label = { Text("UPI Payee Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = upiVerified, onCheckedChange = { if (QrGenerator.isValidUpiId(upiId)) upiVerified = it else viewModel.toast("Enter a valid UPI ID first.") })
                Spacer(Modifier.width(8.dp))
                Text("Mark UPI ID verified (test with ₹1 first)", style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QrUploadTile("Shop UPI QR", shopQr, { shopQrPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, { shopQr = "" }, Modifier.weight(1f))
                QrUploadTile("Owner UPI QR", ownerQr, { ownerQrPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, { ownerQr = "" }, Modifier.weight(1f))
            }

            SectionHeader("3 Authorized Owners (Google Emails)")
            Text("Only these verified Google accounts can open the shop. All 3 share the OWNER role.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OwnerRow("Owner 1", o1Name, { o1Name = it }, o1Email, { o1Email = it })
            OwnerRow("Owner 2", o2Name, { o2Name = it }, o2Email, { o2Email = it })
            OwnerRow("Owner 3", o3Name, { o3Name = it }, o3Email, { o3Email = it })

            Button(
                onClick = ::saveAllSettings,
                colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon),
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("settings_save_btn")
            ) { Text("Save Shop Settings & Owners", fontWeight = FontWeight.Bold) }

            HorizontalDivider()
            SectionHeader("This Phone (Local Preferences)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DeviceSlot.entries.forEach { slot ->
                    FilterChip(selected = prefs.deviceSlot == slot, onClick = { viewModel.setDeviceSlot(slot, null) }, label = { Text(slot.code) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = startCounterText, onValueChange = { startCounterText = it.filter { c -> c.isDigit() }.take(7) }, label = { Text("Set next bill # for ${prefs.deviceSlot.code}") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = { startCounterText.toLongOrNull()?.let { viewModel.setStartingCounter(prefs.deviceSlot, it); startCounterText = "" } }, modifier = Modifier.height(48.dp)) { Text("Set") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !prefs.isKannada, onClick = { viewModel.setLanguage("EN") }, label = { Text("English") })
                FilterChip(selected = prefs.isKannada, onClick = { viewModel.setLanguage("KN") }, label = { Text("ಕನ್ನಡ") })
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Dark")
                    Switch(checked = prefs.darkTheme, onCheckedChange = { viewModel.setDarkTheme(it) })
                }
            }

            SectionHeader("PIN Lock (Salted & Hashed Locally)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { showPinDialog = true }, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (prefs.pinEnabled) "Change PIN" else "Set PIN")
                }
                if (prefs.pinEnabled) {
                    OutlinedButton(onClick = onLockNow, modifier = Modifier.height(48.dp)) { Text("Lock Now") }
                    TextButton(onClick = { viewModel.clearPin() }, modifier = Modifier.height(48.dp)) { Text("Disable", color = BrandError) }
                }
            }
            Text("Auto-lock after inactivity (minutes):", style = MaterialTheme.typography.bodySmall)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1, 2, 5, 10, 15, 30).forEach { m ->
                    FilterChip(selected = prefs.inactivityMinutes == m, onClick = { viewModel.setInactivityMinutes(m) }, label = { Text("${m}m") })
                }
            }
        }
    }

    if (showPinDialog) {
        var pin1 by remember { mutableStateOf("") }
        var pin2 by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text("Set 4–6 Digit PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = pin1, onValueChange = { pin1 = it.filter { c -> c.isDigit() }.take(6); err = null }, label = { Text("New PIN (4–6 digits)") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true)
                    OutlinedTextField(value = pin2, onValueChange = { pin2 = it.filter { c -> c.isDigit() }.take(6); err = null }, label = { Text("Confirm PIN") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true)
                    if (err != null) Text(err!!, color = BrandError, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (pin1.length !in 4..6) { err = "Enter 4 to 6 digits."; return@Button }
                    if (pin1 != pin2) { err = "PINs do not match."; return@Button }
                    val hashed = PinHasher.hashPin(pin1)
                    viewModel.savePin(hashed.saltHex, hashed.hashHex)
                    showPinDialog = false
                }, colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon)) { Text("Save PIN") }
            },
            dismissButton = { TextButton(onClick = { showPinDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun OwnerRow(label: String, name: String, onName: (String) -> Unit, email: String, onEmail: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value = name, onValueChange = { onName(it.take(60)) }, label = { Text("$label Name") }, singleLine = true, modifier = Modifier.weight(0.4f))
        OutlinedTextField(value = email, onValueChange = { onEmail(it.take(140)) }, label = { Text("$label Google Email") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), singleLine = true, modifier = Modifier.weight(0.6f))
    }
}

@Composable
private fun QrUploadTile(title: String, base64: String, onPick: () -> Unit, onClear: () -> Unit, modifier: Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            if (base64.isNotBlank()) {
                Base64Image(base64, title, Modifier.size(96.dp).clip(RoundedCornerShape(8.dp)), ContentScale.Fit)
                Row {
                    TextButton(onClick = onPick) { Text("Change") }
                    TextButton(onClick = onClear) { Text("Remove", color = BrandError) }
                }
            } else {
                Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = onPick, modifier = Modifier.height(48.dp)) { Text("Upload") }
            }
        }
    }
}
