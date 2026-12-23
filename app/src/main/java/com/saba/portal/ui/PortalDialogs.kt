package com.saba.portal.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.saba.portal.data.local.CustodyPlanEntity
import com.saba.portal.data.local.GroceryPriceEntity
import com.saba.portal.data.local.GroceryShopEntity
import com.saba.portal.data.local.LedgerMovementEntity
import com.saba.portal.data.local.VoucherItemEntity
import com.saba.portal.domain.InvoiceLine
import com.saba.portal.domain.MoneyFormat
import com.saba.portal.export.PdfStatementExporter
import java.time.LocalDate

object PortalDialogs {

    private fun container(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val pad = (20 * context.resources.displayMetrics.density).toInt()
        setPadding(pad, pad / 2, pad, pad / 4)
    }

    private fun inputField(
        context: Context,
        hint: String,
        initial: String = "",
        inputType: Int = InputType.TYPE_CLASS_TEXT
    ): EditText = EditText(context).apply {
        this.hint = hint
        setText(initial)
        this.inputType = inputType
    }

    fun showAddShopDialog(context: Context, vm: PortalViewModel) {
        val box = container(context)
        val etName = inputField(context, "اسم البقالة / نقطة البيع")
        val etPhone = inputField(context, "رقم الهاتف", inputType = InputType.TYPE_CLASS_PHONE)
        val etNotes = inputField(context, "ملاحظات")
        box.addView(etName)
        box.addView(etPhone)
        box.addView(etNotes)

        MaterialAlertDialogBuilder(context)
            .setTitle("إضافة بقالة جديدة")
            .setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                val name = etName.text.toString().trim()
                if (name.isBlank()) {
                    Toast.makeText(context, "أدخل اسم البقالة", Toast.LENGTH_SHORT).show()
                } else {
                    vm.createShop(name, etPhone.text.toString().trim(), etNotes.text.toString().trim())
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    fun showDeliverToShopDialog(
        context: Context,
        vm: PortalViewModel,
        shops: List<GroceryShopEntity>,
        plans: List<CustodyPlanEntity>,
        prices: List<GroceryPriceEntity>,
        preselectedShop: GroceryShopEntity? = null
    ) {
        if (shops.isEmpty() || plans.isEmpty()) {
            Toast.makeText(context, "تأكد من وجود بقالة وفئات عهدة متاحة", Toast.LENGTH_SHORT).show()
            return
        }
        val box = container(context)
        val shopSpinner = Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, shops.map { it.name })
            preselectedShop?.let { s ->
                val idx = shops.indexOfFirst { it.id == s.id }
                if (idx >= 0) setSelection(idx)
            }
        }
        val planSpinner = Spinner(context).apply {
            adapter = ArrayAdapter(
                context,
                android.R.layout.simple_spinner_dropdown_item,
                plans.map { "${it.planName} (${it.system}) - متاح ${it.remainingQty}" }
            )
        }
        val etQty = inputField(context, "الكمية", "10", InputType.TYPE_CLASS_NUMBER)
        val etNote = inputField(context, "ملاحظة الفاتورة")
        box.addView(shopSpinner)
        box.addView(planSpinner)
        box.addView(etQty)
        box.addView(etNote)

        MaterialAlertDialogBuilder(context)
            .setTitle("تسليم كروت للبقالة")
            .setView(box)
            .setPositiveButton("تسجيل التسليم") { _, _ ->
                val shop = shops[shopSpinner.selectedItemPosition]
                val plan = plans[planSpinner.selectedItemPosition]
                val qty = MoneyFormat.normalizeAsciiDigits(etQty.text.toString()).toIntOrNull() ?: 0
                if (qty <= 0) {
                    Toast.makeText(context, "أدخل كمية صحيحة", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val rule = prices.firstOrNull {
                    it.groceryId == shop.id && it.planName == plan.planName && it.system == plan.system
                } ?: prices.firstOrNull {
                    it.groceryId.isBlank() && it.planName == plan.planName && it.system == plan.system
                }
                val unitPrice = rule?.unitPriceMinor ?: plan.unitPriceMinor
                val gifts = if (rule != null && rule.giftThreshold > 0 && rule.giftQuantity > 0) {
                    (qty / rule.giftThreshold) * rule.giftQuantity
                } else 0
                val line = InvoiceLine(
                    planName = plan.planName,
                    system = plan.system,
                    quantity = qty,
                    giftQuantity = gifts,
                    unitPriceMinor = unitPrice,
                    totalMinor = unitPrice * qty
                )
                vm.recordDelivery(shop, listOf(line), etNote.text.toString().trim()) {}
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    fun showShopMovementDialog(
        context: Context,
        vm: PortalViewModel,
        shops: List<GroceryShopEntity>,
        preselectedShop: GroceryShopEntity? = null,
        defaultKind: String = "credit"
    ) {
        if (shops.isEmpty()) {
            Toast.makeText(context, "أضف بقالة أولاً", Toast.LENGTH_SHORT).show()
            return
        }
        val box = container(context)
        val shopSpinner = Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, shops.map { it.name })
            preselectedShop?.let { s ->
                val idx = shops.indexOfFirst { it.id == s.id }
                if (idx >= 0) setSelection(idx)
            }
        }
        val kinds = listOf("credit" to "تحصيل من البقالة (له)", "payment" to "دفعة على البقالة (عليه)", "return" to "مرتجع كروت")
        val kindSpinner = Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, kinds.map { it.second })
            val idx = kinds.indexOfFirst { it.first == defaultKind }
            if (idx >= 0) setSelection(idx)
        }
        val etAmount = inputField(context, "المبلغ", inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etNote = inputField(context, "البيان / الملاحظة")
        box.addView(shopSpinner)
        box.addView(kindSpinner)
        box.addView(etAmount)
        box.addView(etNote)

        MaterialAlertDialogBuilder(context)
            .setTitle("تسجيل قيد مالي / مرتجع")
            .setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                val shop = shops[shopSpinner.selectedItemPosition]
                val kind = kinds[kindSpinner.selectedItemPosition].first
                val amountMinor = MoneyFormat.parseToMinor(etAmount.text.toString())
                if (amountMinor == null || amountMinor <= 0L) {
                    Toast.makeText(context, "أدخل مبلغاً صحيحاً", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                vm.recordShopMovement(shop, kind, amountMinor, etNote.text.toString().trim())
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    fun showRemittanceDialog(context: Context, vm: PortalViewModel) {
        val box = container(context)
        val etAmount = inputField(context, "المبلغ", inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etProvider = inputField(context, "جهة التحويل (مثال: الكريمي / نقداً)")
        val etReference = inputField(context, "رقم السند / المرجع")
        val etNote = inputField(context, "ملاحظات")
        box.addView(etAmount)
        box.addView(etProvider)
        box.addView(etReference)
        box.addView(etNote)

        MaterialAlertDialogBuilder(context)
            .setTitle("تسجيل حوالة / سداد للمالك")
            .setView(box)
            .setPositiveButton("إرسال") { _, _ ->
                val amount = MoneyFormat.parseToMinor(etAmount.text.toString())
                if (amount == null || amount <= 0L) {
                    Toast.makeText(context, "أدخل مبلغاً صحيحاً", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                vm.requestRemittance(
                    amountMinor = amount,
                    provider = etProvider.text.toString().trim().ifBlank { "نقداً" },
                    reference = etReference.text.toString().trim(),
                    note = etNote.text.toString().trim()
                )
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    fun showExpenseDialog(context: Context, vm: PortalViewModel) {
        val box = container(context)
        val buckets = listOf("owner" to "مصروف على حساب المالك", "personal" to "مصروف شخصي (محلي)")
        val bucketSpinner = Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, buckets.map { it.second })
        }
        val etAmount = inputField(context, "المبلغ", inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val etNote = inputField(context, "وصف المصروف")
        val today = runCatching { LocalDate.now().toString() }.getOrDefault("2026-01-01")
        val etDate = inputField(context, "التاريخ (YYYY-MM-DD)", today)
        box.addView(bucketSpinner)
        box.addView(etAmount)
        box.addView(etNote)
        box.addView(etDate)

        MaterialAlertDialogBuilder(context)
            .setTitle("تسجيل مصروف")
            .setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                val amount = MoneyFormat.parseToMinor(etAmount.text.toString())
                if (amount == null || amount <= 0L) {
                    Toast.makeText(context, "أدخل مبلغاً صحيحاً", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val bucket = buckets[bucketSpinner.selectedItemPosition].first
                vm.saveExpense(bucket, amount, etNote.text.toString().trim(), etDate.text.toString().trim())
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    fun showUrgentDispenseDialog(context: Context, vm: PortalViewModel, vouchers: List<VoucherItemEntity>) {
        val available = vouchers.filter { it.status == "available" }
        if (available.isEmpty()) {
            Toast.makeText(context, "لا توجد كروت متاحة حالياً في العهدة", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = available.take(30).map { "${it.planName} · ${it.username} (${MoneyFormat.formatMinor(it.priceMinor)})" }.toTypedArray()
        MaterialAlertDialogBuilder(context)
            .setTitle("اختر كرتاً للصرف الطارئ")
            .setItems(labels) { _, which ->
                val chosen = available[which]
                vm.dispenseUrgentVoucher(chosen) {
                    showVoucherCodeDialog(context, chosen)
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    fun showGroceryOrderDialog(context: Context, vm: PortalViewModel, prices: List<GroceryPriceEntity>) {
        val box = container(context)
        val etPlan = inputField(
            context,
            "اسم الفئة / الباقة",
            prices.firstOrNull()?.planName.orEmpty()
        )
        val etSystem = inputField(
            context,
            "النظام (usermanager أو hotspot)",
            prices.firstOrNull()?.system ?: "usermanager"
        )
        val etQty = inputField(context, "الكمية المطلوبة", "10", InputType.TYPE_CLASS_NUMBER)
        val etNote = inputField(context, "ملاحظات للموزع")
        box.addView(etPlan)
        box.addView(etSystem)
        box.addView(etQty)
        box.addView(etNote)

        MaterialAlertDialogBuilder(context)
            .setTitle("طلب دفعة كروت جديدة")
            .setView(box)
            .setPositiveButton("إرسال الطلب") { _, _ ->
                val plan = etPlan.text.toString().trim()
                val qty = MoneyFormat.normalizeAsciiDigits(etQty.text.toString()).toIntOrNull() ?: 0
                if (plan.isBlank() || qty <= 0) {
                    Toast.makeText(context, "أدخل اسم الباقة والكمية", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val sys = etSystem.text.toString().trim().ifBlank { "usermanager" }
                val price = prices.firstOrNull { it.planName == plan && it.system == sys }?.unitPriceMinor ?: 0L
                val line = InvoiceLine(plan, sys, qty, 0, price, price * qty)
                vm.submitGroceryOrder(listOf(line), etNote.text.toString().trim())
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    fun showAddRouterDialog(context: Context, vm: PortalViewModel) {
        val box = container(context)
        val etName = inputField(context, "اسم الراوتر (اختياري)")
        val etHost = inputField(context, "عنوان IP أو النطاق")
        val etPort = inputField(context, "المنفذ (8728 أو 8729)", "8728", InputType.TYPE_CLASS_NUMBER)
        val etUser = inputField(context, "اسم المستخدم")
        val etPass = inputField(context, "كلمة المرور", inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val cbTls = CheckBox(context).apply { text = "استخدام API-SSL (TLS)" }
        box.addView(etName)
        box.addView(etHost)
        box.addView(etPort)
        box.addView(etUser)
        box.addView(etPass)
        box.addView(cbTls)

        MaterialAlertDialogBuilder(context)
            .setTitle("إضافة وفحص راوتر MikroTik")
            .setView(box)
            .setPositiveButton("اتصال وحفظ") { _, _ ->
                val host = etHost.text.toString().trim()
                val port = MoneyFormat.normalizeAsciiDigits(etPort.text.toString()).toIntOrNull() ?: 8728
                val user = etUser.text.toString().trim()
                val pass = etPass.text.toString()
                if (host.isBlank() || user.isBlank()) {
                    Toast.makeText(context, "أدخل عنوان الراوتر واسم المستخدم", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                vm.saveRouterProfile(
                    name = etName.text.toString().trim(),
                    host = host,
                    port = port,
                    username = user,
                    password = pass,
                    useTls = cbTls.isChecked,
                    system = "auto"
                )
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    fun showShopStatementDialog(
        context: Context,
        shop: GroceryShopEntity,
        movements: List<LedgerMovementEntity>,
        currency: String
    ) {
        val shopMoves = movements.filter { it.groceryId == shop.id }
        val text = if (shopMoves.isEmpty()) {
            "الرصيد الحالي: ${MoneyFormat.formatMinor(shop.balanceMinor, currency)}\nلا توجد حركات مسجلة."
        } else {
            buildString {
                appendLine("الرصيد الحالي: ${MoneyFormat.formatMinor(shop.balanceMinor, currency)}")
                appendLine()
                shopMoves.take(25).forEach { m ->
                    appendLine("• ${PdfStatementExporter.movementKindLabel(m.kind)}: ${MoneyFormat.formatMinor(m.amountMinor, currency)} (${m.occurredAt})")
                    if (m.note.isNotBlank()) appendLine("  ${m.note}")
                }
            }
        }
        MaterialAlertDialogBuilder(context)
            .setTitle("كشف حساب · ${shop.name}")
            .setMessage(text)
            .setPositiveButton("تصدير PDF") { _, _ ->
                runCatching {
                    val file = PdfStatementExporter.exportStatementPdf(
                        context = context,
                        title = "كشف حساب البقالة",
                        accountName = shop.name,
                        currency = currency,
                        movements = shopMoves,
                        closingBalanceMinor = shop.balanceMinor
                    )
                    PdfStatementExporter.shareFile(context, file, "application/pdf", "مشاركة كشف الحساب PDF")
                }.onFailure {
                    Toast.makeText(context, "فشل التصدير: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    fun showVoucherCodeDialog(context: Context, voucher: VoucherItemEntity) {
        val summary = buildString {
            appendLine("الباقة: ${voucher.planName} (${voucher.system})")
            appendLine("رقم الكرت: ${voucher.username}")
            if (voucher.password.isNotBlank()) appendLine("كلمة المرور: ${voucher.password}")
            if (voucher.serialNumber.isNotBlank()) appendLine("المتسلسل: ${voucher.serialNumber}")
            appendLine("السعر: ${MoneyFormat.formatMinor(voucher.priceMinor)}")
        }
        MaterialAlertDialogBuilder(context)
            .setTitle("تم صرف الكرت بنجاح")
            .setMessage(summary)
            .setPositiveButton("نسخ") { _, _ ->
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("voucher", voucher.username))
                Toast.makeText(context, "تم نسخ رقم الكرت", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("مشاركة") { _, _ ->
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, summary)
                }
                context.startActivity(Intent.createChooser(intent, "مشاركة الكرت"))
            }
            .setNegativeButton("تم", null)
            .show()
    }
}
