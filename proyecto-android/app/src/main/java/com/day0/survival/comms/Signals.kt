package com.day0.survival.comms

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.PI
import kotlin.math.sin

/** Señales de socorro físicas: linterna en código Morse SOS, sirena y silbato. */
class Signals(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cam = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val torchId: String? = try {
        cam.cameraIdList.firstOrNull {
            val c = cam.getCameraCharacteristics(it)
            c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        }
    } catch (_: Exception) { null }

    val hasTorch: Boolean get() = torchId != null
    val strobing = MutableStateFlow(false)
    val sirening = MutableStateFlow(false)
    val screenFlash = MutableStateFlow(false)
    val torchOn = MutableStateFlow(false)
    private var strobeJob: Job? = null
    private var sirenJob: Job? = null
    private var track: AudioTrack? = null

    fun torch(on: Boolean) {
        val id = torchId ?: return
        try { cam.setTorchMode(id, on); torchOn.value = on } catch (_: Exception) { }
    }

    private suspend fun pulse(ms: Long) {
        torch(true); screenFlash.value = true; delay(ms); torch(false); screenFlash.value = false
    }

    /** ... --- ... (corto-largo-corto) con la unidad Morse de 250 ms. */
    fun startStrobe() {
        if (strobing.value) return
        strobing.value = true
        strobeJob = scope.launch {
            val u = 250L
            while (isActive) {
                repeat(3) { pulse(u); delay(u) }
                delay(u * 2)
                repeat(3) { pulse(u * 3); delay(u) }
                delay(u * 2)
                repeat(3) { pulse(u); delay(u) }
                delay(u * 7)
            }
        }
    }

    fun stopStrobe() {
        strobeJob?.cancel(); strobing.value = false
        torch(false); screenFlash.value = false
    }

    private fun maxVolume() {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        } catch (_: Exception) { }
    }

    private fun newTrack(sr: Int): AudioTrack {
        val min = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        return AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(min, sr))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    /** mode: "sirena" (barrido 600-1400 Hz) o "silbato" (3 toques de 3 kHz, señal internacional). */
    fun startSound(mode: String) {
        if (sirening.value) return
        sirening.value = true
        maxVolume()
        sirenJob = scope.launch {
            val sr = 22050
            val t = newTrack(sr)
            track = t
            try {
                t.play()
                var phase = 0.0
                while (isActive) {
                    if (mode == "silbato") {
                        repeat(3) {
                            writeTone(t, sr, 3000.0, 450)
                            writeSilence(t, sr, 250)
                        }
                        writeSilence(t, sr, 4500)
                    } else {
                        val n = sr
                        val buf = ShortArray(n)
                        for (i in 0 until n) {
                            val f = 600.0 + 800.0 * (i.toDouble() / n)
                            phase += 2 * PI * f / sr
                            buf[i] = (sin(phase) * 30000).toInt().toShort()
                        }
                        t.write(buf, 0, n)
                    }
                }
            } catch (_: Exception) {
            } finally {
                try { t.stop(); t.release() } catch (_: Exception) { }
            }
        }
    }

    private fun writeTone(t: AudioTrack, sr: Int, f: Double, ms: Int) {
        val n = sr * ms / 1000
        val b = ShortArray(n) { (sin(2 * PI * f * it / sr) * 30000).toInt().toShort() }
        t.write(b, 0, n)
    }

    private fun writeSilence(t: AudioTrack, sr: Int, ms: Int) {
        val n = sr * ms / 1000
        t.write(ShortArray(n), 0, n)
    }

    fun stopSound() {
        sirenJob?.cancel(); sirening.value = false
    }

    fun stopAll() { stopStrobe(); stopSound() }
}
