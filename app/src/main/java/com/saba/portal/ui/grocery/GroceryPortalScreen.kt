package com.saba.portal.ui.grocery

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.saba.portal.data.local.*
import com.saba.portal.domain.InvoiceLine
import com.saba.portal.domain.MoneyFormat
import com.saba.portal.export.PdfStatementExporter
import com.saba.portal.ui.components.*
import com.saba.portal.ui.distributor.OrderStatusChip
import com.saba.portal.ui.distributor.formatCardShareText
import com.saba.portal.ui.theme.SabaColors
import java.time.Instant

@Composable
fun GroceryAccountScreen(
    account: SavedAccountEntity,
    shop: GroceryShopEntity?,
    movements: List<LedgerMovementEntity>,
    pendingOutboxCount: Int,
    busy: Boolean,
    onSyncNow: () -> Unit
) {
    val context = LocalContext.current
    var filterTab by remember { mutableIntStateOf(0) }
    var expandedInvoice by remember { mutableStateOf<LedgerMovementEntity?>(null) }

    val currency = shop?.currency ?: account.currency
    val balanceMinor = shop?.balanceMinor ?: 0L
    val filteredMovements = remember(movements, filterTab) {
        when (filterTab) {
            1 -> movements.filter { it.kind == "delivery" }
            2 -> movements.filter { it.kind == "credit" || it.kind == "payment" }
            3 -> movements.filter { it.kind == "return" || it.kind == "adjustment" || it.kind == "settlement" || it.kind == "opening" }
            else -> movements
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SyncStatusBanner(
                pendingCount = pendingOutboxCount,
                syncing = busy,
                lastSyncLabel = if (account.lastSyncAt > 0L) {
                    "آخر مزامنة: ${Instant.ofEpochMilli(account.lastSyncAt).toString().take(16).replace('T', ' ')}"
                } else "لم تتم المزامنة بعد",
                onSyncNow = onSyncNow
            )
        }

        item {
            ElevatedCard(shape = RoundedCornerShape(18.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(shop?.name ?: account.displayName, style = MaterialTheme.typography.titleLarge)
                            Text("معرّف الحساب: ${account.accountCode}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("المورّد: ${shop?.notes?.ifBlank { account.networkName } ?: account.networkName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        BalanceBadge(balanceMinor, currency)
                    }
                }
            }
        }

        item {
            ScrollableTabRow(selectedTabIndex = filterTab, edgePadding = 0.dp) {
                Tab(selected = filterTab == 0, onClick = { filterTab = 0 }, text = { Text("الكل") })
                Tab(selected = filterTab == 1, onClick = { filterTab = 1 }, text = { Text("فواتير تسليم") })
                Tab(selected = filterTab == 2, onClick = { filterTab = 2 }, text = { Text("سداد وتحصيل") })
                Tab(selected = filterTab == 3, onClick = { filterTab = 3 }, text = { Text("مرتجع وتصحيحات") })
            }
        }

        if (filteredMovements.isEmpty()) {
            item {
                EmptyPlaceholder("لا توجد حركات مطابقة", "حدّث الصفحة لعرض الحركات والفواتير", Icons.Rounded.ReceiptLong)
            }
        } else {
            items(filteredMovements, key = { it.id }) { m ->
                ElevatedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (m.kind == "delivery") expandedInvoice = m
                        },
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(PdfStatementExporter.movementKindLabel(m.kind), style = MaterialTheme.typography.titleMedium)
                            Text(MoneyFormat.formatMinor(m.amountMinor, currency), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Text(m.occurredAt.take(16).replace('T', ' '), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (m.note.isNotBlank()) Text(m.note, style = MaterialTheme.typography.bodySmall)
                        if (m.kind == "delivery") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { expandedInvoice = m }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                    Text("تفاصيل الفاتورة")
                                }
                                TextButton(
                                    onClick = {
                                        val file = PdfStatementExporter.exportInvoicePdf(context, shop?.name ?: account.displayName, currency, m)
                                        PdfStatementExporter.shareFile(context, file, "application/pdf", "مشاركة الفاتورة PDF")
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp)
                                ) {
                                    Icon(Icons.Rounded.PictureAsPdf, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("تنزيل PDF")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    expandedInvoice?.let { inv ->
        val lines = remember(inv.linesJson) { InvoiceLine.listFromJson(inv.linesJson) }
        AlertDialog(
            onDismissRequest = { expandedInvoice = null },
            title = { Text("تفاصيل الفاتورة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("التاريخ: ${inv.occurredAt.take(16).replace('T', ' ')}", style = MaterialTheme.typography.bodySmall)
                    lines.forEach { l ->
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("${l.planName} (${l.system})", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "الكمية: ${l.quantity}${if (l.giftQuantity > 0) " · هدية مجانية: ${l.giftQuantity}" else ""}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    "سعر الوحدة: ${MoneyFormat.formatMinor(l.unitPriceMinor, currency)} · الإجمالي: ${MoneyFormat.formatMinor(l.totalMinor, currency)}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                    Text(
                        "إجمالي الفاتورة: ${MoneyFormat.formatMinor(inv.amountMinor, currency)}",
                        style = MaterialTheme.typography.titleMedium,
                        color = SabaColors.Primary
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val file = PdfStatementExporter.exportInvoicePdf(context, shop?.name ?: account.displayName, currency, inv)
                    PdfStatementExporter.shareFile(context, file, "application/pdf", "مشاركة الفاتورة PDF")
                }) { Text("تنزيل PDF") }
            },
            dismissButton = {
                TextButton(onClick = { expandedInvoice = null }) { Text("إغلاق") }
            }
        )
    }
}

@Composable
fun GroceryPosSellScreen(
    currency: String,
    vouchers: List<VoucherItemEntity>,
    onSellVoucher: (VoucherItemEntity) -> Unit
) {
    val context = LocalContext.current
    val available = remember(vouchers) { vouchers.filter { it.status == "available" } }
    val soldCount = remember(vouchers) { vouchers.count { it.status == "sold" } }
    val grouped = remember(available) { available.groupBy { it.planName } }
    var lastSold by remember { mutableStateOf<VoucherItemEntity?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ElevatedCard(shape = RoundedCornerShape(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("نقطة بيع الكروت (POS)", style = MaterialTheme.typography.titleLarge)
                        Text("متاح للبيع: ${available.size} كرت · مباع: $soldCount", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Rounded.PointOfSale, contentDescription = null, tint = SabaColors.Emerald, modifier = Modifier.size(32.dp))
                }
            }
        }

        if (grouped.isEmpty()) {
            item {
                EmptyPlaceholder("لا توجد كروت جاهزة للبيع", "اطلب كروت جديدة من تبويب الطلبات أو زامن الحساب", Icons.Rounded.ConfirmationNumber)
            }
        } else {
            items(grouped.entries.toList(), key = { it.key }) { (plan, list) ->
                val nextCard = list.first()
                ElevatedCard(shape = RoundedCornerShape(16.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(plan, style = MaterialTheme.typography.titleMedium)
                            Text("المتبقي: ${list.size} · ${MoneyFormat.formatMinor(nextCard.priceMinor, currency)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(
                            onClick = {
                                onSellVoucher(nextCard)
                                lastSold = nextCard
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Sell, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("بيع كرت")
                        }
                    }
                }
            }
        }
    }

    lastSold?.let { v ->
        AlertDialog(
            onDismissRequest = { lastSold = null },
            title = { Text("تم بيع الكرت") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("الفئة: ${v.planName}", style = MaterialTheme.typography.labelLarge)
                    Text("اسم المستخدم: ${v.username}", style = MaterialTheme.typography.titleMedium)
                    if (v.password.isNotBlank()) Text("كلمة المرور: ${v.password}", style = MaterialTheme.typography.bodyMedium)
                    if (v.serialNumber.isNotBlank()) Text("التسلسل: ${v.serialNumber}", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { copyText(context, "بيانات الكرت", formatCardShareText(v)) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("نسخ")
                        }
                        Button(onClick = { shareText(context, "إرسال الكرت", formatCardShareText(v)) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Share, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("مشاركة")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { lastSold = null }) { Text("تم") }
            }
        )
    }
}

@Composable
fun GroceryOrdersScreen(
    currency: String,
    catalogue: List<GroceryPriceEntity>,
    orders: List<GroceryOrderEntity>,
    onSubmitOrder: (List<InvoiceLine>, String) -> Unit
) {
    var subTab by remember { mutableIntStateOf(0) }
    val quantities = remember { mutableStateMapOf<String, String>() }
    var note by remember { mutableStateOf("") }

    val selectedLines = catalogue.mapNotNull { c ->
        val qty = MoneyFormat.normalizeAsciiDigits(quantities[c.planName].orEmpty()).toIntOrNull() ?: 0
        if (qty <= 0) null
        else {
            val gifts = if (c.giftThreshold > 0 && c.giftQuantity > 0) (qty / c.giftThreshold) * c.giftQuantity else 0
            InvoiceLine(
                planName = c.planName,
                system = c.system,
                quantity = qty,
                giftQuantity = gifts,
                unitPriceMinor = c.unitPriceMinor,
                totalMinor = qty * c.unitPriceMinor
            )
        }
    }
    val totalMinor = selectedLines.sumOf { it.totalMinor }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = subTab) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("طلب كروت") })
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("طلباتي (${orders.size})") })
        }

        if (subTab == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (catalogue.isEmpty()) {
                    item {
                        EmptyPlaceholder("لا توجد باقات متاحة للطلب", "اطلب من المالك أو الموزع ربط الباقات بحسابك ثم زامن", Icons.Rounded.ShoppingBag)
                    }
                } else {
                    items(catalogue, key = { it.id }) { p ->
                        ElevatedCard(shape = RoundedCornerShape(14.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(p.planName, style = MaterialTheme.typography.titleMedium)
                                    Text("سعر الوحدة: ${MoneyFormat.formatMinor(p.unitPriceMinor, currency)}", style = MaterialTheme.typography.bodySmall)
                                    if (p.giftThreshold > 0 && p.giftQuantity > 0) {
                                        Text("هدية: ${p.giftQuantity} لكل ${p.giftThreshold}", style = MaterialTheme.typography.bodySmall, color = SabaColors.Emerald)
                                    }
                                }
                                OutlinedTextField(
                                    value = quantities[p.planName].orEmpty(),
                                    onValueChange = { quantities[p.planName] = it },
                                    label = { Text("الكمية") },
                                    singleLine = true,
                                    modifier = Modifier.width(96.dp)
                                )
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            label = { Text("ملاحظة للمورد (اختياري)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item {
                        ElevatedCard(shape = RoundedCornerShape(16.dp)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("إجمالي الطلب", style = MaterialTheme.typography.titleMedium)
                                    Text(MoneyFormat.formatMinor(totalMinor, currency), style = MaterialTheme.typography.titleLarge, color = SabaColors.Primary)
                                }
                                Button(
                                    onClick = {
                                        onSubmitOrder(selectedLines, note)
                                        quantities.clear()
                                        note = ""
                                        subTab = 1
                                    },
                                    enabled = selectedLines.isNotEmpty(),
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.Send, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("إرسال طلب")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (orders.isEmpty()) {
                    item {
                        EmptyPlaceholder("لا توجد طلبات مسجلة", "أنشئ طلباً جديداً من تبويب «طلب كروت»", Icons.Rounded.Inbox)
                    }
                } else {
                    items(orders, key = { it.id }) { o ->
                        val lines = remember(o.itemsJson) { InvoiceLine.listFromJson(o.itemsJson) }
                        ElevatedCard(shape = RoundedCornerShape(14.dp)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(o.createdAt.take(16).replace('T', ' '), style = MaterialTheme.typography.bodySmall)
                                    OrderStatusChip(o.status)
                                }
                                lines.forEach { l ->
                                    Text("• ${l.planName}: ${l.quantity} كرت", style = MaterialTheme.typography.bodySmall)
                                }
                                Text("الإجمالي: ${MoneyFormat.formatMinor(o.totalMinor, currency)}", style = MaterialTheme.typography.labelLarge)
                                if (o.rejectionReason.isNotBlank()) {
                                    Text("سبب الرفض: ${o.rejectionReason}", style = MaterialTheme.typography.bodySmall, color = SabaColors.Crimson)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
