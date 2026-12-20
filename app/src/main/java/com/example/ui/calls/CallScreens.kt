package com.example.ui.calls

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.outlined.BluetoothAudio
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.Hearing
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ads.AdMobService
import com.example.data.model.ActiveCallSession
import com.example.data.model.AudioRoute
import com.example.data.model.CallEndedSummary
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.NetworkQuality
import com.example.data.model.formatCallDuration
import com.example.ui.social.UserAvatar
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
private fun KeepScreenAwake() {
    val view = LocalView.current
    DisposableEffect(view) {
        val prev = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = prev }
    }
}

@Composable
fun NetworkQualityIndicator(quality: NetworkQuality, modifier: Modifier = Modifier) {
    val tint = when (quality) {
        NetworkQuality.GOOD -> StatusSuccess
        NetworkQuality.AVERAGE -> StatusWarning
        NetworkQuality.POOR -> StatusError
        NetworkQuality.RECONNECTING -> StatusWarning
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.Black.copy(alpha = 0.45f),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(Icons.Outlined.SignalCellularAlt, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
            Text(quality.label, color = Color.White, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun IncomingCallModal(
    session: ActiveCallSession,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    KeepScreenAwake()
    BackHandler { onDecline() }
    val context = LocalContext.current
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val audioOk = result[Manifest.permission.RECORD_AUDIO] == true
        val videoOk = session.callType == CallType.AUDIO || result[Manifest.permission.CAMERA] == true
        if (audioOk && videoOk) onAccept()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0A1024), Color(0xFF03050C)))
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            UserAvatar(displayName = session.peerDisplayName, size = 112.dp)
            Text(
                text = session.peerDisplayName,
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (session.callType == CallType.VIDEO) "Incoming Video Call" else "Incoming Audio Call",
                style = MaterialTheme.typography.titleMedium,
                color = Color(0xFF93C5FD)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 28.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            CallRoundButton(
                icon = Icons.Filled.CallEnd,
                label = "Decline",
                bg = StatusError,
                onClick = onDecline,
                tag = "incoming_decline_button"
            )
            CallRoundButton(
                icon = if (session.callType == CallType.VIDEO) Icons.Outlined.Videocam else Icons.Filled.Call,
                label = "Accept",
                bg = StatusSuccess,
                onClick = {
                    val needed = buildList {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                            add(Manifest.permission.RECORD_AUDIO)
                        }
                        if (session.callType == CallType.VIDEO &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
                        ) {
                            add(Manifest.permission.CAMERA)
                        }
                    }
                    if (needed.isEmpty()) onAccept()
                    else permLauncher.launch(needed.toTypedArray())
                },
                tag = "incoming_accept_button"
            )
        }
    }
}

