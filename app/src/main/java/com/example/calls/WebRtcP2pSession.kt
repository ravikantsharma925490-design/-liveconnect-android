package com.example.calls

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.config.ApiConfig
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.data.model.NetworkQuality
import com.example.security.CryptoUtils
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSink
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.net.HttpURLConnection
import java.net.URL

/**
 * Configurable STUN / TURN ICE configuration for 1-to-1 peer-to-peer WebRTC calls.
 * Fetches ephemeral TURN credentials securely from the configured backend — never hardcodes secrets.
 */
data class IceServerConfig(
    val urls: List<String>,
    val username: String? = null,
    val credential: String? = null
)

object WebRtcIceConfig {
    val DEFAULT_STUN_SERVERS: List<IceServerConfig> = listOf(
        IceServerConfig(listOf("stun:stun.l.google.com:19302")),
        IceServerConfig(listOf("stun:stun1.l.google.com:19302")),
        IceServerConfig(listOf("stun:stun2.l.google.com:19302")),
        IceServerConfig(listOf("stun:stun3.l.google.com:19302")),
        IceServerConfig(listOf("stun:stun4.l.google.com:19302")),
        IceServerConfig(listOf("stun:stun.cloudflare.com:3478")),
        IceServerConfig(listOf("stun:stun.services.mozilla.com"))
    )

    @Volatile
    private var customTurnServers: List<IceServerConfig> = emptyList()

    @Volatile
    private var lastFetchAtMs: Long = 0L

    private const val TURN_CACHE_TTL_MS = 10 * 60 * 1000L

    fun configureTurnServers(turnServers: List<IceServerConfig>) {
        customTurnServers = turnServers
    }

    fun activeIceServers(): List<IceServerConfig> = DEFAULT_STUN_SERVERS + customTurnServers

    /**
     * Fetches ephemeral TURN ICE servers from the backend endpoint (`/api/webrtc/turn`).
     * Fails gracefully to STUN-only when offline or unconfigured.
     */
    suspend fun fetchTurnServersFromBackend(
        context: Context,
        bearerToken: String?,
        force: Boolean = false
    ): List<IceServerConfig> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!force && customTurnServers.isNotEmpty() && (now - lastFetchAtMs) < TURN_CACHE_TTL_MS) {
            return@withContext activeIceServers()
        }
        runCatching {
            val url = URL(ApiConfig.endpoint(context, "/api/webrtc/turn"))
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 5_000
                setRequestProperty("Accept", "application/json")
                if (!bearerToken.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $bearerToken")
                }
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val arr = json.optJSONArray("iceServers") ?: return@runCatching
                val parsed = mutableListOf<IceServerConfig>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val urls = mutableListOf<String>()
                    val singleUrl = obj.optString("urls").takeIf { it.isNotBlank() && !it.startsWith("[") }
                    if (singleUrl != null) {
                        urls.add(singleUrl)
                    } else {
                        val urlArr = obj.optJSONArray("urls")
                        if (urlArr != null) {
                            for (j in 0 until urlArr.length()) {
                                val u = urlArr.optString(j)
                                if (u.isNotBlank()) urls.add(u)
                            }
                        }
                    }
                    if (urls.isNotEmpty()) {
                        parsed.add(
                            IceServerConfig(
                                urls = urls,
                                username = obj.optString("username").takeIf { it.isNotBlank() },
                                credential = obj.optString("credential").takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }
                if (parsed.isNotEmpty()) {
                    customTurnServers = parsed
                    lastFetchAtMs = now
                }
            } finally {
                conn.disconnect()
            }
        }.onFailure {
            Log.d("WebRtcIceConfig", "TURN fetch skipped (using STUN fallback): ${it.message}")
        }
        activeIceServers()
    }
}

/**
 * Full PeerConnection-backed 1-to-1 WebRTC session (audio + video tracks, Camera2 capture,
 * Firestore SDP Offer/Answer + ICE exchange, and remote/local VideoSink attachment).
 */
