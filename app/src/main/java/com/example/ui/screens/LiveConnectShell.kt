package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CheckState
import com.example.data.model.SocialHandleItem
import com.example.i18n.t
import com.example.ui.components.BrandLogo
import com.example.ui.components.EmptyState
import com.example.ui.components.LoadingSkeletonList
import com.example.ui.components.ToastHost
import com.example.ui.profile.EditProfileModal
import com.example.ui.profile.ProfileTabContent
import com.example.data.model.ConversationItem
import com.example.data.model.MuteDuration
import com.example.data.model.CallRecord
import com.example.data.model.CallType
import com.example.data.model.SocialUserCard
import com.example.ui.calls.CallsTabScreen
import com.example.ui.calls.CallsUiState
import com.example.ui.chat.ChatUiState
import com.example.ui.chat.MessagesTabScreen
import com.example.data.model.AnnouncementItem
import com.example.data.model.FamilyInviteItem
import com.example.data.model.FamilySummary
import com.example.ui.family.FamilyTabScreen
import com.example.ui.family.FamilyUiState
import com.example.ui.notifications.NotificationsUiState
import com.example.ui.notifications.PushPermissionBanner
import com.example.ui.social.SearchTabScreen
import com.example.ui.social.SocialUiState
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

@Composable
fun LiveConnectShell(
    state: FoundationUiState,
    socialState: SocialUiState = SocialUiState(),
    onSelectTab: (LiveConnectTab) -> Unit,
    onToggleTheme: () -> Unit,
    onOpenStatusSheet: () -> Unit,
    onCloseStatusSheet: () -> Unit,
    onRefreshStatus: () -> Unit,
    onToggleSkeletonPreview: () -> Unit,
    onOpenEditProfile: () -> Unit,
    onCloseEditProfile: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAddFriends: () -> Unit = {},
    onSearchQueryChange: (String) -> Unit = {},
    onRefreshSearch: () -> Unit = {},
    onOpenQrScanner: () -> Unit = {},
    onOpenUserProfile: (String) -> Unit = {},
    onFollowUser: (String) -> Unit = {},
    onUnfollowUser: (String) -> Unit = {},
    onCancelFollowRequest: (String) -> Unit = {},
    onOpenMyFollows: (Int) -> Unit = {},
    onOpenMyShareQr: () -> Unit = {},
    onOpenVerification: () -> Unit = {},
    onCheckUsername: suspend (String) -> Boolean,
    onSaveProfile: (String, String, String?, String, String, String) -> Unit,
    onSaveSocialHandles: (List<SocialHandleItem>) -> Unit,
    onDismissToast: () -> Unit,
    chatState: ChatUiState = ChatUiState(),
    onChatQueryChange: (String) -> Unit = {},
    onOpenConversation: (ConversationItem) -> Unit = {},
    onNewChatClick: () -> Unit = {},
    onToggleChatMultiSelect: (String) -> Unit = {},
    onSelectAllChats: () -> Unit = {},
    onClearChatMultiSelect: () -> Unit = {},
    onTogglePinChat: (String) -> Unit = {},
    onDeleteChat: (String) -> Unit = {},
    onMuteChat: (String, MuteDuration) -> Unit = { _, _ -> },
    onBlockChatUser: (String) -> Unit = {},
    onClearChatHistory: (String) -> Unit = {},
    onPinSelectedChats: () -> Unit = {},
    onMuteSelectedChats: (MuteDuration) -> Unit = {},
    onClearSelectedChats: () -> Unit = {},
    onDeleteSelectedChats: () -> Unit = {},
    callsState: CallsUiState = CallsUiState(),
    canCallUser: (SocialUserCard) -> Boolean = { false },
    onCallsQueryChange: (String) -> Unit = {},
    onRefreshCalls: () -> Unit = {},
    onNewCallClick: () -> Unit = {},
    onCloseNewCall: () -> Unit = {},
    onSearchNewCall: (String) -> Unit = {},
    onStartCall: (String, CallType) -> Unit = { _, _ -> },
    onDeleteCall: (String) -> Unit = {},
    onClearAllCalls: () -> Unit = {},
    onSelectCallDetail: (CallRecord?) -> Unit = {},
    notificationsState: NotificationsUiState = NotificationsUiState(),
    onOpenNotifications: () -> Unit = {},
    onDismissPushBanner: () -> Unit = {},
    showPushBanner: Boolean = false,
    onPushPermissionResult: (Boolean) -> Unit = {},
    familyState: FamilyUiState = FamilyUiState(),
    onCreateFamilyClick: () -> Unit = {},
    onJoinFamilyClick: () -> Unit = {},
    onOpenFamily: (FamilySummary) -> Unit = {},
    onRespondFamilyInvite: (FamilyInviteItem, Boolean) -> Unit = { _, _ -> },
    officialLastText: String = "",
    officialLastTime: String = "",
    officialUnreadCount: Int = 0,
    onOpenOfficialChat: () -> Unit = {},
    topAnnouncement: AnnouncementItem? = null,
    onDismissAnnouncement: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = state.selectedTab != LiveConnectTab.Messages) {
        onSelectTab(LiveConnectTab.Messages)
    }

    val overallStatusColor = when {
        state.status.sqlite.state == CheckState.Error ||
            state.status.firestore.state == CheckState.Error -> StatusError
        state.status.sqlite.state == CheckState.Ready &&
            state.status.firestore.state == CheckState.Ready &&
            state.status.backendApi.state == CheckState.Ready -> StatusSuccess
        else -> StatusWarning
    }

    val tabContent: @Composable () -> Unit = {
        AnimatedContent(
            targetState = state.selectedTab,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
            label = "tab_content"
        ) { active ->
            when {
                active == LiveConnectTab.Messages && state.currentUser != null -> {
                    MessagesTabScreen(
                        state = chatState,
                        onQueryChange = onChatQueryChange,
                        onOpenConversation = onOpenConversation,
                        onNewChatClick = onNewChatClick,
                        onToggleMultiSelect = onToggleChatMultiSelect,
                        onSelectAll = onSelectAllChats,
                        onClearMultiSelect = onClearChatMultiSelect,
                        onTogglePin = onTogglePinChat,
                        onDelete = onDeleteChat,
                        onMute = onMuteChat,
                        onBlock = onBlockChatUser,
                        onClearChat = onClearChatHistory,
                        onPinSelected = onPinSelectedChats,
                        onMuteSelected = onMuteSelectedChats,
                        onClearSelected = onClearSelectedChats,
                        onDeleteSelected = onDeleteSelectedChats,
                        officialLastText = officialLastText,
                        officialLastTime = officialLastTime,
                        officialUnreadCount = officialUnreadCount,
                        onOpenOfficialChat = onOpenOfficialChat,
                        topAnnouncement = topAnnouncement,
                        onDismissAnnouncement = onDismissAnnouncement
                    )
                }
                active == LiveConnectTab.Calls && state.currentUser != null -> {
                    CallsTabScreen(
                        state = callsState,
                        canCall = canCallUser,
                        onQueryChange = onCallsQueryChange,
                        onRefresh = onRefreshCalls,
                        onNewCallClick = onNewCallClick,
                        onCloseNewCall = onCloseNewCall,
                        onSearchNewCall = onSearchNewCall,
                        onStartCall = onStartCall,
                        onDeleteCall = onDeleteCall,
                        onClearAll = onClearAllCalls,
                        onSelectDetail = onSelectCallDetail
                    )
                }
                active == LiveConnectTab.Family && state.currentUser != null -> {
                    FamilyTabScreen(
                        state = familyState,
                        onCreateFamily = onCreateFamilyClick,
                        onJoinWithCode = onJoinFamilyClick,
                        onOpenFamily = onOpenFamily,
                        onRespondInvite = onRespondFamilyInvite
                    )
                }
                active == LiveConnectTab.SearchId && state.currentUser != null -> {
                    SearchTabScreen(
                        query = socialState.searchQuery,
                        results = socialState.searchResults,
                        isLoading = socialState.isSearching,
                        onQueryChange = onSearchQueryChange,
                        onOpenQrScanner = onOpenQrScanner,
                        onOpenUser = onOpenUserProfile,
                        onFollow = onFollowUser,
                        onUnfollow = onUnfollowUser,
                        onCancelRequest = onCancelFollowRequest,
                        onRefresh = onRefreshSearch
                    )
                }
                active == LiveConnectTab.Profile && state.currentUser != null && state.currentProfile != null -> {
                    ProfileTabContent(
                        user = state.currentUser,
                        profile = state.currentProfile,
                        socialHandles = state.socialHandles,
                        followCounts = socialState.myCounts,
                        verificationStatus = socialState.latestVerification?.status,
                        onOpenEditProfile = onOpenEditProfile,
                        onOpenSettings = onOpenSettings,
                        onOpenFollowers = { onOpenMyFollows(0) },
                        onOpenFollowing = { onOpenMyFollows(1) },
                        onOpenRequests = { onOpenMyFollows(2) },
                        onOpenShareQr = onOpenMyShareQr,
                        onOpenVerification = onOpenVerification,
                        onSaveSocialHandles = onSaveSocialHandles
                    )
                }
                else -> {
                    PlaceholderTabContent(
                        tab = active,
                        showSkeleton = state.showSkeletonPreview,
                        onToggleSkeleton = onToggleSkeletonPreview
                    )
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val useSideRail = maxWidth >= 600.dp

        if (useSideRail) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    Spacer(modifier = Modifier.height(14.dp))
                    BrandLogo(size = 38.dp)
                    Spacer(modifier = Modifier.height(20.dp))
                    LiveConnectTab.entries.forEach { tab ->
                        val selected = state.selectedTab == tab
                        val label = t(tab.labelKey, tab.fallbackLabel)
                        NavigationRailItem(
                            selected = selected,
                            onClick = { onSelectTab(tab) },
                            icon = {
                                if (tab == LiveConnectTab.Messages && chatState.unreadBadgeTotal > 0) {
                                    BadgedBox(badge = { Badge { Text("${chatState.unreadBadgeTotal.coerceAtMost(99)}") } }) {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = label
                                        )
                                    }
                                } else if (tab == LiveConnectTab.Calls && callsState.missedBadgeCount > 0) {
                                    BadgedBox(badge = { Badge(containerColor = StatusError) { Text("${callsState.missedBadgeCount.coerceAtMost(99)}") } }) {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = label
                                        )
                                    }
                                } else if (tab == LiveConnectTab.Family && (familyState.unreadBadgeTotal + familyState.pendingInvites.size) > 0) {
                                    val total = familyState.unreadBadgeTotal + familyState.pendingInvites.size
                                    BadgedBox(badge = { Badge { Text("${total.coerceAtMost(99)}") } }) {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = label
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = label
                                    )
                                }
                            },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    ShellTopBar(state.selectedTab, state.isDarkTheme, overallStatusColor, notificationsState.unreadCount, onOpenNotifications, onOpenAddFriends, onToggleTheme, onOpenStatusSheet)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (showPushBanner && !notificationsState.pushBannerDismissed) {
                        PushPermissionBanner(onPermissionResult = onPushPermissionResult, onDismiss = onDismissPushBanner)
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        tabContent()
                        ToastHost(
                            toast = state.toast,
                            onDismiss = onDismissToast,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp)
                        )
                    }
                }
            }
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .statusBarsPadding()
                    ) {
                        ShellTopBar(state.selectedTab, state.isDarkTheme, overallStatusColor, notificationsState.unreadCount, onOpenNotifications, onOpenAddFriends, onToggleTheme, onOpenStatusSheet)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        if (showPushBanner && !notificationsState.pushBannerDismissed) {
                            PushPermissionBanner(onPermissionResult = onPushPermissionResult, onDismiss = onDismissPushBanner)
                        }
                    }
                },
                bottomBar = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp,
                            windowInsets = WindowInsets(0, 0, 0, 0),
                            modifier = Modifier.navigationBarsPadding()
                        ) {
                            LiveConnectTab.entries.forEach { tab ->
                                val selected = state.selectedTab == tab
                                val label = t(tab.labelKey, tab.fallbackLabel)
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { onSelectTab(tab) },
                                    icon = {
                                        if (tab == LiveConnectTab.Messages && chatState.unreadBadgeTotal > 0) {
                                            BadgedBox(badge = { Badge { Text("${chatState.unreadBadgeTotal.coerceAtMost(99)}") } }) {
                                                Icon(
                                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = label
                                                )
                                            }
                                        } else if (tab == LiveConnectTab.Calls && callsState.missedBadgeCount > 0) {
                                            BadgedBox(badge = { Badge(containerColor = StatusError) { Text("${callsState.missedBadgeCount.coerceAtMost(99)}") } }) {
                                                Icon(
                                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = label
                                                )
                                            }
                                        } else if (tab == LiveConnectTab.Family && (familyState.unreadBadgeTotal + familyState.pendingInvites.size) > 0) {
                                            val total = familyState.unreadBadgeTotal + familyState.pendingInvites.size
                                            BadgedBox(badge = { Badge { Text("${total.coerceAtMost(99)}") } }) {
                                                Icon(
                                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = label
                                                )
                                            }
                                        } else {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = label
                                            )
                                        }
                                    },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    alwaysShowLabel = true,
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    tabContent()
                    ToastHost(
                        toast = state.toast,
                        onDismiss = onDismissToast,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
                    )
                }
            }
        }
    }

    if (state.showStatusSheet) {
        FoundationStatusSheet(
            status = state.status,
            platform = state.platform,
            isDarkTheme = state.isDarkTheme,
            isChecking = state.isCheckingStatus,
            onToggleTheme = onToggleTheme,
            onRefresh = onRefreshStatus,
            onDismiss = onCloseStatusSheet
        )
    }

    if (state.showEditProfile && state.currentProfile != null) {
        EditProfileModal(
            profile = state.currentProfile,
            isBusy = state.isAuthBusy,
            onCheckUsername = onCheckUsername,
            onSave = onSaveProfile,
            onDismiss = onCloseEditProfile
        )
    }
}

