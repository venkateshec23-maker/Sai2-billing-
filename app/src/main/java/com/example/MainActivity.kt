package com.example

import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.NetworkMonitor
import com.example.data.ShopLedgerRepository
import com.example.data.local.DevicePrefsState
import com.example.data.local.LocalPrefs
import com.example.data.local.ShopDatabase
import com.example.data.remote.ShopFirestoreClient
import com.example.domain.LedgerReconciler
import com.example.ui.AccessUiState
import com.example.ui.ShopViewModel
import com.example.ui.auth.*
import com.example.ui.components.OutboxQueueDialog
import com.example.ui.components.PostBillSuccessDialog
import com.example.ui.components.TopStatusStrip
import com.example.ui.i18n.EnglishStrings
import com.example.ui.i18n.KannadaStrings
import com.example.ui.i18n.LocalStrings
import com.example.ui.screens.*
import com.example.ui.theme.BrandMaroon
import com.example.ui.theme.ShreeSaiTheme
import com.example.util.InvoicePdfGenerator
import com.example.util.ShareHelper
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface AppRoute {
    data object Home : AppRoute
    data object NewBill : AppRoute
    data object Products : AppRoute
    data object Customers : AppRoute
    data object More : AppRoute
    data class CustomerDetail(val customerId: String) : AppRoute
    data object History : AppRoute
    data class InvoiceDetail(val invoiceId: String) : AppRoute
    data class Stock(val filter: String = "ALL") : AppRoute
    data object Reports : AppRoute
    data object AuditLog : AppRoute
    data object Backup : AppRoute
    data object Settings : AppRoute
    data object Guide : AppRoute
}

private data class NavTab(val route: AppRoute, val label: String, val icon: ImageVector, val tag: String)

class MainActivity : ComponentActivity() {
    private val lastInteractionMillis = MutableStateFlow(System.currentTimeMillis())

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        lastInteractionMillis.value = System.currentTimeMillis()
        return super.dispatchTouchEvent(ev)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContext = applicationContext
        val prefs = LocalPrefs(appContext)
        val database = ShopDatabase.getInstance(appContext)
        val network = NetworkMonitor(appContext)

