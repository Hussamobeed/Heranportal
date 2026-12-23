package com.saba.portal.ui

import android.content.Context
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.saba.portal.data.local.GroceryShopEntity
import com.saba.portal.data.local.LedgerMovementEntity
import com.saba.portal.domain.MoneyFormat

object PortalDialogs {

    private val notifyOptions = listOf(
        "none" to "بدون إشعار تلقائي",
        "sms" to "إرسال رسالة SMS تلقائياً",
        "whatsapp" to "إرسال رسالة واتساب تلقائياً"
    )

    fun accountingKindLabel(kind: String): String = when (kind) {
        "payment" -> "قيد مالي عليه"
        "credit" -> "قيد مالي له"
        "return" -> "مرتجع كروت"
        "delivery" -> "تسليم كروت"
        "opening" -> "رصيد افتتاحي"
        "settlement" -> "تصفية رصيد"
        "adjustment" -> "تسوية"
        else -> kind
    }

    private fun container(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val pad = (20 * context.resources.displayMetrics.density).toInt()
        setPadding(pad, pad / 2, pad, pad / 4)
    }

    private fun label(context: Context, text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 12f
        val topPad = (8 * context.resources.displayMetrics.density).toInt()
        setPadding(0, topPad, 0, 2)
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
        val etName = inputField(context, "اسم البقالة")
        val etPhone = inputField(context, "رقم الهاتف (لإرسال SMS أو واتساب)", inputType = InputType.TYPE_CLASS_PHONE)
        val etNotes = inputField(context, "ملاحظات (اختياري)")
        val notifySpinner = Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, notifyOptions.map { it.second })
        }
        box.addView(label(context, "اسم البقالة"))
        box.addView(etName)
        box.addView(label(context, "رقم الهاتف"))
        box.addView(etPhone)
        box.addView(label(context, "إرسال إشعار عند كل حركة مالية"))
        box.addView(notifySpinner)
        box.addView(label(context, "ملاحظات"))
        box.addView(etNotes)

        MaterialAlertDialogBuilder(context)
            .setTitle("إضافة بقالة جديدة")
            .setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                val name = etName.text.toString().trim()
                val phone = etPhone.text.toString().trim()
                val channel = notifyOptions[notifySpinner.selectedItemPosition].first
                if (name.isBlank()) {
                    Toast.makeText(context, "أدخل اسم البقالة", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (channel != "none" && phone.isBlank()) {
                    Toast.makeText(context, "أدخل رقم هاتف البقالة لتفعيل الإشعارات", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                vm.createShop(name, phone, etNotes.text.toString().trim(), channel)
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    fun showEditShopDialog(context: Context, vm: PortalViewModel, shop: GroceryShopEntity) {
        val box = container(context)
        val etName = inputField(context, "اسم البقالة", shop.name)
        val etPhone = inputField(context, "رقم الهاتف", shop.phone, InputType.TYPE_CLASS_PHONE)
        val etNotes = inputField(context, "ملاحظات (اختياري)", shop.notes)
        val notifySpinner = Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, notifyOptions.map { it.second })
            val idx = notifyOptions.indexOfFirst { it.first == shop.notifyChannel }
            if (idx >= 0) setSelection(idx)
        }
        box.addView(label(context, "اسم البقالة"))
        box.addView(etName)
        box.addView(label(context, "رقم الهاتف"))
        box.addView(etPhone)
        box.addView(label(context, "طريقة إرسال الإشعار التلقائي"))
        box.addView(notifySpinner)
        box.addView(label(context, "ملاحظات"))
        box.addView(etNotes)

        MaterialAlertDialogBuilder(context)
            .setTitle("تعديل البقالة والإشعارات")
            .setView(box)
            .setPositiveButton("حفظ التغييرات") { _, _ ->
                val name = etName.text.toString().trim()
                val phone = etPhone.text.toString().trim()
                val channel = notifyOptions[notifySpinner.selectedItemPosition].first
                if (name.isBlank()) {
                    Toast.makeText(context, "أدخل اسم البقالة", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (channel != "none" && phone.isBlank()) {
                    Toast.makeText(context, "أدخل رقم هاتف البقالة لتفعيل الإشعارات", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                vm.updateShop(shop, name, phone, etNotes.text.toString().trim(), channel)
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    fun showAccountingEntryDialog(
        context: Context,
        vm: PortalViewModel,
        shops: List<GroceryShopEntity>,
        fixedKind: String,
        preselectedShop: GroceryShopEntity? = null,
        onSaved: (GroceryShopEntity, LedgerMovementEntity) -> Unit = { _, _ -> }
    ) {
        if (shops.isEmpty() && preselectedShop == null) {
            Toast.makeText(context, "أضف بقالة أولاً", Toast.LENGTH_SHORT).show()
            return
        }
        val box = container(context)
        val shopSpinner = if (preselectedShop == null) {
            Spinner(context).apply {
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, shops.map { it.name })
            }
        } else null

        if (shopSpinner != null) {
            box.addView(label(context, "اختر البقالة"))
            box.addView(shopSpinner)
        } else if (preselectedShop != null) {
            box.addView(label(context, "البقالة: ${preselectedShop.name}"))
        }

        val etAmount = inputField(
            context,
            "المبلغ",
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        val etNote = inputField(context, "الوصف (اختياري)")
        box.addView(label(context, "المبلغ"))
        box.addView(etAmount)
        box.addView(label(context, "الوصف (اختياري - يُدرج في الرسالة إن وُجد)"))
        box.addView(etNote)

        MaterialAlertDialogBuilder(context)
            .setTitle(accountingKindLabel(fixedKind))
            .setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                val targetShop = preselectedShop ?: shops[shopSpinner!!.selectedItemPosition]
                val amountMinor = MoneyFormat.parseToMinor(etAmount.text.toString())
                if (amountMinor == null || amountMinor <= 0L) {
                    Toast.makeText(context, "أدخل مبلغاً صحيحاً", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                vm.recordShopMovement(
                    shop = targetShop,
                    kind = fixedKind,
                    amountMinor = amountMinor,
                    note = etNote.text.toString().trim(),
                    onSaved = onSaved
                )
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }
}
