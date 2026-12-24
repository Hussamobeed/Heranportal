package com.saba.portal.ui

import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.saba.portal.R
import com.saba.portal.data.local.GroceryShopEntity
import com.saba.portal.data.local.LedgerMovementEntity
import com.saba.portal.databinding.DialogAccountingEntryBinding
import com.saba.portal.databinding.DialogConfirmMovementBinding
import com.saba.portal.domain.MoneyFormat
import kotlin.math.abs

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

        val binding = DialogAccountingEntryBinding.inflate(LayoutInflater.from(context))
        var selectedShop: GroceryShopEntity? = preselectedShop

        if (preselectedShop != null) {
            binding.tilShopPicker.visibility = View.GONE
            binding.tvSelectedShopLabel.visibility = View.VISIBLE
            binding.tvSelectedShopLabel.text = "البقالة: ${preselectedShop.name}"
        } else {
            data class ShopPickerItem(val shop: GroceryShopEntity, val label: String) {
                override fun toString(): String = label
            }
            val baseLabels = shops.map { shop ->
                if (shop.phone.isNotBlank()) "${shop.name} (${shop.phone})" else shop.name
            }
            val dupCounts = baseLabels.groupingBy { it }.eachCount()
            val items = shops.mapIndexed { idx, shop ->
                val base = baseLabels[idx]
                val uniqueLabel = if ((dupCounts[base] ?: 0) > 1) {
                    val suffix = shop.accountCode.ifBlank { shop.id.take(6) }
                    "$base · $suffix"
                } else {
                    base
                }
                ShopPickerItem(shop, uniqueLabel)
            }
            val adapter = ArrayAdapter(context, android.R.layout.simple_dropdown_item_1line, items)
            binding.actvShopPicker.setAdapter(adapter)
            binding.actvShopPicker.setText("", false) // Starts EMPTY — user must choose

            binding.actvShopPicker.setOnItemClickListener { _, _, position, _ ->
                val picked = adapter.getItem(position)
                selectedShop = picked?.shop
                binding.tilShopPicker.error = null
            }
            binding.actvShopPicker.setOnClickListener {
                binding.actvShopPicker.showDropDown()
            }
            binding.actvShopPicker.setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) binding.actvShopPicker.showDropDown()
            }
            binding.actvShopPicker.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    val txt = s?.toString()?.trim().orEmpty()
                    if (selectedShop != null && items.firstOrNull { it.shop.id == selectedShop?.id }?.label == txt) {
                        binding.tilShopPicker.error = null
                        return
                    }
                    val exactMatches = items.filter { it.label == txt }
                    selectedShop = if (exactMatches.size == 1) exactMatches[0].shop else null
                    if (selectedShop != null) {
                        binding.tilShopPicker.error = null
                    }
                }
            })
        }

        val entryDialog = MaterialAlertDialogBuilder(context)
            .setTitle(accountingKindLabel(fixedKind))
            .setView(binding.root)
            .setPositiveButton("حفظ", null)
            .setNegativeButton("إلغاء", null)
            .create()

        entryDialog.setOnShowListener {
            entryDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val targetShop = selectedShop
                if (targetShop == null) {
                    binding.tilShopPicker.error = "اختر البقالة من القائمة أولاً"
                    binding.actvShopPicker.requestFocus()
                    binding.actvShopPicker.showDropDown()
                    return@setOnClickListener
                }
                val amountMinor = MoneyFormat.parseToMinor(binding.etAmount.text.toString())
                if (amountMinor == null || amountMinor <= 0L) {
                    binding.tilAmount.error = "أدخل مبلغاً صحيحاً"
                    binding.etAmount.requestFocus()
                    return@setOnClickListener
                }
                binding.tilAmount.error = null
                val note = binding.etNote.text.toString().trim()

                showColoredConfirmDialog(
                    context = context,
                    shop = targetShop,
                    kind = fixedKind,
                    amountMinor = amountMinor,
                    note = note
                ) {
                    entryDialog.dismiss()
                    vm.recordShopMovement(
                        shop = targetShop,
                        kind = fixedKind,
                        amountMinor = amountMinor,
                        note = note,
                        onSaved = onSaved
                    )
                }
            }
        }
        entryDialog.show()
    }

    private fun showColoredConfirmDialog(
        context: Context,
        shop: GroceryShopEntity,
        kind: String,
        amountMinor: Long,
        note: String,
        onConfirm: () -> Unit
    ) {
        val b = DialogConfirmMovementBinding.inflate(LayoutInflater.from(context))
        val cur = shop.currency
        val (bgRes, fgRes, btnRes) = when (kind) {
            "credit" -> Triple(R.color.m3_secondary_container, R.color.m3_on_secondary_container, R.color.m3_secondary)
            "return" -> Triple(R.color.m3_tertiary_container, R.color.m3_on_tertiary_container, R.color.m3_tertiary)
            else -> Triple(R.color.m3_error_container, R.color.m3_error, R.color.m3_error)
        }
        val bgColor = ContextCompat.getColor(context, bgRes)
        val fgColor = ContextCompat.getColor(context, fgRes)
        val btnColor = ContextCompat.getColor(context, btnRes)

        b.confirmHeaderBanner.setBackgroundColor(bgColor)
        b.tvConfirmTitle.text = "تأكيد ${accountingKindLabel(kind)}"
        b.tvConfirmTitle.setTextColor(fgColor)
        b.tvConfirmAmount.text = MoneyFormat.formatMinor(amountMinor, cur)
        b.tvConfirmAmount.setTextColor(fgColor)
        b.tvConfirmShop.text = "البقالة: ${shop.name}"

        if (note.isNotBlank()) {
            b.tvConfirmNote.visibility = View.VISIBLE
            b.tvConfirmNote.text = "الوصف: $note"
        } else {
            b.tvConfirmNote.visibility = View.GONE
        }

        val delta = if (kind == "credit" || kind == "return") -amountMinor else amountMinor
        val afterMinor = shop.balanceMinor + delta
        val fmtBal = { v: Long ->
            when {
                v > 0L -> "عليه ${MoneyFormat.formatMinor(v, cur)}"
                v < 0L -> "له ${MoneyFormat.formatMinor(abs(v), cur)}"
                else -> "مصفّى"
            }
        }
        b.tvConfirmBalanceChange.text = "الرصيد: ${fmtBal(shop.balanceMinor)}  ←  ${fmtBal(afterMinor)}"

        val confirmDialog = MaterialAlertDialogBuilder(context)
            .setView(b.root)
            .setPositiveButton("تأكيد وحفظ") { _, _ -> onConfirm() }
            .setNegativeButton("رجوع للتعديل", null)
            .create()

        confirmDialog.setOnShowListener {
            val pos = confirmDialog.getButton(AlertDialog.BUTTON_POSITIVE)
            pos.setBackgroundColor(btnColor)
            pos.setTextColor(ContextCompat.getColor(context, R.color.m3_on_primary))
        }
        confirmDialog.show()
    }
}
