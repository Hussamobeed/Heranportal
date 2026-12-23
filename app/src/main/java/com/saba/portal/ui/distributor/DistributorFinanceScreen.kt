package com.saba.portal.ui.distributor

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
import com.saba.portal.domain.MoneyFormat
import com.saba.portal.export.PdfStatementExporter
import com.saba.portal.ui.components.EmptyPlaceholder
import com.saba.portal.ui.theme.SabaColors
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun DistributorFinanceScreen(
    accountName: String,
    currency: String,
    custodies: List<CustodyBatchEntity>,
    remittances: List<RemittanceEntity>,
    expenses: List<ExpenseEntity>,
    incentives: List<IncentiveEntity>,
    movements: List<LedgerMovementEntity>,
    initialTab: Int = 0,
    onRequestRemittance: (amountMinor: Long, provider: String, reference: String, note: String, custodyId: String?) -> Unit,
    onSaveExpense: (bucket: String, amountMinor: Long, note: String, date: String, existing: ExpenseEntity?) -> Unit,
    onSubmitPersonalExpense: (ExpenseEntity) -> Unit,
    onDeleteExpense: (ExpenseEntity) -> Unit
) {
    var tab by remember(initialTab) { mutableIntStateOf(initialTab) }

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = tab, edgePadding = 12.dp) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("الحوالات") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("المصاريف") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("الحوافز") })
            Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text("كشف الحساب") })
        }

        when (tab) {
            0 -> RemittancesTab(currency, custodies, remittances, onRequestRemittance)
            1 -> ExpensesTab(currency, expenses, onSaveExpense, onSubmitPersonalExpense, onDeleteExpense)
            2 -> IncentivesTab(currency, incentives)
            3 -> StatementsTab(accountName, currency, custodies, movements)
        }
    }
}

