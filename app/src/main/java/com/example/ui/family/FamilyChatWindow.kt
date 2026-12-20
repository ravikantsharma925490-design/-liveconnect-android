package com.example.ui.family

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Reply
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.data.model.FamilyConstants
import com.example.data.model.FamilyMember
import com.example.data.model.FamilyMessage
import com.example.data.model.FamilySummary
import com.example.ui.chat.ChatBubbles
import com.example.ui.chat.StyledBubble
import com.example.ui.chat.rememberDecodedBitmap
import com.example.ui.social.UserAvatar
import com.example.ui.social.VerifiedBadge
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val FAMILY_QUICK_STICKERS = listOf("❤️", "🙏", "🎉", "👨‍👩‍👧‍👦", "🏠", "😂", "👍", "✨", "🥳", "💐")
private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())

@Composable
fun FamilyChatWindow(
    family: FamilySummary,
    currentUserId: String,
    state: FamilyUiState,
    onBack: () -> Unit,
    onOpenInfo: () -> Unit,
    onLoadOlder: () -> Unit,
    onComposerTextChanged: (String) -> Unit,
    onSendText: (String) -> Unit,
    onSendSticker: (String) -> Unit,
    onSendSafeCheckIn: () -> Unit,
    onSendImageUri: (Uri) -> Unit,
    onStartRecording: () -> Unit,
    onFinishRecording: (Boolean) -> Unit,
    onToggleVoicePlay: (String, String) -> Unit,
    onReply: (FamilyMessage?) -> Unit,
    onToggleReaction: (String, String) -> Unit,
    onTogglePin: (FamilyMessage) -> Unit,
    onDeleteMessage: (FamilyMessage) -> Unit,
    onReportMessage: (FamilyMessage) -> Unit,
    onOpenImageViewer: (String) -> Unit,
    onCloseImageViewer: () -> Unit,
    onToast: (String) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val listState = rememberLazyListState()
    var composerText by remember { mutableStateOf("") }
    var showStickerRow by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<FamilyMessage?>(null) }

    val onlineCount = remember(state.members) { state.members.count { it.isOnline } }
    val pinnedMessages = remember(state.messages) { state.messages.filter { it.isPinned && !it.isDeleted }.take(FamilyConstants.FAMILY_MAX_PINNED_MESSAGES) }

    val photoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) onSendImageUri(uri)
    }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartRecording() else onToast("Microphone permission is required for voice notes")
    }

    // Mention suggestions when composer has @query at the end
    val mentionQuery by remember(composerText) {
        derivedStateOf {
            val match = Regex("@([a-zA-Z0-9_]*)$").find(composerText)
            match?.groupValues?.getOrNull(1)
        }
    }
    val mentionCandidates = remember(mentionQuery, state.members) {
        val q = mentionQuery?.lowercase() ?: return@remember emptyList()
        state.members
            .filter { it.userId != currentUserId && (q.isEmpty() || it.username.lowercase().contains(q) || it.displayName.lowercase().contains(q)) }
            .take(6)
    }

    // Stable scroll-to-bottom on initial load and when user is already near bottom
    val lastMessageId = state.messages.lastOrNull()?.id
    LaunchedEffect(lastMessageId) {
        if (state.messages.isNotEmpty()) {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val nearBottom = lastVisible >= state.messages.size - 4 || state.messages.size <= 10
            if (nearBottom) {
                listState.scrollToItem(state.messages.lastIndex)
            }
        }
    }

    // Infinite scroll upward when user hits top
    val shouldLoadOlder by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex <= 1 && state.hasMoreOlder && !state.isLoadingOlder && state.messages.isNotEmpty()
        }
    }
    LaunchedEffect(shouldLoadOlder) {
        if (shouldLoadOlder) onLoadOlder()
    }

    val canSend = !family.isSuspended && (!family.onlyAdminsCanSend || family.isAdminOrOwner)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        // Header — NO CALL BUTTONS ANYWHERE
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("family_chat_back")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenInfo)
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                            .testTag("family_chat_header"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val famBmp = rememberDecodedBitmap(family.photoUrl)
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            if (famBmp != null) {
                                Image(
                                    bitmap = famBmp.asImageBitmap(),
                                    contentDescription = family.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = family.name.trim().take(1).uppercase().ifEmpty { "F" },
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = family.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append("${family.memberCount} member${if (family.memberCount == 1) "" else "s"}")
                                    if (onlineCount > 0) append(" · $onlineCount online")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (onlineCount > 0) StatusSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                    IconButton(onClick = onOpenInfo, modifier = Modifier.testTag("family_info_button")) {
                        Icon(Icons.Outlined.Info, contentDescription = "Family Info")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        // Suspended family hook banner
        if (family.isSuspended) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StatusError.copy(alpha = 0.14f))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.Shield, contentDescription = null, tint = StatusError, modifier = Modifier.size(18.dp))
                Text(
                    text = "This family is suspended${if (family.suspendedReason.isNotBlank()) ": ${family.suspendedReason}" else ". Sending messages is disabled."}",
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusError,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Pinned messages bar (max 3)
        if (pinnedMessages.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.PushPin, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pinned (${pinnedMessages.size}/${FamilyConstants.FAMILY_MAX_PINNED_MESSAGES})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${pinnedMessages.first().senderName}: ${pinnedMessages.first().content}",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (family.isAdminOrOwner) {
                        IconButton(
                            onClick = { onTogglePin(pinnedMessages.first()) },
                            modifier = Modifier.testTag("family_unpin_top")
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Unpin", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        // Message list
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (state.isLoadingMessages && state.messages.isEmpty()) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.isLoadingOlder) {
                        item(key = "loading_older") {
                            Box(modifier = Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            }
                        }
                    }
                    items(state.messages, key = { it.id }) { msg ->
                        FamilyMessageRow(
                            message = msg,
                            isMine = msg.senderId == currentUserId,
                            isPlayingVoice = state.playingMessageId == msg.id,
                            onLongPress = { if (!msg.isSystem) actionTarget = msg },
                            onToggleVoicePlay = { path -> onToggleVoicePlay(msg.id, path) },
                            onReactionTap = { emoji -> onToggleReaction(msg.id, emoji) },
                            onImageTap = { url -> onOpenImageViewer(url) }
                        )
                    }
                }
            }
        }

        // Typing indicator ONLY when memberCount <= 50
        if (family.memberCount <= FamilyConstants.FAMILY_LARGE_THRESHOLD && state.typingUsers.isNotEmpty()) {
            val typingText = when (state.typingUsers.size) {
                1 -> "${state.typingUsers.first()} is typing..."
                2 -> "${state.typingUsers[0]} and ${state.typingUsers[1]} are typing..."
                else -> "${state.typingUsers.take(2).joinToString(", ")} and others are typing..."
            }
            Text(
                text = typingText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontStyle = FontStyle.Italic,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        // Mention suggestions strip
        if (canSend && mentionCandidates.isNotEmpty()) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    mentionCandidates.forEach { member ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    composerText = composerText.replace(Regex("@[a-zA-Z0-9_]*$"), "@${member.username} ")
                                    onComposerTextChanged(composerText)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(member.displayName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Text("@${member.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }

        // Quick Sticker Row
        if (canSend && showStickerRow) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FAMILY_QUICK_STICKERS.forEach { stk ->
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .clickable {
                                onSendSticker(stk)
                                showStickerRow = false
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(stk, fontSize = 24.sp)
                    }
                }
            }
        }

        // Reply preview bar
        state.replyToMessage?.let { reply ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Reply, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(reply.senderName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    Text(reply.content, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { onReply(null) }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Cancel reply", modifier = Modifier.size(18.dp))
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Composer area
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding()
        ) {
            when {
                family.isSuspended -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = StatusError, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Messaging disabled while family is suspended", style = MaterialTheme.typography.bodySmall, color = StatusError)
                    }
                }
                family.onlyAdminsCanSend && !family.isAdminOrOwner -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Only admins can send messages right now", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                state.isRecordingVoice -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Mic, contentDescription = null, tint = StatusError)
                        Spacer(Modifier.width(8.dp))
                        Text("Recording… ${state.recordingDurationSec}s", style = MaterialTheme.typography.bodyMedium, color = StatusError, modifier = Modifier.weight(1f))
                        TextButton(onClick = { onFinishRecording(true) }) { Text("Cancel") }
                        IconButton(onClick = { onFinishRecording(false) }, modifier = Modifier.testTag("family_voice_send")) {
                            Icon(Icons.Outlined.Stop, contentDescription = "Send voice", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                else -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // One-tap "I'm safe" check-in pill row
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = StatusSuccess.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .border(1.dp, StatusSuccess.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                    .clickable { onSendSafeCheckIn() }
                                    .testTag("family_safe_checkin_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = StatusSuccess, modifier = Modifier.size(16.dp))
                                    Text("I'm safe", style = MaterialTheme.typography.labelMedium, color = StatusSuccess, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            if (family.memberCount > FamilyConstants.FAMILY_LARGE_THRESHOLD) {
                                Text(
                                    "Large family · typing paused",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { showStickerRow = !showStickerRow }, modifier = Modifier.testTag("family_sticker_toggle")) {
                                Icon(Icons.Outlined.EmojiEmotions, contentDescription = "Stickers", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(
                                onClick = { photoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                modifier = Modifier.testTag("family_attach_image")
                            ) {
                                Icon(Icons.Outlined.Image, contentDescription = "Send photo", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            OutlinedTextField(
                                value = composerText,
                                onValueChange = {
                                    composerText = it
                                    onComposerTextChanged(it)
                                },
                                placeholder = { Text("Message family (@mention)...") },
                                maxLines = 4,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.weight(1f).testTag("family_message_input")
                            )
                            Spacer(Modifier.width(4.dp))
                            if (composerText.isBlank()) {
                                IconButton(
                                    onClick = {
                                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                        if (granted) onStartRecording() else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    },
                                    modifier = Modifier.testTag("family_voice_record")
                                ) {
                                    Icon(Icons.Outlined.Mic, contentDescription = "Voice message", tint = MaterialTheme.colorScheme.primary)
                                }
                            } else {
                                IconButton(
                                    onClick = {
                                        val txt = composerText
                                        composerText = ""
                                        onComposerTextChanged("")
                                        onSendText(txt)
                                    },
                                    modifier = Modifier.testTag("family_send_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Send", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Long-press message action dialog
    actionTarget?.let { msg ->
        Dialog(onDismissRequest = { actionTarget = null }) {
            Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Quick reaction bar
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FamilyConstants.FAMILY_QUICK_REACTIONS.forEach { emoji ->
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .clickable {
                                        onToggleReaction(msg.id, emoji)
                                        actionTarget = null
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(emoji, fontSize = 20.sp)
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (!msg.isDeleted) {
                        ActionMenuRow(Icons.Outlined.Reply, "Reply") {
                            onReply(msg)
                            actionTarget = null
                        }
                        ActionMenuRow(Icons.Outlined.ContentCopy, "Copy text") {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("message", msg.content))
                            onToast("Copied")
                            actionTarget = null
                        }
                        if (family.isAdminOrOwner) {
                            ActionMenuRow(Icons.Outlined.PushPin, if (msg.isPinned) "Unpin message" else "Pin message (max 3)") {
                                onTogglePin(msg)
                                actionTarget = null
                            }
                        }
                        if (msg.senderId == currentUserId || family.isAdminOrOwner) {
                            ActionMenuRow(Icons.Outlined.Delete, "Delete message", tint = StatusError) {
                                onDeleteMessage(msg)
                                actionTarget = null
                            }
                        }
                        if (msg.senderId != currentUserId) {
                            ActionMenuRow(Icons.Outlined.Flag, "Report message", tint = StatusError) {
                                onReportMessage(msg)
                                actionTarget = null
                            }
                        }
                    }
                }
            }
        }
    }

    // Simple fullscreen image viewer
    state.viewerImageUrl?.let { url ->
        val bmp = rememberDecodedBitmap(url)
        Dialog(onDismissRequest = onCloseImageViewer, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable(onClick = onCloseImageViewer),
                contentAlignment = Alignment.Center
            ) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Photo",
                        modifier = Modifier.fillMaxWidth().heightIn(max = 640.dp),
                        contentScale = ContentScale.Fit
                    )
                }
                IconButton(
                    onClick = onCloseImageViewer,
                    modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp)
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close photo", tint = Color.White)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FamilyMessageRow(
    message: FamilyMessage,
    isMine: Boolean,
    isPlayingVoice: Boolean,
    onLongPress: () -> Unit,
    onToggleVoicePlay: (String) -> Unit,
    onReactionTap: (String) -> Unit,
    onImageTap: (String) -> Unit
) {
    if (message.isSystem) {
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
            Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }
        return
    }

    val bubbleStyle = remember(message.bubbleStyle) { ChatBubbles.get(message.bubbleStyle) }
    val timeText = remember(message.createdAt) {
        runCatching { TIME_FMT.format(Instant.parse(message.createdAt)) }.getOrDefault("")
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (!isMine) {
            UserAvatar(displayName = message.senderName, size = 32.dp)
            Spacer(Modifier.width(8.dp))
        }
        Column(
            modifier = Modifier.widthIn(max = 290.dp),
            horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
        ) {
            // Sender header: name + role badge + relation tag + verified badge
            if (!isMine) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(start = 4.dp, bottom = 3.dp)
                ) {
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (message.senderIsVerified) VerifiedBadge(size = 13.dp)
                    if (message.senderRole == "owner" || message.senderRole == "admin") {
                        val badgeColor = if (message.senderRole == "owner") StatusWarning else MaterialTheme.colorScheme.primary
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(badgeColor.copy(alpha = 0.16f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = message.senderRole.replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    message.senderRelationTag?.let { tag ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(tag, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer, fontSize = 9.sp)
                        }
                    }
                }
            }

            if (message.isSafeCheckIn && !message.isDeleted) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = StatusSuccess.copy(alpha = 0.18f),
                    modifier = Modifier
                        .border(1.dp, StatusSuccess.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                        .combinedClickable(onClick = {}, onLongClick = onLongPress)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = StatusSuccess, modifier = Modifier.size(22.dp))
                        Column {
                            Text("${message.senderName} is safe", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = StatusSuccess)
                            Text("Safe check-in · $timeText", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else if (message.type == "sticker" && !message.isDeleted) {
                Text(
                    text = message.content,
                    fontSize = 46.sp,
                    modifier = Modifier.combinedClickable(onClick = {}, onLongClick = onLongPress).padding(horizontal = 6.dp)
                )
            } else {
                StyledBubble(
                    style = bubbleStyle,
                    overrideFill = if (isMine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.combinedClickable(onClick = {}, onLongClick = onLongPress)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (!message.replyPreviewText.isNullOrBlank() && !message.isDeleted) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color.Black.copy(alpha = 0.12f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                                    Text(message.replySenderName.orEmpty(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                                    Text(message.replyPreviewText, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        when {
                            message.isDeleted -> {
                                val bySuffix = message.deletedByRole?.takeIf { it == "admin" || it == "owner" }?.let { " (by $it)" }.orEmpty()
                                Text(
                                    text = "This message was deleted$bySuffix",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontStyle = FontStyle.Italic,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            message.type == "image" && !message.mediaUrl.isNullOrBlank() -> {
                                val bmp = rememberDecodedBitmap(message.mediaUrl)
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Family photo",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(190.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { onImageTap(message.mediaUrl) }
                                    )
                                } else {
                                    Text("📷 Photo", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            message.type == "voice" && !message.mediaUrl.isNullOrBlank() -> {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    IconButton(onClick = { onToggleVoicePlay(message.mediaUrl) }) {
                                        Icon(
                                            if (isPlayingVoice) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                            contentDescription = "Play voice note"
                                        )
                                    }
                                    Text(message.content, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            else -> {
                                Text(
                                    text = message.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (bubbleStyle.id == ChatBubbles.DEFAULT_ID) MaterialTheme.colorScheme.onSurface else bubbleStyle.textColor
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            if (message.isPinned) {
                                Icon(Icons.Outlined.PushPin, contentDescription = "Pinned", modifier = Modifier.size(11.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(timeText, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (isMine && message.seenCount > 0) {
                                Icon(Icons.Outlined.DoneAll, contentDescription = "Seen", modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                                Text("${message.seenCount}", style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            // Reaction pills
            if (message.reactions.isNotEmpty() && !message.isDeleted) {
                Row(
                    modifier = Modifier.padding(top = 3.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    message.reactions.forEach { (emoji, users) ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.clip(RoundedCornerShape(999.dp)).clickable { onReactionTap(emoji) }
                        ) {
                            Text("$emoji ${users.size}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionMenuRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = tint, fontWeight = FontWeight.Medium)
    }
}
