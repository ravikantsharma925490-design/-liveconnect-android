package com.example.ui.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Forward
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Done
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PermMedia
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ChatMessage
import com.example.data.model.ConversationItem
import com.example.data.model.DisappearingDuration
import com.example.data.model.MessageDeliveryStatus
import com.example.data.model.MuteDuration
import com.example.data.model.QUICK_REACTIONS
import com.example.data.model.TypingUser
import com.example.social.PresenceFormatter
import com.example.ui.social.UserAvatar
import com.example.ui.social.VerifiedBadge
import com.example.ui.theme.StatusSuccess
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatWindowScreen(
    conversation: ConversationItem,
    currentUserId: String,
    state: ChatUiState,
    isDarkMode: Boolean,
    onBack: () -> Unit,
    onOpenGroupInfo: () -> Unit,
    onPlaceholderCall: (String) -> Unit,
    onSearchMessages: () -> Unit = {},
    onOpenSharedMedia: () -> Unit,
    onMuteConversation: (MuteDuration) -> Unit,
    onSetDisappearing: (DisappearingDuration) -> Unit,
    onOpenThemePicker: () -> Unit,
    onOpenBubblePicker: () -> Unit,
    onToggleAutoTranslate: () -> Unit = {},
    onOpenChatTranslateLanguage: () -> Unit = {},
    onReportChat: () -> Unit,
    onBlockChat: () -> Unit,
    onClearChat: () -> Unit,
    onLoadOlder: () -> Unit,
    onReply: (ChatMessage) -> Unit,
    onCancelReply: () -> Unit,
    onComposerTextChanged: (String) -> Unit,
    onSendText: (String) -> Unit,
    onSendSticker: (String) -> Unit,
    onSendMediaUri: (android.net.Uri, String) -> Unit,
    onStartRecording: () -> Unit,
    onFinishRecording: (Boolean) -> Unit,
    onToggleVoicePlay: (ChatMessage) -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleReaction: (String, String) -> Unit,
    onTogglePin: (ChatMessage) -> Unit,
    onForward: (ChatMessage) -> Unit,
    onTranslate: (ChatMessage) -> Unit,
    onToggleShowOriginal: (String) -> Unit,
    onDeleteMessage: (ChatMessage, Boolean) -> Unit,
    onReportMessage: (ChatMessage) -> Unit,
    onOpenImage: (ChatMessage) -> Unit,
    onToast: (String) -> Unit
) {
    BackHandler { onBack() }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val theme = remember(conversation.themeId) { ChatThemes.get(conversation.themeId) }
    val palette = remember(theme, isDarkMode) { theme.resolve(isDarkMode) }

    var headerMenuOpen by remember { mutableStateOf(false) }
    var showMuteDialog by remember { mutableStateOf(false) }
    var showDisappearingDialog by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeSearchIdx by remember { mutableIntStateOf(0) }
    var deleteDialogTarget by remember { mutableStateOf<ChatMessage?>(null) }

    val matchingIndices = remember(state.messages, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else state.messages.mapIndexedNotNull { idx, m ->
            if (!m.isDeleted && m.content.lowercase().contains(q)) idx else null
        }
    }

    val isNearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= (info.totalItemsCount - 3).coerceAtLeast(0)
        }
    }

    val isNearTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex <= 1 }
    }

    LaunchedEffect(isNearTop, state.hasMoreOlder, state.isLoadingOlder) {
        if (isNearTop && state.hasMoreOlder && !state.isLoadingOlder && state.messages.isNotEmpty()) {
            onLoadOlder()
        }
    }

    // Non-jumping auto-scroll: only scroll when WE send a message or user is already near bottom
    val lastMsg = state.messages.lastOrNull()
    LaunchedEffect(lastMsg?.id) {
        if (lastMsg != null && (lastMsg.senderId == currentUserId || isNearBottom)) {
            val targetIdx = (state.messages.size - 1).coerceAtLeast(0)
            listState.animateScrollToItem(targetIdx)
        }
    }

    val pinnedMessage = remember(state.messages, conversation.pinnedMessageId) {
        conversation.pinnedMessageId?.let { pid -> state.messages.firstOrNull { it.id == pid } }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .imePadding()
    ) {
        // Header
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("chat_window_back")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { if (conversation.isGroup) onOpenGroupInfo() }
                        .padding(vertical = 4.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val effectivelyOnline = !conversation.isGroup &&
                        PresenceFormatter.isEffectivelyOnline(conversation.isOnline, conversation.lastSeen)
                    UserAvatar(
                        displayName = conversation.title,
                        isOnline = if (conversation.isGroup) null else effectivelyOnline,
                        size = 40.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = conversation.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (conversation.isVerified) {
                                Spacer(Modifier.width(4.dp))
                                VerifiedBadge(size = 14.dp)
                            }
                        }
                        val statusText = when {
                            state.typingUsers.isNotEmpty() -> "typing..."
                            conversation.isGroup -> "${conversation.memberCount} members"
                            effectivelyOnline -> "Online"
                            conversation.lastSeen.isNotBlank() -> PresenceFormatter.formatLastSeen(
                                isOnline = conversation.isOnline,
                                lastSeenIso = conversation.lastSeen
                            )
                            else -> "@${conversation.username}"
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                state.typingUsers.isNotEmpty() -> MaterialTheme.colorScheme.primary
                                effectivelyOnline -> StatusSuccess
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1
                        )
                    }
                }
                IconButton(onClick = { onPlaceholderCall("Audio calling arrives in Part 5!") }) {
                    Icon(Icons.Outlined.Call, contentDescription = "Audio call")
                }
                IconButton(onClick = { onPlaceholderCall("Video calling arrives in Part 5!") }) {
                    Icon(Icons.Outlined.Videocam, contentDescription = "Video call")
                }
                Box {
                    IconButton(onClick = { headerMenuOpen = true }, modifier = Modifier.testTag("chat_header_menu")) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "Chat menu")
                    }
                    // EXACT 3-dot menu order:
                    // Search, Media/Links/Docs, Mute Notifications, Disappearing Messages, Chat Theme,
                    // then "More": Report, Block, Clear Chat
                    DropdownMenu(expanded = headerMenuOpen, onDismissRequest = { headerMenuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Search") },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            onClick = { headerMenuOpen = false; showSearchBar = true; onSearchMessages() }
                        )
                        DropdownMenuItem(
                            text = { Text("Media, Links & Docs") },
                            leadingIcon = { Icon(Icons.Outlined.PermMedia, contentDescription = null) },
                            onClick = { headerMenuOpen = false; onOpenSharedMedia() }
                        )
                        DropdownMenuItem(
                            text = { Text("Mute Notifications") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.VolumeOff, contentDescription = null) },
                            onClick = { headerMenuOpen = false; showMuteDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Disappearing Messages") },
                            leadingIcon = { Icon(Icons.Outlined.Timer, contentDescription = null) },
                            onClick = { headerMenuOpen = false; showDisappearingDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Chat Theme") },
                            leadingIcon = { Icon(Icons.Outlined.Palette, contentDescription = null) },
                            onClick = { headerMenuOpen = false; onOpenThemePicker() }
                        )
                        DropdownMenuItem(
                            text = {
                                val langLabel = state.chatTranslateLangCode?.uppercase() ?: "AUTO"
                                Text(if (state.autoTranslateEnabled) "Auto-Translate: On ($langLabel)" else "Auto-Translate: Off")
                            },
                            leadingIcon = { Icon(Icons.Outlined.Translate, contentDescription = null) },
                            onClick = { headerMenuOpen = false; onToggleAutoTranslate() }
                        )
                        DropdownMenuItem(
                            text = { Text("Translation Language") },
                            leadingIcon = { Icon(Icons.Outlined.Translate, contentDescription = null) },
                            onClick = { headerMenuOpen = false; onOpenChatTranslateLanguage() }
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text(
                            text = "More",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                        DropdownMenuItem(
                            text = { Text("Report", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Outlined.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { headerMenuOpen = false; onReportChat() }
                        )
                        DropdownMenuItem(
                            text = { Text("Block", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Outlined.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            enabled = !conversation.isGroup && conversation.otherUserId != null,
                            onClick = { headerMenuOpen = false; onBlockChat() }
                        )
                        DropdownMenuItem(
                            text = { Text("Clear Chat") },
                            leadingIcon = { Icon(Icons.Outlined.CleaningServices, contentDescription = null) },
                            onClick = { headerMenuOpen = false; onClearChat() }
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // In-chat Search Bar
        AnimatedVisibility(visible = showSearchBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it; activeSearchIdx = 0 },
                    placeholder = { Text("Search in chat") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).testTag("chat_search_bar_input")
                )
                if (matchingIndices.isNotEmpty()) {
                    Text(
                        text = "${activeSearchIdx + 1}/${matchingIndices.size}",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                }
                IconButton(
                    enabled = matchingIndices.isNotEmpty(),
                    onClick = {
                        activeSearchIdx = (activeSearchIdx - 1 + matchingIndices.size) % matchingIndices.size
                        scope.launch { listState.animateScrollToItem(matchingIndices[activeSearchIdx]) }
                    }
                ) { Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "Previous match") }
                IconButton(
                    enabled = matchingIndices.isNotEmpty(),
                    onClick = {
                        activeSearchIdx = (activeSearchIdx + 1) % matchingIndices.size
                        scope.launch { listState.animateScrollToItem(matchingIndices[activeSearchIdx]) }
                    }
                ) { Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Next match") }
                IconButton(onClick = { showSearchBar = false; searchQuery = "" }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close search")
                }
            }
        }

        // Pinned message pill
        AnimatedVisibility(visible = pinnedMessage != null) {
            pinnedMessage?.let { pm ->
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val idx = state.messages.indexOfFirst { it.id == pm.id }
                            if (idx >= 0) scope.launch { listState.animateScrollToItem(idx) }
                        }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.PushPin, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(pm.content, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onTogglePin(pm) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Unpin", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // Messages area with themed background
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            ChatThemeBackground(
                theme = theme,
                isDarkMode = isDarkMode,
                modifier = Modifier.fillMaxSize(),
                animate = true
            )

            if (state.isLoadingMessages) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (state.isLoadingOlder) {
                        item(key = "__loading_older__") {
                            Box(modifier = Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            }
                        }
                    }

                    itemsIndexed(state.messages, key = { _, m -> m.id }) { idx, msg ->
                        val prev = state.messages.getOrNull(idx - 1)
                        val showDate = prev == null || dateBucket(prev.createdAt) != dateBucket(msg.createdAt)
                        val isMe = msg.senderId == currentUserId
                        val isSearchMatch = idx in matchingIndices
                        var menuOpen by remember(msg.id) { mutableStateOf(false) }

                        if (showDate && msg.createdAt.isNotBlank()) {
                            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.Black.copy(alpha = 0.35f)
                                ) {
                                    Text(
                                        text = formatDateSeparator(msg.createdAt),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        if (msg.isSystem) {
                            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.Black.copy(alpha = 0.28f)
                                ) {
                                    Text(
                                        text = msg.content,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        } else {
                            val bubbleStyle = remember(msg.bubbleStyle) { ChatBubbles.get(msg.bubbleStyle) }
                            val isPlaying = state.playingMessageId == msg.id
                            val hasCustomBubble = bubbleStyle.id != ChatBubbles.DEFAULT_ID && !msg.isDeleted

                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = if (isMe) Alignment.CenterEnd else Alignment.CenterStart
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (!isMe && conversation.isGroup) {
                                        UserAvatar(displayName = msg.senderDisplayName, size = 28.dp)
                                    }
                                    Column(horizontalAlignment = if (isMe) Alignment.End else Alignment.Start) {
                                        if (!isMe && conversation.isGroup && (prev == null || prev.senderId != msg.senderId)) {
                                            Text(
                                                text = msg.senderDisplayName,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(start = 6.dp, bottom = 2.dp)
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .widthIn(max = 280.dp)
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(if (isSearchMatch) Color(0x66FACC15) else Color.Transparent)
                                                .combinedClickable(
                                                    onClick = {
                                                        if (msg.mediaType == "image" && !msg.isDeleted) onOpenImage(msg)
                                                    },
                                                    onLongClick = { if (!msg.isDeleted) menuOpen = true }
                                                )
                                        ) {
                                            val textColor = when {
                                                msg.isDeleted -> if (isMe) palette.sentSubtextColor else MaterialTheme.colorScheme.onSurfaceVariant
                                                hasCustomBubble -> bubbleStyle.textColor
                                                isMe -> palette.sentTextColor
                                                else -> MaterialTheme.colorScheme.onSurface
                                            }
                                            val subColor = when {
                                                hasCustomBubble -> bubbleStyle.textColor.copy(alpha = 0.72f)
                                                isMe -> palette.sentSubtextColor
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            }

                                            StyledBubble(
                                                style = if (isMe && !msg.isDeleted) bubbleStyle else ChatBubbles.get(ChatBubbles.DEFAULT_ID),
                                                overrideGradient = if (isMe && !hasCustomBubble) palette.sentBubbleColors else null,
                                                overrideFill = if (!isMe) MaterialTheme.colorScheme.surfaceContainerHigh else null
                                            ) {
                                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    // Reply quote preview
                                                    if (!msg.replyPreviewText.isNullOrBlank() && !msg.isDeleted) {
                                                        Column(
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .background(if (isMe) palette.sentQuoteBg else Color(0x18000000))
                                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                                        ) {
                                                            Text(
                                                                text = msg.replySenderName ?: "Message",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = textColor,
                                                                fontWeight = FontWeight.Bold
                                                            )
                                                            Text(
                                                                text = msg.replyPreviewText,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = subColor,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }

                                                    when {
                                                        msg.isDeleted -> Text(
                                                            msg.content,
                                                            color = textColor,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontStyle = FontStyle.Italic
                                                        )
                                                        msg.mediaType == "image" -> {
                                                            val bmp = rememberDecodedBitmap(msg.mediaUrl)
                                                            if (bmp != null) {
                                                                Image(
                                                                    bmp.asImageBitmap(),
                                                                    contentDescription = "Photo",
                                                                    contentScale = ContentScale.Crop,
                                                                    modifier = Modifier
                                                                        .widthIn(min = 160.dp, max = 230.dp)
                                                                        .height(180.dp)
                                                                        .clip(RoundedCornerShape(10.dp))
                                                                )
                                                            } else {
                                                                Text("📷 Photo", color = textColor, style = MaterialTheme.typography.bodyMedium)
                                                            }
                                                        }
                                                        msg.mediaType == "document" -> {
                                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                                Icon(Icons.Outlined.Description, contentDescription = null, tint = textColor)
                                                                Text(
                                                                    msg.mediaFileName ?: msg.content,
                                                                    color = textColor,
                                                                    style = MaterialTheme.typography.bodyMedium,
                                                                    maxLines = 2,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }
                                                        }
                                                        msg.mediaType == "audio" -> {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                            ) {
                                                                IconButton(
                                                                    onClick = { onToggleVoicePlay(msg) },
                                                                    modifier = Modifier.size(36.dp)
                                                                ) {
                                                                    Icon(
                                                                        if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                                                        contentDescription = if (isPlaying) "Pause" else "Play",
                                                                        tint = textColor
                                                                    )
                                                                }
                                                                Text(
                                                                    "Voice • ${msg.mediaDurationSec}s",
                                                                    color = textColor,
                                                                    style = MaterialTheme.typography.bodyMedium
                                                                )
                                                                Surface(
                                                                    shape = RoundedCornerShape(8.dp),
                                                                    color = Color.Black.copy(alpha = 0.2f),
                                                                    modifier = Modifier.clickable { onCycleSpeed() }
                                                                ) {
                                                                    Text(
                                                                        text = "${state.playbackSpeed}x",
                                                                        color = textColor,
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        msg.mediaType == "sticker" -> {
                                                            Text(msg.content, color = textColor, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                                                        }
                                                        else -> {
                                                            Text(
                                                                text = if (msg.showOriginal || msg.translatedText == null) msg.content else msg.content,
                                                                color = textColor,
                                                                style = MaterialTheme.typography.bodyMedium
                                                            )
                                                        }
                                                    }

                                                    // Upload progress bar
                                                    msg.uploadProgress?.let { p ->
                                                        if (p < 1f) {
                                                            LinearProgressIndicator(
                                                                progress = { p },
                                                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                                                            )
                                                        }
                                                    }

                                                    // Translation block below original message
                                                    if (msg.isTranslating) {
                                                        Text("Translating…", style = MaterialTheme.typography.labelSmall, color = subColor)
                                                    } else if (msg.translationError != null) {
                                                        Text(msg.translationError, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                                    } else if (msg.translatedText != null) {
                                                        HorizontalDivider(color = subColor.copy(alpha = 0.35f), modifier = Modifier.padding(vertical = 2.dp))
                                                        if (!msg.showOriginal) {
                                                            Text(
                                                                text = msg.translatedText,
                                                                color = textColor,
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                fontWeight = FontWeight.Medium
                                                            )
                                                        }
                                                        Text(
                                                            text = if (msg.showOriginal) "Show translation (${msg.translatedLangName})" else "Show original",
                                                            color = subColor,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            modifier = Modifier.clickable { onToggleShowOriginal(msg.id) }
                                                        )
                                                    }

                                                    // Timestamp + delivery status ticks
                                                    Row(
                                                        modifier = Modifier.align(Alignment.End),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        if (msg.isPinned) {
                                                            Icon(Icons.Outlined.PushPin, contentDescription = "Pinned", tint = subColor, modifier = Modifier.size(11.dp))
                                                        }
                                                        Text(
                                                            text = formatBubbleTime(msg.createdAt),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = subColor,
                                                            fontSize = 10.sp
                                                        )
                                                        if (isMe && !msg.isDeleted) {
                                                            when (msg.status) {
                                                                MessageDeliveryStatus.Sending -> Icon(Icons.Outlined.Schedule, contentDescription = "Sending", tint = subColor, modifier = Modifier.size(12.dp))
                                                                MessageDeliveryStatus.Sent -> Icon(Icons.Outlined.Done, contentDescription = "Sent", tint = subColor, modifier = Modifier.size(12.dp))
                                                                MessageDeliveryStatus.Delivered -> Icon(Icons.Outlined.DoneAll, contentDescription = "Delivered", tint = subColor, modifier = Modifier.size(12.dp))
                                                                MessageDeliveryStatus.Seen -> Icon(Icons.Outlined.DoneAll, contentDescription = "Seen", tint = Color(0xFF38BDF8), modifier = Modifier.size(12.dp))
                                                                MessageDeliveryStatus.Failed -> Text("!", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            // Long-press Message Actions Menu
                                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                                // Quick reaction emoji row
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    QUICK_REACTIONS.take(6).forEach { emoji ->
                                                        Text(
                                                            text = emoji,
                                                            fontSize = 20.sp,
                                                            modifier = Modifier
                                                                .clip(CircleShape)
                                                                .clickable { menuOpen = false; onToggleReaction(msg.id, emoji) }
                                                                .padding(4.dp)
                                                        )
                                                    }
                                                }
                                                HorizontalDivider()
                                                DropdownMenuItem(
                                                    text = { Text("Reply") },
                                                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Reply, contentDescription = null) },
                                                    onClick = { menuOpen = false; onReply(msg) }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Forward") },
                                                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Forward, contentDescription = null) },
                                                    onClick = { menuOpen = false; onForward(msg) }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Copy") },
                                                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                                                    onClick = {
                                                        menuOpen = false
                                                        clipboard.setText(AnnotatedString(msg.content))
                                                        onToast("Copied")
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(if (msg.isPinned) "Unpin" else "Pin") },
                                                    leadingIcon = { Icon(Icons.Outlined.PushPin, contentDescription = null) },
                                                    onClick = { menuOpen = false; onTogglePin(msg) }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Translate") },
                                                    leadingIcon = { Icon(Icons.Outlined.Translate, contentDescription = null) },
                                                    onClick = { menuOpen = false; onTranslate(msg) }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Chat Bubble") },
                                                    leadingIcon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null) },
                                                    onClick = { menuOpen = false; onOpenBubblePicker() }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                                    onClick = { menuOpen = false; deleteDialogTarget = msg }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Report", color = MaterialTheme.colorScheme.error) },
                                                    leadingIcon = { Icon(Icons.Outlined.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                                    onClick = { menuOpen = false; onReportMessage(msg) }
                                                )
                                            }
                                        }

                                        // Reaction pills
                                        if (msg.reactions.isNotEmpty()) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp)
                                            ) {
                                                msg.reactions.forEach { (emoji, users) ->
                                                    Surface(
                                                        shape = RoundedCornerShape(12.dp),
                                                        color = if (currentUserId in users) MaterialTheme.colorScheme.primaryContainer
                                                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                                                        modifier = Modifier.clickable { onToggleReaction(msg.id, emoji) }
                                                    ) {
                                                        Text(
                                                            text = "$emoji ${users.size}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // Group "seen by" label on latest own message
                                        if (isMe && conversation.isGroup && idx == state.messages.lastIndex && msg.seenByNames.isNotEmpty()) {
                                            Text(
                                                text = "Seen by ${msg.seenByNames.take(3).joinToString(", ")}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White.copy(alpha = 0.8f),
                                                modifier = Modifier.padding(top = 2.dp, end = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Snapchat-style animated typing bubble
                    if (state.typingUsers.isNotEmpty()) {
                        item(key = "__typing_bubble__") {
                            TypingBubble(user = state.typingUsers.first())
                        }
                    }
                }
            }
        }

        // Fixed input bar outside LazyColumn (zero-jump layout)
        ChatInputBar(
            isGroup = conversation.isGroup,
            members = state.activeMembers,
            replyTo = state.replyToMessage,
            isRecording = state.isRecordingVoice,
            recordingDurationSec = state.recordingDurationSec,
            recordingAmplitudes = state.recordingAmplitudes,
            onCancelReply = onCancelReply,
            onTextChanged = onComposerTextChanged,
            onSendText = onSendText,
            onSendSticker = onSendSticker,
            onSendMediaUri = onSendMediaUri,
            onStartRecording = onStartRecording,
            onFinishRecording = onFinishRecording,
            onToast = onToast
        )
    }

    if (showMuteDialog) {
        MuteDurationDialog(
            onSelect = { showMuteDialog = false; onMuteConversation(it) },
            onDismiss = { showMuteDialog = false }
        )
    }

    if (showDisappearingDialog) {
        DisappearingMessagesDialog(
            currentSeconds = conversation.disappearingSeconds,
            onSelect = { showDisappearingDialog = false; onSetDisappearing(it) },
            onDismiss = { showDisappearingDialog = false }
        )
    }

    deleteDialogTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteDialogTarget = null },
            title = { Text("Delete message?") },
            text = { Text("You can remove this message just for yourself or delete it for everyone in the chat.") },
            confirmButton = {
                if (target.senderId == currentUserId) {
                    TextButton(onClick = { deleteDialogTarget = null; onDeleteMessage(target, true) }) {
                        Text("Delete for everyone", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { deleteDialogTarget = null }) { Text("Cancel") }
                    TextButton(onClick = { deleteDialogTarget = null; onDeleteMessage(target, false) }) {
                        Text("Delete for me")
                    }
                }
            }
        )
    }
}

@Composable
private fun TypingBubble(user: TypingUser) {
    val inf = rememberInfiniteTransition(label = "typing_dots")
    val dot1 by inf.animateFloat(0.3f, 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "d1")
    val dot2 by inf.animateFloat(0.3f, 1f, infiniteRepeatable(tween(420, delayMillis = 140), RepeatMode.Reverse), label = "d2")
    val dot3 by inf.animateFloat(0.3f, 1f, infiniteRepeatable(tween(420, delayMillis = 280), RepeatMode.Reverse), label = "d3")

    Row(
        modifier = Modifier.padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        UserAvatar(displayName = user.displayName, size = 30.dp)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(dot1, dot2, dot3).forEach { alpha ->
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = alpha))
                    )
                }
            }
        }
    }
}

private fun dateBucket(iso: String): String =
    runCatching { Instant.parse(iso).atZone(ZoneId.systemDefault()).toLocalDate().toString() }.getOrDefault("")

private fun formatDateSeparator(iso: String): String = runCatching {
    val d = Instant.parse(iso).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    when (d) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> d.format(DateTimeFormatter.ofPattern("MMMM d, yyyy"))
    }
}.getOrDefault("")

private fun formatBubbleTime(iso: String): String = runCatching {
    Instant.parse(iso).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
}.getOrDefault("")
