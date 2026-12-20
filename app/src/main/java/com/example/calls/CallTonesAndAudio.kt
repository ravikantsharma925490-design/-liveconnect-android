package com.example.calls

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.data.model.AudioRoute
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * Pure-code synthesized tones (incoming ringtone, outgoing ringback, call connected,
 * call ended, message alert) with zero bundled audio files — Android counterpart of audio-tones.ts.
 */
class CallTonesPlayer(private val context: Context) {
    private val sampleRate = 22_050
    private var loopJob: Job? = null
    private var oneShotJob: Job? = null
    @Volatile
    private var activeTrack: AudioTrack? = null
    private val scope = CoroutineScope(Dispatchers.Default)

    fun startIncomingRingtone(enabled: Boolean = true, vibrate: Boolean = true) {
        stop()
        if (!enabled && !vibrate) return
        loopJob = scope.launch {
            while (isActive) {
                if (vibrate) vibratePulse(longArrayOf(0, 450, 200, 450))
                if (enabled) {
                    playDualTone(freqA = 440.0, freqB = 480.0, durationMs = 700, gain = 0.25)
                } else {
                    delay(700)
                }
                delay(1500)
            }
        }
    }

    fun startOutgoingRingback(enabled: Boolean = true) {
        stop()
        if (!enabled) return
        loopJob = scope.launch {
            while (isActive) {
                playDualTone(freqA = 440.0, freqB = 480.0, durationMs = 1000, gain = 0.16)
                delay(2400)
            }
        }
    }

    fun playConnectedTone(enabled: Boolean = true) {
        stop()
        if (!enabled) return
        oneShotJob = scope.launch {
            playDualTone(freqA = 523.25, freqB = 659.25, durationMs = 140, gain = 0.18)
            delay(40)
            playDualTone(freqA = 659.25, freqB = 783.99, durationMs = 180, gain = 0.18)
        }
    }

    fun playCallEndedTone(enabled: Boolean = true) {
        stop()
        if (!enabled) return
        oneShotJob = scope.launch {
            playDualTone(freqA = 480.0, freqB = 480.0, durationMs = 180, gain = 0.16)
            delay(60)
            playDualTone(freqA = 360.0, freqB = 360.0, durationMs = 260, gain = 0.14)
        }
    }

    fun playMessageAlert(enabled: Boolean = true) {
        if (!enabled) return
        oneShotJob?.cancel()
        oneShotJob = scope.launch {
            playDualTone(freqA = 880.0, freqB = 1174.66, durationMs = 110, gain = 0.12)
        }
    }

    fun stop() {
        loopJob?.cancel()
        loopJob = null
        oneShotJob?.cancel()
        oneShotJob = null
        val track = activeTrack
        activeTrack = null
        if (track != null) {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private suspend fun playDualTone(freqA: Double, freqB: Double, durationMs: Int, gain: Double) {
        var track: AudioTrack? = null
        try {
            val totalSamples = (sampleRate * durationMs) / 1000
            val pcm = ShortArray(totalSamples)
            for (i in 0 until totalSamples) {
                val env = when {
                    i < 300 -> i / 300.0
                    i > totalSamples - 300 -> (totalSamples - i) / 300.0
                    else -> 1.0
                }
                val t = i.toDouble() / sampleRate.toDouble()
                val s = (sin(2.0 * PI * freqA * t) + sin(2.0 * PI * freqB * t)) * 0.5
                pcm[i] = (s * gain * env * Short.MAX_VALUE).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            activeTrack = track
            track.write(pcm, 0, pcm.size)
            track.play()
            delay(durationMs.toLong() + 40L)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Exception) {
            // AudioTrack unavailable on muted/headless device
        } finally {
            if (activeTrack === track) activeTrack = null
            if (track != null) {
                runCatching { track.stop() }
                runCatching { track.release() }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun vibratePulse(pattern: LongArray) {
        runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                vibrator?.vibrate(pattern, -1)
            }
        }
    }
}

/**
 * Native Android audio routing helper (Speaker / Earpiece / Bluetooth) —
 * Android counterpart of AudioRoutePlugin.java.
 */
class AudioRouteManager(context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    @Suppress("DEPRECATION")
    fun applyRoute(route: AudioRoute) {
        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            when (route) {
                AudioRoute.SPEAKER -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val speaker = audioManager.availableCommunicationDevices.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                        }
                        if (speaker != null) audioManager.setCommunicationDevice(speaker)
                    } else {
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                        audioManager.isSpeakerphoneOn = true
                    }
                }
                AudioRoute.EARPIECE -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val ear = audioManager.availableCommunicationDevices.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                        }
                        if (ear != null) audioManager.setCommunicationDevice(ear)
                    } else {
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                        audioManager.isSpeakerphoneOn = false
                    }
                }
                AudioRoute.BLUETOOTH -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val bt = audioManager.availableCommunicationDevices.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                        }
                        if (bt != null) audioManager.setCommunicationDevice(bt)
                    } else {
                        audioManager.isSpeakerphoneOn = false
                        audioManager.startBluetoothSco()
                        audioManager.isBluetoothScoOn = true
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    fun reset() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                audioManager.stopBluetoothSco()
                audioManager.isBluetoothScoOn = false
                audioManager.isSpeakerphoneOn = false
            }
            audioManager.mode = AudioManager.MODE_NORMAL
        }
    }
}