class WebRtcP2pSession(
    private val context: Context,
    private val callId: String,
    private val callerId: String,
    private val calleeId: String,
    private val localUserId: String,
    private val onRemoteOffer: (String) -> Unit = {},
    private val onRemoteAnswer: (String) -> Unit = {},
    private val onRemoteIceCandidate: (sdpMid: String?, sdpMLineIndex: Int, candidate: String) -> Unit = { _, _, _ -> },
    private val onNetworkQuality: (NetworkQuality) -> Unit = {},
    private val isVideo: Boolean = false,
    private val isCaller: Boolean = false,
    private val deviceId: String? = null,
    private val onRemoteVideoTrackReady: (Boolean) -> Unit = {}
) {
    companion object {
        private const val TAG = "WebRtcP2pSession"

        @Volatile
        private var factoryInitialized = false

        private val sharedEglBase: EglBase by lazy { EglBase.create() }
        private val factoryLock = Any()
        private var sharedFactory: PeerConnectionFactory? = null

        fun getEglContext(): EglBase.Context = sharedEglBase.eglBaseContext

        private fun getOrCreateFactory(context: Context): PeerConnectionFactory {
            synchronized(factoryLock) {
                if (!factoryInitialized) {
                    PeerConnectionFactory.initialize(
                        PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                            .setEnableInternalTracer(false)
                            .createInitializationOptions()
                    )
                    factoryInitialized = true
                }
                return sharedFactory ?: run {
                    val encoderFactory = DefaultVideoEncoderFactory(sharedEglBase.eglBaseContext, true, true)
                    val decoderFactory = DefaultVideoDecoderFactory(sharedEglBase.eglBaseContext)
                    PeerConnectionFactory.builder()
                        .setVideoEncoderFactory(encoderFactory)
                        .setVideoDecoderFactory(decoderFactory)
                        .createPeerConnectionFactory()
                        .also { sharedFactory = it }
                }
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var iceListener: ListenerRegistration? = null

    @Volatile
    private var isClosed = false

    private val seenCandidateIds = HashSet<String>()
    private val iceServers = WebRtcIceConfig.activeIceServers()

    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var remoteVideoTrack: VideoTrack? = null

    private var localSink: VideoSink? = null
    private var remoteSink: VideoSink? = null

    private val pendingRemoteIce = mutableListOf<IceCandidate>()

    @Volatile
    private var hasRemoteDescription = false

    @Volatile
    private var offerSent = false

    @Volatile
    private var lastRemoteOfferSdp: String? = null

    @Volatile
    private var lastRemoteAnswerSdp: String? = null

    @Volatile
    private var videoStarted = false

    @Volatile
    private var isCapturing = false

    val iceServerCount: Int get() = iceServers.size
    val eglContext: EglBase.Context get() = sharedEglBase.eglBaseContext

    fun startSignalingListeners() {
        val fs = FirebaseClient.getFirestore(context)
        if (fs != null && FirebaseAuth.getInstance().currentUser != null) {
            iceListener = fs.collection(FirestoreCollections.CALLS)
                .document(callId)
                .collection(FirestoreCollections.CALL_ICE_CANDIDATES)
                .addSnapshotListener { snap, _ ->
                    if (snap == null || isClosed) return@addSnapshotListener
                    for (change in snap.documentChanges) {
                        if (change.type != DocumentChange.Type.ADDED) continue
                        val doc = change.document
                        if (!seenCandidateIds.add(doc.id)) continue
                        val senderId = doc.getString("senderId") ?: continue
                        if (senderId == localUserId) continue
                        val candidateStr = doc.getString("candidate") ?: continue
                        val mid = doc.getString("sdpMid")
                        val mLine = (doc.getLong("sdpMLineIndex") ?: 0L).toInt()
                        onRemoteIceCandidate(mid, mLine, candidateStr)
                        addRemoteIceCandidateInternal(IceCandidate(mid, mLine, candidateStr))
                    }
                }
        }
        initializePeerConnection()
        onNetworkQuality(NetworkQuality.GOOD)
    }

    private fun initializePeerConnection() {
        if (isClosed || peerConnection != null) return
        runCatching {
            val factory = getOrCreateFactory(context)
            val rtcIceServers = iceServers.map { cfg ->
                val builder = PeerConnection.IceServer.builder(cfg.urls)
                if (!cfg.username.isNullOrBlank()) builder.setUsername(cfg.username)
                if (!cfg.credential.isNullOrBlank()) builder.setPassword(cfg.credential)
                builder.createIceServer()
            }
            val rtcConfig = PeerConnection.RTCConfiguration(rtcIceServers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            }

            val pc = factory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
                override fun onSignalingChange(newState: PeerConnection.SignalingState?) {}

                override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                    if (isClosed || newState == null) return
                    val quality = when (newState) {
                        PeerConnection.IceConnectionState.CONNECTED,
                        PeerConnection.IceConnectionState.COMPLETED -> NetworkQuality.GOOD
                        PeerConnection.IceConnectionState.CHECKING -> NetworkQuality.AVERAGE
                        PeerConnection.IceConnectionState.DISCONNECTED -> NetworkQuality.RECONNECTING
                        PeerConnection.IceConnectionState.FAILED -> NetworkQuality.POOR
                        else -> null
                    }
                    if (quality != null) {
                        mainHandler.post { if (!isClosed) onNetworkQuality(quality) }
                    }
                }

                override fun onIceConnectionReceivingChange(receiving: Boolean) {}

                override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}

                override fun onIceCandidate(candidate: IceCandidate?) {
                    if (isClosed || candidate == null) return
                    sessionScope.launch {
                        publishIceCandidate(candidate.sdpMid, candidate.sdpMLineIndex, candidate.sdp)
                    }
                }

                override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}

                override fun onAddStream(stream: MediaStream?) {
                    val track = stream?.videoTracks?.firstOrNull() ?: return
                    attachRemoteVideoTrack(track)
                }

                override fun onRemoveStream(stream: MediaStream?) {}

                override fun onDataChannel(dataChannel: DataChannel?) {}

                override fun onRenegotiationNeeded() {}

                override fun onAddTrack(receiver: RtpReceiver?, mediaStreams: Array<out MediaStream>?) {
                    val track = receiver?.track()
                    if (track is VideoTrack) {
                        attachRemoteVideoTrack(track)
                    }
                }

                override fun onTrack(transceiver: RtpTransceiver?) {
                    val track = transceiver?.receiver?.track()
                    if (track is VideoTrack) {
                        attachRemoteVideoTrack(track)
                    }
                }
            }) ?: return

            peerConnection = pc

            // Local Audio Track
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                val audioConstraints = MediaConstraints().apply {
                    mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
                }
                audioSource = factory.createAudioSource(audioConstraints)
                localAudioTrack = factory.createAudioTrack("LC_AUDIO_0", audioSource)?.apply {
                    setEnabled(true)
                }
                localAudioTrack?.let { pc.addTrack(it, listOf("LC_STREAM")) }
            }

            // Local Video Track if starting as video call
            if (isVideo) {
                setupLocalVideoTrack(factory, pc)
            }

            // Caller kicks off Offer immediately
            if (isCaller && !offerSent) {
                createAndPublishOffer(pc)
            }
        }.onFailure { err ->
            Log.e(TAG, "PeerConnection init failed: ${err.message}", err)
        }
    }

    private fun setupLocalVideoTrack(factory: PeerConnectionFactory, pc: PeerConnection) {
        if (videoStarted || isClosed) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        runCatching {
            val capturer = createCameraCapturer(context) ?: return
            videoCapturer = capturer
            val texHelper = SurfaceTextureHelper.create("WebRtcCaptureThread", sharedEglBase.eglBaseContext)
            surfaceTextureHelper = texHelper
            val vSource = factory.createVideoSource(capturer.isScreencast)
            videoSource = vSource
            capturer.initialize(texHelper, context.applicationContext, vSource.capturerObserver)
            capturer.startCapture(720, 1280, 30)
            isCapturing = true
            val vTrack = factory.createVideoTrack("LC_VIDEO_0", vSource).apply {
                setEnabled(true)
                localSink?.let { addSink(it) }
            }
            localVideoTrack = vTrack
            pc.addTrack(vTrack, listOf("LC_STREAM"))
            videoStarted = true
        }.onFailure { err ->
            Log.w(TAG, "Local camera capturer unavailable: ${err.message}")
        }
    }

    private fun createCameraCapturer(context: Context): CameraVideoCapturer? {
        val enumerator = Camera2Enumerator(context.applicationContext)
        val deviceNames = enumerator.deviceNames
        // Prefer front camera first
        for (name in deviceNames) {
            if (enumerator.isFrontFacing(name)) {
                enumerator.createCapturer(name, null)?.let { return it }
            }
        }
        for (name in deviceNames) {
            if (!enumerator.isFrontFacing(name)) {
                enumerator.createCapturer(name, null)?.let { return it }
            }
        }
        return null
    }

    private fun attachRemoteVideoTrack(track: VideoTrack) {
        mainHandler.post {
            if (isClosed) return@post
            val prev = remoteVideoTrack
            if (prev != null && prev !== track) {
                remoteSink?.let { runCatching { prev.removeSink(it) } }
            }
            remoteVideoTrack = track
            track.setEnabled(true)
            remoteSink?.let { runCatching { track.addSink(it) } }
            onRemoteVideoTrackReady(true)
        }
    }

    fun attachLocalSink(sink: VideoSink?) {
        mainHandler.post {
            val prev = localSink
            if (prev != null && prev !== sink) {
                localVideoTrack?.let { runCatching { it.removeSink(prev) } }
            }
            localSink = sink
            if (sink != null && !isClosed) {
                localVideoTrack?.let { runCatching { it.addSink(sink) } }
            }
        }
    }

    fun attachRemoteSink(sink: VideoSink?) {
        mainHandler.post {
            val prev = remoteSink
            if (prev != null && prev !== sink) {
                remoteVideoTrack?.let { runCatching { it.removeSink(prev) } }
            }
            remoteSink = sink
            if (sink != null && !isClosed) {
                remoteVideoTrack?.let { runCatching { it.addSink(sink) } }
            }
        }
    }

    fun setMuted(muted: Boolean) {
        runCatching { localAudioTrack?.setEnabled(!muted) }
    }

    fun setCameraEnabled(enabled: Boolean) {
        runCatching {
            localVideoTrack?.setEnabled(enabled)
            val cap = videoCapturer ?: return
            if (enabled && !isCapturing) {
                cap.startCapture(720, 1280, 30)
                isCapturing = true
            } else if (!enabled && isCapturing) {
                cap.stopCapture()
                isCapturing = false
            }
        }
    }

    fun switchCamera() {
        runCatching {
            videoCapturer?.switchCamera(null)
        }
    }

    fun upgradeToVideo() {
        val pc = peerConnection ?: return
        if (isClosed) return
        val factory = sharedFactory ?: getOrCreateFactory(context)
        if (!videoStarted) {
            setupLocalVideoTrack(factory, pc)
            if (isCaller) {
                offerSent = false
                createAndPublishOffer(pc)
            }
        } else {
            setCameraEnabled(true)
        }
    }

    private fun createAndPublishOffer(pc: PeerConnection) {
        if (isClosed) return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideo || videoStarted) "true" else "false"))
        }
        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (isClosed || desc == null) return
                pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        offerSent = true
                        sessionScope.launch { publishOfferSdp(desc.description) }
                    }
                }, desc)
            }
        }, constraints)
    }

    private fun addRemoteIceCandidateInternal(candidate: IceCandidate) {
        val pc = peerConnection ?: run {
            synchronized(pendingRemoteIce) { pendingRemoteIce.add(candidate) }
            return
        }
        synchronized(pendingRemoteIce) {
            if (!hasRemoteDescription) {
                pendingRemoteIce.add(candidate)
                return
            }
        }
        runCatching { pc.addIceCandidate(candidate) }
    }

    private fun flushPendingRemoteIce(pc: PeerConnection) {
        val drained: List<IceCandidate>
        synchronized(pendingRemoteIce) {
            hasRemoteDescription = true
            drained = pendingRemoteIce.toList()
            pendingRemoteIce.clear()
        }
        drained.forEach { cand -> runCatching { pc.addIceCandidate(cand) } }
    }

    suspend fun publishOfferSdp(offerSdp: String): Unit = withContext(Dispatchers.IO) {
        val fs = FirebaseClient.getFirestore(context) ?: return@withContext
        if (FirebaseAuth.getInstance().currentUser == null || isClosed) return@withContext
        runCatching {
            fs.collection(FirestoreCollections.CALLS).document(callId)
                .update(
                    mapOf(
                        "offerSdp" to offerSdp.take(20000),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
        }.onFailure { Log.w(TAG, "offerSdp update skipped: ${it.message}") }
    }

    suspend fun publishAnswerSdp(answerSdp: String, calleeDeviceId: String? = null): Unit =
        withContext(Dispatchers.IO) {
            val fs = FirebaseClient.getFirestore(context) ?: return@withContext
            if (FirebaseAuth.getInstance().currentUser == null || isClosed) return@withContext
            val updates = hashMapOf<String, Any>(
                "status" to "accepted",
                "answerSdp" to answerSdp.take(20000),
                "answeredAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!calleeDeviceId.isNullOrBlank()) {
                updates["calleeDeviceId"] = calleeDeviceId.take(128)
            }
            runCatching {
                fs.collection(FirestoreCollections.CALLS).document(callId)
                    .update(updates).await()
            }.onFailure { Log.w(TAG, "answerSdp update skipped: ${it.message}") }
        }

    suspend fun publishIceCandidate(sdpMid: String?, sdpMLineIndex: Int, candidate: String): Unit =
        withContext(Dispatchers.IO) {
            val fs = FirebaseClient.getFirestore(context) ?: return@withContext
            if (FirebaseAuth.getInstance().currentUser == null || isClosed) return@withContext
            val candId = CryptoUtils.generateId("ice")
            val payload = hashMapOf<String, Any>(
                "id" to candId,
                "callId" to callId,
                "callerId" to callerId,
                "calleeId" to calleeId,
                "senderId" to localUserId,
                "sdpMLineIndex" to sdpMLineIndex,
                "candidate" to candidate,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (!sdpMid.isNullOrBlank()) payload["sdpMid"] = sdpMid
            runCatching {
                fs.collection(FirestoreCollections.CALLS)
                    .document(callId)
                    .collection(FirestoreCollections.CALL_ICE_CANDIDATES)
                    .document(candId)
                    .set(payload)
                    .await()
            }
        }

    fun evaluateQualityFromRtt(rttMs: Long, packetLossRatio: Float): NetworkQuality {
        val q = when {
            rttMs < 0 -> NetworkQuality.RECONNECTING
            rttMs <= 160 && packetLossRatio < 0.02f -> NetworkQuality.GOOD
            rttMs <= 380 && packetLossRatio < 0.08f -> NetworkQuality.AVERAGE
            else -> NetworkQuality.POOR
        }
        onNetworkQuality(q)
        return q
    }

    fun notifyRemoteOffer(sdp: String) {
        if (isClosed) return
        onRemoteOffer(sdp)
        val pc = peerConnection ?: return
        if (lastRemoteOfferSdp == sdp) return
        lastRemoteOfferSdp = sdp
        val offerDesc = SessionDescription(SessionDescription.Type.OFFER, sdp)
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                flushPendingRemoteIce(pc)
                val answerConstraints = MediaConstraints().apply {
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideo || videoStarted) "true" else "false"))
                }
                pc.createAnswer(object : SimpleSdpObserver() {
                    override fun onCreateSuccess(answer: SessionDescription?) {
                        if (isClosed || answer == null) return
                        pc.setLocalDescription(object : SimpleSdpObserver() {
                            override fun onSetSuccess() {
                                sessionScope.launch { publishAnswerSdp(answer.description, deviceId) }
                            }
                        }, answer)
                    }
                }, answerConstraints)
            }

            override fun onSetFailure(error: String?) {
                lastRemoteOfferSdp = null
                Log.w(TAG, "setRemoteDescription(OFFER) failed: $error")
            }
        }, offerDesc)
    }

    fun notifyRemoteAnswer(sdp: String) {
        if (isClosed) return
        onRemoteAnswer(sdp)
        val pc = peerConnection ?: return
        if (lastRemoteAnswerSdp == sdp) return
        lastRemoteAnswerSdp = sdp
        val answerDesc = SessionDescription(SessionDescription.Type.ANSWER, sdp)
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                flushPendingRemoteIce(pc)
            }

            override fun onSetFailure(error: String?) {
                lastRemoteAnswerSdp = null
                Log.w(TAG, "setRemoteDescription(ANSWER) failed: $error")
            }
        }, answerDesc)
    }

    fun close() {
        if (isClosed) return
        isClosed = true
        iceListener?.remove()
        iceListener = null
        sessionScope.cancel()

        runCatching {
            localSink?.let { sink -> localVideoTrack?.removeSink(sink) }
            remoteSink?.let { sink -> remoteVideoTrack?.removeSink(sink) }
        }
        localSink = null
        remoteSink = null

        runCatching {
            if (isCapturing) {
                videoCapturer?.stopCapture()
                isCapturing = false
            }
            videoCapturer?.dispose()
        }
        videoCapturer = null

        runCatching { localVideoTrack?.dispose() }
        localVideoTrack = null
        runCatching { videoSource?.dispose() }
        videoSource = null
        runCatching { surfaceTextureHelper?.dispose() }
        surfaceTextureHelper = null

        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null
        runCatching { audioSource?.dispose() }
        audioSource = null

        runCatching {
            peerConnection?.close()
            peerConnection?.dispose()
        }
        peerConnection = null
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {
            Log.w(TAG, "SDP createFailure: $error")
        }
        override fun onSetFailure(error: String?) {
            Log.w(TAG, "SDP setFailure: $error")
        }
    }
}
