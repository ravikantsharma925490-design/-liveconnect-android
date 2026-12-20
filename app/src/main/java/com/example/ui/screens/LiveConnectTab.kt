package com.example.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.automirrored.outlined.ManageSearch
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Exact 5-tab navigation structure for LiveConnect.
 * Order requirement: Family sits immediately after Calls.
 */
enum class LiveConnectTab(
    val route: String,
    val labelKey: String,
    val fallbackLabel: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val emptyTitleKey: String,
    val emptyTitleFallback: String,
    val emptyBodyKey: String,
    val emptyBodyFallback: String,
    val testTag: String
) {
    Messages(
        route = "messages",
        labelKey = "nav.messages",
        fallbackLabel = "Messages",
        selectedIcon = Icons.Filled.ChatBubble,
        unselectedIcon = Icons.Outlined.ChatBubbleOutline,
        emptyTitleKey = "empty.messages.title",
        emptyTitleFallback = "Messages are ready to wire",
        emptyBodyKey = "empty.messages.body",
        emptyBodyFallback = "Direct and group chats will appear here in the next milestone.",
        testTag = "tab_messages"
    ),
    SearchId(
        route = "search_id",
        labelKey = "nav.search",
        fallbackLabel = "Search ID",
        selectedIcon = Icons.AutoMirrored.Filled.ManageSearch,
        unselectedIcon = Icons.AutoMirrored.Outlined.ManageSearch,
        emptyTitleKey = "empty.search.title",
        emptyTitleFallback = "Search ID coming soon",
        emptyBodyKey = "empty.search.body",
        emptyBodyFallback = "Look up people by unique username or ID once discovery is added.",
        testTag = "tab_search_id"
    ),
    Calls(
        route = "calls",
        labelKey = "nav.calls",
        fallbackLabel = "Calls",
        selectedIcon = Icons.Filled.Call,
        unselectedIcon = Icons.Outlined.Call,
        emptyTitleKey = "empty.calls.title",
        emptyTitleFallback = "Calls foundation ready",
        emptyBodyKey = "empty.calls.body",
        emptyBodyFallback = "1-to-1 WebRTC video and audio calling will connect here.",
        testTag = "tab_calls"
    ),
    Family(
        route = "family",
        labelKey = "nav.family",
        fallbackLabel = "Family",
        selectedIcon = Icons.Filled.Groups,
        unselectedIcon = Icons.Outlined.Groups,
        emptyTitleKey = "empty.family.title",
        emptyTitleFallback = "Family groups coming soon",
        emptyBodyKey = "empty.family.body",
        emptyBodyFallback = "Create or join scalable family spaces right after Calls.",
        testTag = "tab_family"
    ),
    Profile(
        route = "profile",
        labelKey = "nav.profile",
        fallbackLabel = "Profile",
        selectedIcon = Icons.Filled.Person,
        unselectedIcon = Icons.Outlined.PersonOutline,
        emptyTitleKey = "empty.profile.title",
        emptyTitleFallback = "Profile & settings shell",
        emptyBodyKey = "empty.profile.body",
        emptyBodyFallback = "Account sign-in, privacy controls, and preferences will live here.",
        testTag = "tab_profile"
    )
}
