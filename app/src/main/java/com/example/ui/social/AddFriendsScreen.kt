package com.example.ui.social

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.ContactMatchItem
import com.example.data.model.SocialUserCard
import com.example.social.ProfileShareUtils
import com.example.ui.components.EmptyState
import com.example.ui.components.LoadingSkeletonList
import com.example.ui.theme.StatusSuccess

@Composable
fun AddFriendsScreen(
    findFriendsEnabled: Boolean,
    suggestions: List<SocialUserCard>,
    isLoadingSuggestions: Boolean,
    suggestionsError: String?,
    contacts: List<ContactMatchItem>,
    isLoadingContacts: Boolean,
    onBack: () -> Unit,
    onToggleFindFriends: (Boolean) -> Unit,
    onRefreshSuggestions: () -> Unit,
    onRefreshContacts: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenUser: (String) -> Unit,
    onFollow: (String) -> Unit,
    onUnfollow: (String) -> Unit,
    onCancelRequest: (String) -> Unit,
    onDismissSuggestion: (String) -> Unit
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Find Friends, 1 = All Contacts
    var menuExpanded by remember { mutableStateOf(false) }
    var contactSearch by remember { mutableStateOf("") }
    var hasContactsPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        )
    }

    val contactsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasContactsPermission = granted
        if (granted) onRefreshContacts()
    }

    LaunchedEffect(Unit) {
        onRefreshSuggestions()
        if (hasContactsPermission) onRefreshContacts()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("add_friends_back")) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = "Add Friends",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onOpenQrScanner, modifier = Modifier.testTag("add_friends_qr_scan")) {
                Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Scan QR code")
            }
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.testTag("add_friends_menu")) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Options")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text("Find Friends")
                                Switch(
                                    checked = findFriendsEnabled,
                                    onCheckedChange = {
                                        onToggleFindFriends(it)
                                        menuExpanded = false
                                    }
                                )
                            }
                        },
                        onClick = {
                            onToggleFindFriends(!findFriendsEnabled)
                            menuExpanded = false
                        }
                    )
                    if (selectedTab == 1 && hasContactsPermission) {
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                            text = { Text("Refresh contacts") },
                            onClick = { menuExpanded = false; onRefreshContacts() }
                        )
                    }
                }
            }
        }

        // Exact 2 sections: left = Find Friends, right = All Contacts
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Find Friends") },
                modifier = Modifier.testTag("tab_find_friends")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("All Contacts") },
                modifier = Modifier.testTag("tab_all_contacts")
            )
        }

        if (selectedTab == 0) {
            FindFriendsSection(
                enabled = findFriendsEnabled,
                suggestions = suggestions,
                isLoading = isLoadingSuggestions,
                error = suggestionsError,
                onEnable = { onToggleFindFriends(true) },
                onRetry = onRefreshSuggestions,
                onOpenUser = onOpenUser,
                onFollow = onFollow,
                onUnfollow = onUnfollow,
                onCancelRequest = onCancelRequest,
                onDismiss = onDismissSuggestion
            )
        } else {
            AllContactsSection(
                hasPermission = hasContactsPermission,
                contacts = contacts,
                isLoading = isLoadingContacts,
                search = contactSearch,
                onSearchChange = { contactSearch = it },
                onRequestPermission = { contactsLauncher.launch(Manifest.permission.READ_CONTACTS) },
                onRefresh = onRefreshContacts,
                onOpenUser = onOpenUser,
                onFollow = onFollow,
                onUnfollow = onUnfollow,
                onCancelRequest = onCancelRequest,
                onInvite = {
                    ProfileShareUtils.shareText(
                        context,
                        ProfileShareUtils.buildAppInviteMessage(context),
                        "Invite to LiveConnect"
                    )
                }
            )
        }
    }
}

