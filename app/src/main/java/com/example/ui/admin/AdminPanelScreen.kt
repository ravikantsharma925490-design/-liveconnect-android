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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AdminConstants
import com.example.data.model.AdminTab
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusWarning
import kotlinx.coroutines.launch

private val AdminDarkColors = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF04131E),
    background = Color(0xFF050814),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF0B1120),
    onSurface = Color(0xFFF1F5F9),
    surfaceContainer = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF94A3B8),
    outlineVariant = Color(0xFF1E293B)
)

private val AdminLightColors = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceContainer = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF475569),
    outlineVariant = Color(0xFFCBD5E1)
)

@Composable
fun AdminPanelScreen(
    state: AdminUiState,
    vm: AdminViewModel,
    onClose: () -> Unit
) {
    BackHandler { onClose() }
    val context = LocalContext.current
    val colorScheme = if (state.isAdminDarkTheme) AdminDarkColors else AdminLightColors

    MaterialTheme(colorScheme = colorScheme) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            vm.recordAdminInteraction()
                        }
                    }
                }
        ) {
            if (!state.isAdminAuthenticated) {
                AdminPinGateScreen(
                    state = state,
                    onSetupPin = vm::setupOrChangePin,
                    onUnlock = vm::unlockAdminPanel,
                    onResetPinWithGoogle = { newPin -> vm.resetForgotPinWithGoogle(context, newPin) },
                    onClose = onClose
                )
                return@Surface
            }

            val drawerState = rememberDrawerState(DrawerValue.Closed)
            val scope = rememberCoroutineScope()

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                val wide = maxWidth >= 700.dp

                val mainContent: @Composable () -> Unit = {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Top Bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(60.dp)
                                .background(MaterialTheme.colorScheme.surface)
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!wide) {
                                IconButton(
                                    onClick = { scope.launch { drawerState.open() } },
                                    modifier = Modifier.testTag("admin_drawer_button")
                                ) {
                                    Icon(Icons.Outlined.Menu, contentDescription = "Open Admin Navigation")
                                }
                            }
                            IconButton(onClick = onClose, modifier = Modifier.testTag("admin_close_button")) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to App")
                            }
                            Icon(
                                Icons.Outlined.AdminPanelSettings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "LiveConnect Admin",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${state.activeRole.label} · 15m idle lock",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            IconButton(
                                onClick = vm::toggleAdminTheme,
                                modifier = Modifier.testTag("admin_theme_toggle")
                            ) {
                                Icon(
                                    imageVector = if (state.isAdminDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                    contentDescription = if (state.isAdminDarkTheme) "Switch to Light Theme" else "Switch to Dark Theme"
                                )
                            }
                            IconButton(
                                onClick = vm::openChangePinDialog,
                                modifier = Modifier.testTag("admin_change_pin_button")
                            ) {
                                Icon(Icons.Outlined.Key, contentDescription = "Change Admin PIN")
                            }
                            IconButton(onClick = { vm.loadActiveTabData() }) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
                            }
                            IconButton(
                                onClick = { vm.logoutAdmin(null) },
                                modifier = Modifier.testTag("admin_logout_button")
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = "Admin Sign Out", tint = StatusError)
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        val tabBody: @Composable () -> Unit = {
                            Box(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                                if (state.isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.align(Alignment.TopEnd).size(22.dp),
                                        strokeWidth = 2.dp
                                    )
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
                            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .width(220.dp)
                                        .fillMaxHeight()
                                        .background(MaterialTheme.colorScheme.surface)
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
                                                .background(
                                                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                    else Color.Transparent
                                                )
                                                .clickable { vm.selectTab(tab) }
                                                .padding(horizontal = 12.dp)
                                                .testTag("admin_tab_${tab.name.lowercase()}"),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = tab.label,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Box(modifier = Modifier.weight(1f).fillMaxHeight()) { tabBody() }
                            }
                        } else {
                            Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surface)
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
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) { tabBody() }
                            }
                        }
                    }
                }

                if (wide) {
                    mainContent()
                } else {
                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        drawerContent = {
                            ModalDrawerSheet(
                                drawerContainerColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.width(260.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .verticalScroll(rememberScrollState())
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        "Admin Navigation",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    Spacer(Modifier.height(4.dp))
                                    state.visibleTabs.forEach { tab ->
                                        NavigationDrawerItem(
                                            label = { Text(tab.label, maxLines = 1) },
                                            selected = state.activeTab == tab,
                                            onClick = {
                                                vm.selectTab(tab)
                                                scope.launch { drawerState.close() }
                                            },
                                            modifier = Modifier.height(48.dp)
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    NavigationDrawerItem(
                                        label = { Text("Change 6-Digit PIN") },
                                        selected = false,
                                        onClick = {
                                            scope.launch { drawerState.close() }
                                            vm.openChangePinDialog()
                                        },
                                        modifier = Modifier.height(48.dp)
                                    )
                                    NavigationDrawerItem(
                                        label = { Text("Lock & Sign Out", color = StatusError) },
                                        selected = false,
                                        onClick = {
                                            scope.launch { drawerState.close() }
                                            vm.logoutAdmin(null)
                                        },
                                        modifier = Modifier.height(48.dp)
                                    )
                                }
                            }
                        }
                    ) {
                        mainContent()
                    }
                }
            }

            if (state.showChangePinDialog) {
                var newPin by remember { mutableStateOf("") }
                AlertDialog(
                    onDismissRequest = vm::closeChangePinDialog,
                    title = { Text("Change 6-Digit Admin PIN") },
                    text = {
                        OutlinedTextField(
                            value = newPin,
                            onValueChange = { if (it.length <= AdminConstants.PIN_LENGTH && it.all(Char::isDigit)) newPin = it },
                            label = { Text("New 6-digit PIN") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = { vm.setupOrChangePin(newPin); newPin = "" },
                            enabled = newPin.length == AdminConstants.PIN_LENGTH
                        ) { Text("Update PIN") }
                    },
                    dismissButton = {
                        TextButton(onClick = vm::closeChangePinDialog) { Text("Cancel") }
                    }
                )
            }
        }
    }
}

