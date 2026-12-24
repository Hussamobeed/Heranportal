package com.saba.portal

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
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
import com.saba.portal.databinding.ActivityShopDetailBinding
import com.saba.portal.domain.MoneyFormat
import com.saba.portal.export.PdfStatementExporter
import com.saba.portal.notify.ReceiptMessageFormatter
import com.saba.portal.notify.ReceiptSender
import com.saba.portal.ui.PortalDialogs
import com.saba.portal.ui.PortalListAdapter
import com.saba.portal.ui.PortalRowUi
import com.saba.portal.ui.PortalViewModel
import kotlinx.coroutines.launch
import kotlin.math.abs

class ShopDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityShopDetailBinding
    private lateinit var vm: PortalViewModel
    private val transactionsAdapter = PortalListAdapter()

    private var shopId: String = ""
    private var currentShop: GroceryShopEntity? = null
    private var currentMovements: List<LedgerMovementEntity> = emptyList()
    private var pendingSms: Pair<String, String>? = null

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
        binding = ActivityShopDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        shopId = intent.getStringExtra(EXTRA_SHOP_ID).orEmpty()
        if (shopId.isBlank()) {
            finish()
            return
        }

        vm = ViewModelProvider(this)[PortalViewModel::class.java]

        binding.shopToolbar.setNavigationOnClickListener { finish() }
        binding.shopToolbar.inflateMenu(R.menu.menu_shop_detail)
        binding.shopToolbar.setOnMenuItemClickListener { item ->
            val shop = currentShop ?: return@setOnMenuItemClickListener false
            when (item.itemId) {
                R.id.action_shop_edit -> {
                    PortalDialogs.showEditShopDialog(this, vm, shop)
                    true
                }
                R.id.action_shop_remind -> {
                    sendReminder(shop)
                    true
                }
                R.id.action_shop_pdf -> {
                    exportPdf(shop)
                    true
                }
                R.id.action_shop_call -> {
                    callShop(shop)
                    true
                }
                else -> false
            }
        }

        binding.rvShopTransactions.apply {
            layoutManager = LinearLayoutManager(this@ShopDetailActivity)
            adapter = transactionsAdapter
        }

        binding.btnEditShopSettings.setOnClickListener {
            currentShop?.let { PortalDialogs.showEditShopDialog(this, vm, it) }
        }
        binding.btnSendReminder.setOnClickListener {
            currentShop?.let { sendReminder(it) }
        }
        binding.fabAddMovement.setOnClickListener {
            val shop = currentShop ?: return@setOnClickListener
            val options = arrayOf("قيد مالي عليه", "قيد مالي له", "مرتجع كروت")
            val kinds = arrayOf("payment", "credit", "return")
            MaterialAlertDialogBuilder(this)
                .setTitle("إضافة حركة · ${shop.name}")
                .setItems(options) { _, which ->
                    PortalDialogs.showAccountingEntryDialog(
                        context = this,
                        vm = vm,
                        shops = listOf(shop),
                        fixedKind = kinds[which],
                        preselectedShop = shop
                    ) { updatedShop, movement ->
                        val msg = ReceiptMessageFormatter.buildTransactionMessage(
                            shopName = updatedShop.name,
                            kind = movement.kind,
                            amountMinor = movement.amountMinor,
                            newBalanceMinor = movement.balanceAfterMinor,
                            note = movement.note,
                            currency = updatedShop.currency
                        )
                        ReceiptSender.sendByChannel(
                            activity = this,
                            channel = updatedShop.notifyChannel,
                            phone = updatedShop.phone,
                            message = msg
                        ) { phone, smsMsg ->
                            pendingSms = phone to smsMsg
                            smsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
                        }
                    }
                }
                .show()
        }

        observeShopData()
    }

    private fun observeShopData() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    vm.statusMessage.collect { msg ->
                        if (!msg.isNullOrBlank()) {
                            Snackbar.make(binding.shopDetailRoot, msg, Snackbar.LENGTH_SHORT).show()
                            vm.clearStatusMessage()
                        }
                    }
                }
                launch {
                    vm.observeShop(shopId).collect { shop ->
                        currentShop = shop
                        if (shop != null) renderShopHeader(shop)
                    }
                }
                launch {
                    vm.observeShopMovements(shopId).collect { list ->
                        currentMovements = list
                            .filter { it.groceryId == shopId }
                            .distinctBy { it.operationId }
                        renderTransactions(currentMovements)
                        currentShop?.let { renderShopHeader(it) }
                    }
                }
            }
        }
    }

    private fun renderShopHeader(shop: GroceryShopEntity) {
        val cur = shop.currency
        binding.shopToolbar.title = shop.name
        binding.tvShopNotifyBadge.text = ReceiptMessageFormatter.channelLabel(shop.notifyChannel)

        val bal = shop.balanceMinor
        when {
            bal > 0L -> {
                binding.tvShopBalanceLabel.text = "الإجمالي عليه"
                binding.tvShopBalanceValue.text = MoneyFormat.formatMinor(bal, cur)
                binding.tvShopBalanceValue.setTextColor(ContextCompat.getColor(this, R.color.m3_error))
            }
            bal < 0L -> {
                binding.tvShopBalanceLabel.text = "الإجمالي له"
                binding.tvShopBalanceValue.text = MoneyFormat.formatMinor(abs(bal), cur)
                binding.tvShopBalanceValue.setTextColor(ContextCompat.getColor(this, R.color.m3_secondary))
            }
            else -> {
                binding.tvShopBalanceLabel.text = "الرصيد الحالي"
                binding.tvShopBalanceValue.text = "مصفّى (0 $cur)"
                binding.tvShopBalanceValue.setTextColor(ContextCompat.getColor(this, R.color.m3_on_surface))
            }
        }

        val infoParts = listOfNotNull(
            shop.phone.takeIf { it.isNotBlank() }?.let { "الهاتف: $it" },
            shop.notes.takeIf { it.isNotBlank() }
        )
        binding.tvShopPhoneAndNotes.text = infoParts.joinToString(" · ").ifBlank { "لا يوجد رقم هاتف مسجل" }

        val totalDebit = currentMovements.filter { it.kind == "payment" || it.kind == "delivery" }.sumOf { it.amountMinor }
        val totalCredit = currentMovements.filter { it.kind == "credit" || it.kind == "return" }.sumOf { it.amountMinor }
        binding.tvShopTotalDebit.text = "إجمالي عليه: ${MoneyFormat.formatMinor(totalDebit, cur)}"
        binding.tvShopTotalCredit.text = "إجمالي له/مرتجع: ${MoneyFormat.formatMinor(totalCredit, cur)}"
    }

    private fun renderTransactions(list: List<LedgerMovementEntity>) {
        val shop = currentShop
        val cur = shop?.currency ?: "ر.ي"
        val shopMoves = list.filter { it.groceryId == shopId }.distinctBy { it.operationId }
        if (shopMoves.isEmpty()) {
            transactionsAdapter.submitList(
                listOf(
                    PortalRowUi(
                        id = "empty_tx",
                        title = "لا توجد معاملات بعد",
                        subtitle = "اضغط على علامة (+) بالأسفل لتسجيل أول حركة مالية لهذه البقالة"
                    )
                )
            )
            return
        }
        transactionsAdapter.submitList(
            shopMoves.map { m ->
                val isDebit = m.kind == "payment" || m.kind == "delivery"
                val afterText = when {
                    m.balanceAfterMinor > 0L -> "عليه ${MoneyFormat.formatMinor(m.balanceAfterMinor, cur)}"
                    m.balanceAfterMinor < 0L -> "له ${MoneyFormat.formatMinor(abs(m.balanceAfterMinor), cur)}"
                    else -> "مصفّى"
                }
                val dateShort = m.occurredAt.take(16).replace("T", " ")
                val subtitleLines = listOfNotNull(
                    m.note.takeIf { it.isNotBlank() },
                    "$dateShort · الرصيد بعد الحركة: $afterText"
                ).joinToString("\n")
                PortalRowUi(
                    id = m.id,
                    title = PortalDialogs.accountingKindLabel(m.kind),
                    subtitle = subtitleLines,
                    badge = if (m.syncState == "synced") "متزامن" else "معلق",
                    trailing = "${if (isDebit) "+" else "-"} ${MoneyFormat.formatMinor(m.amountMinor, cur)}",
                    trailingColorRes = if (isDebit) R.color.m3_error else R.color.m3_secondary,
                    primaryLabel = if (shop != null && shop.phone.isNotBlank()) "إرسال إيصال" else "",
                    onPrimary = if (shop != null && shop.phone.isNotBlank()) ({
                        val msg = ReceiptMessageFormatter.buildTransactionMessage(
                            shopName = shop.name,
                            kind = m.kind,
                            amountMinor = m.amountMinor,
                            newBalanceMinor = m.balanceAfterMinor,
                            note = m.note,
                            currency = cur
                        )
                        val targetChannel = if (shop.notifyChannel == "none") "whatsapp" else shop.notifyChannel
                        ReceiptSender.sendByChannel(
                            activity = this,
                            channel = targetChannel,
                            phone = shop.phone,
                            message = msg
                        ) { phone, smsMsg ->
                            pendingSms = phone to smsMsg
                            smsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
                        }
                    }) else null,
                    secondaryLabel = "حذف",
                    onSecondary = { confirmDeleteMovement(m) }
                )
            }
        )
    }

    private fun confirmDeleteMovement(movement: LedgerMovementEntity) {
        val cur = currentShop?.currency ?: "ر.ي"
        val kindLabel = PortalDialogs.accountingKindLabel(movement.kind)
        val amountLabel = MoneyFormat.formatMinor(movement.amountMinor, cur)
        val lines = buildList {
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

    private fun sendReminder(shop: GroceryShopEntity) {
        if (shop.phone.isBlank()) {
            Toast.makeText(this, "أضف رقم هاتف البقالة أولاً", Toast.LENGTH_SHORT).show()
            return
        }
        val msg = ReceiptMessageFormatter.buildBalanceReminder(shop.name, shop.balanceMinor, shop.currency)
        val channel = if (shop.notifyChannel == "none") "whatsapp" else shop.notifyChannel
        ReceiptSender.sendByChannel(
            activity = this,
            channel = channel,
            phone = shop.phone,
            message = msg
        ) { phone, smsMsg ->
            pendingSms = phone to smsMsg
            smsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
        }
    }

    private fun exportPdf(shop: GroceryShopEntity) {
        runCatching {
            val file = PdfStatementExporter.exportStatementPdf(
                context = this,
                title = "كشف حساب البقالة",
                accountName = shop.name,
                currency = shop.currency,
                movements = currentMovements,
                closingBalanceMinor = shop.balanceMinor
            )
            PdfStatementExporter.shareFile(this, file, "application/pdf", "مشاركة كشف الحساب PDF")
        }.onFailure {
            Toast.makeText(this, "فشل التصدير: ${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun callShop(shop: GroceryShopEntity) {
        if (shop.phone.isBlank()) {
            Toast.makeText(this, "لا يوجد رقم هاتف لهذه البقالة", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(shop.phone)}")))
        }
    }

    companion object {
        const val EXTRA_SHOP_ID = "extra_shop_id"
    }
}
