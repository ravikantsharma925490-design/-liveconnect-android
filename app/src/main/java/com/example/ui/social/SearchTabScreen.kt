package com.example.ui.social

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.SocialUserCard
import com.example.social.PresenceFormatter
import com.example.ui.components.EmptyState
import com.example.ui.components.LoadingSkeletonList
import com.example.ui.theme.StatusSuccess

@Composable
fun SearchTabScreen(
    query: String,
    results: List<SocialUserCard>,
    isLoading: Boolean,
    onQueryChange: (String) -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenUser: (String) -> Unit,
    onFollow: (String) -> Unit,
    onUnfollow: (String) -> Unit,
    onCancelRequest: (String) -> Unit,
    onRefresh: () -> Unit,
    onReportUser: (SocialUserCard) -> Unit = {}
) {
    LaunchedEffect(Unit) {
        onRefresh()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().widthIn(max = 580.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Search @username or display name") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).testTag("search_id_input")
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                ) {
                    IconButton(
                        onClick = onOpenQrScanner,
                        modifier = Modifier.testTag("search_qr_scan_button")
                    ) {
                        Icon(
                            Icons.Outlined.QrCodeScanner,
                            contentDescription = "Scan QR code",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            when {
                isLoading -> {
                    LoadingSkeletonList(itemCount = 4)
                }
                results.isEmpty() -> {
                    EmptyState(
                        icon = Icons.Outlined.Search,
                        title = if (query.isBlank()) "Find people on LiveConnect" else "No user found",
                        description = if (query.isBlank()) {
                            "Search by unique @username or display name, or scan a profile QR code."
                        } else {
                            "No matching accounts found for \"$query\"."
                        }
                    )
                }
                else -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(results, key = { it.id }) { card ->
                            SearchResultCard(
                                card = card,
                                onClick = { onOpenUser(card.id) },
                                onFollow = { onFollow(card.id) },
                                onUnfollow = { onUnfollow(card.id) },
                                onCancelRequest = { onCancelRequest(card.id) },
                                onReportUser = { onReportUser(card) }
                            )
                        }
                        item { Spacer(Modifier.height(16.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    card: SocialUserCard,
    onClick: () -> Unit,
    onFollow: () -> Unit,
    onUnfollow: () -> Unit,
    onCancelRequest: () -> Unit,
    onReportUser: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .testTag("search_result_${card.username}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val effectivelyOnline = PresenceFormatter.isEffectivelyOnline(card.isOnline, card.lastSeen)
            UserAvatar(
                displayName = card.displayName,
                avatarUrl = card.avatarUrl,
                isOnline = effectivelyOnline,
                size = 48.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = card.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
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
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when {
                        effectivelyOnline -> "Online"
                        card.isPrivate -> "Private account"
                        card.lastSeen.isNotBlank() -> PresenceFormatter.formatLastSeen(card.isOnline, card.lastSeen)
                        !card.country.isNullOrBlank() -> card.country
                        else -> "Offline"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (effectivelyOnline) StatusSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            FollowButton(
                relation = card.relation,
                onFollow = onFollow,
                onUnfollow = onUnfollow,
                onCancelRequest = onCancelRequest
            )
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("search_user_more_${card.username}")
                ) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Outlined.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        text = { Text("Report user", color = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menuExpanded = false
                            onReportUser()
                        }
                    )
                }
            }
        }
    }
}
