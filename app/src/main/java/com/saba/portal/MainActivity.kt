package com.saba.portal

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.saba.portal.data.local.*
import com.saba.portal.databinding.ActivityMainBinding
import com.saba.portal.domain.MoneyFormat
import com.saba.portal.domain.PortalRole
import com.saba.portal.export.PdfStatementExporter
import com.saba.portal.ui.PortalDialogs
import com.saba.portal.ui.PortalListAdapter
import com.saba.portal.ui.PortalRowUi
import com.saba.portal.ui.PortalViewModel
import com.saba.portal.update.GitHubReleaseInfo
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var vm: PortalViewModel

    private val savedAccountsAdapter = PortalListAdapter()
    private val custodyPlansAdapter = PortalListAdapter()
    private val custodiesAdapter = PortalListAdapter()
    private val shopsSectionAdapter = PortalListAdapter()
    private val financeSectionAdapter = PortalListAdapter()
    private val groceryPricesAdapter = PortalListAdapter()
    private val groceryOrdersAdapter = PortalListAdapter()
    private val groceryMovementsAdapter = PortalListAdapter()
    private val routersAdapter = PortalListAdapter()
    private val outboxAdapter = PortalListAdapter()

    private var standaloneTools = false
    private var distBottomTab = R.id.nav_dist_home
    private var distShopsSubTab = 0 // 0=shops, 1=orders, 2=movements
    private var distFinanceSubTab = 0 // 0=remittances, 1=expenses, 2=incentives
    private var groceryBottomTab = R.id.nav_grocery_sell
    private var loadedRoleMenu: String? = null
    private var updateDialog: AlertDialog? = null

    private val installPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            vm.downloadAndInstallUpdate {
                Toast.makeText(this, "فعّل إذن تثبيت التطبيقات أولاً", Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        vm = ViewModelProvider(this)[PortalViewModel::class.java]

        setupToolbar()
        setupRecyclerViews()
        setupListeners()
        checkPreviousCrashTrace()
        observeViewModel()
    }

    private fun setupToolbar() {
        binding.mainToolbar.inflateMenu(R.menu.menu_toolbar)
        binding.mainToolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_toggle_amounts -> {
                    vm.toggleAmountsHidden()
                    true
                }
                R.id.action_sync_now -> {
                    vm.syncNow()
                    true
                }
                else -> false
            }
        }
        binding.mainToolbar.setNavigationOnClickListener {
            if (standaloneTools) {
                standaloneTools = false
                renderCurrentScreen()
            }
        }
    }

    private fun setupRecyclerViews() {
        binding.viewEntry.rvSavedAccounts.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = savedAccountsAdapter
        }
        binding.viewDistHome.rvCustodyPlans.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = custodyPlansAdapter
        }
        binding.viewDistHome.rvCustodies.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = custodiesAdapter
        }
        binding.viewDistShops.rvShopsSection.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = shopsSectionAdapter
        }
        binding.viewDistFinance.rvFinanceSection.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = financeSectionAdapter
        }
        binding.viewGrocery.rvGroceryPrices.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = groceryPricesAdapter
        }
        binding.viewGrocery.rvGroceryOrders.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = groceryOrdersAdapter
        }
        binding.viewGrocery.rvGroceryMovements.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = groceryMovementsAdapter
        }
        binding.viewTools.rvRouters.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = routersAdapter
        }
        binding.viewTools.rvOutbox.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = outboxAdapter
        }
    }

    private fun setupListeners() {
        val entry = binding.viewEntry
        entry.btnModeDistributor.setOnClickListener {
            entry.cardDistributorAuth.visibility = View.VISIBLE
            entry.cardGroceryAuth.visibility = View.GONE
        }
        entry.btnModeGrocery.setOnClickListener {
            entry.cardDistributorAuth.visibility = View.GONE
            entry.cardGroceryAuth.visibility = View.VISIBLE
        }
        entry.btnOpenStandaloneTools.setOnClickListener {
            standaloneTools = true
            renderCurrentScreen()
        }
        entry.btnDistLogin.setOnClickListener {
            vm.loginDistributor(
                entry.etDistEndpoint.text.toString().trim(),
                entry.etDistCode.text.toString().trim(),
                entry.etDistPassword.text.toString()
            )
        }
        entry.btnDistPasteClipboard.setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
            if (clip.isNotBlank()) {
                entry.etDistBundleJson.setText(clip)
            } else {
                Toast.makeText(this, "الحافظة فارغة", Toast.LENGTH_SHORT).show()
            }
        }
        entry.btnDistPair.setOnClickListener {
            vm.pairDistributor(entry.etDistBundleJson.text.toString().trim())
        }
        entry.btnGroceryLogin.setOnClickListener {
            vm.loginGrocery(
                entry.etGroceryEndpoint.text.toString().trim(),
                entry.etGroceryCode.text.toString().trim(),
                entry.etGroceryPassword.text.toString()
            )
        }
        entry.btnGroceryInvite.setOnClickListener {
            vm.claimGroceryInvite(
                entry.etGroceryEndpoint.text.toString().trim(),
                entry.etGroceryCode.text.toString().trim(),
                entry.etGroceryPassword.text.toString()
            )
        }

        // Distributor Quick Actions
        binding.viewDistHome.btnQuickDeliver.setOnClickListener {
            PortalDialogs.showDeliverToShopDialog(
                this,
                vm,
                vm.shops.value,
                vm.custodyPlans.value,
                vm.allPrices.value
            )
        }
        binding.viewDistHome.btnQuickReturn.setOnClickListener {
            PortalDialogs.showShopMovementDialog(this, vm, vm.shops.value, defaultKind = "return")
        }
        binding.viewDistHome.btnQuickRemit.setOnClickListener {
            PortalDialogs.showRemittanceDialog(this, vm)
        }
        binding.viewDistHome.btnQuickUrgent.setOnClickListener {
            PortalDialogs.showUrgentDispenseDialog(this, vm, vm.vouchers.value)
        }

        // Distributor Shops
        binding.viewDistShops.btnTabShops.setOnClickListener {
            distShopsSubTab = 0
            renderDistributorShops()
        }
        binding.viewDistShops.btnTabOrders.setOnClickListener {
            distShopsSubTab = 1
            renderDistributorShops()
        }
        binding.viewDistShops.btnTabMovements.setOnClickListener {
            distShopsSubTab = 2
            renderDistributorShops()
        }
        binding.viewDistShops.btnAddShop.setOnClickListener {
            PortalDialogs.showAddShopDialog(this, vm)
        }
        binding.viewDistShops.etShopSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                renderDistributorShops()
            }
        })

        // Distributor Finance
        binding.viewDistFinance.btnTabRemittances.setOnClickListener {
            distFinanceSubTab = 0
            renderDistributorFinance()
        }
        binding.viewDistFinance.btnTabExpenses.setOnClickListener {
            distFinanceSubTab = 1
            renderDistributorFinance()
        }
        binding.viewDistFinance.btnTabIncentives.setOnClickListener {
            distFinanceSubTab = 2
            renderDistributorFinance()
        }
        binding.viewDistFinance.btnAddRemittance.setOnClickListener {
            PortalDialogs.showRemittanceDialog(this, vm)
        }
        binding.viewDistFinance.btnAddExpense.setOnClickListener {
            PortalDialogs.showExpenseDialog(this, vm)
        }

        // Grocery Actions
        binding.viewGrocery.btnGrocerySellDirect.setOnClickListener {
            val plan = binding.viewGrocery.etGroceryPlanName.text.toString().trim()
            val sys = binding.viewGrocery.etGrocerySystem.text.toString().trim().ifBlank { "usermanager" }
            val match = vm.vouchers.value.firstOrNull {
                it.status == "available" &&
                    (plan.isBlank() || it.planName.equals(plan, ignoreCase = true)) &&
                    (it.system.equals(sys, ignoreCase = true))
            } ?: vm.vouchers.value.firstOrNull { it.status == "available" }
            if (match == null) {
                Toast.makeText(this, "لا توجد كروت متاحة حالياً، استخدم الطلب الفوري أو اطلب دفعة", Toast.LENGTH_LONG).show()
            } else {
                vm.sellGroceryVoucher(match) {
                    PortalDialogs.showVoucherCodeDialog(this, match)
                }
            }
        }
        binding.viewGrocery.btnGrocerySellUrgent.setOnClickListener {
            PortalDialogs.showUrgentDispenseDialog(this, vm, vm.vouchers.value)
        }
        binding.viewGrocery.btnGroceryCreateOrder.setOnClickListener {
            PortalDialogs.showGroceryOrderDialog(this, vm, vm.allPrices.value)
        }
        binding.viewGrocery.btnGroceryExportPdf.setOnClickListener { exportAccountPdf() }

        // Tools & Settings
        binding.viewTools.tvAppVersionInfo.text = "الإصدار الحالي: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
        binding.viewTools.btnInspectCloud.setOnClickListener {
            val q = binding.viewTools.etInspectUsername.text.toString().trim()
            if (q.isNotBlank()) vm.inspectCard(q)
        }
        binding.viewTools.btnInspectRouter.setOnClickListener {
            val q = binding.viewTools.etInspectUsername.text.toString().trim()
            if (q.isNotBlank()) vm.inspectCard(q)
        }
        binding.viewTools.btnAddRouter.setOnClickListener { PortalDialogs.showAddRouterDialog(this, vm) }
        binding.viewTools.btnFlushOutbox.setOnClickListener { vm.syncNow() }
        binding.viewTools.btnCheckUpdates.setOnClickListener { vm.checkForUpdates(manual = true) }
        binding.viewTools.btnSwitchAccount.setOnClickListener {
            standaloneTools = false
            vm.logout()
        }
        binding.viewTools.btnExportPdfTools.setOnClickListener { exportAccountPdf() }

        binding.bottomNav.setOnItemSelectedListener { item ->
            val role = vm.activeAccount.value?.role
            if (role == PortalRole.DISTRIBUTOR.wire) {
                distBottomTab = item.itemId
            } else if (role == PortalRole.GROCERY.wire) {
                groceryBottomTab = item.itemId
            }
            renderCurrentScreen()
            true
        }
    }

    private fun checkPreviousCrashTrace() {
        val prefs = getSharedPreferences(SabaPortalApp.CRASH_PREFS, Context.MODE_PRIVATE)
        val txt = prefs.getString(SabaPortalApp.KEY_LAST_CRASH, null)
        if (!txt.isNullOrBlank()) {
            prefs.edit().remove(SabaPortalApp.KEY_LAST_CRASH).apply()
            MaterialAlertDialogBuilder(this)
                .setTitle("تقرير الخطأ السابق")
                .setMessage(txt)
                .setPositiveButton("حسناً", null)
                .show()
        }
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { vm.busy.collect { binding.globalProgress.visibility = if (it) View.VISIBLE else View.GONE } }
                launch {
                    vm.statusMessage.collect { msg ->
                        if (!msg.isNullOrBlank()) {
                            Snackbar.make(binding.rootCoordinator, msg, Snackbar.LENGTH_LONG).show()
                            vm.clearStatusMessage()
                        }
                    }
                }
                launch { vm.savedAccounts.collect { renderEntryAccounts(it) } }
                launch { vm.activeAccount.collect { renderCurrentScreen() } }
                launch { vm.amountsHidden.collect { renderCurrentScreen() } }
                launch { vm.distributorSummary.collect { renderDistributorHome() } }
                launch { vm.custodyPlans.collect { renderDistributorHome() } }
                launch { vm.custodies.collect { renderDistributorHome() } }
                launch { vm.shops.collect { renderDistributorShops() } }
                launch { vm.orders.collect { renderDistributorShops(); renderGroceryScreen() } }
                launch { vm.movements.collect { renderDistributorShops(); renderGroceryScreen() } }
                launch { vm.remittances.collect { renderDistributorFinance() } }
                launch { vm.expenses.collect { renderDistributorFinance() } }
                launch { vm.incentives.collect { renderDistributorFinance() } }
                launch { vm.allPrices.collect { renderGroceryScreen() } }
                launch { vm.vouchers.collect { renderGroceryScreen() } }
                launch { vm.routerProfiles.collect { renderToolsScreen() } }
                launch {
                    vm.outbox.collect { list ->
                        binding.tvSyncBanner.visibility = if (list.isNotEmpty()) View.VISIBLE else View.GONE
                        if (list.isNotEmpty()) {
                            binding.tvSyncBanner.text = "توجد ${list.size} عملية بانتظار المزامنة عند توفر الإنترنت"
                        }
                        renderToolsScreen()
                    }
                }
                launch {
                    vm.inspectionResult.collect { res ->
                        if (res != null) {
                            binding.viewTools.tvInspectResult.visibility = View.VISIBLE
                            binding.viewTools.tvInspectResult.text = buildString {
                                appendLine("المستخدم: ${res.username} · النظام: ${res.system}")
                                appendLine("الحالة: ${res.statusLabel} · الباقة: ${res.profile}")
                                appendLine("التحميل/الرفع: ${MoneyFormat.formatBytes(res.bytesIn)} / ${MoneyFormat.formatBytes(res.bytesOut)}")
                                if (res.expiresAt.isNotBlank()) appendLine("الانتهاء: ${res.expiresAt}")
                                if (res.sourceLabel.isNotBlank()) append("المصدر: ${res.sourceLabel}")
                            }
                        } else {
                            binding.viewTools.tvInspectResult.visibility = View.GONE
                        }
                    }
                }
                launch { vm.availableUpdate.collect { handleUpdatePrompt(it) } }
                launch {
                    vm.updateProgress.collect { pct ->
                        if (pct != null && updateDialog?.isShowing != true) {
                            Toast.makeText(this@MainActivity, "جاري تنزيل التحديث $pct%", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }

    private fun formatAmount(minor: Long, currency: String = "ر.ي"): String =
        if (vm.amountsHidden.value) "••••" else MoneyFormat.formatMinor(minor, currency)

    private fun renderCurrentScreen() {
        val acc = vm.activeAccount.value
        binding.viewEntry.root.visibility = View.GONE
        binding.viewDistHome.root.visibility = View.GONE
        binding.viewDistShops.root.visibility = View.GONE
        binding.viewDistFinance.root.visibility = View.GONE
        binding.viewGrocery.root.visibility = View.GONE
        binding.viewTools.root.visibility = View.GONE

        if (acc == null && !standaloneTools) {
            binding.bottomNav.visibility = View.GONE
            binding.mainToolbar.navigationIcon = null
            binding.mainToolbar.title = getString(R.string.app_name)
            binding.viewEntry.root.visibility = View.VISIBLE
            loadedRoleMenu = null
            renderEntryAccounts(vm.savedAccounts.value)
            return
        }

        if (acc == null && standaloneTools) {
            binding.bottomNav.visibility = View.GONE
            binding.mainToolbar.setNavigationIcon(android.R.drawable.ic_menu_revert)
            binding.mainToolbar.title = "فحص الكروت وMikroTik"
            binding.viewTools.root.visibility = View.VISIBLE
            renderToolsScreen()
            return
        }

        val currentAcc = acc ?: return
        binding.mainToolbar.navigationIcon = null
        binding.bottomNav.visibility = View.VISIBLE
        if (currentAcc.role == PortalRole.DISTRIBUTOR.wire) {
            if (loadedRoleMenu != PortalRole.DISTRIBUTOR.wire) {
                loadedRoleMenu = PortalRole.DISTRIBUTOR.wire
                binding.bottomNav.menu.clear()
                binding.bottomNav.inflateMenu(R.menu.menu_distributor)
                binding.bottomNav.selectedItemId = distBottomTab
            }
            binding.mainToolbar.title = "نسخة الموزع · ${currentAcc.displayName}"
            when (distBottomTab) {
                R.id.nav_dist_home -> {
                    binding.viewDistHome.root.visibility = View.VISIBLE
                    renderDistributorHome()
                }
                R.id.nav_dist_shops -> {
                    binding.viewDistShops.root.visibility = View.VISIBLE
                    renderDistributorShops()
                }
                R.id.nav_dist_finance -> {
                    binding.viewDistFinance.root.visibility = View.VISIBLE
                    renderDistributorFinance()
                }
                else -> {
                    binding.viewTools.root.visibility = View.VISIBLE
                    renderToolsScreen()
                }
            }
        } else {
            if (loadedRoleMenu != PortalRole.GROCERY.wire) {
                loadedRoleMenu = PortalRole.GROCERY.wire
                binding.bottomNav.menu.clear()
                binding.bottomNav.inflateMenu(R.menu.menu_grocery)
                binding.bottomNav.selectedItemId = groceryBottomTab
            }
            binding.mainToolbar.title = "نسخة البقالة · ${currentAcc.displayName}"
            if (groceryBottomTab == R.id.nav_grocery_tools) {
                binding.viewTools.root.visibility = View.VISIBLE
                renderToolsScreen()
            } else {
                binding.viewGrocery.root.visibility = View.VISIBLE
                renderGroceryScreen()
            }
        }
    }

    private fun renderEntryAccounts(accounts: List<SavedAccountEntity>) {
        binding.viewEntry.tvSavedAccountsHeader.visibility = if (accounts.isEmpty()) View.GONE else View.VISIBLE
        savedAccountsAdapter.submitList(
            accounts.map { acc ->
                PortalRowUi(
                    id = acc.accountKey,
                    title = acc.displayName,
                    subtitle = "${acc.networkName} · ${acc.accountCode}",
                    badge = if (acc.role == PortalRole.DISTRIBUTOR.wire) "موزع" else "بقالة",
                    primaryLabel = "دخول",
                    secondaryLabel = "حذف",
                    onPrimary = { vm.activateSavedAccount(acc) },
                    onSecondary = { vm.removeSavedAccount(acc.accountKey) }
                )
            }
        )
    }

    private fun renderDistributorHome() {
        val acc = vm.activeAccount.value ?: return
        val sum = vm.distributorSummary.value
        val cur = sum?.currency ?: acc.currency
        binding.viewDistHome.tvDistGreeting.text = "مرحباً ${acc.displayName}"
        binding.viewDistHome.tvDistNetBalance.text = formatAmount(sum?.remainingToOwnerMinor ?: 0L, cur)
        binding.viewDistHome.tvDistKpiSummary.text =
            "العهدة: ${formatAmount(sum?.totalCustodyMinor ?: 0L, cur)} · المسلّم للمالك: ${formatAmount(sum?.remittedToOwnerMinor ?: 0L, cur)} · رصيد البقالات: ${formatAmount(sum?.shopBalancesMinor ?: 0L, cur)}"

        custodyPlansAdapter.submitList(
            vm.custodyPlans.value.map { p ->
                PortalRowUi(
                    id = p.id,
                    title = "${p.planName} (${p.system})",
                    subtitle = "المضاف ${p.addedQty} · المباع ${p.soldQty} · المتاح ${p.remainingQty}",
                    badge = "متاح ${p.remainingQty}",
                    trailing = formatAmount(p.unitPriceMinor, cur)
                )
            }
        )
        custodiesAdapter.submitList(
            vm.custodies.value.map { c ->
                PortalRowUi(
                    id = c.id,
                    title = "دفعة رقم #${c.custodyNumber}",
                    subtitle = "${c.occurredAt} · متبقي ${c.remainingCards} من ${c.totalCards}",
                    badge = if (c.status == "open") "مفتوحة" else "مغلقة",
                    trailing = formatAmount(c.totalValueMinor, cur)
                )
            }
        )
    }

    private fun renderDistributorShops() {
        val acc = vm.activeAccount.value ?: return
        val cur = acc.currency
        val q = binding.viewDistShops.etShopSearch.text.toString().trim().lowercase()
        val rows = when (distShopsSubTab) {
            0 -> vm.shops.value.filter {
                q.isBlank() || it.name.lowercase().contains(q) || it.phone.lowercase().contains(q)
            }.map { shop ->
                PortalRowUi(
                    id = shop.id,
                    title = shop.name,
                    subtitle = listOfNotNull(shop.phone.takeIf { it.isNotBlank() }, shop.inviteCode.takeIf { it.isNotBlank() }?.let { "دعوة: $it" }).joinToString(" · "),
                    badge = if (shop.syncState == "synced") "متزامن" else "محلي",
                    trailing = "الرصيد: ${formatAmount(shop.balanceMinor, cur)}",
                    primaryLabel = "تسليم / تحصيل",
                    secondaryLabel = "كشف حساب",
                    onPrimary = {
                        val opts = arrayOf("تسليم كروت", "تسجيل تحصيل", "مرتجع كروت")
                        MaterialAlertDialogBuilder(this)
                            .setTitle(shop.name)
                            .setItems(opts) { _, which ->
                                when (which) {
                                    0 -> PortalDialogs.showDeliverToShopDialog(this, vm, vm.shops.value, vm.custodyPlans.value, vm.allPrices.value, shop)
                                    1 -> PortalDialogs.showShopMovementDialog(this, vm, vm.shops.value, shop, "credit")
                                    else -> PortalDialogs.showShopMovementDialog(this, vm, vm.shops.value, shop, "return")
                                }
                            }.show()
                    },
                    onSecondary = {
                        PortalDialogs.showShopStatementDialog(this, shop, vm.movements.value, cur)
                    }
                )
            }
            1 -> vm.orders.value.map { ord ->
                PortalRowUi(
                    id = ord.id,
                    title = ord.groceryName.ifBlank { ord.groceryId },
                    subtitle = "${ord.createdAt} · ${ord.note}",
                    badge = ord.status,
                    trailing = formatAmount(ord.totalMinor, cur),
                    primaryLabel = if (ord.status == "pending") "اعتماد" else "",
                    secondaryLabel = if (ord.status == "pending") "رفض" else "",
                    onPrimary = if (ord.status == "pending") ({ vm.decideOrder(ord, "accepted") }) else null,
                    onSecondary = if (ord.status == "pending") ({ vm.decideOrder(ord, "rejected", "مرفوض من الموزع") }) else null
                )
            }
            else -> vm.movements.value.map { m ->
                PortalRowUi(
                    id = m.id,
                    title = "${PdfStatementExporter.movementKindLabel(m.kind)} · ${m.groceryName}",
                    subtitle = "${m.occurredAt} ${m.note}",
                    badge = m.syncState,
                    trailing = formatAmount(m.amountMinor, cur)
                )
            }
        }
        shopsSectionAdapter.submitList(rows)
    }

    private fun renderDistributorFinance() {
        val acc = vm.activeAccount.value ?: return
        val cur = acc.currency
        val rows = when (distFinanceSubTab) {
            0 -> vm.remittances.value.map { r ->
                PortalRowUi(
                    id = r.id,
                    title = "${r.provider} · ${r.reference}",
                    subtitle = "${r.createdAt} ${r.note}",
                    badge = r.status,
                    trailing = formatAmount(r.amountMinor, cur)
                )
            }
            1 -> vm.expenses.value.map { e ->
                PortalRowUi(
                    id = e.id,
                    title = e.note.ifBlank { "مصروف" },
                    subtitle = "${e.expenseDate} · ${if (e.bucket == "owner") "على المالك" else "شخصي"}",
                    badge = e.status,
                    trailing = formatAmount(e.amountMinor, cur),
                    primaryLabel = if (e.bucket == "personal" && e.status == "local") "رفع للمالك" else "",
                    secondaryLabel = if (e.bucket == "personal") "حذف" else "",
                    onPrimary = if (e.bucket == "personal" && e.status == "local") ({ vm.submitPersonalExpense(e) }) else null,
                    onSecondary = if (e.bucket == "personal") ({ vm.deleteExpense(e) }) else null
                )
            }
            else -> vm.incentives.value.map { inc ->
                PortalRowUi(
                    id = inc.id,
                    title = inc.title,
                    subtitle = "${inc.planName} · أنجز ${inc.achievedQuantity}/${inc.targetQuantity} (${inc.dateFrom} - ${inc.dateTo})",
                    badge = inc.status,
                    trailing = formatAmount(inc.rewardMinor, cur)
                )
            }
        }
        financeSectionAdapter.submitList(rows)
    }

    private fun renderGroceryScreen() {
        val acc = vm.activeAccount.value ?: return
        val cur = acc.currency
        val g = binding.viewGrocery
        g.tvGroceryShopName.text = acc.displayName
        val closingBalance = vm.movements.value.firstOrNull()?.balanceAfterMinor ?: 0L
        g.tvGroceryBalance.text = formatAmount(closingBalance, cur)
        val availCount = vm.vouchers.value.count { it.status == "available" }
        g.tvGroceryMeta.text = "الكروت المتاحة بالمخزون: $availCount · ${acc.networkName}"

        g.layoutGrocerySellSection.visibility = if (groceryBottomTab == R.id.nav_grocery_sell) View.VISIBLE else View.GONE
        g.layoutGroceryOrdersSection.visibility = if (groceryBottomTab == R.id.nav_grocery_orders) View.VISIBLE else View.GONE
        g.layoutGroceryAccountSection.visibility = if (groceryBottomTab == R.id.nav_grocery_account) View.VISIBLE else View.GONE

        groceryPricesAdapter.submitList(
            vm.allPrices.value.map { p ->
                PortalRowUi(
                    id = p.id,
                    title = "${p.planName} (${p.system})",
                    subtitle = if (p.giftThreshold > 0) "هدية ${p.giftQuantity} لكل ${p.giftThreshold}" else "",
                    trailing = formatAmount(p.unitPriceMinor, cur),
                    primaryLabel = "اختيار للبيع",
                    onPrimary = {
                        g.etGroceryPlanName.setText(p.planName)
                        g.etGrocerySystem.setText(p.system)
                    }
                )
            }
        )
        groceryOrdersAdapter.submitList(
            vm.orders.value.map { o ->
                PortalRowUi(
                    id = o.id,
                    title = "طلب · ${o.createdAt}",
                    subtitle = o.note,
                    badge = o.status,
                    trailing = formatAmount(o.totalMinor, cur)
                )
            }
        )
        groceryMovementsAdapter.submitList(
            vm.movements.value.map { m ->
                PortalRowUi(
                    id = m.id,
                    title = PdfStatementExporter.movementKindLabel(m.kind),
                    subtitle = "${m.occurredAt} ${m.note}",
                    badge = m.syncState,
                    trailing = formatAmount(m.amountMinor, cur)
                )
            }
        )
    }

    private fun renderToolsScreen() {
        routersAdapter.submitList(
            vm.routerProfiles.value.map { r ->
                PortalRowUi(
                    id = r.id,
                    title = r.name,
                    subtitle = "${r.host}:${r.port} · ${r.username}",
                    badge = if (r.useTls) "TLS" else "API",
                    primaryLabel = "حذف",
                    onPrimary = { vm.deleteRouterProfile(r.id) }
                )
            }
        )
        outboxAdapter.submitList(
            vm.outbox.value.map { op ->
                PortalRowUi(
                    id = op.operationId,
                    title = op.action,
                    subtitle = op.errorMessage.ifBlank { "بانتظار الإرسال" },
                    badge = op.status
                )
            }
        )
    }

    private fun exportAccountPdf() {
        val acc = vm.activeAccount.value ?: return
        runCatching {
            val moves = vm.movements.value
            val closing = vm.distributorSummary.value?.remainingToOwnerMinor
                ?: moves.firstOrNull()?.balanceAfterMinor
                ?: 0L
            val file = PdfStatementExporter.exportStatementPdf(
                context = this,
                title = "كشف حساب بوابة هران",
                accountName = acc.displayName,
                currency = acc.currency,
                movements = moves,
                closingBalanceMinor = closing
            )
            PdfStatementExporter.shareFile(this, file, "application/pdf", "مشاركة كشف الحساب PDF")
        }.onFailure {
            Toast.makeText(this, "فشل التصدير: ${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleUpdatePrompt(release: GitHubReleaseInfo?) {
        if (release == null) {
            updateDialog?.dismiss()
            updateDialog = null
            return
        }
        if (updateDialog?.isShowing == true) return
        val notes = release.releaseNotes.ifBlank { "يتوفر إصدار جديد من بوابة هران (${release.tagName})." }
        updateDialog = MaterialAlertDialogBuilder(this)
            .setTitle("تحديث جديد متاح · ${release.tagName}")
            .setMessage(notes)
            .setPositiveButton("تنزيل وتثبيت") { _, _ ->
                vm.downloadAndInstallUpdate {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")
                    )
                    installPermissionLauncher.launch(intent)
                }
            }
            .setNegativeButton("لاحقاً") { _, _ -> vm.dismissUpdate() }
            .setOnDismissListener { updateDialog = null }
            .show()
    }
}
