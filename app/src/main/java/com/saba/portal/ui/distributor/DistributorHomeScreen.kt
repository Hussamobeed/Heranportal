package com.saba.portal.ui.distributor

import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.saba.portal.data.local.*
import com.saba.portal.domain.MoneyFormat
import com.saba.portal.ui.components.*
import com.saba.portal.ui.theme.SabaColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun DistributorHomeScreen(
    account: SavedAccountEntity,
    summary: DistributorSummaryEntity?,
    custodies: List<CustodyBatchEntity>,
    custodyPlans: List<CustodyPlanEntity>,
    vouchers: List<VoucherItemEntity>,
    shops: List<GroceryShopEntity>,
    pendingOrdersCount: Int,
    pendingOutboxCount: Int,
    amountsHidden: Boolean,
    busy: Boolean,
    onToggleAmounts: () -> Unit,
    onSyncNow: () -> Unit,
    onOpenCardInspector: () -> Unit,
    onOpenOrders: () -> Unit,
    onOpenStatements: () -> Unit,
    onDispenseUrgent: (VoucherItemEntity) -> Unit
) {
    val context = LocalContext.current
    var showUrgentDialog by remember { mutableStateOf(false) }
    var selectedUrgentVoucher by remember { mutableStateOf<VoucherItemEntity?>(null) }

    val currency = summary?.currency ?: account.currency
    fun money(minor: Long) = if (amountsHidden) "••••••" else MoneyFormat.formatMinor(minor, currency)

    val todayStr = remember { LocalDate.now(ZoneId.systemDefault()).format(DateTimeFormatter.ISO_LOCAL_DATE) }
    val overdueCount = shops.count { !it.collectionDueDate.isNullOrBlank() && it.collectionDueDate < todayStr }
    val dueTodayCount = shops.count { it.collectionDueDate == todayStr }
    val upcomingCount = shops.count { !it.collectionDueDate.isNullOrBlank() && it.collectionDueDate > todayStr }

    val availableVouchers = remember(vouchers) { vouchers.filter { it.status == "available" } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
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

        // Header + Mask toggle
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(summary?.name ?: account.displayName, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "معرّف الموزع: ${account.accountCode} · ${account.networkName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onToggleAmounts) {
                    Icon(
                        if (amountsHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        contentDescription = if (amountsHidden) "إظهار المبالغ" else "إخفاء المبالغ"
                    )
                }
            }
        }

        // Financial Metrics Grid (matching MKCards distributor_portal)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricCard(
                        label = "إجمالي العهد",
                        value = money(summary?.totalCustodyMinor ?: 0L),
                        icon = Icons.Rounded.Inventory2,
                        tint = SabaColors.Primary,
                        softBg = SabaColors.PrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        label = "المتبقي للمالك",
                        value = money(summary?.remainingToOwnerMinor ?: 0L),
                        icon = Icons.Rounded.AccountBalanceWallet,
                        tint = SabaColors.Crimson,
                        softBg = SabaColors.CrimsonSoft,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricCard(
                        label = "تحصيلات البقالات",
                        value = money(summary?.shopCollectionsMinor ?: 0L),
                        icon = Icons.Rounded.Payments,
                        tint = SabaColors.Emerald,
                        softBg = SabaColors.EmeraldSoft,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        label = "المسلّم للمالك",
                        value = money(summary?.remittedToOwnerMinor ?: 0L),
                        icon = Icons.Rounded.Send,
                        tint = SabaColors.Indigo,
                        softBg = SabaColors.IndigoSoft,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricCard(
                        label = "رصيد البقالات",
                        value = money(summary?.shopBalancesMinor ?: shops.sumOf { it.balanceMinor }),
                        icon = Icons.Rounded.Store,
                        tint = SabaColors.Amber,
                        softBg = SabaColors.AmberSoft,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        label = "ربح الموزع الإجمالي",
                        value = money(summary?.grossProfitMinor ?: 0L),
                        icon = Icons.Rounded.TrendingUp,
                        tint = SabaColors.Emerald,
                        softBg = SabaColors.EmeraldSoft,
                        modifier = Modifier.weight(1f)
                    )
                }
                MetricCard(
                    label = "قيمة الكروت المتبقية من العهد",
                    value = money(summary?.remainingStockValueMinor ?: availableVouchers.sumOf { it.priceMinor }),
                    icon = Icons.Rounded.ConfirmationNumber,
                    tint = SabaColors.Primary,
                    softBg = SabaColors.PrimaryContainer,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Quick Actions
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                QuickActionTile("فحص كرت", Icons.Rounded.QrCodeScanner, SabaColors.Primary, Modifier.weight(1f), onOpenCardInspector)
                QuickActionTile("كرت فوري", Icons.Rounded.Bolt, SabaColors.Amber, Modifier.weight(1f)) {
                    showUrgentDialog = true
                }
                QuickActionTile(
                    label = if (pendingOrdersCount > 0) "طلبات ($pendingOrdersCount)" else "الطلبات",
                    icon = Icons.Rounded.Inbox,
                    tint = SabaColors.Emerald,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenOrders
                )
                QuickActionTile("كشف حساب", Icons.Rounded.PictureAsPdf, SabaColors.Indigo, Modifier.weight(1f), onOpenStatements)
            }
        }

        // Collection Reminders Strip
        if (overdueCount + dueTodayCount + upcomingCount > 0) {
            item {
                ElevatedCard(shape = RoundedCornerShape(16.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("مواعيد التحصيل", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ReminderPill("متأخر: $overdueCount", SabaColors.CrimsonSoft, SabaColors.Crimson)
                            ReminderPill("اليوم: $dueTodayCount", SabaColors.AmberSoft, SabaColors.Amber)
                            ReminderPill("قادم: $upcomingCount", SabaColors.EmeraldSoft, SabaColors.Emerald)
                        }
                    }
                }
            }
        }

        // Category & Stock Breakdown
        item {
            Text("ملخص الفئات والكروت (${availableVouchers.size} متاح محلياً)", style = MaterialTheme.typography.titleMedium)
        }

        if (custodyPlans.isEmpty()) {
            item {
                EmptyPlaceholder(
                    title = "لا توجد تفاصيل فئات مؤكدة بعد",
                    subtitle = "اضغط مزامنة لتحميل العهد والكروت المخصصة لك من SABA",
                    icon = Icons.Rounded.Style
                )
            }
        } else {
            items(custodyPlans, key = { it.id }) { plan ->
                ElevatedCard(shape = RoundedCornerShape(14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(plan.planName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${if (plan.system == "hotspot") "هوتسبوت" else "يوزر مانجر"} · ${MoneyFormat.formatMinor(plan.unitPriceMinor, currency)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StockStat("مضاف", plan.addedQty)
                            StockStat("مباع", plan.soldQty)
                            StockStat("متبقي", plan.remainingQty, highlight = true)
                        }
                    }
                }
            }
        }

        // Custodies List
        if (custodies.isNotEmpty()) {
            item {
                Text("العهد (${custodies.size})", style = MaterialTheme.typography.titleMedium)
            }
            items(custodies, key = { it.id }) { c ->
                ElevatedCard(shape = RoundedCornerShape(14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("عهدة #${c.custodyNumber}", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${c.occurredAt.take(10)} · إجمالي: ${c.totalCards} · متبقي: ${c.remainingCards}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            color = if (c.status == "open") SabaColors.EmeraldSoft else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = if (c.status == "open") "مفتوحة" else "مغلقة",
                                color = if (c.status == "open") SabaColors.Emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showUrgentDialog) {
        UrgentCardDialog(
            availableVouchers = availableVouchers,
            currency = currency,
            selectedVoucher = selectedUrgentVoucher,
            onDismiss = {
                showUrgentDialog = false
                selectedUrgentVoucher = null
            },
            onDispense = { v ->
                onDispenseUrgent(v)
                selectedUrgentVoucher = v
            },
            onCopy = { v ->
                copyText(context, "بيانات الكرت", formatCardShareText(v))
            },
            onShare = { v ->
                shareText(context, "مشاركة الكرت", formatCardShareText(v))
            }
        )
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    ElevatedCard(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@Composable
private fun ReminderPill(text: String, bg: Color, fg: Color) {
    Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
        Text(text, color = fg, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

@Composable
private fun StockStat(label: String, count: Int, highlight: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            count.toString(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (highlight) SabaColors.Primary else MaterialTheme.colorScheme.onSurface
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun UrgentCardDialog(
    availableVouchers: List<VoucherItemEntity>,
    currency: String,
    selectedVoucher: VoucherItemEntity?,
    onDismiss: () -> Unit,
    onDispense: (VoucherItemEntity) -> Unit,
    onCopy: (VoucherItemEntity) -> Unit,
    onShare: (VoucherItemEntity) -> Unit
) {
    val grouped = remember(availableVouchers) { availableVouchers.groupBy { it.planName } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("صرف كرت فوري") },
        text = {
            if (selectedVoucher != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("تم صرف الكرت وتسجيله كمباع:", style = MaterialTheme.typography.bodyMedium)
                    Surface(
                        color = SabaColors.PrimaryContainer.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("الفئة: ${selectedVoucher.planName}", style = MaterialTheme.typography.labelLarge)
                            Text("اسم المستخدم: ${selectedVoucher.username}", style = MaterialTheme.typography.titleMedium)
                            if (selectedVoucher.password.isNotBlank()) {
                                Text("كلمة المرور: ${selectedVoucher.password}", style = MaterialTheme.typography.bodyMedium)
                            }
                            if (selectedVoucher.serialNumber.isNotBlank()) {
                                Text("التسلسل: ${selectedVoucher.serialNumber}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { onCopy(selectedVoucher) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("نسخ")
                        }
                        Button(onClick = { onShare(selectedVoucher) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Share, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("مشاركة")
                        }
                    }
                }
            } else if (grouped.isEmpty()) {
                Text("لا توجد كروت متاحة في المخزون المحلي حالياً. زامن الحساب لتحميل الكروت.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("اختر الباقة لسحب كرت فوري:", style = MaterialTheme.typography.bodySmall)
                    grouped.forEach { (plan, list) ->
                        val first = list.first()
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onDispense(first) }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(plan, style = MaterialTheme.typography.titleMedium)
                                    Text("متاح: ${list.size} · ${MoneyFormat.formatMinor(first.priceMinor, currency)}", style = MaterialTheme.typography.bodySmall)
                                }
                                Icon(Icons.Rounded.Bolt, contentDescription = null, tint = SabaColors.Amber)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق") }
        }
    )
}

fun formatCardShareText(v: VoucherItemEntity): String = buildString {
    appendLine("بطاقة إنترنت (${v.planName})")
    appendLine("اسم المستخدم: ${v.username}")
    if (v.password.isNotBlank()) appendLine("كلمة المرور: ${v.password}")
    if (v.serialNumber.isNotBlank()) appendLine("الرقم التسلسلي: ${v.serialNumber}")
}