@Composable
private fun ShellTopBar(
    activeTab: LiveConnectTab,
    isDarkTheme: Boolean,
    statusDotColor: Color,
    unreadNotifications: Int,
    onOpenNotifications: () -> Unit,
    onOpenAddFriends: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenStatusSheet: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BrandLogo(size = 34.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = t("app.name", "LiveConnect"),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = t(activeTab.labelKey, activeTab.fallbackLabel),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onOpenNotifications, modifier = Modifier.testTag("open_notifications_button")) {
            if (unreadNotifications > 0) {
                BadgedBox(badge = { Badge { Text("${unreadNotifications.coerceAtMost(99)}") } }) {
                    Icon(
                        imageVector = Icons.Outlined.Notifications,
                        contentDescription = "Notifications",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Outlined.Notifications,
                    contentDescription = "Notifications",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        IconButton(onClick = onOpenAddFriends, modifier = Modifier.testTag("open_add_friends_button")) {
            Icon(
                imageVector = Icons.Outlined.PersonAdd,
                contentDescription = "Add Friends",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(23.dp)
            )
        }
        IconButton(onClick = onOpenStatusSheet, modifier = Modifier.testTag("foundation_status_button")) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.MonitorHeart,
                    contentDescription = stringResource(id = R.string.cd_foundation_status),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusDotColor)
                        .border(1.dp, MaterialTheme.colorScheme.surface, CircleShape)
                )
            }
        }
        IconButton(onClick = onToggleTheme, modifier = Modifier.testTag("theme_toggle_button")) {
            Icon(
                imageVector = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                contentDescription = stringResource(id = R.string.cd_toggle_theme),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun PlaceholderTabContent(
    tab: LiveConnectTab,
    showSkeleton: Boolean,
    onToggleSkeleton: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        if (showSkeleton) {
            Column(
                modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(t(tab.labelKey, tab.fallbackLabel), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LoadingSkeletonList(itemCount = 4)
                androidx.compose.material3.TextButton(onClick = onToggleSkeleton, modifier = Modifier.height(48.dp)) {
                    Text("Show placeholder")
                }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyState(
                    icon = tab.unselectedIcon,
                    title = t(tab.emptyTitleKey, tab.emptyTitleFallback),
                    description = t(tab.emptyBodyKey, tab.emptyBodyFallback)
                )
                androidx.compose.material3.TextButton(
                    onClick = onToggleSkeleton,
                    modifier = Modifier.height(48.dp).clip(RoundedCornerShape(12.dp)).testTag("toggle_skeleton_preview")
                ) {
                    Text("Preview loading skeleton", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
