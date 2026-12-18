package com.example.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.domain.DeviceSlot
import com.example.domain.Formatters
import com.example.domain.ShopConstants
import com.example.security.PinHasher
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.BrandGold
import com.example.ui.theme.BrandGoldBright
import com.example.ui.theme.BrandMaroon
import com.example.ui.theme.BrandMaroonDeep
import com.example.ui.theme.KannadaFont

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit,
    onToggleLanguage: () -> Unit
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(context, credentialManager, scope) {}
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFFFFF8E6), Color(0xFFFFFFFF), Color(0xFFFFF3D4))
                )
            )
            .safeDrawingPadding()
    ) {
        TextButton(
            onClick = onToggleLanguage,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .testTag("auth_language_toggle")
        ) {
            Text(
                text = if (s.isKannada) "English" else "ಕನ್ನಡ",
                fontWeight = FontWeight.Bold,
                color = BrandMaroon
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                modifier = Modifier.size(164.dp),
                shape = CircleShape,
                shadowElevation = 10.dp,
                border = BorderStroke(3.dp, BrandGoldBright),
                color = Color.White
            ) {
                Image(
                    painter = painterResource(R.drawable.shop_logo),
                    contentDescription = ShopConstants.DEFAULT_NAME_EN,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                )
            }

            Spacer(Modifier.height(20.dp))

            Text(
                text = ShopConstants.DEFAULT_NAME_EN,
                style = MaterialTheme.typography.headlineMedium,
                color = BrandMaroonDeep,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = ShopConstants.DEFAULT_NAME_KN,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = KannadaFont),
                color = BrandMaroon,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = ShopConstants.DEFAULT_ADDRESS_EN,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Text(
                text = "GSTIN: ${ShopConstants.DEFAULT_GSTIN}",
                style = MaterialTheme.typography.labelMedium,
                color = BrandGold,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(28.dp))

            Card(
                modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.2.dp, BrandGold.copy(alpha = 0.7f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = BrandMaroon,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (s.isKannada) "3 ಮಾಲೀಕರ ಸುರಕ್ಷಿತ ಲಾಗಿನ್" else "Authorized Owner Sign-In",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (s.isKannada) {
                            "ಈ ಅಂಗಡಿಯ 3 ಅನುಮೋದಿತ Google ಖಾತೆಗಳಿಗೆ ಮಾತ್ರ ಪ್ರವೇಶವಿದೆ. ಸಾರ್ವಜನಿಕ ಸೈನ್-ಅಪ್ ನಿಷ್ಕ್ರಿಯವಾಗಿದೆ."
                        } else {
                            "Only the 3 authorized shop owner Google accounts can access shop records. Public sign-up is disabled."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    if (errorMsg != null) {
                        Spacer(Modifier.height(12.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMsg!!,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    Button(
                        onClick = {
                            isLoading = true
                            errorMsg = null
                            onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                scope = scope,
                                onAuthSuccess = {
                                    isLoading = false
                                    onAuthSuccess()
                                },
                                onAuthCancelled = {
                                    isLoading = false
                                    errorMsg = "Sign-in was cancelled. Select your owner Google account to continue."
                                },
                                onAuthError = { msg ->
                                    isLoading = false
                                    errorMsg = msg
                                }
                            )
                        },
                        enabled = !isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("google_sign_in_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = Color.White,
                                strokeWidth = 2.5.dp
                            )
                        } else {
                            Icon(Icons.Default.Login, contentDescription = null)
                            Spacer(Modifier.width(10.dp))
                            Text(s.signInWithGoogle, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AccessDeniedScreen(
    email: String,
    reason: String,
    onRetry: () -> Unit,
    onSignOut: () -> Unit
) {
    val s = LocalStrings.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .safeDrawingPadding()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text(
            text = if (s.isKannada) "ಪ್ರವೇಶ ನಿರ್ಬಂಧಿಸಲಾಗಿದೆ" else "Access Restricted",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.error
        )
        Spacer(Modifier.height(8.dp))
        if (email.isNotBlank()) {
            Text(email, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(8.dp))
        }
        Text(reason, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onRetry, modifier = Modifier.height(48.dp).testTag("retry_access_button")) {
                Text(if (s.isKannada) "ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ" else "Check Again")
            }
            Button(
                onClick = onSignOut,
                modifier = Modifier.height(48.dp).testTag("denied_sign_out_button"),
                colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon)
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(s.signOut)
            }
        }
    }
}

@Composable
fun DeviceSetupScreen(
    ownerName: String,
    onConfirm: (DeviceSlot, Long?) -> Unit
) {
    val s = LocalStrings.current
    var selected by remember { mutableStateOf(DeviceSlot.D1) }
    var startSeqText by remember { mutableStateOf("1") }
    val fy = remember { Formatters.financialYearCode(System.currentTimeMillis()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.PhoneAndroid, contentDescription = null, tint = BrandMaroon, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(12.dp))
        Text(s.chooseDevice, style = MaterialTheme.typography.headlineSmall, color = BrandMaroonDeep, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text("${s.welcomeBack}: $ownerName", style = MaterialTheme.typography.titleSmall, color = BrandGold)
        Spacer(Modifier.height(8.dp))
        Text(s.deviceSubtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))

        Row(
            modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DeviceSlot.entries.forEach { slot ->
                val isSel = slot == selected
                Surface(
                    onClick = { selected = slot },
                    modifier = Modifier.weight(1f).height(92.dp).testTag("device_slot_${slot.code}"),
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSel) BrandMaroon else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(if (isSel) 2.dp else 1.dp, if (isSel) BrandGoldBright else MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(8.dp)
                    ) {
                        Text(slot.code, style = MaterialTheme.typography.headlineMedium, color = if (isSel) Color.White else BrandMaroon)
                        Text(
                            text = if (s.isKannada) "ಫೋನ್ ${slot.ordinal + 1}" else "Phone ${slot.ordinal + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSel) Color(0xFFFFECB3) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        OutlinedTextField(
            value = startSeqText,
            onValueChange = { startSeqText = it.filter { ch -> ch.isDigit() }.take(7) },
            label = { Text(if (s.isKannada) "ಆರಂಭಿಕ ಬಿಲ್ ಸಂಖ್ಯೆ (ಐಚ್ಛಿಕ)" else "Starting Bill Number (optional)") },
            supportingText = {
                val preview = Formatters.formatInvoiceNumber(selected, fy, startSeqText.toLongOrNull()?.coerceAtLeast(1L) ?: 1L)
                Text(if (s.isKannada) "ಮುಂದಿನ ಬಿಲ್: $preview" else "Next bill preview: $preview")
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp).testTag("starting_seq_input")
        )

        Spacer(Modifier.height(24.dp))
        Button(
            onClick = { onConfirm(selected, startSeqText.toLongOrNull()?.coerceAtLeast(1L)) },
            modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp).height(54.dp).testTag("device_confirm_button"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon)
        ) {
            Text(s.continueBtn, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
fun PinLockOverlay(
    saltHex: String,
    hashHex: String,
    ownerName: String,
    onUnlocked: () -> Unit,
    onSignOut: () -> Unit
) {
    val s = LocalStrings.current
    var entered by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFFFFFBF2)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(R.drawable.shop_logo),
                contentDescription = ShopConstants.DEFAULT_NAME_EN,
                modifier = Modifier.size(84.dp).clip(CircleShape).border(2.dp, BrandGold, CircleShape)
            )
            Spacer(Modifier.height(12.dp))
            Text(s.enterPin, style = MaterialTheme.typography.headlineSmall, color = BrandMaroonDeep)
            Text(ownerName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(20.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(6) { idx ->
                    val filled = idx < entered.length
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(if (filled) BrandMaroon else Color.Transparent)
                            .border(2.dp, if (wrong) MaterialTheme.colorScheme.error else BrandGold, CircleShape)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (wrong) s.wrongPin else " ",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
            Spacer(Modifier.height(14.dp))

            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("OK", "0", "DEL")
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.widthIn(max = 280.dp)) {
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { key ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (key == "OK") BrandMaroon else Color.White,
                                border = BorderStroke(1.dp, BrandGold),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(58.dp)
                                    .clickable {
                                        wrong = false
                                        when (key) {
                                            "DEL" -> if (entered.isNotEmpty()) entered = entered.dropLast(1)
                                            "OK" -> {
                                                if (PinHasher.verifyPin(entered, saltHex, hashHex)) onUnlocked()
                                                else { wrong = true; entered = "" }
                                            }
                                            else -> {
                                                if (entered.length < 6) {
                                                    entered += key
                                                    if (entered.length in 4..6 && PinHasher.verifyPin(entered, saltHex, hashHex)) {
                                                        onUnlocked()
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    .testTag("pin_key_$key")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (key == "DEL") {
                                        Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Delete", tint = BrandMaroon)
                                    } else {
                                        Text(
                                            text = key,
                                            style = MaterialTheme.typography.titleLarge,
                                            color = if (key == "OK") Color.White else BrandMaroonDeep
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            TextButton(onClick = onSignOut, modifier = Modifier.height(48.dp).testTag("pin_sign_out_button")) {
                Text(s.unlockWithGoogle, color = BrandMaroon)
            }
        }
    }
}
