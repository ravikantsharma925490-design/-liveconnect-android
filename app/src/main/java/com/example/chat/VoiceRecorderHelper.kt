package com.example.chat

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * Real Android audio recorder and playback helper for voice messages
 * (waveform sampling, duration, playback speed 1x / 1.5x / 2x).
 */
class VoiceRecorderHelper(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    private var player: MediaPlayer? = null
    var currentlyPlayingId: String? = null
        private set

    fun startRecording(): File? {
        stopRecording(discard = true)
        return runCatching {
            val dir = File(context.filesDir, "liveconnect_voice").apply { mkdirs() }
            val file = File(dir, "voice_${System.currentTimeMillis()}.m4a")
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64_000)
            r.setAudioSamplingRate(22_050)
            r.setOutputFile(file.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            outputFile = file
            startedAtMs = System.currentTimeMillis()
            file
        }.getOrNull()
    }

    fun currentAmplitude(): Float {
        val raw = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
        return (raw / 32767f).coerceIn(0.08f, 1f)
    }

    fun stopRecording(discard: Boolean = false): Pair<File, Int>? {
        val r = recorder
        val file = outputFile
        val durationSec = ((System.currentTimeMillis() - startedAtMs) / 1000L).toInt().coerceAtLeast(1)
        recorder = null
        outputFile = null
        runCatching { r?.stop() }
        runCatching { r?.release() }
        if (discard || file == null || !file.exists() || file.length() == 0L) {
            runCatching { file?.delete() }
            return null
        }
        return file to durationSec
    }

    fun playOrToggle(messageId: String, filePath: String, speed: Float = 1f, onDone: () -> Unit) {
        if (currentlyPlayingId == messageId && player?.isPlaying == true) {
            stopPlayback()
            onDone()
            return
        }
        stopPlayback()
        runCatching {
            val mp = MediaPlayer().apply {
                setDataSource(filePath)
                prepare()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    playbackParams = playbackParams.setSpeed(speed)
                }
                setOnCompletionListener {
                    currentlyPlayingId = null
                    onDone()
                }
                start()
            }
            player = mp
            currentlyPlayingId = messageId
        }.onFailure {
            currentlyPlayingId = null
            onDone()
        }
    }

    fun stopPlayback() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        currentlyPlayingId = null
    }
}