@Composable
private fun RemittancesTab(
    currency: String,
    custodies: List<CustodyBatchEntity>,
    remittances: List<RemittanceEntity>,
    onRequestRemittance: (Long, String, String, String, String?) -> Unit
) {
    var showNewDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Button(
                onClick = { showNewDialog = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.Add, null)
                Spacer(Modifier.width(8.dp))
                Text("طلب اعتماد حوالة للمالك")
            }
        }
        if (remittances.isEmpty()) {
            item {
                EmptyPlaceholder("لا توجد حوالات مسجلة", "أرسل بيانات المبلغ المحوّل للمالك لمراجعتها", Icons.Rounded.AccountBalance)
            }
        } else {
            items(remittances, key = { it.id }) { r ->
                val (statusLabel, bg, fg) = when (r.status) {
                    "approved" -> Triple("مقبولة", SabaColors.EmeraldSoft, SabaColors.Emerald)
                    "rejected" -> Triple("مرفوضة", SabaColors.CrimsonSoft, SabaColors.Crimson)
                    else -> Triple("بانتظار المراجعة", SabaColors.AmberSoft, SabaColors.Amber)
                }
                ElevatedCard(shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(MoneyFormat.formatMinor(r.amountMinor, currency), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
                                Text(statusLabel, color = fg, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                        }
                        Text("جهة التحويل: ${r.provider} · مرجع: ${r.reference}", style = MaterialTheme.typography.bodySmall)
                        if (r.note.isNotBlank()) Text(r.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (r.rejectionReason.isNotBlank()) Text("سبب الرفض: ${r.rejectionReason}", style = MaterialTheme.typography.bodySmall, color = SabaColors.Crimson)
                    }
                }
            }
        }
    }

    if (showNewDialog) {
        var amount by remember { mutableStateOf("") }
        var provider by remember { mutableStateOf("") }
        var reference by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        val openCustodyId = custodies.firstOrNull { it.status == "open" }?.id
        val parsed = MoneyFormat.parseToMinor(amount) ?: 0L
        val cleanRef = MoneyFormat.normalizeAsciiDigits(reference).trim()
        val duplicateWarning = remittances.any {
            it.provider.equals(provider.trim(), ignoreCase = true) && it.reference == cleanRef && cleanRef.isNotEmpty()
        }

        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            title = { Text("طلب اعتماد حوالة للمالك") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("إرسال الطلب وحده لا يخفض المستحق عليك حتى موافقة المالك.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("المبلغ المحوّل ($currency)") }, singleLine = true)
                    OutlinedTextField(value = provider, onValueChange = { provider = it }, label = { Text("البنك أو جهة الحوالة") }, singleLine = true)
                    OutlinedTextField(value = reference, onValueChange = { reference = it }, label = { Text("مرجع الحوالة (أرقام فقط)") }, singleLine = true)
                    if (duplicateWarning) {
                        Text("تنبيه: تتطابق الجهة والمرجع مع حوالة سابقة في السجل.", color = SabaColors.Amber, style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("البيان (اختياري)") })
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRequestRemittance(parsed, provider, cleanRef, note, openCustodyId)
                        showNewDialog = false
                    },
                    enabled = parsed > 0L && provider.isNotBlank() && cleanRef.all { it.isDigit() } && cleanRef.isNotEmpty()
                ) { Text("حفظ الطلب") }
            },
            dismissButton = {
                TextButton(onClick = { showNewDialog = false }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun ExpensesTab(
    currency: String,
    expenses: List<ExpenseEntity>,
    onSaveExpense: (String, Long, String, String, ExpenseEntity?) -> Unit,
    onSubmitPersonalExpense: (ExpenseEntity) -> Unit,
    onDeleteExpense: (ExpenseEntity) -> Unit
) {
    var bucketTab by remember { mutableIntStateOf(0) } // 0 = owner, 1 = personal
    var showAddDialog by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<ExpenseEntity?>(null) }

    val bucket = if (bucketTab == 0) "owner" else "personal"
    val filtered = remember(expenses, bucket) { expenses.filter { it.bucket == bucket } }
    val unsettledTotal = filtered.filter { it.status != "settled" }.sumOf { it.amountMinor }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = bucketTab == 0,
                onClick = { bucketTab = 0 },
                label = { Text("إدارة (المالك)") },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = bucketTab == 1,
                onClick = { bucketTab = 1 },
                label = { Text("شخصية (موزع)") },
                modifier = Modifier.weight(1f)
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "الإجمالي غير المرحّل: ${MoneyFormat.formatMinor(unsettledTotal, currency)}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Button(onClick = {
                        editingExpense = null
                        showAddDialog = true
                    }) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("إضافة مصروف")
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    EmptyPlaceholder("لا توجد مصاريف مسجلة", "اضغط «إضافة مصروف» لتسجيل أول مصروف", Icons.Rounded.Receipt)
                }
            } else {
                items(filtered, key = { it.id }) { e ->
                    ElevatedCard(shape = RoundedCornerShape(14.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(MoneyFormat.formatMinor(e.amountMinor, currency), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(e.note, style = MaterialTheme.typography.bodyMedium)
                                Text("${e.expenseDate} · ${expenseStatusLabel(e.status)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row {
                                if (bucket == "personal") {
                                    IconButton(onClick = { onSubmitPersonalExpense(e) }) {
                                        Icon(Icons.Rounded.Send, contentDescription = "إرسال للمالك", tint = SabaColors.Primary)
                                    }
                                    IconButton(onClick = {
                                        editingExpense = e
                                        showAddDialog = true
                                    }) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "تعديل")
                                    }
                                    IconButton(onClick = { onDeleteExpense(e) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف", tint = SabaColors.Crimson)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        val today = remember { LocalDate.now(ZoneId.systemDefault()).format(DateTimeFormatter.ISO_LOCAL_DATE) }
        var amount by remember(editingExpense) {
            mutableStateOf(editingExpense?.let { (it.amountMinor / 100.0).toString().removeSuffix(".0") }.orEmpty())
        }
        var note by remember(editingExpense) { mutableStateOf(editingExpense?.note.orEmpty()) }
        var date by remember(editingExpense) { mutableStateOf(editingExpense?.expenseDate ?: today) }
        val parsed = MoneyFormat.parseToMinor(amount) ?: 0L

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(if (editingExpense == null) "إضافة مصروف" else "تعديل مصروف") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("المبلغ ($currency)") }, singleLine = true)
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("ملاحظة المصروف") })
                    OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("التاريخ (YYYY-MM-DD)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveExpense(bucket, parsed, note, date, editingExpense)
                        showAddDialog = false
                    },
                    enabled = parsed > 0L && note.isNotBlank()
                ) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("إلغاء") }
            }
        )
    }
}

private fun expenseStatusLabel(status: String): String = when (status) {
    "local" -> "محفوظ محلياً"
    "pending" -> "بانتظار المزامنة"
    "synced" -> "تمت المزامنة"
    "submitted" -> "مرسل للمالك للتسوية"
    "settled" -> "رُحّل كتحصيل"
    else -> status
}