@Composable
private fun AdminPinGateScreen(
    state: AdminUiState,
    onSetupPin: (String) -> Unit,
    onUnlock: (String) -> Unit,
    onResetPinWithGoogle: (String) -> Unit,
    onClose: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var showForgotDialog by remember { mutableStateOf(false) }
    var resetPin by remember { mutableStateOf("") }
    val needsSetup = !state.hasPinSet
    val isLockedOut = state.pinLockRemainingSec > 0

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
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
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
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Role: ${state.availableRole.label}. Locked for ${AdminConstants.PIN_LOCK_DURATION_MINUTES} minutes after ${AdminConstants.PIN_MAX_ATTEMPTS} failed attempts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (isLockedOut) {
                    val mins = state.pinLockRemainingSec / 60
                    val secs = state.pinLockRemainingSec % 60
                    Surface(
                        color = StatusError.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "PIN locked due to failed attempts. Retry in %02d:%02d or reset via Google.".format(mins, secs),
                            color = StatusError,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    state.pinExpiredMessage?.let { msg ->
                        Surface(
                            color = StatusWarning.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = msg,
                                color = StatusWarning,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= AdminConstants.PIN_LENGTH && it.all(Char::isDigit)) pin = it },
                    label = { Text("6-digit PIN") },
                    singleLine = true,
                    enabled = !isLockedOut,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().testTag("admin_pin_input")
                )
                state.pinError?.let {
                    if (!isLockedOut && it != state.pinExpiredMessage) {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = StatusError)
                    }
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
                    enabled = !isLockedOut && pin.length == AdminConstants.PIN_LENGTH && !state.isLoading,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_pin_submit")
                ) {
                    Text(if (needsSetup) "Save Admin PIN" else "Unlock Admin Panel")
                }
                if (!needsSetup) {
                    TextButton(
                        onClick = { showForgotDialog = true },
                        modifier = Modifier.height(48.dp).testTag("admin_forgot_pin_button")
                    ) {
                        Text("Forgot PIN? Reset via Google")
                    }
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

    if (showForgotDialog) {
        AlertDialog(
            onDismissRequest = { showForgotDialog = false },
            title = { Text("Reset Admin PIN with Google") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Enter a new 6-digit Admin PIN and complete fresh Google account verification to unlock.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = resetPin,
                        onValueChange = { if (it.length <= AdminConstants.PIN_LENGTH && it.all(Char::isDigit)) resetPin = it },
                        label = { Text("New 6-digit PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val candidate = resetPin
                        resetPin = ""
                        showForgotDialog = false
                        onResetPinWithGoogle(candidate)
                    },
                    enabled = resetPin.length == AdminConstants.PIN_LENGTH
                ) {
                    Text("Verify Google & Reset")
                }
            },
            dismissButton = {
                TextButton(onClick = { showForgotDialog = false }) { Text("Cancel") }
            }
        )
    }
}