@Composable
private fun FindFriendsSection(
    enabled: Boolean,
    suggestions: List<SocialUserCard>,
    isLoading: Boolean,
    error: String?,
    onEnable: () -> Unit,
    onRetry: () -> Unit,
    onOpenUser: (String) -> Unit,
    onFollow: (String) -> Unit,
    onUnfollow: (String) -> Unit,
    onCancelRequest: (String) -> Unit,
    onDismiss: (String) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        when {
            !enabled -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    EmptyState(
                        icon = Icons.Outlined.PersonAdd,
                        title = "Find Friends is off",
                        description = "Turn it on to discover suggested accounts and appear in others' suggestions."
                    )
                    Button(onClick = onEnable, shape = RoundedCornerShape(12.dp), modifier = Modifier.height(48.dp)) {
                        Text("Turn on Find Friends")
                    }
                }
            }
            isLoading -> {
                LoadingSkeletonList(itemCount = 5)
            }
            error != null -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(error, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                    OutlinedButton(onClick = onRetry, modifier = Modifier.height(48.dp)) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retry")
                    }
                }
            }
            suggestions.isEmpty() -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    EmptyState(
                        icon = Icons.Outlined.PersonAdd,
                        title = "No suggestions yet",
                        description = "As more people join LiveConnect, recommended accounts will appear here automatically."
                    )
                    OutlinedButton(onClick = onRetry, modifier = Modifier.height(48.dp)) {
                        Text("Refresh")
                    }
                }
            }
            else -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(suggestions, key = { it.id }) { card ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onOpenUser(card.id) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                UserAvatar(card.displayName, isOnline = card.isOnline, size = 48.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = card.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (card.isVerified) {
                                            Spacer(Modifier.width(4.dp))
                                            VerifiedBadge(size = 15.dp)
                                        }
                                    }
                                    Text(
                                        text = "@${card.username}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (card.isRecentlyJoined) {
                                            Text(
                                                text = "Recently joined",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = StatusSuccess,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(StatusSuccess.copy(alpha = 0.14f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        if (card.mutualConnectionsCount > 0) {
                                            Text(
                                                text = "${card.mutualConnectionsCount} mutual",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        } else if (card.sameLocationBoost && !card.country.isNullOrBlank()) {
                                            Text(
                                                text = card.country,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                FollowButton(
                                    relation = card.relation,
                                    preferAddLabel = true,
                                    onFollow = { onFollow(card.id) },
                                    onUnfollow = { onUnfollow(card.id) },
                                    onCancelRequest = { onCancelRequest(card.id) }
                                )
                                IconButton(
                                    onClick = { onDismiss(card.id) },
                                    modifier = Modifier.testTag("dismiss_suggestion_${card.id}")
                                ) {
                                    Icon(
                                        Icons.Outlined.Close,
                                        contentDescription = "Dismiss suggestion",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
private fun AllContactsSection(
    hasPermission: Boolean,
    contacts: List<ContactMatchItem>,
    isLoading: Boolean,
    search: String,
    onSearchChange: (String) -> Unit,
    onRequestPermission: () -> Unit,
    onRefresh: () -> Unit,
    onOpenUser: (String) -> Unit,
    onFollow: (String) -> Unit,
    onUnfollow: (String) -> Unit,
    onCancelRequest: (String) -> Unit,
    onInvite: () -> Unit
) {
    if (!hasPermission) {
        // ContactsStep permission prompt
        Column(
            modifier = Modifier.fillMaxSize().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Outlined.Contacts, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(14.dp))
            Text("Sync your contacts", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                "Find friends already on LiveConnect. Phone numbers are matched privately using HMAC-SHA256 hashes and are never shown or stored in readable form.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onRequestPermission,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("contacts_allow_button")
            ) {
                Text("Allow Contacts Access")
            }
        }
        return
    }

    val filtered = remember(contacts, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) contacts else contacts.filter {
            it.contactName.lowercase().contains(q) ||
                it.matchedUser?.username?.lowercase()?.contains(q) == true ||
                it.matchedUser?.displayName?.lowercase()?.contains(q) == true
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = search,
                onValueChange = onSearchChange,
                placeholder = { Text("Search contacts") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onRefresh, modifier = Modifier.testTag("refresh_contacts_button")) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh contacts")
            }
        }

        if (isLoading) {
            LoadingSkeletonList(itemCount = 5)
        } else if (filtered.isEmpty()) {
            EmptyState(
                icon = Icons.Outlined.Contacts,
                title = "No contacts found",
                description = "Add phone contacts on your device or tap Refresh to check again."
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.id }) { item ->
                    val matched = item.matchedUser
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = matched != null) { if (matched != null) onOpenUser(matched.id) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UserAvatar(
                                displayName = matched?.displayName ?: item.contactName,
                                isOnline = matched?.isOnline,
                                size = 44.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = matched?.displayName ?: item.contactName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (matched?.isVerified == true) {
                                        Spacer(Modifier.width(4.dp))
                                        VerifiedBadge(size = 15.dp)
                                    }
                                }
                                Text(
                                    text = if (matched != null) "@${matched.username}" else "Not on LiveConnect yet",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (matched != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (matched != null) {
                                FollowButton(
                                    relation = matched.relation,
                                    preferAddLabel = true,
                                    onFollow = { onFollow(matched.id) },
                                    onUnfollow = { onUnfollow(matched.id) },
                                    onCancelRequest = { onCancelRequest(matched.id) }
                                )
                            } else {
                                OutlinedButton(
                                    onClick = onInvite,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Invite")
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                }
            }
        }
    }
}