@Composable
fun AudioCallScreen(
    session: ActiveCallSession,
    onToggleMute: () -> Unit,
    onSelectRoute: (AudioRoute) -> Unit,
    onEndCall: () -> Unit
) {
    KeepScreenAwake()
    BackHandler { onEndCall() }
    var routeMenuOpen by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0E1B3A), Color(0xFF03050C))))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp)
    ) {
        NetworkQualityIndicator(
            quality = session.networkQuality,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp)
        )

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            UserAvatar(displayName = session.peerDisplayName, size = 124.dp)
            Text(session.peerDisplayName, style = MaterialTheme.typography.headlineMedium, color = Color.White, fontWeight = FontWeight.Bold)
            Text(
                text = when (session.status) {
                    CallStatus.CALLING -> "Calling…"
                    CallStatus.RINGING -> "Ringing…"
                    CallStatus.CONNECTED, CallStatus.ACCEPTED -> formatCallDuration(session.elapsedSec)
                    else -> session.status.wire.replaceFirstChar { it.uppercase() }
                },
                style = MaterialTheme.typography.titleMedium,
                color = Color(0xFFBFDBFE)
            )
            if (session.isMuted) {
                Surface(shape = RoundedCornerShape(12.dp), color = StatusError.copy(alpha = 0.2f)) {
                    Text("Muted", color = Color(0xFFFCA5A5), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CallRoundButton(
                icon = if (session.isMuted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                label = if (session.isMuted) "Unmute" else "Mute",
                bg = if (session.isMuted) Color.White else Color.White.copy(alpha = 0.16f),
                iconTint = if (session.isMuted) Color.Black else Color.White,
                onClick = onToggleMute,
                tag = "audio_mute_button"
            )
            Box {
                val routeIcon = when (session.audioRoute) {
                    AudioRoute.SPEAKER -> Icons.AutoMirrored.Outlined.VolumeUp
                    AudioRoute.BLUETOOTH -> Icons.Outlined.BluetoothAudio
                    AudioRoute.EARPIECE -> Icons.Outlined.Hearing
                }
                CallRoundButton(
                    icon = routeIcon,
                    label = session.audioRoute.label,
                    bg = Color.White.copy(alpha = 0.16f),
                    onClick = { routeMenuOpen = true },
                    tag = "audio_route_button"
                )
                DropdownMenu(expanded = routeMenuOpen, onDismissRequest = { routeMenuOpen = false }) {
                    AudioRoute.entries.forEach { route ->
                        DropdownMenuItem(
                            text = { Text(route.label) },
                            onClick = { routeMenuOpen = false; onSelectRoute(route) }
                        )
                    }
                }
            }
            CallRoundButton(
                icon = Icons.Filled.CallEnd,
                label = "End",
                bg = StatusError,
                onClick = onEndCall,
                tag = "audio_end_button"
            )
        }
    }
}

@Composable
fun VideoCallScreen(
    session: ActiveCallSession,
    onToggleMute: () -> Unit,
    onToggleCamera: () -> Unit,
    onFlipCamera: () -> Unit,
    onEndCall: () -> Unit
) {
    KeepScreenAwake()
    BackHandler { onEndCall() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var controlsVisible by remember { mutableStateOf(true) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(controlsVisible) {
        if (controlsVisible) {
            delay(5000L)
            controlsVisible = false
        }
    }

    val hasCameraPerm = remember {
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050811))
            .clickable { controlsVisible = !controlsVisible }
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Remote full-screen view (peer avatar & status placeholder when remote stream attaches via P2P)
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            UserAvatar(displayName = session.peerDisplayName, size = 104.dp)
            Text(session.peerDisplayName, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                text = when (session.status) {
                    CallStatus.CALLING -> "Calling…"
                    CallStatus.RINGING -> "Ringing…"
                    else -> formatCallDuration(session.elapsedSec)
                },
                color = Color(0xFFBFDBFE),
                style = MaterialTheme.typography.bodyMedium
            )
        }

        // Top overlay: Network quality + Camera Off / Muted indicators
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            NetworkQualityIndicator(quality = session.networkQuality)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (session.isMuted) {
                    Surface(shape = RoundedCornerShape(12.dp), color = StatusError.copy(alpha = 0.75f)) {
                        Text("Muted", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
                if (!session.isCameraEnabled) {
                    Surface(shape = RoundedCornerShape(12.dp), color = Color.Black.copy(alpha = 0.6f)) {
                        Text("Camera Off", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
            }
        }

        // Small draggable local self-view using real CameraX PreviewView
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 60.dp, end = 16.dp)
                .offset { IntOffset(dragX.roundToInt(), dragY.roundToInt()) }
                .size(width = 108.dp, height = 152.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF1E293B))
                .border(1.5.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        dragX = (dragX + dragAmount.x).coerceIn(-600f, 40f)
                        dragY = (dragY + dragAmount.y).coerceIn(-120f, 900f)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (session.isCameraEnabled && hasCameraPerm) {
                AndroidView(
                    factory = { ctx ->
                        PreviewView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                        }
                    },
                    update = { previewView ->
                        val future = ProcessCameraProvider.getInstance(context)
                        future.addListener({
                            runCatching {
                                val provider = future.get()
                                val preview = Preview.Builder().build().also {
                                    it.setSurfaceProvider(previewView.surfaceProvider)
                                }
                                val selector = if (session.isFrontCamera) {
                                    CameraSelector.DEFAULT_FRONT_CAMERA
                                } else {
                                    CameraSelector.DEFAULT_BACK_CAMERA
                                }
                                provider.unbindAll()
                                provider.bindToLifecycle(lifecycleOwner, selector, preview)
                            }
                        }, ContextCompat.getMainExecutor(context))
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text("Camera Off", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
            }
        }

        // Auto-hiding bottom controls
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 26.dp, start = 16.dp, end = 16.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = Color.Black.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CallRoundButton(
                        icon = if (session.isMuted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                        label = "Mute",
                        bg = if (session.isMuted) Color.White else Color.White.copy(alpha = 0.18f),
                        iconTint = if (session.isMuted) Color.Black else Color.White,
                        onClick = onToggleMute,
                        tag = "video_mute_button"
                    )
                    CallRoundButton(
                        icon = if (session.isCameraEnabled) Icons.Outlined.Videocam else Icons.Outlined.VideocamOff,
                        label = "Camera",
                        bg = if (!session.isCameraEnabled) Color.White else Color.White.copy(alpha = 0.18f),
                        iconTint = if (!session.isCameraEnabled) Color.Black else Color.White,
                        onClick = onToggleCamera,
                        tag = "video_camera_button"
                    )
                    CallRoundButton(
                        icon = Icons.Outlined.Cameraswitch,
                        label = "Flip",
                        bg = Color.White.copy(alpha = 0.18f),
                        onClick = onFlipCamera,
                        tag = "video_flip_button"
                    )
                    CallRoundButton(
                        icon = Icons.Filled.CallEnd,
                        label = "End",
                        bg = StatusError,
                        onClick = onEndCall,
                        tag = "video_end_button"
                    )
                }
            }
        }
    }
}

@Composable
fun CallEndedPanel(
    summary: CallEndedSummary,
    adMobService: AdMobService,
    onCallAgain: () -> Unit,
    onMessage: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(summary.callId) {
        val activity = context as? Activity
        if (activity != null) {
            adMobService.showAfterCallEnded(activity, summary.callId)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            UserAvatar(displayName = summary.peerDisplayName, size = 96.dp)
            Text("Call ended", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(summary.peerDisplayName, style = MaterialTheme.typography.titleMedium)
            Text(
                text = if (summary.durationSec > 0) "Duration ${formatCallDuration(summary.durationSec)}"
                else summary.endStatus.wire.replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onCallAgain,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("call_again_button")
                ) {
                    Icon(
                        if (summary.callType == CallType.VIDEO) Icons.Outlined.Videocam else Icons.Filled.Call,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Call Again")
                }
                OutlinedButton(
                    onClick = onMessage,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("call_ended_message_button")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Message")
                }
            }
            OutlinedButton(
                onClick = onClose,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("Done")
            }
        }
    }
}

@Composable
private fun CallRoundButton(
    icon: ImageVector,
    label: String,
    bg: Color,
    iconTint: Color = Color.White,
    onClick: () -> Unit,
    tag: String
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            shape = CircleShape,
            color = bg,
            modifier = Modifier
                .size(62.dp)
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .testTag(tag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = iconTint, modifier = Modifier.size(26.dp))
            }
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White)
    }
}