@Composable
fun IncentivesTab(currency: String, incentives: List<IncentiveEntity>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (incentives.isEmpty()) {
            item {
                EmptyPlaceholder("لا توجد حوافز مسجلة", "ستظهر أهداف الكروت والمكافآت المحددة لحسابك هنا", Icons.Rounded.EmojiEvents)
            }
        } else {
            items(incentives, key = { it.id }) { inc ->
                val progress = if (inc.targetQuantity > 0) (inc.achievedQuantity.toFloat() / inc.targetQuantity).coerceIn(0f, 1f) else 0f
                ElevatedCard(shape = RoundedCornerShape(16.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(inc.title.ifBlank { inc.planName }, style = MaterialTheme.typography.titleMedium)
                            IncentiveStatusPill(inc.status)
                        }
                        Text("الفئة: ${inc.planName} · الفترة: ${inc.dateFrom} إلى ${inc.dateTo}", style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("المنجز: ${inc.achievedQuantity} / ${inc.targetQuantity} كرت", style = MaterialTheme.typography.bodySmall)
                            Text("المكافأة: ${MoneyFormat.formatMinor(inc.rewardMinor, currency)}", style = MaterialTheme.typography.labelLarge, color = SabaColors.Emerald)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IncentiveStatusPill(status: String) {
    val (label, bg, fg) = when (status) {
        "upcoming" -> Triple("يبدأ لاحقاً", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        "active" -> Triple("نشط", SabaColors.PrimaryContainer, SabaColors.Primary)
        "eligible" -> Triple("مستحقة", SabaColors.AmberSoft, SabaColors.Amber)
        "paid" -> Triple("مدفوعة", SabaColors.EmeraldSoft, SabaColors.Emerald)
        "cancelled" -> Triple("ملغاة", SabaColors.CrimsonSoft, SabaColors.Crimson)
        else -> Triple(status, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
        Text(label, color = fg, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@Composable
private fun StatementsTab(
    accountName: String,
    currency: String,
    custodies: List<CustodyBatchEntity>,
    movements: List<LedgerMovementEntity>
) {
    val context = LocalContext.current
    var dateFrom by remember { mutableStateOf("") }
    var dateTo by remember { mutableStateOf("") }
    var selectedCustodyId by remember { mutableStateOf<String?>(null) }

    val filtered = remember(movements, dateFrom, dateTo, selectedCustodyId) {
        movements.filter { m ->
            val d = m.occurredAt.take(10)
            val afterFrom = dateFrom.isBlank() || d >= dateFrom.trim()
            val beforeTo = dateTo.isBlank() || d <= dateTo.trim()
            val matchCustody = selectedCustodyId == null || m.custodyId == selectedCustodyId
            afterFrom && beforeTo && matchCustody
        }
    }

    val closingBalance = filtered.firstOrNull()?.balanceAfterMinor ?: 0L

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ElevatedCard(shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("تصفية وتصدير كشف الحساب", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = dateFrom,
                            onValueChange = { dateFrom = it },
                            label = { Text("من (YYYY-MM-DD)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = dateTo,
                            onValueChange = { dateTo = it },
                            label = { Text("إلى (YYYY-MM-DD)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (custodies.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = selectedCustodyId == null,
                                onClick = { selectedCustodyId = null },
                                label = { Text("كل العهد") }
                            )
                            custodies.take(3).forEach { c ->
                                FilterChip(
                                    selected = selectedCustodyId == c.id,
                                    onClick = { selectedCustodyId = c.id },
                                    label = { Text("عهدة #${c.custodyNumber}") }
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                val file = PdfStatementExporter.exportStatementPdf(
                                    context,
                                    "كشف حساب الموزع",
                                    accountName,
                                    currency,
                                    filtered,
                                    closingBalance
                                )
                                PdfStatementExporter.shareFile(context, file, "application/pdf", "مشاركة كشف الحساب PDF")
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.PictureAsPdf, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("تصدير PDF")
                        }
                        OutlinedButton(
                            onClick = {
                                val file = PdfStatementExporter.exportStatementCsv(context, currency, filtered)
                                PdfStatementExporter.shareFile(context, file, "text/csv", "مشاركة كشف الحساب CSV")
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.TableView, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("تصدير CSV")
                        }
                    }
                }
            }
        }

        items(filtered, key = { it.id }) { m ->
            ElevatedCard(shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${PdfStatementExporter.movementKindLabel(m.kind)} ${if (m.groceryName.isNotBlank()) "· ${m.groceryName}" else ""}", style = MaterialTheme.typography.titleMedium)
                        Text(m.occurredAt.take(16).replace('T', ' '), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(MoneyFormat.formatMinor(m.amountMinor, currency), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
