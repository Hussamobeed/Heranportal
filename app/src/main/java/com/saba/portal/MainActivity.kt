package com.saba.portal

import android.Manifest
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
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.saba.portal.data.local.GroceryShopEntity
import com.saba.portal.data.local.LedgerMovementEntity
import com.saba.portal.data.local.SavedAccountEntity
import com.saba.portal.databinding.ActivityMainBinding
import com.saba.portal.domain.MoneyFormat
import com.saba.portal.export.PdfStatementExporter
import com.saba.portal.network.SabaPortalClient
import com.saba.portal.notify.ReceiptMessageFormatter
import com.saba.portal.notify.ReceiptSender
import com.saba.portal.ui.PortalDialogs
import com.saba.portal.ui.PortalListAdapter
import com.saba.portal.ui.PortalRowUi
import com.saba.portal.ui.PortalViewModel
import com.saba.portal.update.GitHubReleaseInfo
import kotlinx.coroutines.launch
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var vm: PortalViewModel

    private val savedAccountsAdapter = PortalListAdapter()
    private val shopsAdapter = PortalListAdapter()
    private val allMovementsAdapter = PortalListAdapter()
    private val outboxAdapter = PortalListAdapter()

    private var activeTab = R.id.nav_dist_home
    private var shopFilter = 0 // 0=all, 1=debt, 2=credit, 3=settled
    private var movementFilter = "all" // all | payment | credit | return
    private var updateDialog: AlertDialog? = null
    private var pendingSms: Pair<String, String>? = null

    private val installPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            vm.downloadAndInstallUpdate {
                Toast.makeText(this, "فعّل إذن تثبيت التطبيقات أولاً", Toast.LENGTH_LONG).show()
            }
        }

    private val smsPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val queued = pendingSms
            pendingSms = null
            if (queued != null) {
                if (granted) {
                    ReceiptSender.sendSmsNow(this, queued.first, queued.second)
                } else {
                    ReceiptSender.openSmsAppFallback(this, queued.first, queued.second)
                }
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
    }

    private fun setupRecyclerViews() {
        binding.viewEntry.rvSavedAccounts.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = savedAccountsAdapter
        }
        binding.viewDistShops.rvShopsSection.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = shopsAdapter
        }
        binding.viewMovements.rvAllMovements.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = allMovementsAdapter
        }
        binding.viewSettings.rvOutbox.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = outboxAdapter
        }
    }

    private fun setupListeners() {
        val entry = binding.viewEntry
        entry.btnDistLogin.setOnClickListener {
            vm.loginDistributor(
                SabaPortalClient.DEFAULT_API_ENDPOINT,
                entry.etDistCode.text.toString().trim(),
                entry.etDistPassword.text.toString()
            )
        }

        // Home: ONLY the 3 accounting action buttons
        binding.viewDistHome.btnQuickDebit.setOnClickListener {
            openAccountingDialog("payment")
        }
        binding.viewDistHome.btnQuickCredit.setOnClickListener {
            openAccountingDialog("credit")
        }
        binding.viewDistHome.btnQuickReturn.setOnClickListener {
            openAccountingDialog("return")
        }

        // Shops screen
        binding.viewDistShops.btnAddShop.setOnClickListener {
            PortalDialogs.showAddShopDialog(this, vm)
        }
        binding.viewDistShops.btnFilterAll.setOnClickListener { shopFilter = 0; renderShops() }
        binding.viewDistShops.btnFilterDebt.setOnClickListener { shopFilter = 1; renderShops() }
        binding.viewDistShops.btnFilterCredit.setOnClickListener { shopFilter = 2; renderShops() }
        binding.viewDistShops.btnFilterSettled.setOnClickListener { shopFilter = 3; renderShops() }
        binding.viewDistShops.etShopSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = renderShops()
        })

        // Detailed Movements screen
        binding.viewMovements.btnMovFilterAll.setOnClickListener { movementFilter = "all"; renderMovements() }
        binding.viewMovements.btnMovFilterDebit.setOnClickListener { movementFilter = "payment"; renderMovements() }
        binding.viewMovements.btnMovFilterCredit.setOnClickListener { movementFilter = "credit"; renderMovements() }
        binding.viewMovements.btnMovFilterReturn.setOnClickListener { movementFilter = "return"; renderMovements() }
        binding.viewMovements.etMovementSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = renderMovements()
        })

        // Settings screen
        binding.viewSettings.tvAppVersionInfo.text = "الإصدار الحالي: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
        binding.viewSettings.btnFlushOutbox.setOnClickListener { vm.syncNow() }
        binding.viewSettings.btnCheckUpdates.setOnClickListener { vm.checkForUpdates(manual = true) }
        binding.viewSettings.btnExportPdfSettings.setOnClickListener { exportAccountPdf() }
        binding.viewSettings.btnSwitchAccount.setOnClickListener { vm.logout() }

        binding.bottomNav.setOnItemSelectedListener { item ->
            if (activeTab != item.itemId) {
                activeTab = item.itemId
                renderCurrentScreen()
            }
            true
        }
    }

    private fun openAccountingDialog(kind: String) {
        PortalDialogs.showAccountingEntryDialog(
            context = this,
            vm = vm,
            shops = vm.shops.value,
            fixedKind = kind
        ) { updatedShop, movement ->
            sendReceiptIfConfigured(updatedShop, movement)
        }
    }

    private fun sendReceiptIfConfigured(shop: GroceryShopEntity, movement: LedgerMovementEntity) {
        if (shop.notifyChannel == "none" || shop.phone.isBlank()) return
        val msg = ReceiptMessageFormatter.buildTransactionMessage(
            shopName = shop.name,
            kind = movement.kind,
            amountMinor = movement.amountMinor,
            newBalanceMinor = movement.balanceAfterMinor,
            note = movement.note,
            currency = shop.currency
        )
        ReceiptSender.sendByChannel(
            activity = this,
            channel = shop.notifyChannel,
            phone = shop.phone,
            message = msg
        ) { phone, smsMsg ->
            pendingSms = phone to smsMsg
            smsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
        }
    }

    private fun openShopDetail(shopId: String) {
        startActivity(
            Intent(this, ShopDetailActivity::class.java).putExtra(ShopDetailActivity.EXTRA_SHOP_ID, shopId)
        )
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
                launch { vm.amountsHidden.collect { renderHome(); renderShops(); renderMovements() } }
                launch { vm.shops.collect { renderHome(); renderShops(); renderMovements() } }
                launch { vm.movements.collect { renderMovements() } }
                launch {
                    vm.outbox.collect { list ->
                        binding.tvSyncBanner.visibility = if (list.isNotEmpty()) View.VISIBLE else View.GONE
                        if (list.isNotEmpty()) {
                            binding.tvSyncBanner.text = "توجد ${list.size} عملية بانتظار المزامنة مع سحابة سابا"
                        }
                        renderSettings()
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
        binding.viewMovements.root.visibility = View.GONE
        binding.viewSettings.root.visibility = View.GONE

        if (acc == null) {
            binding.bottomNav.visibility = View.GONE
            binding.mainToolbar.title = getString(R.string.app_name)
            binding.viewEntry.root.visibility = View.VISIBLE
            renderEntryAccounts(vm.savedAccounts.value)
            return
        }

        binding.bottomNav.visibility = View.VISIBLE
        if (binding.bottomNav.selectedItemId != activeTab) {
            binding.bottomNav.selectedItemId = activeTab
        }
        binding.mainToolbar.title = "بوابة هران · ${acc.displayName}"
        when (activeTab) {
            R.id.nav_dist_home -> {
                binding.viewDistHome.root.visibility = View.VISIBLE
                renderHome()
            }
            R.id.nav_dist_shops -> {
                binding.viewDistShops.root.visibility = View.VISIBLE
                renderShops()
            }
            R.id.nav_dist_movements -> {
                binding.viewMovements.root.visibility = View.VISIBLE
                renderMovements()
            }
            else -> {
                binding.viewSettings.root.visibility = View.VISIBLE
                renderSettings()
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
                    subtitle = acc.accountCode,
                    badge = "موزع",
                    primaryLabel = "دخول",
                    secondaryLabel = "حذف",
                    onPrimary = { vm.activateSavedAccount(acc) },
                    onSecondary = { vm.removeSavedAccount(acc.accountKey) }
                )
            }
        )
    }

    private fun renderHome() {
        val acc = vm.activeAccount.value ?: return
        val cur = acc.currency
        val shops = vm.shops.value
        val receivable = shops.filter { it.balanceMinor > 0L }.sumOf { it.balanceMinor }
        val payable = shops.filter { it.balanceMinor < 0L }.sumOf { abs(it.balanceMinor) }
        val net = receivable - payable

        binding.viewDistHome.tvDistGreeting.text = "مرحباً ${acc.displayName}"
        binding.viewDistHome.tvDistNetBalance.text = when {
            net > 0L -> "صافي لكم: ${formatAmount(net, cur)}"
            net < 0L -> "صافي عليكم: ${formatAmount(abs(net), cur)}"
            else -> formatAmount(0L, cur)
        }
        binding.viewDistHome.tvDistShopsCount.text = "إجمالي البقالات: ${shops.size}"
        binding.viewDistHome.tvTotalReceivable.text = formatAmount(receivable, cur)
        binding.viewDistHome.tvTotalPayable.text = formatAmount(payable, cur)
    }

    private fun renderShops() {
        val acc = vm.activeAccount.value ?: return
        val cur = acc.currency
        val q = binding.viewDistShops.etShopSearch.text.toString().trim().lowercase()
        val filtered = vm.shops.value
            .filter {
                q.isBlank() || it.name.lowercase().contains(q) || it.phone.lowercase().contains(q)
            }
            .filter {
                when (shopFilter) {
                    1 -> it.balanceMinor > 0L
                    2 -> it.balanceMinor < 0L
                    3 -> it.balanceMinor == 0L
                    else -> true
                }
            }
            .sortedByDescending { it.balanceMinor }

        if (filtered.isEmpty()) {
            shopsAdapter.submitList(
                listOf(
                    PortalRowUi(
                        id = "empty_shops",
                        title = "لا توجد بقالات مطابقة",
                        subtitle = "اضغط على (+ بقالة) لإضافة حساب جديد"
                    )
                )
            )
            return
        }
        shopsAdapter.submitList(
            filtered.map { shop ->
                val balText = when {
                    shop.balanceMinor > 0L -> "عليه: ${formatAmount(shop.balanceMinor, cur)}"
                    shop.balanceMinor < 0L -> "له: ${formatAmount(abs(shop.balanceMinor), cur)}"
                    else -> "الحساب مصفّى"
                }
                val balColor = when {
                    shop.balanceMinor > 0L -> R.color.m3_error
                    shop.balanceMinor < 0L -> R.color.m3_secondary
                    else -> R.color.m3_on_surface_variant
                }
                val notifyLabel = ReceiptMessageFormatter.channelLabel(shop.notifyChannel)
                PortalRowUi(
                    id = shop.id,
                    title = shop.name,
                    subtitle = listOfNotNull(shop.phone.takeIf { it.isNotBlank() }, shop.notes.takeIf { it.isNotBlank() }).joinToString(" · "),
                    badge = notifyLabel,
                    trailing = balText,
                    trailingColorRes = balColor,
                    onCardClick = { openShopDetail(shop.id) }
                )
            }
        )
    }

    private fun renderMovements() {
        val acc = vm.activeAccount.value ?: return
        val cur = acc.currency
        val shops = vm.shops.value
        val receivable = shops.filter { it.balanceMinor > 0L }.sumOf { it.balanceMinor }
        val payable = shops.filter { it.balanceMinor < 0L }.sumOf { abs(it.balanceMinor) }
        binding.viewMovements.tvMovTotalReceivable.text = formatAmount(receivable, cur)
        binding.viewMovements.tvMovTotalPayable.text = formatAmount(payable, cur)

        val q = binding.viewMovements.etMovementSearch.text.toString().trim().lowercase()
        val shopMap = shops.associateBy { it.id }
        val filtered = vm.movements.value
            .distinctBy { it.operationId }
            .filter { m ->
                when (movementFilter) {
                    "payment" -> m.kind == "payment" || m.kind == "delivery"
                    "credit" -> m.kind == "credit"
                    "return" -> m.kind == "return"
                    else -> true
                }
            }
            .filter { m ->
                val shopName = m.groceryName.ifBlank { shopMap[m.groceryId]?.name.orEmpty() }
                q.isBlank() ||
                    shopName.lowercase().contains(q) ||
                    m.note.lowercase().contains(q)
            }

        if (filtered.isEmpty()) {
            allMovementsAdapter.submitList(
                listOf(
                    PortalRowUi(
                        id = "empty_movements",
                        title = "لا توجد حركات مطابقة",
                        subtitle = "سجّل قيد مالي عليه أو له أو مرتجع كروت من صفحة حسابي"
                    )
                )
            )
            return
        }

        allMovementsAdapter.submitList(
            filtered.map { m ->
                val isDebit = m.kind == "payment" || m.kind == "delivery"
                val shopName = m.groceryName.ifBlank { shopMap[m.groceryId]?.name.orEmpty() }
                val dateShort = m.occurredAt.take(16).replace("T", " ")
                val afterText = when {
                    m.balanceAfterMinor > 0L -> "عليه ${formatAmount(m.balanceAfterMinor, cur)}"
                    m.balanceAfterMinor < 0L -> "له ${formatAmount(abs(m.balanceAfterMinor), cur)}"
                    else -> "مصفّى"
                }
                val subtitle = listOfNotNull(
                    m.note.takeIf { it.isNotBlank() },
                    "$dateShort · بعد الحركة: $afterText"
                ).joinToString("\n")
                PortalRowUi(
                    id = m.id,
                    title = if (shopName.isNotBlank()) "${PortalDialogs.accountingKindLabel(m.kind)} · $shopName" else PortalDialogs.accountingKindLabel(m.kind),
                    subtitle = subtitle,
                    badge = if (m.syncState == "synced") "متزامن" else "معلق",
                    trailing = "${if (isDebit) "+" else "-"} ${formatAmount(m.amountMinor, cur)}",
                    trailingColorRes = if (isDebit) R.color.m3_error else R.color.m3_secondary,
                    onCardClick = m.groceryId?.let { id -> { openShopDetail(id) } },
                    secondaryLabel = if (!m.groceryId.isNullOrBlank()) "حذف" else "",
                    onSecondary = if (!m.groceryId.isNullOrBlank()) ({
                        confirmDeleteMovement(m, shopName)
                    }) else null
                )
            }
        )
    }

    private fun confirmDeleteMovement(movement: LedgerMovementEntity, shopName: String) {
        val cur = vm.activeAccount.value?.currency ?: "ر.ي"
        val kindLabel = PortalDialogs.accountingKindLabel(movement.kind)
        val amountLabel = MoneyFormat.formatMinor(movement.amountMinor, cur)
        val lines = buildList {
            if (shopName.isNotBlank()) add("البقالة: $shopName")
            add("النوع: $kindLabel")
            add("المبلغ: $amountLabel")
            if (movement.note.isNotBlank()) add("الوصف: ${movement.note}")
            add("")
            add("سيتم حذف هذه الحركة وإعادة احتساب رصيد البقالة تلقائياً.")
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("تأكيد حذف الحركة")
            .setMessage(lines.joinToString("\n"))
            .setPositiveButton("حذف") { _, _ ->
                vm.deleteShopMovement(movement)
            }
            .setNegativeButton("إلغاء", null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            ?.setTextColor(ContextCompat.getColor(this, R.color.m3_error))
    }

    private fun renderSettings() {
        val acc = vm.activeAccount.value
        binding.viewSettings.tvAccountSummary.text =
            if (acc != null) "${acc.displayName} (${acc.accountCode})" else "حساب الموزع"
        outboxAdapter.submitList(
            vm.outbox.value.map { op ->
                PortalRowUi(
                    id = op.operationId,
                    title = op.action,
                    subtitle = op.errorMessage.ifBlank { "بانتظار الإرسال لسحابة سابا" },
                    badge = op.status
                )
            }
        )
    }

    private fun exportAccountPdf() {
        val acc = vm.activeAccount.value ?: return
        runCatching {
            val moves = vm.movements.value
            val net = vm.shops.value.sumOf { it.balanceMinor }
            val file = PdfStatementExporter.exportStatementPdf(
                context = this,
                title = "كشف حساب إجمالي · بوابة هران",
                accountName = acc.displayName,
                currency = acc.currency,
                movements = moves,
                closingBalanceMinor = net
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
