package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ShopUiSnapshot
import com.example.data.local.*
import com.example.domain.*
import com.example.ui.ShopViewModel
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.Base64Image
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.i18n.LocalStrings
import com.example.ui.theme.*
import com.example.util.ImageCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@Composable
fun ProductsScreen(
    snapshot: ShopUiSnapshot,
    viewModel: ShopViewModel,
    initialTab: Int = 0,
    initialStockFilter: String = "ALL"
) {
    val s = LocalStrings.current
    var selectedTab by remember { mutableIntStateOf(initialTab) }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            SegmentedButton(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
                modifier = Modifier.testTag("products_tab_catalogue")
            ) { Text(if (s.isKannada) "ಪಟ್ಟಿ (Catalogue)" else "Catalogue") }
            SegmentedButton(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
                modifier = Modifier.testTag("products_tab_stock")
            ) { Text(s.stock) }
        }

        if (selectedTab == 0) {
            CatalogueBrowser(snapshot, viewModel)
        } else {
            StockLedgerContent(snapshot, viewModel, initialStockFilter)
        }
    }
}

@Composable
private fun CatalogueBrowser(snapshot: ShopUiSnapshot, viewModel: ShopViewModel) {
    val s = LocalStrings.current
    var catId by remember { mutableStateOf<String?>(null) }
    var subId by remember { mutableStateOf<String?>(null) }
    var prodId by remember { mutableStateOf<String?>(null) }

    val selectedCat = snapshot.categories.firstOrNull { it.id == catId }
    val selectedSub = snapshot.subcategories.firstOrNull { it.id == subId }
    val selectedProd = snapshot.products.firstOrNull { it.id == prodId }
    val balances = remember(snapshot.stockMovements) { LedgerReconciler.stockBalances(snapshot.stockMovements) }

    BackHandler(enabled = selectedCat != null) {
        when {
            selectedProd != null -> prodId = null
            selectedSub != null -> subId = null
            else -> catId = null
        }
    }

    var editingCat by remember { mutableStateOf<CategoryEntity?>(null) }
    var showCatDialog by remember { mutableStateOf(false) }
    var editingSub by remember { mutableStateOf<SubcategoryEntity?>(null) }
    var showSubDialog by remember { mutableStateOf(false) }
    var editingProd by remember { mutableStateOf<ProductEntity?>(null) }
    var showProdDialog by remember { mutableStateOf(false) }
    var editingVar by remember { mutableStateOf<VarietyEntity?>(null) }
    var showVarDialog by remember { mutableStateOf(false) }

    val addLabel = when {
        selectedCat == null -> s.addCategory
        selectedSub == null -> s.addSubcategory
        selectedProd == null -> s.addProduct
        else -> s.addVariety
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Breadcrumbs + Add button
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssistChip(onClick = { catId = null; subId = null; prodId = null }, label = { Text("Categories") })
                if (selectedCat != null) {
                    Text(">")
                    AssistChip(onClick = { subId = null; prodId = null }, label = { Text(selectedCat.name) })
                }
                if (selectedSub != null) {
                    Text(">")
                    AssistChip(onClick = { prodId = null }, label = { Text(selectedSub.name) })
                }
                if (selectedProd != null) {
                    Text(">")
                    AssistChip(onClick = {}, label = { Text(selectedProd.name) })
                }
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    when {
                        selectedCat == null -> { editingCat = null; showCatDialog = true }
                        selectedSub == null -> { editingSub = null; showSubDialog = true }
                        selectedProd == null -> { editingProd = null; showProdDialog = true }
                        else -> { editingVar = null; showVarDialog = true }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon),
                modifier = Modifier.height(48.dp).testTag("catalogue_add_btn")
            ) {
                Icon(Icons.Default.Add, contentDescription = addLabel)
                Spacer(Modifier.width(4.dp))
                Text("Add")
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when {
                selectedCat == null -> {
                    if (snapshot.categories.isEmpty()) item { EmptyStateCard("No categories yet", "Tap Add to create your first category (e.g. Steel Utensils, Gifts).") }
                    items(snapshot.categories, key = { it.id }) { c ->
                        val count = snapshot.subcategories.count { it.categoryId == c.id }
                        CatalogueRowCard(
                            title = c.name,
                            subtitle = listOfNotNull(c.nameKn.takeIf { it.isNotBlank() }, "$count subcategories").joinToString(" • "),
                            active = c.active,
                            onClick = { catId = c.id },
                            onEdit = { editingCat = c; showCatDialog = true },
                            onDelete = { viewModel.deleteCategory(c.id) }
                        )
                    }
                }
                selectedSub == null -> {
                    val list = snapshot.subcategories.filter { it.categoryId == selectedCat.id }
                    if (list.isEmpty()) item { EmptyStateCard("No subcategories yet", "Tap Add to create a subcategory inside ${selectedCat.name}.") }
                    items(list, key = { it.id }) { sc ->
                        val count = snapshot.products.count { it.subcategoryId == sc.id }
                        CatalogueRowCard(
                            title = sc.name,
                            subtitle = listOfNotNull(sc.nameKn.takeIf { it.isNotBlank() }, "$count products").joinToString(" • "),
                            active = sc.active,
                            onClick = { subId = sc.id },
                            onEdit = { editingSub = sc; showSubDialog = true },
                            onDelete = { viewModel.deleteSubcategory(sc.id) }
                        )
                    }
                }
                selectedProd == null -> {
                    val list = snapshot.products.filter { it.subcategoryId == selectedSub.id }
                    if (list.isEmpty()) item { EmptyStateCard("No products yet", "Tap Add to create a product inside ${selectedSub.name}.") }
                    items(list, key = { it.id }) { p ->
                        val count = snapshot.varieties.count { it.productId == p.id }
                        CatalogueRowCard(
                            title = p.name,
                            subtitle = listOfNotNull(p.brand.takeIf { it.isNotBlank() }, "$count varieties").joinToString(" • "),
                            active = p.active,
                            onClick = { prodId = p.id },
                            onEdit = { editingProd = p; showProdDialog = true },
                            onDelete = { viewModel.deleteProduct(p.id) }
                        )
                    }
                }
                else -> {
                    val list = snapshot.varieties.filter { it.productId == selectedProd.id }
                    if (list.isEmpty()) item { EmptyStateCard("No varieties yet", "Tap Add to create a variety (size, weight, gauge, unit, rates) inside ${selectedProd.name}.") }
                    items(list, key = { it.id }) { v ->
                        val u = AppUnit.from(v.unit)
                        val bal = balances[v.id] ?: 0L
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (!v.imageBase64.isNullOrBlank()) {
                                    Base64Image(v.imageBase64, v.name, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)))
                                    Spacer(Modifier.width(10.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(v.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                        if (!v.active) StatusPill("Inactive", BrandErrorContainer, BrandOnErrorContainer)
                                    }
                                    Text(
                                        "Retail ${Formatters.paiseToRupees(v.retailPaise)} / ${u.code}" +
                                            (v.gstBps?.let { " • GST ${Formatters.bpsToPercentString(it)}" } ?: ""),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    val meta = buildList {
                                        if (v.trackStock) add("Stock: ${Formatters.qtyMilliToString(bal, u)} ${u.code}")
                                        if (!v.barcode.isNullOrBlank()) add("BC: ${v.barcode}")
                                        if (v.warrantyMonths > 0) add("${v.warrantyMonths}m warranty")
                                    }.joinToString(" • ")
                                    if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { editingVar = v; showVarDialog = true }) {
                                    Icon(Icons.Default.Edit, contentDescription = s.edit)
                                }
                                IconButton(onClick = { viewModel.deleteVariety(v.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = s.delete, tint = BrandError)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCatDialog) {
        SimpleNameDialog(
            title = if (editingCat == null) s.addCategory else "Edit Category",
            initialName = editingCat?.name.orEmpty(),
            initialNameKn = editingCat?.nameKn.orEmpty(),
            initialActive = editingCat?.active ?: true,
            onSave = { n, kn, _, active -> viewModel.saveCategory(editingCat?.id, n, kn, active); showCatDialog = false },
            onDismiss = { showCatDialog = false }
        )
    }
    if (showSubDialog && selectedCat != null) {
        SimpleNameDialog(
            title = if (editingSub == null) s.addSubcategory else "Edit Subcategory",
            initialName = editingSub?.name.orEmpty(),
            initialNameKn = editingSub?.nameKn.orEmpty(),
            initialActive = editingSub?.active ?: true,
            onSave = { n, kn, _, active -> viewModel.saveSubcategory(editingSub?.id, selectedCat.id, n, kn, active); showSubDialog = false },
            onDismiss = { showSubDialog = false }
        )
    }
    if (showProdDialog && selectedCat != null && selectedSub != null) {
        SimpleNameDialog(
            title = if (editingProd == null) s.addProduct else "Edit Product",
            initialName = editingProd?.name.orEmpty(),
            initialNameKn = editingProd?.nameKn.orEmpty(),
            initialBrand = editingProd?.brand.orEmpty(),
            showBrand = true,
            initialActive = editingProd?.active ?: true,
            onSave = { n, kn, brand, active -> viewModel.saveProduct(editingProd?.id, selectedCat.id, selectedSub.id, n, kn, brand, active); showProdDialog = false },
            onDismiss = { showProdDialog = false }
        )
    }
    if (showVarDialog && selectedProd != null) {
        VarietyEditorDialog(
            existing = editingVar,
            productId = selectedProd.id,
            onSave = { v, opening -> viewModel.saveVariety(v, "${selectedProd.name} - ${v.name}", opening); showVarDialog = false },
            onDismiss = { showVarDialog = false }
        )
    }
}

@Composable
private fun CatalogueRowCard(
    title: String,
    subtitle: String,
    active: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!active) StatusPill("Inactive", BrandErrorContainer, BrandOnErrorContainer)
                }
                if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = "Edit") }
            IconButton(onClick = onDelete) { Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = BrandError) }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SimpleNameDialog(
    title: String,
    initialName: String,
    initialNameKn: String,
    initialBrand: String = "",
    showBrand: Boolean = false,
    initialActive: Boolean = true,
    onSave: (String, String, String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var nameKn by remember { mutableStateOf(initialNameKn) }
    var brand by remember { mutableStateOf(initialBrand) }
    var active by remember { mutableStateOf(initialActive) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(120) }, label = { Text("Name (English) *") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("cat_name_input"))
                OutlinedTextField(value = nameKn, onValueChange = { nameKn = it.take(160) }, label = { Text("Name (Kannada, optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (showBrand) OutlinedTextField(value = brand, onValueChange = { brand = it.take(80) }, label = { Text("Brand (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = active, onCheckedChange = { active = it })
                    Spacer(Modifier.width(8.dp))
                    Text("Active")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onSave(name.trim(), nameKn.trim(), brand.trim(), active) },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon)
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun VarietyEditorDialog(
    existing: VarietyEntity?,
    productId: String,
    onSave: (VarietyEntity, Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var nameKn by remember { mutableStateOf(existing?.nameKn.orEmpty()) }
    var unit by remember { mutableStateOf(AppUnit.from(existing?.unit)) }
    var retail by remember { mutableStateOf(existing?.let { Formatters.paiseToRupees(it.retailPaise, false) }.orEmpty()) }
    var wholesale by remember { mutableStateOf(existing?.wholesalePaise?.takeIf { it > 0L }?.let { Formatters.paiseToRupees(it, false) }.orEmpty()) }
    var regular by remember { mutableStateOf(existing?.regularPaise?.takeIf { it > 0L }?.let { Formatters.paiseToRupees(it, false) }.orEmpty()) }
    var special by remember { mutableStateOf(existing?.specialPaise?.takeIf { it > 0L }?.let { Formatters.paiseToRupees(it, false) }.orEmpty()) }
    var cost by remember { mutableStateOf(existing?.purchaseCostPaise?.let { Formatters.paiseToRupees(it, false) }.orEmpty()) }
    var barcode by remember { mutableStateOf(existing?.barcode.orEmpty()) }
    var hsn by remember { mutableStateOf(existing?.hsn.orEmpty()) }
    var gst by remember { mutableStateOf(existing?.gstBps?.let { Formatters.bpsToPercentString(it).removeSuffix("%") }.orEmpty()) }
    var warranty by remember { mutableStateOf((existing?.warrantyMonths ?: 0).toString()) }
    var lowStock by remember { mutableStateOf(existing?.lowStockMilli?.takeIf { it > 0L }?.let { Formatters.qtyMilliToString(it, unit) }.orEmpty()) }
    var openingStock by remember { mutableStateOf("") }
    var taxInclusive by remember { mutableStateOf(existing?.taxInclusive ?: false) }
    var trackStock by remember { mutableStateOf(existing?.trackStock ?: true) }
    var active by remember { mutableStateOf(existing?.active ?: true) }
    var imageBase64 by remember { mutableStateOf(existing?.imageBase64) }
    var showScanner by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val encoded = ImageCodec.encodeUriToBase64(context, uri)
                withContext(Dispatchers.Main) { if (encoded != null) imageBase64 = encoded }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Variety" else "Edit Variety") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(140) }, label = { Text("Variety / Size / Gauge *") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("var_name_input"))
                OutlinedTextField(value = nameKn, onValueChange = { nameKn = it.take(160) }, label = { Text("Kannada Name (opt)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppUnit.entries.forEach { u -> FilterChip(selected = unit == u, onClick = { unit = u }, label = { Text(u.code) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = retail, onValueChange = { retail = it }, label = { Text("Retail ₹ *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f).testTag("var_retail_input"))
                    OutlinedTextField(value = wholesale, onValueChange = { wholesale = it }, label = { Text("Wholesale ₹") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = regular, onValueChange = { regular = it }, label = { Text("Regular ₹") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = special, onValueChange = { special = it }, label = { Text("Special ₹") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = cost, onValueChange = { cost = it }, label = { Text("Purchase Cost ₹ (opt, for profit)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = barcode, onValueChange = { barcode = it.take(60) }, label = { Text("Barcode") }, singleLine = true, modifier = Modifier.weight(1f))
                    IconButton(onClick = { showScanner = true }) { Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan barcode") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = hsn, onValueChange = { hsn = it.take(15) }, label = { Text("HSN") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = gst, onValueChange = { gst = it }, label = { Text("GST % (no default)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = warranty, onValueChange = { warranty = it.filter { c -> c.isDigit() }.take(3) }, label = { Text("Warranty (months)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = lowStock, onValueChange = { lowStock = it }, label = { Text("Low Stock (${unit.code})") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                }
                if (existing == null && trackStock) {
                    OutlinedTextField(value = openingStock, onValueChange = { openingStock = it }, label = { Text("Opening Stock (${unit.code}, opt)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Row(verticalAlignment = Alignment.CenterVertically) { Switch(checked = taxInclusive, onCheckedChange = { taxInclusive = it }); Spacer(Modifier.width(8.dp)); Text("Tax Inclusive") }
                Row(verticalAlignment = Alignment.CenterVertically) { Switch(checked = trackStock, onCheckedChange = { trackStock = it }); Spacer(Modifier.width(8.dp)); Text("Track Stock") }
                Row(verticalAlignment = Alignment.CenterVertically) { Switch(checked = active, onCheckedChange = { active = it }); Spacer(Modifier.width(8.dp)); Text("Active") }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.height(48.dp)
                    ) { Text(if (imageBase64.isNullOrBlank()) "Pick Photo" else "Change Photo") }
                    if (!imageBase64.isNullOrBlank()) {
                        Base64Image(imageBase64, "Preview", Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)))
                        TextButton(onClick = { imageBase64 = null }) { Text("Remove", color = BrandError) }
                    }
                }
            }
        },
        confirmButton = {
            val retailP = Formatters.rupeesInputToPaise(retail)
            Button(
                onClick = {
                    if (name.isBlank() || retailP == null) return@Button
                    val entity = VarietyEntity(
                        id = existing?.id ?: UUID.randomUUID().toString(),
                        productId = productId,
                        name = name.trim(),
                        nameKn = nameKn.trim(),
                        unit = unit.code,
                        retailPaise = retailP.coerceAtLeast(0L),
                        wholesalePaise = (Formatters.rupeesInputToPaise(wholesale) ?: 0L).coerceAtLeast(0L),
                        regularPaise = (Formatters.rupeesInputToPaise(regular) ?: 0L).coerceAtLeast(0L),
                        specialPaise = (Formatters.rupeesInputToPaise(special) ?: 0L).coerceAtLeast(0L),
                        purchaseCostPaise = Formatters.rupeesInputToPaise(cost)?.coerceAtLeast(0L),
                        barcode = barcode.trim().ifBlank { null },
                        hsn = hsn.trim().ifBlank { null },
                        gstBps = Formatters.percentInputToBps(gst)?.coerceIn(0, 10000),
                        taxInclusive = taxInclusive,
                        imageBase64 = imageBase64,
                        warrantyMonths = (warranty.toIntOrNull() ?: 0).coerceIn(0, 600),
                        trackStock = trackStock,
                        lowStockMilli = (Formatters.qtyInputToMilli(lowStock) ?: 0L).coerceAtLeast(0L),
                        active = active,
                        createdByUid = existing?.createdByUid.orEmpty()
                    )
                    val openMilli = if (existing == null && trackStock) Formatters.qtyInputToMilli(openingStock)?.takeIf { it > 0L } else null
                    onSave(entity, openMilli)
                },
                enabled = name.isNotBlank() && retailP != null,
                colors = ButtonDefaults.buttonColors(containerColor = BrandMaroon)
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
    if (showScanner) {
        BarcodeScannerDialog(onScanned = { barcode = it.take(60); showScanner = false }, onDismiss = { showScanner = false })
    }
}
