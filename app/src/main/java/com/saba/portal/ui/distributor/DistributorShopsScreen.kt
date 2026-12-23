package com.saba.portal.ui.distributor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.saba.portal.ui.components.BalanceBadge
import com.saba.portal.ui.components.EmptyPlaceholder
import com.saba.portal.ui.theme.SabaColors
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DistributorShopsScreen(
    currency: String,
    shops: List<GroceryShopEntity>,
    prices: List<GroceryPriceEntity>,
    custodyPlans: List<CustodyPlanEntity>,
    movements: List<LedgerMovementEntity>,
    orders: List<GroceryOrderEntity>,
    initialShowOrders: Boolean = false,
    onCreateShop: (name: String, phone: String, notes: String) -> Unit,
    onSaveReminder: (GroceryShopEntity, String?, String) -> Unit,
    onRecordDelivery: (GroceryShopEntity, List<InvoiceLine>, String, (LedgerMovementEntity) -> Unit) -> Unit,
    onRecordMovement: (GroceryShopEntity, String, Long, String) -> Unit,
    onDecideOrder: (GroceryOrderEntity, String, String) -> Unit
) {
    val context = LocalContext.current
    var subTab by remember(initialShowOrders) { mutableIntStateOf(if (initialShowOrders) 1 else 0) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddShopDialog by remember { mutableStateOf(false) }
    var selectedShopId by remember { mutableStateOf<String?>(null) }
    var showDeliveryDialogFor by remember { mutableStateOf<GroceryShopEntity?>(null) }
    var showMovementDialogFor by remember { mutableStateOf<GroceryShopEntity?>(null) }
    var showReminderDialogFor by remember { mutableStateOf<GroceryShopEntity?>(null) }
    var rejectOrderDialog by remember { mutableStateOf<GroceryOrderEntity?>(null) }

    val selectedShop = shops.firstOrNull { it.id == selectedShopId }
    val filteredShops = remember(shops, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) shops
        else shops.filter { it.name.contains(q, ignoreCase = true) || it.phone.contains(q) }
    }
    val pendingOrdersCount = orders.count { it.status == "pending" || it.status == "read" }

    if (selectedShop != null) {
        val shopMovements = remember(movements, selectedShop.id) {
            movements.filter { it.groceryId == selectedShop.id }
        }
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text(selectedShop.name) },
                navigationIcon = {
                    IconButton(onClick = { selectedShopId = null }) {
                        Icon(Icons.Rounded.ArrowForward, contentDescription = "رجوع")
                    }
                },
                actions = {
                    IconButton(onClick = { showReminderDialogFor = selectedShop }) {
                        Icon(Icons.Rounded.Alarm, contentDescription = "موعد التحصيل")
                    }
                }
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    ElevatedCard(shape = RoundedCornerShape(16.dp)) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("رصيد البقالة", style = MaterialTheme.typography.bodySmall)
                                    if (selectedShop.phone.isNotBlank()) {
                                        Text("هاتف: ${selectedShop.phone}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (selectedShop.inviteCode.isNotBlank()) {
                                        Text("رمز الدعوة: ${selectedShop.inviteCode}", style = MaterialTheme.typography.bodySmall, color = SabaColors.Primary)
                                    }
                                }
                                BalanceBadge(selectedShop.balanceMinor, selectedShop.currency)
                            }
                            if (!selectedShop.collectionDueDate.isNullOrBlank()) {
                                Text(
                                    "موعد التحصيل: ${selectedShop.collectionDueDate} ${if (selectedShop.collectionNote.isNotBlank()) "· ${selectedShop.collectionNote}" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SabaColors.Amber
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = { showDeliveryDialogFor = selectedShop },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.AddShoppingCart, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("تسليم كروت")
                                }
                                OutlinedButton(
                                    onClick = { showMovementDialogFor = selectedShop },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.Payments, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("قيد / تحصيل")
                                }
                            }
                        }
                    }
                }

                item {
                    Text("حركات الحساب (${shopMovements.size})", style = MaterialTheme.typography.titleMedium)
                }

                if (shopMovements.isEmpty()) {
                    item {
                        EmptyPlaceholder("لا توجد حركات مسجلة", "ابدأ بتسليم كروت أو تسجيل تحصيل لهذه البقالة", Icons.Rounded.ReceiptLong)
                    }
                } else {
                    items(shopMovements, key = { it.id }) { m ->
                        ElevatedCard(shape = RoundedCornerShape(14.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(PdfStatementExporter.movementKindLabel(m.kind), style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${m.occurredAt.take(16).replace('T', ' ')} · ${if (m.syncState == "pending") "بانتظار المزامنة" else "متزامن"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (m.note.isNotBlank()) {
                                        Text(m.note, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        MoneyFormat.formatMinor(m.amountMinor, selectedShop.currency),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (m.kind == "delivery") {
                                        TextButton(
                                            onClick = {
                                                val file = PdfStatementExporter.exportInvoicePdf(context, selectedShop.name, selectedShop.currency, m)
                                                PdfStatementExporter.shareFile(context, file, "application/pdf", "مشاركة فاتورة التسليم")
                                            },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Icon(Icons.Rounded.PictureAsPdf, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("فاتورة PDF", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            TabRow(selectedTabIndex = subTab) {
                Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("البقالات (${shops.size})") })
                Tab(
                    selected = subTab == 1,
                    onClick = { subTab = 1 },
                    text = { Text(if (pendingOrdersCount > 0) "طلبات البقالات ($pendingOrdersCount)" else "طلبات البقالات") }
                )
            }

            if (subTab == 0) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("ابحث باسم البقالة أو الهاتف") },
                                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            FilledIconButton(onClick = { showAddShopDialog = true }) {
                                Icon(Icons.Rounded.Add, contentDescription = "إضافة بقالة")
                            }
                        }
                    }

                    if (filteredShops.isEmpty()) {
                        item {
                            EmptyPlaceholder("لا توجد بقالات مطابقة", "أضف بقالة جديدة أو زامن الحساب", Icons.Rounded.Storefront)
                        }
                    } else {
                        items(filteredShops, key = { it.id }) { shop ->
                            ElevatedCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedShopId = shop.id },
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(shop.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            buildString {
                                                if (shop.phone.isNotBlank()) append("${shop.phone} · ")
                                                append(if (shop.active) "نشطة" else "موقوفة")
                                                if (!shop.collectionDueDate.isNullOrBlank()) append(" · تحصيل ${shop.collectionDueDate}")
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    BalanceBadge(shop.balanceMinor, shop.currency)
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
                            EmptyPlaceholder("لا توجد طلبات بقالات", "ستظهر طلبات الكروت المرسلة من البقالات هنا", Icons.Rounded.Inbox)
                        }
                    } else {
                        items(orders, key = { it.id }) { order ->
                            val lines = remember(order.itemsJson) { InvoiceLine.listFromJson(order.itemsJson) }
                            ElevatedCard(shape = RoundedCornerShape(16.dp)) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(order.groceryName.ifBlank { "بقالة" }, style = MaterialTheme.typography.titleMedium)
                                        OrderStatusChip(order.status)
                                    }
                                    lines.forEach { l ->
                                        Text("• ${l.planName}: ${l.quantity} كرت (${MoneyFormat.formatMinor(l.totalMinor, currency)})", style = MaterialTheme.typography.bodySmall)
                                    }
                                    Text("الإجمالي: ${MoneyFormat.formatMinor(order.totalMinor, currency)}", style = MaterialTheme.typography.labelLarge)
                                    if (order.note.isNotBlank()) {
                                        Text("ملاحظة: ${order.note}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (order.status in listOf("pending", "read", "accepted", "preparing")) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                            if (order.status == "pending" || order.status == "read") {
                                                Button(
                                                    onClick = { onDecideOrder(order, "accepted", "") },
                                                    modifier = Modifier.weight(1f)
                                                ) { Text("قبول") }
                                            }
                                            if (order.status == "accepted" || order.status == "preparing") {
                                                Button(
                                                    onClick = {
                                                        val targetShop = shops.firstOrNull { it.id == order.groceryId }
                                                        if (targetShop != null && lines.isNotEmpty()) {
                                                            onRecordDelivery(targetShop, lines, "تنفيذ طلب #${order.id.take(6)}") {}
                                                        }
                                                        onDecideOrder(order, "delivered", "")
                                                    },
                                                    modifier = Modifier.weight(1f)
                                                ) { Text("تسليم") }
                                            }
                                            OutlinedButton(
                                                onClick = { rejectOrderDialog = order },
                                                modifier = Modifier.weight(1f)
                                            ) { Text("رفض", color = SabaColors.Crimson) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddShopDialog) {
        AddShopDialog(
            onDismiss = { showAddShopDialog = false },
            onSave = { name, phone, notes ->
                onCreateShop(name, phone, notes)
                showAddShopDialog = false
            }
        )
    }

    showDeliveryDialogFor?.let { shop ->
        val shopPrices = prices.filter { it.groceryId == shop.id }.ifEmpty {
            custodyPlans.map {
                GroceryPriceEntity(
                    id = it.id,
                    accountKey = shop.accountKey,
                    groceryId = shop.id,
                    planName = it.planName,
                    system = it.system,
                    unitPriceMinor = it.unitPriceMinor
                )
            }
        }
        ShopDeliveryDialog(
            shop = shop,
            plans = shopPrices,
            onDismiss = { showDeliveryDialogFor = null },
            onConfirm = { lines, note ->
                onRecordDelivery(shop, lines, note) { movement ->
                    val file = PdfStatementExporter.exportInvoicePdf(context, shop.name, shop.currency, movement)
                    PdfStatementExporter.shareFile(context, file, "application/pdf", "مشاركة فاتورة التسليم")
                }
                showDeliveryDialogFor = null
            }
        )
    }

    showMovementDialogFor?.let { shop ->
        ShopMovementDialog(
            shop = shop,
            onDismiss = { showMovementDialogFor = null },
            onConfirm = { kind, amountMinor, note ->
                onRecordMovement(shop, kind, amountMinor, note)
                showMovementDialogFor = null
            }
        )
    }

    showReminderDialogFor?.let { shop ->
        CollectionReminderDialog(
            shop = shop,
            onDismiss = { showReminderDialogFor = null },
            onSave = { due, note ->
                onSaveReminder(shop, due, note)
                showReminderDialogFor = null
            }
        )
    }

    rejectOrderDialog?.let { order ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { rejectOrderDialog = null },
            title = { Text("رفض الطلب") },
            text = {
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("سبب الرفض") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onDecideOrder(order, "rejected", reason)
                    rejectOrderDialog = null
                }) { Text("تأكيد الرفض") }
            },
            dismissButton = {
                TextButton(onClick = { rejectOrderDialog = null }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
fun OrderStatusChip(status: String) {
    val (label, bg, fg) = when (status) {
        "pending" -> Triple("بانتظار المورّد", SabaColors.AmberSoft, SabaColors.Amber)
        "read" -> Triple("تمت القراءة", SabaColors.PrimaryContainer, SabaColors.Primary)
        "accepted" -> Triple("مقبول", SabaColors.PrimaryContainer, SabaColors.Primary)
        "preparing" -> Triple("قيد التجهيز", SabaColors.IndigoSoft, SabaColors.Indigo)
        "delivered" -> Triple("تم التسليم", SabaColors.EmeraldSoft, SabaColors.Emerald)
        "rejected" -> Triple("مرفوض", SabaColors.CrimsonSoft, SabaColors.Crimson)
        else -> Triple(status, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
        Text(label, color = fg, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@Composable
private fun AddShopDialog(onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة بقالة جديدة") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("اسم البقالة") }, singleLine = true)
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("رقم الهاتف") }, singleLine = true)
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("ملاحظات (اختياري)") })
            }
        },
        confirmButton = {
            Button(onClick = { onSave(name, phone, notes) }, enabled = name.isNotBlank()) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
private fun ShopDeliveryDialog(
    shop: GroceryShopEntity,
    plans: List<GroceryPriceEntity>,
    onDismiss: () -> Unit,
    onConfirm: (List<InvoiceLine>, String) -> Unit
) {
    val quantities = remember { mutableStateMapOf<String, String>() }
    var note by remember { mutableStateOf("") }

    val selectedLines = plans.mapNotNull { p ->
        val qty = MoneyFormat.normalizeAsciiDigits(quantities[p.planName].orEmpty()).toIntOrNull() ?: 0
        if (qty <= 0) null
        else {
            val gifts = if (p.giftThreshold > 0 && p.giftQuantity > 0) (qty / p.giftThreshold) * p.giftQuantity else 0
            InvoiceLine(
                planName = p.planName,
                system = p.system,
                quantity = qty,
                giftQuantity = gifts,
                unitPriceMinor = p.unitPriceMinor,
                totalMinor = qty * p.unitPriceMinor
            )
        }
    }
    val totalMinor = selectedLines.sumOf { it.totalMinor }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تسليم كروت · ${shop.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (plans.isEmpty()) {
                    Text("لا توجد باقات مسعّرة متاحة. زامن العهد أولاً.")
                } else {
                    plans.forEach { p ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.planName, style = MaterialTheme.typography.titleMedium)
                                Text(MoneyFormat.formatMinor(p.unitPriceMinor, shop.currency), style = MaterialTheme.typography.bodySmall)
                            }
                            OutlinedTextField(
                                value = quantities[p.planName].orEmpty(),
                                onValueChange = { quantities[p.planName] = it },
                                label = { Text("العدد") },
                                singleLine = true,
                                modifier = Modifier.width(92.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("ملاحظات الفاتورة") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "الإجمالي: ${MoneyFormat.formatMinor(totalMinor, shop.currency)}",
                        style = MaterialTheme.typography.titleMedium,
                        color = SabaColors.Primary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedLines, note) },
                enabled = selectedLines.isNotEmpty()
            ) { Text("حفظ ومشاركة الفاتورة") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
private fun ShopMovementDialog(
    shop: GroceryShopEntity,
    onDismiss: () -> Unit,
    onConfirm: (kind: String, amountMinor: Long, note: String) -> Unit
) {
    val options = listOf(
        "credit" to "له / تحصيل",
        "payment" to "عليه / دفعة مالية",
        "return" to "مرتجع كروت",
        "opening" to "رصيد افتتاحي",
        "adjustment" to "تسوية / دين سابق",
        "settlement" to "تصفية الرصيد"
    )
    var selectedKind by remember { mutableStateOf("credit") }
    var amountText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val parsedAmount = MoneyFormat.parseToMinor(amountText) ?: 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("قيد مالي · ${shop.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                options.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        pair.forEach { (k, label) ->
                            FilterChip(
                                selected = selectedKind == k,
                                onClick = { selectedKind = k },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                if (selectedKind != "settlement") {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("المبلغ (${shop.currency})") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text(
                        "سيتم تسجيل قيد مقابل لرصيد ${MoneyFormat.formatMinor(shop.balanceMinor, shop.currency)} ليصبح الحساب متوازنًا.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("البيان / السبب") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedKind, parsedAmount, note) },
                enabled = (selectedKind == "settlement" && shop.balanceMinor != 0L) || parsedAmount > 0L
            ) { Text("حفظ القيد") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
private fun CollectionReminderDialog(
    shop: GroceryShopEntity,
    onDismiss: () -> Unit,
    onSave: (dueDate: String?, note: String) -> Unit
) {
    val defaultDate = remember { LocalDate.now(ZoneId.systemDefault()).plusDays(1).format(DateTimeFormatter.ISO_LOCAL_DATE) }
    var dateText by remember { mutableStateOf(shop.collectionDueDate ?: defaultDate) }
    var noteText by remember { mutableStateOf(shop.collectionNote) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("موعد التحصيل · ${shop.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = dateText,
                    onValueChange = { dateText = it },
                    label = { Text("تاريخ التحصيل (YYYY-MM-DD)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("ملاحظة التذكير") }
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(dateText.trim().ifBlank { null }, noteText) }) { Text("حفظ") }
        },
        dismissButton = {
            Row {
                if (!shop.collectionDueDate.isNullOrBlank()) {
                    TextButton(onClick = { onSave(null, "") }) { Text("حذف", color = SabaColors.Crimson) }
                }
                TextButton(onClick = onDismiss) { Text("إلغاء") }
            }
        }
    )
}
