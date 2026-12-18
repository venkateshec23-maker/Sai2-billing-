package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.local.InvoiceEntity
import com.example.data.local.ShopConfigEntity
import com.example.domain.*
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.*
import com.example.util.QrGenerator
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Large touch-friendly weight / quantity keypad for kg, g, litre, pcs, set, box.
 * Loads saved rate automatically; calculates exact integer paise total.
 */
@Composable
fun WeightKeypadDialog(
    title: String,
    unit: AppUnit,
    ratePaise: Long,
    initialQtyMilli: Long = if (unit.supportsWeightKeypad) 0L else 1000L,
    onConfirm: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    var inputStr by remember {
        mutableStateOf(
            if (initialQtyMilli <= 0L) "" else Formatters.qtyMilliToString(initialQtyMilli, unit).trimEnd('0').trimEnd('.')
        )
    }
    var gramsMode by remember { mutableStateOf(unit == AppUnit.G) }

    val qtyMilli = remember(inputStr, gramsMode, unit) {
        if (inputStr.isBlank()) 0L
        else if (unit == AppUnit.KG && gramsMode) {
            (inputStr.filter { it.isDigit() }.toLongOrNull() ?: 0L)
        } else {
            Formatters.qtyInputToMilli(inputStr) ?: 0L
        }
    }
    val totalPaise = remember(qtyMilli, ratePaise) { BillingEngine.computeGrossPaise(qtyMilli, ratePaise) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color.White,
            border = BorderStroke(1.5.dp, BrandGold),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = BrandMaroonDeep, maxLines = 2)
                Text(
                    text = "Rate: ${Formatters.paiseToRupees(ratePaise)} / ${unit.code}",
                    style = MaterialTheme.typography.labelLarge,
                    color = BrandGold
                )
                Spacer(Modifier.height(10.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceSunlitGold,
                    border = BorderStroke(1.dp, BrandGold),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), horizontalAlignment = Alignment.End) {
                        Text(
                            text = "${Formatters.qtyMilliToString(qtyMilli, unit)} ${unit.code}",
                            style = MaterialTheme.typography.headlineMedium,
                            color = BrandMaroonDeep
                        )
                        Text(
                            text = "= ${Formatters.paiseToRupees(totalPaise)}",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = BrandEmerald
                        )
                    }
                }

                if (unit == AppUnit.KG) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(
                            selected = !gramsMode,
                            onClick = { gramsMode = false; inputStr = "" },
                            label = { Text("kg (e.g. 1.350)") }
                        )
                        FilterChip(
                            selected = gramsMode,
                            onClick = { gramsMode = true; inputStr = "" },
                            label = { Text("grams (750 g = 0.750 kg)") }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("100g" to "0.1", "250g" to "0.25", "500g" to "0.5", "750g" to "0.75", "1kg" to "1", "2.5kg" to "2.5").forEach { (lbl, v) ->
                            AssistChip(
                                onClick = { gramsMode = false; inputStr = v },
                                label = { Text(lbl) }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                val rows = listOf(
                    listOf("7", "8", "9"),
                    listOf("4", "5", "6"),
                    listOf("1", "2", "3"),
                    listOf(if (gramsMode) "00" else ".", "0", "DEL")
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            row.forEach { k ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = SurfaceIvoryLow,
                                    border = BorderStroke(1.dp, GoldOutlineVariant),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .clickable {
                                            when (k) {
                                                "DEL" -> inputStr = inputStr.dropLast(1)
                                                "." -> if (!inputStr.contains(".")) inputStr += if (inputStr.isEmpty()) "0." else "."
                                                else -> if (inputStr.length < 9) inputStr += k
                                            }
                                        }
                                        .testTag("wt_key_$k")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (k == "DEL") Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Delete", tint = BrandMaroon)
                                        else Text(k, style = MaterialTheme.typography.titleMedium, color = InkDark)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).height(48.dp)) { Text(s.cancel) }
                    Button(
                        onClick = { if (qtyMilli > 0L) onConfirm(qtyMilli) },
                        enabled = qtyMilli > 0L,
                        colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("wt_confirm_button")
                    ) { Text(if (s.isKannada) "ಸೇರಿಸಿ" else "Add") }
                }
            }
        }
    }
}

