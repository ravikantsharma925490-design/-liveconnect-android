package com.example.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AdminConstants
import com.example.data.model.AdminTab
import com.example.ui.theme.StatusError

private val AdminDarkBg = Color(0xFF050814)
private val AdminDarkSurface = Color(0xFF0B1120)

@Composable
fun AdminPanelScreen(
    state: AdminUiState,
    vm: AdminViewModel,
    onClose: () -> Unit
) {
    BackHandler { onClose() }

    Surface(
        color = AdminDarkBg,
        contentColor = Color(0xFFF1F5F9),
        modifier = Modifier.fillMaxSize()
    ) {
        if (!state.isAdminAuthenticated) {
            AdminPinGateScreen(
                state = state,
                onSetupPin = vm::setupOrChangePin,
                onUnlock = vm::unlockAdminPanel,
                onClose = onClose
            )
            return@Surface
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .background(AdminDarkSurface)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose, modifier = Modifier.testTag("admin_close_button")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to App", tint = Color.White)
                }
                Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("LiveConnect Admin", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                    Text("${state.activeRole.label} · 15m idle lock", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                }
                IconButton(onClick = { vm.loadActiveTabData() }) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Refresh", tint = Color.White)
                }
                IconButton(onClick = vm::logoutAdmin, modifier = Modifier.testTag("admin_logout_button")) {
                    Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = "Admin Sign Out", tint = StatusError)
                }
            }
            HorizontalDivider(color = Color(0xFF1E293B))

            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val wide = maxWidth >= 700.dp
                val tabBody: @Composable () -> Unit = {
                    Box(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                        if (state.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.TopEnd).size(22.dp), strokeWidth = 2.dp)
                        }
                        when (state.activeTab) {
                            AdminTab.DASHBOARD -> AdminDashboardTab(state.stats)
                            AdminTab.USERS -> AdminUsersTab(state, vm)
                            AdminTab.REPORTS -> AdminReportsTab(state, vm)
                            AdminTab.FAMILIES -> AdminFamiliesTab(state, vm)
                            AdminTab.BAN_APPEALS -> AdminAppealsTab(state, vm)
                            AdminTab.SUPPORT_TICKETS -> AdminTicketsTab(state, vm)
                            AdminTab.VERIFICATION_REQUESTS -> AdminVerificationsTab(state, vm)
                            AdminTab.OFFICIAL_CHAT -> AdminOfficialChatTab(state, vm)
                            AdminTab.BANNED_WORDS -> AdminBannedWordsTab(state, vm)
                            AdminTab.ADMIN_ROLES -> AdminRolesTab(state, vm)
                            AdminTab.ACTIVITY_LOGS -> AdminAuditLogsTab(state, vm)
                            AdminTab.SETTINGS_PIN -> AdminSettingsPinTab(state, vm)
                        }
                    }
                }

                if (wide) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .width(210.dp)
                                .fillMaxHeight()
                                .background(AdminDarkSurface)
                                .verticalScroll(rememberScrollState())
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            state.visibleTabs.forEach { tab ->
                                val selected = state.activeTab == tab
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else Color.Transparent)
                                        .clickable { vm.selectTab(tab) }
                                        .padding(horizontal = 12.dp)
                                        .testTag("admin_tab_${tab.name.lowercase()}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.primary else Color(0xFFCBD5E1),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        VerticalDivider(color = Color(0xFF1E293B))
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) { tabBody() }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(AdminDarkSurface)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            state.visibleTabs.forEach { tab ->
                                FilterChip(
                                    selected = state.activeTab == tab,
                                    onClick = { vm.selectTab(tab) },
                                    label = { Text(tab.label, maxLines = 1) },
                                    modifier = Modifier.height(48.dp).testTag("admin_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                        HorizontalDivider(color = Color(0xFF1E293B))
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) { tabBody() }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminPinGateScreen(
    state: AdminUiState,
    onSetupPin: (String) -> Unit,
    onUnlock: (String) -> Unit,
    onClose: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    val needsSetup = !state.hasPinSet

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = AdminDarkSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(24.dp))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                Text(
                    text = if (needsSetup) "Create 6-Digit Admin PIN" else "Admin Panel Lock",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = "Role: ${state.availableRole.label}. Locked for ${AdminConstants.PIN_LOCK_DURATION_MINUTES} minutes after ${AdminConstants.PIN_MAX_ATTEMPTS} failed attempts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF94A3B8)
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= AdminConstants.PIN_LENGTH && it.all(Char::isDigit)) pin = it },
                    label = { Text("6-digit PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().testTag("admin_pin_input")
                )
                state.pinError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = StatusError)
                }
                Button(
                    onClick = {
                        if (needsSetup) {
                            onSetupPin(pin)
                            pin = ""
                        } else {
                            onUnlock(pin)
                            pin = ""
                        }
                    },
                    enabled = pin.length == AdminConstants.PIN_LENGTH,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_pin_submit")
                ) {
                    Text(if (needsSetup) "Save Admin PIN" else "Unlock Admin Panel")
                }
                OutlinedButton(
                    onClick = onClose,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Back to App")
                }
            }
        }
    }
}