        setContent {
            val prefsState by prefs.state.collectAsStateWithLifecycle(initialValue = DevicePrefsState())
            val strings = if (prefsState.isKannada) KannadaStrings else EnglishStrings
            val scope = rememberCoroutineScope()

            ShreeSaiTheme(darkTheme = prefsState.darkTheme, isKannada = prefsState.isKannada) {
                CompositionLocalProvider(LocalStrings provides strings) {
                    val user by remember { Firebase.auth.authStateFlow() }
                        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

                    val currentUser = user
                    if (currentUser == null) {
                        AuthScreen(
                            onAuthSuccess = {},
                            onToggleLanguage = { scope.launch(Dispatchers.IO) { prefs.toggleLanguage() } }
                        )
                    } else {
                        key(currentUser.uid) {
                            val vm: ShopViewModel = viewModel(
                                key = currentUser.uid,
                                factory = viewModelFactory {
                                    initializer {
                                        val dbId = appContext.getString(R.string.firestore_database_id)
                                        val firestore = FirebaseFirestore.getInstance(dbId)
                                        val remote = ShopFirestoreClient(firestore, Firebase.auth)
                                        val repo = ShopLedgerRepository(
                                            dao = database.shopDao(),
                                            prefs = prefs,
                                            remote = remote,
                                            network = network,
                                            auth = Firebase.auth,
                                            databaseId = dbId
                                        )
                                        ShopViewModel(repo, prefs, currentUser.uid)
                                    }
                                }
                            )
                            SignedInAppShell(
                                viewModel = vm,
                                lastInteractionFlow = lastInteractionMillis,
                                onResetInteraction = { lastInteractionMillis.value = System.currentTimeMillis() }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SignedInAppShell(
    viewModel: ShopViewModel,
    lastInteractionFlow: MutableStateFlow<Long>,
    onResetInteraction: () -> Unit
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val access by viewModel.accessState.collectAsStateWithLifecycle()
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val prefs by viewModel.devicePrefs.collectAsStateWithLifecycle()
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()
    val lastSyncError by viewModel.lastSyncError.collectAsStateWithLifecycle()
    val cart by viewModel.cart.collectAsStateWithLifecycle()
    val lastSavedInvoice by viewModel.lastSavedInvoice.collectAsStateWithLifecycle()

    var isLocked by remember { mutableStateOf(false) }
    var showOutbox by remember { mutableStateOf(false) }
    var openQuickCalcOnBill by remember { mutableStateOf(false) }
    var pendingPdfInvoiceId by remember { mutableStateOf<String?>(null) }

    val backStack = remember { mutableStateListOf<AppRoute>(AppRoute.Home) }
    val currentRoute = backStack.lastOrNull() ?: AppRoute.Home

    fun navigate(route: AppRoute) {
        if (route is AppRoute.Home || route is AppRoute.NewBill || route is AppRoute.Products || route is AppRoute.Customers || route is AppRoute.More) {
            backStack.clear()
            backStack.add(route)
        } else {
            backStack.add(route)
        }
    }

    fun popBack() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
        else { backStack.clear(); backStack.add(AppRoute.Home) }
    }

    val pdfSaveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val invId = pendingPdfInvoiceId
        pendingPdfInvoiceId = null
        if (uri != null && invId != null) {
            val inv = snapshot.invoices.firstOrNull { it.id == invId } ?: return@rememberLauncherForActivityResult
            val items = snapshot.invoiceItems.filter { it.invoiceId == invId }
            val pays = snapshot.payments.filter { it.invoiceId == invId }
            scope.launch(Dispatchers.IO) {
                try {
                    val file = InvoicePdfGenerator.generateInvoicePdf(context, snapshot.config, inv, items, pays)
                    context.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                    withContext(Dispatchers.Main) { viewModel.toast("PDF saved.") }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { viewModel.toast("Could not save PDF: ${e.message}") }
                }
            }
        }
    }

    fun requestDownloadPdf(invoiceId: String) {
        val inv = snapshot.invoices.firstOrNull { it.id == invoiceId } ?: return
        pendingPdfInvoiceId = invoiceId
        val safe = inv.invoiceNumber.replace("/", "_").replace(" ", "_")
        pdfSaveLauncher.launch("Bill_$safe.pdf")
    }

    // Inactivity PIN lock ticker
    LaunchedEffect(prefs.pinEnabled, prefs.inactivityMinutes) {
        if (!prefs.pinEnabled) { isLocked = false; return@LaunchedEffect }
        while (true) {
            delay(15_000L)
            val elapsed = System.currentTimeMillis() - lastInteractionFlow.value
            if (elapsed >= prefs.inactivityMinutes * 60_000L) {
                isLocked = true
            }
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.snackbar.collect { msg -> snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short) }
    }

    fun doSignOut() {
        performSignOut(
            credentialManager = credentialManager,
            scope = scope,
            onBeforeSignOut = { viewModel.prepareSignOut() }
        )
    }

    when (val acc = access) {
        is AccessUiState.Checking -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(color = BrandMaroon)
                    Text("Verifying owner account...")
                }
            }
            return
        }
        is AccessUiState.Denied -> {
            AccessDeniedScreen(
                email = acc.email,
                reason = acc.reason,
                onRetry = { viewModel.verifyAccess() },
                onSignOut = ::doSignOut
            )
            return
        }
        is AccessUiState.Ready -> Unit
    }

    if (!prefs.deviceConfigured) {
        DeviceSetupScreen(
            ownerName = viewModel.session?.displayName ?: "Owner",
            onConfirm = { slot, startSeq -> viewModel.setDeviceSlot(slot, startSeq) }
        )
        return
    }

    val tabs = listOf(
        NavTab(AppRoute.Home, s.navHome, Icons.Default.Home, "nav_home"),
        NavTab(AppRoute.NewBill, s.navNewBill, Icons.Default.AddShoppingCart, "nav_new_bill"),
        NavTab(AppRoute.Products, s.navProducts, Icons.Default.Inventory2, "nav_products"),
        NavTab(AppRoute.Customers, s.navCustomers, Icons.Default.People, "nav_customers"),
        NavTab(AppRoute.More, s.navMore, Icons.Default.Menu, "nav_more")
    )

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWide = maxWidth >= 700.dp
            Row(modifier = Modifier.fillMaxSize()) {
                if (isWide) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.height(12.dp))
                        tabs.forEach { t ->
                            val selected = currentRoute == t.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigate(t.route) },
                                icon = { Icon(t.icon, contentDescription = t.label) },
                                label = { Text(t.label, maxLines = 1) },
                                modifier = Modifier.testTag(t.tag)
                            )
                        }
                    }
                }

                Scaffold(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        TopStatusStrip(
                            shopName = snapshot.config.nameEn,
                            ownerName = viewModel.session?.displayName ?: "Owner",
                            deviceSlot = prefs.deviceSlot,
                            syncState = syncState,
                            pendingCount = snapshot.pendingCount,
                            onPendingClick = { showOutbox = true },
                            onToggleLanguage = { viewModel.toggleLanguage() }
                        )
                    },
                    bottomBar = {
                        if (!isWide) {
                            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                                tabs.forEach { t ->
                                    val selected = currentRoute == t.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigate(t.route) },
                                        icon = { Icon(t.icon, contentDescription = t.label) },
                                        label = { Text(t.label, maxLines = 1) },
                                        modifier = Modifier.testTag(t.tag)
                                    )
                                }
                            }
                        }
                    },
                    contentWindowInsets = WindowInsets(0, 0, 0, 0)
                ) { inner ->
                    Box(modifier = Modifier.fillMaxSize().padding(inner)) {
                        when (currentRoute) {
                            is AppRoute.Home -> HomeScreen(
                                snapshot = snapshot,
                                prefs = prefs,
                                onNewBill = { navigate(AppRoute.NewBill) },
                                onQuickCalc = { openQuickCalcOnBill = true; navigate(AppRoute.NewBill) },
                                onOpenCustomers = { navigate(AppRoute.Customers) },
                                onOpenHistory = { navigate(AppRoute.History) },
                                onOpenStock = { filter -> navigate(AppRoute.Stock(filter)) },
                                onOpenReports = { navigate(AppRoute.Reports) },
                                onOpenBackup = { navigate(AppRoute.Backup) },
                                onOpenInvoice = { id -> navigate(AppRoute.InvoiceDetail(id)) }
                            )
                            is AppRoute.NewBill -> NewBillScreen(
                                snapshot = snapshot,
                                cart = cart,
                                viewModel = viewModel,
                                openQuickCalcImmediately = openQuickCalcOnBill,
                                onQuickCalcConsumed = { openQuickCalcOnBill = false }
                            )
                            is AppRoute.Products -> ProductsScreen(snapshot = snapshot, viewModel = viewModel)
                            is AppRoute.Customers -> CustomersScreen(
                                snapshot = snapshot,
                                viewModel = viewModel,
                                onOpenCustomer = { id -> navigate(AppRoute.CustomerDetail(id)) }
                            )
                            is AppRoute.More -> MoreHubScreen(
                                session = viewModel.session,
                                pendingCount = snapshot.pendingCount,
                                onOpenHistory = { navigate(AppRoute.History) },
                                onOpenStock = { navigate(AppRoute.Stock("ALL")) },
                                onOpenReports = { navigate(AppRoute.Reports) },
                                onOpenAudit = { navigate(AppRoute.AuditLog) },
                                onOpenBackup = { navigate(AppRoute.Backup) },
                                onOpenSettings = { navigate(AppRoute.Settings) },
                                onOpenGuide = { navigate(AppRoute.Guide) },
                                onOpenQueue = { showOutbox = true },
                                onSignOut = ::doSignOut
                            )
                            is AppRoute.CustomerDetail -> CustomerDetailScreen(
                                customerId = currentRoute.customerId,
                                snapshot = snapshot,
                                viewModel = viewModel,
                                onOpenInvoice = { id -> navigate(AppRoute.InvoiceDetail(id)) },
                                onBack = ::popBack
                            )
                            is AppRoute.History -> BillHistoryScreen(
                                snapshot = snapshot,
                                onOpenInvoice = { id -> navigate(AppRoute.InvoiceDetail(id)) },
                                onBack = ::popBack
                            )
                            is AppRoute.InvoiceDetail -> InvoiceDetailScreen(
                                invoiceId = currentRoute.invoiceId,
                                snapshot = snapshot,
                                viewModel = viewModel,
                                onDownloadPdf = ::requestDownloadPdf,
                                onBack = ::popBack
                            )
                            is AppRoute.Stock -> StockStandaloneScreen(
                                snapshot = snapshot,
                                viewModel = viewModel,
                                initialFilter = currentRoute.filter,
                                onBack = ::popBack
                            )
                            is AppRoute.Reports -> ReportsScreen(snapshot = snapshot, onBack = ::popBack)
                            is AppRoute.AuditLog -> AuditLogScreen(snapshot = snapshot, onBack = ::popBack)
                            is AppRoute.Backup -> BackupRestoreScreen(snapshot = snapshot, prefs = prefs, viewModel = viewModel, onBack = ::popBack)
                            is AppRoute.Settings -> SettingsScreen(
                                snapshot = snapshot,
                                prefs = prefs,
                                viewModel = viewModel,
                                onLockNow = { isLocked = true },
                                onBack = ::popBack
                            )
                            is AppRoute.Guide -> GuideAndLimitsScreen(onBack = ::popBack)
                        }
                    }
                }
            }
        }

        // Post-bill success dialog
        lastSavedInvoice?.let { inv ->
            val items = snapshot.invoiceItems.filter { it.invoiceId == inv.id }
            val pays = snapshot.payments.filter { it.invoiceId == inv.id }
            val paid = LedgerReconciler.netPaidForInvoice(inv.id, snapshot.payments)
            PostBillSuccessDialog(
                invoice = inv,
                paidPaise = paid,
                onOpenWhatsApp = {
                    val msg = ShareHelper.buildBillWhatsAppMessage(snapshot.config, inv, items, pays)
                    ShareHelper.openWhatsAppChat(context, inv.customerMobile, msg)
                },
                onSharePdf = {
                    val file = InvoicePdfGenerator.generateInvoicePdf(context, snapshot.config, inv, items, pays)
                    ShareHelper.shareFile(context, file, "application/pdf", "Share ${inv.invoiceNumber}")
                },
                onDownloadPdf = { requestDownloadPdf(inv.id) },
                onNextBill = { viewModel.dismissLastSavedInvoice() }
            )
        }

        // Outbox sync queue dialog
        if (showOutbox) {
            OutboxQueueDialog(
                syncState = syncState,
                outbox = snapshot.outbox,
                lastError = lastSyncError,
                onSyncNow = { viewModel.syncNow() },
                onRetryFailed = { viewModel.retryFailedSync() },
                onDismiss = { showOutbox = false; viewModel.clearSyncError() }
            )
        }

        // PIN Lock Overlay
        if (isLocked && prefs.pinEnabled && prefs.pinHash.isNotBlank()) {
            PinLockOverlay(
                saltHex = prefs.pinSalt,
                hashHex = prefs.pinHash,
                ownerName = viewModel.session?.displayName ?: "Owner",
                onUnlocked = { isLocked = false; onResetInteraction() },
                onSignOut = ::doSignOut
            )
        }
    }
}
