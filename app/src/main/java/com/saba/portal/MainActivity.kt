package com.saba.portal

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.saba.portal.domain.PortalRole
import com.saba.portal.ui.PortalViewModel
import com.saba.portal.ui.distributor.DistributorFinanceScreen
import com.saba.portal.ui.distributor.DistributorHomeScreen
import com.saba.portal.ui.distributor.DistributorShopsScreen
import com.saba.portal.ui.distributor.IncentivesTab
import com.saba.portal.ui.entry.EditionEntryScreen
import com.saba.portal.ui.grocery.GroceryAccountScreen
import com.saba.portal.ui.grocery.GroceryOrdersScreen
import com.saba.portal.ui.grocery.GroceryPosSellScreen
import com.saba.portal.ui.theme.SabaPortalTheme
import com.saba.portal.ui.tools.CardInspectorAndSettingsScreen
import com.saba.portal.update.GitHubUpdateManager
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SabaPortalTheme {
                SabaPortalRoot()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SabaPortalRoot(vm: PortalViewModel = viewModel()) {
    val activeAccount by vm.activeAccount.collectAsStateWithLifecycle()
    val savedAccounts by vm.savedAccounts.collectAsStateWithLifecycle()
    val summary by vm.distributorSummary.collectAsStateWithLifecycle()
    val custodies by vm.custodies.collectAsStateWithLifecycle()
    val custodyPlans by vm.custodyPlans.collectAsStateWithLifecycle()
    val vouchers by vm.vouchers.collectAsStateWithLifecycle()
    val shops by vm.shops.collectAsStateWithLifecycle()
    val allPrices by vm.allPrices.collectAsStateWithLifecycle()
    val movements by vm.movements.collectAsStateWithLifecycle()
    val orders by vm.orders.collectAsStateWithLifecycle()
    val remittances by vm.remittances.collectAsStateWithLifecycle()
    val expenses by vm.expenses.collectAsStateWithLifecycle()
    val incentives by vm.incentives.collectAsStateWithLifecycle()
    val outbox by vm.outbox.collectAsStateWithLifecycle()
    val routerProfiles by vm.routerProfiles.collectAsStateWithLifecycle()
    val inspectionResult by vm.inspectionResult.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val statusMessage by vm.statusMessage.collectAsStateWithLifecycle()
    val amountsHidden by vm.amountsHidden.collectAsStateWithLifecycle()
    val availableUpdate by vm.availableUpdate.collectAsStateWithLifecycle()
    val updateProgress by vm.updateProgress.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showPermissionPrompt by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    val previousCrash = remember {
        val prefs = context.getSharedPreferences(SabaPortalApp.CRASH_PREFS, android.content.Context.MODE_PRIVATE)
        val txt = prefs.getString(SabaPortalApp.KEY_LAST_CRASH, null)
        if (!txt.isNullOrBlank()) prefs.edit().remove(SabaPortalApp.KEY_LAST_CRASH).apply()
        txt
    }
    var crashTraceToShow by remember { mutableStateOf(previousCrash) }

    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearStatusMessage()
        }
    }

    var showStandaloneRouterTools by remember { mutableStateOf(false) }
    var distributorTab by remember { mutableIntStateOf(0) }
    var distributorShopsShowOrders by remember { mutableStateOf(false) }
    var distributorFinanceInitialTab by remember { mutableIntStateOf(0) }
    var groceryTab by remember { mutableIntStateOf(0) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (activeAccount != null || showStandaloneRouterTools) {
                TopAppBar(
                    title = {
                        Text(
                            when {
                                activeAccount == null -> "فحص الكروت وMikroTik"
                                activeAccount!!.role == PortalRole.DISTRIBUTOR.wire -> "نسخة الموزع · ${activeAccount!!.displayName}"
                                else -> "نسخة البقالة · ${activeAccount!!.displayName}"
                            }
                        )
                    },
                    navigationIcon = {
                        if (activeAccount == null && showStandaloneRouterTools) {
                            IconButton(onClick = { showStandaloneRouterTools = false }) {
                                Icon(Icons.Rounded.ArrowForward, contentDescription = "رجوع")
                            }
                        }
                    }
                )
            }
        },
        bottomBar = {
            val acc = activeAccount ?: return@Scaffold
            if (acc.role == PortalRole.DISTRIBUTOR.wire) {
                NavigationBar {
                    NavigationBarItem(
                        selected = distributorTab == 0,
                        onClick = { distributorTab = 0 },
                        icon = { Icon(Icons.Rounded.Dashboard, null) },
                        label = { Text("حسابي") }
                    )
                    NavigationBarItem(
                        selected = distributorTab == 1,
                        onClick = {
                            distributorShopsShowOrders = false
                            distributorTab = 1
                        },
                        icon = { Icon(Icons.Rounded.Storefront, null) },
                        label = { Text("البقالات") }
                    )
                    NavigationBarItem(
                        selected = distributorTab == 2,
                        onClick = {
                            distributorFinanceInitialTab = 0
                            distributorTab = 2
                        },
                        icon = { Icon(Icons.Rounded.AccountBalance, null) },
                        label = { Text("المالية") }
                    )
                    NavigationBarItem(
                        selected = distributorTab == 3,
                        onClick = { distributorTab = 3 },
                        icon = { Icon(Icons.Rounded.Settings, null) },
                        label = { Text("الفحص") }
                    )
                }
            } else {
                NavigationBar {
                    NavigationBarItem(
                        selected = groceryTab == 0,
                        onClick = { groceryTab = 0 },
                        icon = { Icon(Icons.Rounded.AccountBalanceWallet, null) },
                        label = { Text("حسابي") }
                    )
                    NavigationBarItem(
                        selected = groceryTab == 1,
                        onClick = { groceryTab = 1 },
                        icon = { Icon(Icons.Rounded.PointOfSale, null) },
                        label = { Text("بيع كروت") }
                    )
                    NavigationBarItem(
                        selected = groceryTab == 2,
                        onClick = { groceryTab = 2 },
                        icon = { Icon(Icons.Rounded.ShoppingBag, null) },
                        label = { Text("الطلبات") }
                    )
                    NavigationBarItem(
                        selected = groceryTab == 3,
                        onClick = { groceryTab = 3 },
                        icon = { Icon(Icons.Rounded.EmojiEvents, null) },
                        label = { Text("حوافزي") }
                    )
                    NavigationBarItem(
                        selected = groceryTab == 4,
                        onClick = { groceryTab = 4 },
                        icon = { Icon(Icons.Rounded.Settings, null) },
                        label = { Text("الفحص") }
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            val acc = activeAccount
            when {
                acc == null && showStandaloneRouterTools -> {
                    CardInspectorAndSettingsScreen(
                        activeAccount = null,
                        savedAccounts = savedAccounts,
                        routerProfiles = routerProfiles,
                        inspectionResult = inspectionResult,
                        busy = busy,
                        onInspectCard = vm::inspectCard,
                        onClearInspection = vm::clearInspectionResult,
                        onSaveRouter = vm::saveRouterProfile,
                        onDeleteRouter = vm::deleteRouterProfile,
                        onSwitchAccount = vm::activateSavedAccount,
                        onCheckUpdates = { vm.checkForUpdates(manual = true) },
                        onLogout = vm::logout
                    )
                }

                acc == null -> {
                    EditionEntryScreen(
                        savedAccounts = savedAccounts,
                        busy = busy,
                        onSelectSaved = vm::activateSavedAccount,
                        onRemoveSaved = vm::removeSavedAccount,
                        onDistributorLogin = vm::loginDistributor,
                        onDistributorPair = vm::pairDistributor,
                        onGroceryClaim = vm::claimGroceryInvite,
                        onGroceryLogin = vm::loginGrocery,
                        onOpenRouterTools = { showStandaloneRouterTools = true }
                    )
                }

                acc.role == PortalRole.DISTRIBUTOR.wire -> {
                    when (distributorTab) {
                        0 -> DistributorHomeScreen(
                            account = acc,
                            summary = summary,
                            custodies = custodies,
                            custodyPlans = custodyPlans,
                            vouchers = vouchers,
                            shops = shops,
                            pendingOrdersCount = orders.count { it.status == "pending" || it.status == "read" },
                            pendingOutboxCount = outbox.size,
                            amountsHidden = amountsHidden,
                            busy = busy,
                            onToggleAmounts = vm::toggleAmountsHidden,
                            onSyncNow = vm::syncNow,
                            onOpenCardInspector = { distributorTab = 3 },
                            onOpenOrders = {
                                distributorShopsShowOrders = true
                                distributorTab = 1
                            },
                            onOpenStatements = {
                                distributorFinanceInitialTab = 3
                                distributorTab = 2
                            },
                            onDispenseUrgent = { v -> vm.dispenseUrgentVoucher(v) }
                        )

                        1 -> DistributorShopsScreen(
                            currency = acc.currency,
                            shops = shops,
                            prices = allPrices,
                            custodyPlans = custodyPlans,
                            movements = movements,
                            orders = orders,
                            initialShowOrders = distributorShopsShowOrders,
                            onCreateShop = vm::createShop,
                            onSaveReminder = vm::saveCollectionReminder,
                            onRecordDelivery = vm::recordDelivery,
                            onRecordMovement = vm::recordShopMovement,
                            onDecideOrder = vm::decideOrder
                        )

                        2 -> DistributorFinanceScreen(
                            accountName = acc.displayName,
                            currency = acc.currency,
                            custodies = custodies,
                            remittances = remittances,
                            expenses = expenses,
                            incentives = incentives,
                            movements = movements,
                            initialTab = distributorFinanceInitialTab,
                            onRequestRemittance = vm::requestRemittance,
                            onSaveExpense = vm::saveExpense,
                            onSubmitPersonalExpense = vm::submitPersonalExpense,
                            onDeleteExpense = vm::deleteExpense
                        )

                        else -> CardInspectorAndSettingsScreen(
                            activeAccount = acc,
                            savedAccounts = savedAccounts,
                            routerProfiles = routerProfiles,
                            inspectionResult = inspectionResult,
                            busy = busy,
                            onInspectCard = vm::inspectCard,
                            onClearInspection = vm::clearInspectionResult,
                            onSaveRouter = vm::saveRouterProfile,
                            onDeleteRouter = vm::deleteRouterProfile,
                            onSwitchAccount = vm::activateSavedAccount,
                            onCheckUpdates = { vm.checkForUpdates(manual = true) },
                            onLogout = vm::logout
                        )
                    }
                }

                else -> {
                    when (groceryTab) {
                        0 -> GroceryAccountScreen(
                            account = acc,
                            shop = shops.firstOrNull(),
                            movements = movements,
                            pendingOutboxCount = outbox.size,
                            busy = busy,
                            onSyncNow = vm::syncNow
                        )

                        1 -> GroceryPosSellScreen(
                            currency = acc.currency,
                            vouchers = vouchers,
                            onSellVoucher = { v -> vm.sellGroceryVoucher(v) }
                        )

                        2 -> GroceryOrdersScreen(
                            currency = acc.currency,
                            catalogue = allPrices.filter { it.groceryId.isEmpty() },
                            orders = orders,
                            onSubmitOrder = vm::submitGroceryOrder
                        )

                        3 -> IncentivesTab(currency = acc.currency, incentives = incentives)

                        else -> CardInspectorAndSettingsScreen(
                            activeAccount = acc,
                            savedAccounts = savedAccounts,
                            routerProfiles = routerProfiles,
                            inspectionResult = inspectionResult,
                            busy = busy,
                            onInspectCard = vm::inspectCard,
                            onClearInspection = vm::clearInspectionResult,
                            onSaveRouter = vm::saveRouterProfile,
                            onDeleteRouter = vm::deleteRouterProfile,
                            onSwitchAccount = vm::activateSavedAccount,
                            onCheckUpdates = { vm.checkForUpdates(manual = true) },
                            onLogout = vm::logout
                        )
                    }
                }
            }
        }
    }

    availableUpdate?.let { release ->
        val sizeText = if (release.apkSizeBytes > 0) {
            String.format(Locale.US, " (%.1f MB)", release.apkSizeBytes / (1024.0 * 1024.0))
        } else ""
        AlertDialog(
            onDismissRequest = { vm.dismissUpdate() },
            title = { Text("تحديث جديد متاح (${release.versionName})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("يتوفر إصدار جديد: ${release.releaseName}$sizeText")
                    if (release.releaseNotes.isNotBlank()) {
                        Text(release.releaseNotes, style = MaterialTheme.typography.bodySmall)
                    }
                    updateProgress?.let { pct ->
                        Spacer(Modifier.height(6.dp))
                        Text("جاري تنزيل التحديث... $pct%", style = MaterialTheme.typography.labelMedium)
                        LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = updateProgress == null,
                    onClick = {
                        if (release.apkDownloadUrl == null) {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl)))
                        } else {
                            vm.downloadAndInstallUpdate { showPermissionPrompt = true }
                        }
                    }
                ) {
                    Text(if (release.apkDownloadUrl != null) "تحديث الآن" else "فتح صفحة الإصدار")
                }
            },
            dismissButton = {
                if (updateProgress == null) {
                    TextButton(onClick = { vm.dismissUpdate() }) { Text("لاحقاً") }
                }
            }
        )
    }

    if (showPermissionPrompt) {
        AlertDialog(
            onDismissRequest = { showPermissionPrompt = false },
            title = { Text("إذن تثبيت التطبيقات") },
            text = { Text("يرجى السماح لتطبيق بوابة هران بتثبيت التحديثات من الإعدادات ثم إعادة المحاولة.") },
            confirmButton = {
                Button(onClick = {
                    showPermissionPrompt = false
                    context.startActivity(GitHubUpdateManager.createUnknownSourcesIntent(context))
                }) { Text("فتح الإعدادات") }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionPrompt = false }) { Text("إلغاء") }
            }
        )
    }

    crashTraceToShow?.let { trace ->
        AlertDialog(
            onDismissRequest = { crashTraceToShow = null },
            title = { Text("تفاصيل الإغلاق السابق") },
            text = { Text(trace.take(1200), style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                TextButton(onClick = { crashTraceToShow = null }) { Text("إغلاق") }
            }
        )
    }
}