@Composable
fun QuickCalculatorDialog(
    defaultTaxInclusive: Boolean,
    onAddLine: (CartLineInput) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    var name by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(AppUnit.KG) }
    var qtyText by remember { mutableStateOf("1") }
    var rateText by remember { mutableStateOf("") }
    var hsn by remember { mutableStateOf("") }
    var gstText by remember { mutableStateOf("") }
    var warrantyText by remember { mutableStateOf("0") }

    val qtyMilli = Formatters.qtyInputToMilli(qtyText) ?: 0L
    val ratePaise = Formatters.rupeesInputToPaise(rateText) ?: 0L
    val preview = BillingEngine.computeGrossPaise(qtyMilli, ratePaise)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.quickCalc, color = BrandMaroonDeep) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (s.isKannada) "ಪಟ್ಟಿಯಲ್ಲಿಲ್ಲದ ವಸ್ತುವನ್ನು ನೇರವಾಗಿ ಬಿಲ್‌ಗೆ ಸೇರಿಸಿ." else "Add an item not in the catalogue directly to this bill.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text(if (s.isKannada) "ವಸ್ತುವಿನ ಹೆಸರು" else "Item Name *") },
                    singleLine = true, modifier = Modifier.fillMaxWidth().testTag("qc_name_input")
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppUnit.entries.forEach { u ->
                        FilterChip(selected = unit == u, onClick = { unit = u }, label = { Text(u.code) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qtyText, onValueChange = { qtyText = it },
                        label = { Text("Qty / Wt (${unit.code})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true, modifier = Modifier.weight(1f).testTag("qc_qty_input")
                    )
                    OutlinedTextField(
                        value = rateText, onValueChange = { rateText = it },
                        label = { Text("Rate (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true, modifier = Modifier.weight(1f).testTag("qc_rate_input")
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hsn, onValueChange = { hsn = it.take(12) },
                        label = { Text("HSN (opt)") }, singleLine = true, modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = gstText, onValueChange = { gstText = it },
                        label = { Text("GST % (opt)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true, modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = warrantyText, onValueChange = { warrantyText = it.filter { c -> c.isDigit() }.take(3) },
                    label = { Text("Warranty (months)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Surface(color = SurfaceSunlitGold, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Amount: ${Formatters.paiseToRupees(preview)}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = BrandMaroonDeep,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = name.trim().ifBlank { "Manual Item" }
                    onAddLine(
                        CartLineInput(
                            lineId = UUID.randomUUID().toString(),
                            productName = cleanName,
                            unit = unit,
                            qtyMilli = qtyMilli,
                            ratePaise = ratePaise,
                            hsn = hsn.trim().ifBlank { null },
                            gstBps = Formatters.percentInputToBps(gstText),
                            taxInclusive = defaultTaxInclusive,
                            warrantyMonths = warrantyText.toIntOrNull() ?: 0
                        )
                    )
                    onDismiss()
                },
                enabled = qtyMilli > 0L && ratePaise >= 0L,
                colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon),
                modifier = Modifier.testTag("qc_add_button")
            ) { Text(if (s.isKannada) "ಬಿಲ್‌ಗೆ ಸೇರಿಸಿ" else "Add to Bill") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } }
    )
}

/**
 * CameraX + ML Kit on-device barcode scanner with runtime CAMERA permission and manual fallback.
 */
@OptIn(ExperimentalGetImage::class)
@Composable
fun BarcodeScannerDialog(
    onScanned: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val s = LocalStrings.current
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var manualCode by remember { mutableStateOf("") }
    var alreadyHandled by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }
    LaunchedEffect(Unit) {
        if (!hasPermission) launcher.launch(Manifest.permission.CAMERA)
    }

    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember { BarcodeScanning.getClient() }
    DisposableEffect(Unit) {
        onDispose {
            try { scanner.close() } catch (_: Exception) {}
            executor.shutdown()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp), color = Color.White, border = BorderStroke(1.5.dp, BrandGold)) {
            Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (s.isKannada) "ಬಾರ್‌ಕೋಡ್ ಸ್ಕ್ಯಾನ್ ಮಾಡಿ" else "Scan Barcode", style = MaterialTheme.typography.titleMedium, color = BrandMaroonDeep)
                Spacer(Modifier.height(10.dp))
                if (hasPermission) {
                    Box(modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black)) {
                        AndroidView(
                            factory = { ctx ->
                                val previewView = PreviewView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                                }
                                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                                providerFuture.addListener({
                                    try {
                                        val provider = providerFuture.get()
                                        val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                                        val analysis = ImageAnalysis.Builder()
                                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                            .build()
                                        analysis.setAnalyzer(executor) { imageProxy ->
                                            val mediaImg = imageProxy.image
                                            if (mediaImg != null && !alreadyHandled) {
                                                val img = InputImage.fromMediaImage(mediaImg, imageProxy.imageInfo.rotationDegrees)
                                                scanner.process(img)
                                                    .addOnSuccessListener { codes ->
                                                        val raw = codes.firstOrNull()?.rawValue?.trim()
                                                        if (!raw.isNullOrBlank() && !alreadyHandled) {
                                                            alreadyHandled = true
                                                            previewView.post { onScanned(raw) }
                                                        }
                                                    }
                                                    .addOnCompleteListener { imageProxy.close() }
                                            } else {
                                                imageProxy.close()
                                            }
                                        }
                                        provider.unbindAll()
                                        provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                                    } catch (_: Exception) {}
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    Surface(color = SurfaceSunlitGold, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                        Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Camera permission is needed to scan barcodes. You can also type or scan with a Bluetooth scanner below.", textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) { Text("Grant Camera Permission") }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = manualCode,
                    onValueChange = { manualCode = it },
                    label = { Text("Or enter barcode / Bluetooth scan") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("manual_barcode_input")
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).height(48.dp)) { Text(s.cancel) }
                    Button(
                        onClick = { if (manualCode.isNotBlank()) onScanned(manualCode.trim()) },
                        enabled = manualCode.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) { Text("Use Code") }
                }
            }
        }
    }
}

/**
 * UPI payment modal enforcing strict human verification:
 * Showing/scanning a QR never proves payment — owner must enter UTR/ref & tick confirmation.
 */
@Composable
fun UpiPaymentDialog(
    config: ShopConfigEntity,
    suggestedAmountPaise: Long,
    referenceNote: String,
    allowEditAmount: Boolean = true,
    onConfirm: (amountPaise: Long, upiRef: String, qrSource: String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    var amountText by remember { mutableStateOf(Formatters.paiseToRupees(suggestedAmountPaise.coerceAtLeast(0L), false)) }
    var tab by remember { mutableIntStateOf(0) } // 0 = Shop QR, 1 = Owner QR, 2 = Dynamic QR
    var upiRef by remember { mutableStateOf("") }
    var confirmed by remember { mutableStateOf(false) }

    val amountPaise = Formatters.rupeesInputToPaise(amountText) ?: 0L
    val qrSource = when (tab) { 0 -> "SHOP_QR"; 1 -> "OWNER_QR"; else -> "DYNAMIC_QR" }
    val dynamicBmp = remember(config.upiId, config.upiVerified, amountPaise, referenceNote, tab) {
        if (tab == 2 && config.upiVerified && QrGenerator.isValidUpiId(config.upiId) && amountPaise > 0L) {
            QrGenerator.generateQrBitmap(
                QrGenerator.buildUpiUri(config.upiId, config.upiPayeeName.ifBlank { config.nameEn }, amountPaise, referenceNote)
            )
        } else null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.QrCode2, contentDescription = null, tint = BrandMaroon)
                Text(if (s.isKannada) "UPI ಪಾವತಿ ದೃಢೀಕರಣ" else "UPI Payment & Verify")
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(color = BrandWarningContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = BrandWarning, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.upiQrWarning, style = MaterialTheme.typography.bodySmall, color = Color(0xFF78350F))
                    }
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { if (allowEditAmount) amountText = it },
                    enabled = allowEditAmount,
                    label = { Text("UPI Amount (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("upi_amount_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(s.shopQr, s.ownerQr, s.dynamicQr).forEachIndexed { idx, lbl ->
                        FilterChip(selected = tab == idx, onClick = { tab = idx }, label = { Text(lbl, maxLines = 1) }, modifier = Modifier.weight(1f))
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceIvoryLow)
                        .clickable(enabled = false) {},
                    contentAlignment = Alignment.Center
                ) {
                    when (tab) {
                        0 -> if (config.shopQrBase64.isNotBlank()) {
                            Base64Image(config.shopQrBase64, "Shop UPI QR", Modifier.size(176.dp), ContentScale.Fit)
                        } else Text("Upload Shop UPI QR in Settings.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
                        1 -> if (config.ownerQrBase64.isNotBlank()) {
                            Base64Image(config.ownerQrBase64, "Owner UPI QR", Modifier.size(176.dp), ContentScale.Fit)
                        } else Text("Upload Owner UPI QR in Settings.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
                        else -> if (dynamicBmp != null) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Image(dynamicBmp.asImageBitmap(), contentDescription = "Dynamic UPI QR", modifier = Modifier.size(152.dp))
                                Text("${config.upiId} • ${Formatters.paiseToRupees(amountPaise)}", style = MaterialTheme.typography.labelSmall, color = BrandMaroonDeep)
                            }
                        } else Text("Save and verify your Shop UPI ID in Settings to generate dynamic amount QR codes.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
                    }
                }
                OutlinedTextField(
                    value = upiRef,
                    onValueChange = { upiRef = it.take(60) },
                    label = { Text("${s.upiRefHint} *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("upi_ref_input")
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (confirmed) BrandEmeraldContainer else SurfaceIvoryLow)
                        .clickable { confirmed = !confirmed }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("upi_confirm_checkbox")
                ) {
                    Checkbox(checked = confirmed, onCheckedChange = { confirmed = it })
                    Text(s.confirmUpiReceived, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(amountPaise, upiRef.trim(), qrSource) },
                enabled = amountPaise > 0L && confirmed && upiRef.trim().length >= 3,
                colors = ButtonDefaults.buttonColors(containerColor = BrandEmerald),
                modifier = Modifier.testTag("upi_confirm_save_button")
            ) { Text(if (s.isKannada) "UPI ದೃಢೀಕರಿಸಿ" else "Confirm UPI Paid") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } }
    )
}

@Composable
fun PostBillSuccessDialog(
    invoice: InvoiceEntity,
    paidPaise: Long,
    onOpenWhatsApp: () -> Unit,
    onSharePdf: () -> Unit,
    onDownloadPdf: () -> Unit,
    onNextBill: () -> Unit
) {
    val s = LocalStrings.current
    val balance = (invoice.grandTotalPaise - paidPaise).coerceAtLeast(0L)
    val hasPhone = Formatters.sanitizeMobileDigits(invoice.customerMobile).length >= 10
    AlertDialog(
        onDismissRequest = onNextBill,
        icon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = BrandEmerald, modifier = Modifier.size(44.dp)) },
        title = { Text("${invoice.invoiceNumber} Saved!", color = BrandMaroonDeep) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(invoice.customerName, style = MaterialTheme.typography.titleMedium)
                Text(Formatters.paiseToRupees(invoice.grandTotalPaise), style = MaterialTheme.typography.headlineMedium, color = BrandMaroon)
                Text(
                    "${s.paid}: ${Formatters.paiseToRupees(paidPaise)}" + if (balance > 0L) " • ${s.balanceDue}: ${Formatters.paiseToRupees(balance)}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (balance > 0L) BrandError else BrandEmerald
                )
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = onOpenWhatsApp,
                    enabled = hasPhone,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandEmerald),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("post_bill_whatsapp")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (hasPhone) s.openWhatsApp else "No Mobile — Download / Share PDF")
                }
                Button(
                    onClick = onSharePdf,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("post_bill_share_pdf")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(s.sharePdf)
                }
                OutlinedButton(
                    onClick = onDownloadPdf,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("post_bill_download_pdf")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(s.savePdf)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onNextBill, modifier = Modifier.testTag("post_bill_next")) {
                Text(s.nextBill, fontWeight = FontWeight.Bold, color = BrandMaroon)
            }
        }
    )
}
