package com.saba.portal.ui.tools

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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.saba.portal.BuildConfig
import com.saba.portal.data.local.RouterProfileEntity
import com.saba.portal.data.local.SavedAccountEntity
import com.saba.portal.domain.CardInspectionResult
import com.saba.portal.domain.MoneyFormat
import com.saba.portal.domain.PortalRole
import com.saba.portal.ui.components.EmptyPlaceholder
import com.saba.portal.ui.components.copyText
import com.saba.portal.ui.theme.SabaColors

@Composable
fun CardInspectorAndSettingsScreen(
    activeAccount: SavedAccountEntity?,
    savedAccounts: List<SavedAccountEntity>,
    routerProfiles: List<RouterProfileEntity>,
    inspectionResult: CardInspectionResult?,
    busy: Boolean,
    onInspectCard: (String) -> Unit,
    onClearInspection: () -> Unit,
    onSaveRouter: (name: String, host: String, port: Int, username: String, password: String, useTls: Boolean, system: String) -> Unit,
    onDeleteRouter: (String) -> Unit,
    onSwitchAccount: (SavedAccountEntity) -> Unit,
    onCheckUpdates: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var showAddRouterDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Card Inspection Panel (matching MKCards card_inspection)
        item {
            ElevatedCard(shape = RoundedCornerShape(18.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, tint = SabaColors.Primary)
                        Text("فحص كرت (هجين: MikroTik / SABA / محلي)", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "أدخل اسم المستخدم أو الرقم التسلسلي للاطلاع على تفاصيل الكرت واستهلاكه.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("اسم المستخدم / التسلسل") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onInspectCard(query) },
                        enabled = !busy && query.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text("فحص الكرت")
                    }
                }
            }
        }

        inspectionResult?.let { res ->
            item {
                ElevatedCard(shape = RoundedCornerShape(18.dp)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("تفاصيل الكرت", style = MaterialTheme.typography.titleLarge)
                            val (bg, fg) = when {
                                res.isOnline -> SabaColors.EmeraldSoft to SabaColors.Emerald
                                res.isExpired || !res.isActive -> SabaColors.CrimsonSoft to SabaColors.Crimson
                                else -> SabaColors.PrimaryContainer to SabaColors.Primary
                            }
                            Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
                                Text(res.statusLabel, color = fg, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                            }
                        }
                        Text("اسم المستخدم: ${res.username}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (res.serial.isNotBlank()) Text("التسلسل: ${res.serial}", style = MaterialTheme.typography.bodySmall)
                        if (res.profile.isNotBlank()) Text("الباقة: ${res.profile} (${res.system})", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "الاستهلاك: تنزيل ${MoneyFormat.formatBytes(res.bytesIn)} · رفع ${MoneyFormat.formatBytes(res.bytesOut)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (res.limitBytes > 0L) {
                            val rem = (res.limitBytes - res.bytesIn - res.bytesOut).coerceAtLeast(0L)
                            Text("المتبقي: ${MoneyFormat.formatBytes(rem)} من ${MoneyFormat.formatBytes(res.limitBytes)}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (res.uptimeUsed.isNotBlank()) {
                            Text("مدة الاستخدام: ${res.uptimeUsed}${if (res.uptimeLimit.isNotBlank()) " / ${res.uptimeLimit}" else ""}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (res.expiresAt.isNotBlank()) {
                            Text("تاريخ الانتهاء: ${res.expiresAt}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (res.activeAddresses.isNotEmpty()) {
                            Text("الاتصالات الحالية: ${res.activeAddresses.joinToString(", ")}", style = MaterialTheme.typography.bodySmall, color = SabaColors.Emerald)
                        }
                        Text("المصدر: ${res.sourceLabel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    copyText(
                                        context,
                                        "تفاصيل الكرت",
                                        "الكرت: ${res.username}\nالحالة: ${res.statusLabel}\nالباقة: ${res.profile}"
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("نسخ للعميل") }
                            TextButton(onClick = onClearInspection, modifier = Modifier.weight(1f)) { Text("فحص آخر") }
                        }
                    }
                }
            }
        }

        // Direct MikroTik Router Profiles
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("اتصال MikroTik المباشر من الهاتف", style = MaterialTheme.typography.titleMedium)
                FilledTonalButton(onClick = { showAddRouterDialog = true }) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("إضافة راوتر")
                }
            }
        }

        if (routerProfiles.isEmpty()) {
            item {
                EmptyPlaceholder(
                    title = "لا يوجد راوتر محفوظ",
                    subtitle = "أضف راوتر MikroTik لفحص الكروت مباشرة من الشبكة المحلية أو VPN",
                    icon = Icons.Rounded.Router
                )
            }
        } else {
            items(routerProfiles, key = { it.id }) { rp ->
                ElevatedCard(shape = RoundedCornerShape(14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(rp.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${rp.host}:${rp.port} · ${if (rp.useTls) "API-SSL" else "API"} · ${rp.preferredSystem}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onDeleteRouter(rp.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف", tint = SabaColors.Crimson)
                        }
                    }
                }
            }
        }

        // In-App Update Card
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
                        Text("تحديثات التطبيق", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "الإصدار الحالي: ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(onClick = onCheckUpdates, enabled = !busy) {
                        Icon(Icons.Rounded.SystemUpdate, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("فحص التحديث")
                    }
                }
            }
        }

        // Account Management
        if (activeAccount != null) {
            item {
                HorizontalDivider()
                Text("إدارة الحساب", style = MaterialTheme.typography.titleMedium)
            }
            if (savedAccounts.size > 1) {
                items(savedAccounts.filter { it.accountKey != activeAccount.accountKey }, key = { it.accountKey }) { other ->
                    OutlinedButton(
                        onClick = { onSwitchAccount(other) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("التبديل إلى: ${other.displayName} (${if (other.role == PortalRole.DISTRIBUTOR.wire) "موزع" else "بقالة"})")
                    }
                }
            }
            item {
                OutlinedButton(
                    onClick = onLogout,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SabaColors.Crimson)
                ) {
                    Icon(Icons.Rounded.Logout, null)
                    Spacer(Modifier.width(8.dp))
                    Text("تسجيل الخروج / تغيير النسخة")
                }
            }
        }
    }

    if (showAddRouterDialog) {
        var name by remember { mutableStateOf("") }
        var host by remember { mutableStateOf("192.168.88.1") }
        var port by remember { mutableStateOf("8728") }
        var user by remember { mutableStateOf("admin") }
        var pass by remember { mutableStateOf("") }
        var useTls by remember { mutableStateOf(false) }
        var system by remember { mutableStateOf("auto") }

        AlertDialog(
            onDismissRequest = { showAddRouterDialog = false },
            title = { Text("ربط راوتر MikroTik") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("اسم الراوتر") }, singleLine = true)
                    OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("عنوان IP أو النطاق") }, singleLine = true)
                    OutlinedTextField(value = port, onValueChange = { port = it }, label = { Text("المنفذ (8728 / 8729)") }, singleLine = true)
                    OutlinedTextField(value = user, onValueChange = { user = it }, label = { Text("اسم المستخدم") }, singleLine = true)
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("كلمة المرور") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("استخدام TLS (api-ssl)")
                        Switch(checked = useTls, onCheckedChange = {
                            useTls = it
                            if (it && port == "8728") port = "8729"
                            if (!it && port == "8729") port = "8728"
                        })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("auto" to "تلقائي", "usermanager" to "يوزرمانجر", "hotspot" to "هوتسبوت").forEach { (k, lbl) ->
                            FilterChip(selected = system == k, onClick = { system = k }, label = { Text(lbl) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveRouter(name, host, MoneyFormat.normalizeAsciiDigits(port).toIntOrNull() ?: 8728, user, pass, useTls, system)
                        showAddRouterDialog = false
                    },
                    enabled = host.isNotBlank() && user.isNotBlank()
                ) { Text("اختبار وحفظ") }
            },
            dismissButton = {
                TextButton(onClick = { showAddRouterDialog = false }) { Text("إلغاء") }
            }
        )
    }
}
