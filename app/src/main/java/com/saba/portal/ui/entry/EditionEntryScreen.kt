package com.saba.portal.ui.entry

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.saba.portal.data.local.SavedAccountEntity
import com.saba.portal.domain.PortalRole
import com.saba.portal.ui.components.readClipboardText
import com.saba.portal.ui.theme.SabaColors
import org.json.JSONObject

private enum class EntryMode { CHOOSE, DISTRIBUTOR, GROCERY }

@Composable
fun EditionEntryScreen(
    savedAccounts: List<SavedAccountEntity>,
    busy: Boolean,
    onSelectSaved: (SavedAccountEntity) -> Unit,
    onRemoveSaved: (String) -> Unit,
    onDistributorLogin: (endpoint: String, accountCode: String, password: String) -> Unit,
    onDistributorPair: (bundleJson: String) -> Unit,
    onGroceryClaim: (endpoint: String, inviteCode: String, password: String) -> Unit,
    onGroceryLogin: (endpoint: String, accountCode: String, password: String) -> Unit,
    onOpenRouterTools: () -> Unit
) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(EntryMode.CHOOSE) }
    var endpoint by remember { mutableStateOf("") }
    var accountCode by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var inviteCode by remember { mutableStateOf("") }
    var groceryClaimMode by remember { mutableStateOf(true) }
    var showPassword by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(12.dp))

        // Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SabaColors.Primary,
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("S", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                }
            }
            Column {
                Text("Heran Portal · هران", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "النسخة الشقيقة لـ Heranjib للموزعين والبقالات",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (mode == EntryMode.CHOOSE) {
            Text("اختر طريقة استخدامك للتطبيق", style = MaterialTheme.typography.titleMedium)

            EditionChoiceCard(
                title = "نسخة موزعي الكروت",
                subtitle = "بقالاتك، عهدك، فواتير التسليم، التحصيل والحسابات مع مالك الشبكة",
                icon = Icons.Rounded.LocalShipping,
                accent = SabaColors.Primary,
                softBg = SabaColors.PrimaryContainer,
                onClick = { mode = EntryMode.DISTRIBUTOR }
            )

            EditionChoiceCard(
                title = "نسخة أصحاب البقالات",
                subtitle = "حسابك، فواتيرك، بيع الكروت الفوري، وطلبات الكروت من مورّدك",
                icon = Icons.Rounded.Storefront,
                accent = SabaColors.Emerald,
                softBg = SabaColors.EmeraldSoft,
                onClick = { mode = EntryMode.GROCERY }
            )

            OutlinedButton(
                onClick = onOpenRouterTools,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.Router, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("فحص كرت أو اتصال MikroTik مباشر")
            }

            if (savedAccounts.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text("الحسابات المحفوظة", style = MaterialTheme.typography.titleMedium)
                savedAccounts.forEach { acc ->
                    SavedAccountRow(
                        account = acc,
                        onOpen = { onSelectSaved(acc) },
                        onDelete = { onRemoveSaved(acc.accountKey) }
                    )
                }
            }
        }

        if (mode == EntryMode.DISTRIBUTOR) {
            BackBar(title = "دخول موزعي الكروت") { mode = EntryMode.CHOOSE }

            ElevatedCard(shape = RoundedCornerShape(18.dp)) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val clip = readClipboardText(context).trim()
                            if (clip.startsWith("{")) {
                                onDistributorPair(clip)
                            } else {
                                val parsed = parseCredentialLines(clip)
                                if (parsed.endpoint.isNotBlank()) endpoint = parsed.endpoint
                                if (parsed.code.isNotBlank()) accountCode = parsed.code
                                if (parsed.password.isNotBlank()) password = parsed.password
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("لصق بيانات الربط / الدخول من الحافظة")
                    }

                    OutlinedTextField(
                        value = endpoint,
                        onValueChange = { endpoint = it },
                        label = { Text("رابط خادم SABA (HTTPS)") },
                        placeholder = { Text("https://PROJECT.supabase.co/functions/v1/api") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = accountCode,
                        onValueChange = { accountCode = it },
                        label = { Text("معرّف الموزع") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("كلمة المرور") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onDistributorLogin(endpoint, accountCode, password) },
                        enabled = !busy && endpoint.isNotBlank() && accountCode.isNotBlank() && password.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                        else Text("تسجيل الدخول")
                    }
                }
            }
        }

        if (mode == EntryMode.GROCERY) {
            BackBar(title = "دخول أصحاب البقالات") { mode = EntryMode.CHOOSE }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilterChip(
                    selected = groceryClaimMode,
                    onClick = { groceryClaimMode = true },
                    label = { Text("لدي دعوة من المالك") },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = !groceryClaimMode,
                    onClick = { groceryClaimMode = false },
                    label = { Text("لدي حساب بالفعل") },
                    modifier = Modifier.weight(1f)
                )
            }

            ElevatedCard(shape = RoundedCornerShape(18.dp)) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val clip = readClipboardText(context).trim()
                            val parsed = parseCredentialLines(clip)
                            if (parsed.endpoint.isNotBlank()) endpoint = parsed.endpoint
                            if (groceryClaimMode && parsed.invite.isNotBlank()) inviteCode = parsed.invite
                            if (!groceryClaimMode && parsed.code.isNotBlank()) accountCode = parsed.code
                            if (parsed.password.isNotBlank()) password = parsed.password
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("لصق بيانات الدخول من الحافظة")
                    }

                    OutlinedTextField(
                        value = endpoint,
                        onValueChange = { endpoint = it },
                        label = { Text("رابط خادم SABA (HTTPS)") },
                        placeholder = { Text("https://PROJECT.supabase.co/functions/v1/api") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (groceryClaimMode) {
                        OutlinedTextField(
                            value = inviteCode,
                            onValueChange = { inviteCode = it },
                            label = { Text("رمز الدعوة") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("تعيين كلمة المرور (10 إلى 256 حرفًا)") },
                            singleLine = true,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onGroceryClaim(endpoint, inviteCode, password) },
                            enabled = !busy && endpoint.isNotBlank() && inviteCode.isNotBlank() && password.length >= 10,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                            else Text("تفعيل الدعوة والدخول")
                        }
                    } else {
                        OutlinedTextField(
                            value = accountCode,
                            onValueChange = { accountCode = it },
                            label = { Text("معرّف حساب البقالة") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("كلمة المرور") },
                            singleLine = true,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onGroceryLogin(endpoint, accountCode, password) },
                            enabled = !busy && endpoint.isNotBlank() && accountCode.isNotBlank() && password.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                            else Text("تسجيل الدخول")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditionChoiceCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    softBg: Color,
    onClick: () -> Unit
) {
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .background(softBg, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(28.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Rounded.ChevronLeft, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SavedAccountRow(
    account: SavedAccountEntity,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val isDistributor = account.role == PortalRole.DISTRIBUTOR.wire
    Surface(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    if (isDistributor) Icons.Rounded.LocalShipping else Icons.Rounded.Storefront,
                    contentDescription = null,
                    tint = if (isDistributor) SabaColors.Primary else SabaColors.Emerald
                )
                Column {
                    Text(account.displayName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${if (isDistributor) "موزع" else "بقالة"} · ${account.networkName} (${account.accountCode})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف", tint = SabaColors.Crimson)
            }
        }
    }
}

@Composable
private fun BackBar(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconButton(onClick = onBack) {
            Icon(Icons.Rounded.ArrowForward, contentDescription = "رجوع")
        }
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

private data class ParsedClip(val endpoint: String = "", val code: String = "", val invite: String = "", val password: String = "")

private fun parseCredentialLines(raw: String): ParsedClip {
    if (raw.startsWith("{")) {
        return runCatching {
            val o = JSONObject(raw)
            ParsedClip(
                endpoint = o.optString("endpoint"),
                code = o.optString("accountCode", o.optString("code")),
                invite = o.optString("inviteCode", o.optString("code")),
                password = o.optString("password")
            )
        }.getOrDefault(ParsedClip())
    }
    var endpoint = ""
    var code = ""
    var invite = ""
    var password = ""
    raw.lines().forEach { line ->
        val idx = line.indexOf(':')
        if (idx > 0) {
            val k = line.substring(0, idx).trim().lowercase()
            val v = line.substring(idx + 1).trim()
            when {
                k.contains("endpoint") || k.contains("url") || k.contains("الرابط") -> endpoint = v
                k.contains("invite") || k.contains("دعوة") -> invite = v
                k.contains("code") || k.contains("id") || k.contains("معر") -> code = v
                k.contains("pass") || k.contains("مرور") -> password = v
            }
        }
    }
    return ParsedClip(endpoint, code, invite, password)
}
