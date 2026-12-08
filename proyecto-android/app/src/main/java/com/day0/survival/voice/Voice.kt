package com.day0.survival.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/** Voz del sistema (offline si el motor TTS tiene la voz descargada). */
class Speaker(context: Context) : TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    val ready = MutableStateFlow(false)
    val speaking = MutableStateFlow(false)

    override fun onInit(status: Int) {
        val t = tts ?: return
        if (status == TextToSpeech.SUCCESS) {
            var r = t.setLanguage(Locale("es", "ES"))
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) r = t.setLanguage(Locale.getDefault())
            t.setSpeechRate(0.95f)
            ready.value = true
        }
    }

    fun speak(text: String, flush: Boolean = true) {
        val t = tts ?: return
        if (!ready.value) return
        speaking.value = true
        t.speak(text, if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "day0-" + System.nanoTime())
        Handler(Looper.getMainLooper()).postDelayed({ speaking.value = t.isSpeaking }, 800)
    }

    fun stop() { try { tts?.stop() } catch (_: Exception) { }; speaking.value = false }

    fun shutdown() {
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) { }
        tts = null; ready.value = false
    }
}

/** Comandos de voz sin manos (reconocimiento offline si el dispositivo lo permite). */
class VoiceCommands(private val context: Context, private val onCommand: (String) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var rec: SpeechRecognizer? = null
    val listening = MutableStateFlow(false)
    val available: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)
    val heard = MutableStateFlow("")

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onError(error: Int) { if (listening.value) main.postDelayed({ begin() }, 700) }
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onResults(results: Bundle?) {
            val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = list?.firstOrNull()?.lowercase(Locale.getDefault()) ?: ""
            if (text.isNotBlank()) { heard.value = text; onCommand(text) }
            if (listening.value) main.postDelayed({ begin() }, 300)
        }
    }

    private fun begin() {
        try {
            rec?.destroy()
            val r = SpeechRecognizer.createSpeechRecognizer(context)
            r.setRecognitionListener(listener)
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            r.startListening(i)
            rec = r
        } catch (_: Exception) { listening.value = false }
    }

    fun start() {
        if (listening.value || !available) return
        listening.value = true
        main.post { begin() }
    }

    fun stop() {
        listening.value = false
        main.post { try { rec?.destroy() } catch (_: Exception) { }; rec = null }
    }

    companion object {
        /** Traduce lo dicho a un comando canónico. */
        fun interpret(t: String): String? = when {
            Regex("siguiente|continua|continúa|adelante|listo|vale|hecho").containsMatchIn(t) -> "next"
            Regex("anterior|atrás|atras|vuelve").containsMatchIn(t) -> "prev"
            Regex("repite|repetir|otra vez|de nuevo").containsMatchIn(t) -> "repeat"
            Regex("\\b(para|parar|stop|silencio|calla)\\b").containsMatchIn(t) -> "stop"
            Regex("inicio|empieza|empezar|comienza").containsMatchIn(t) -> "start"
            else -> null
        }
    }
}

/** Metrónomo de compresiones RCP (100-120/min) con sonido y vibración. */
class Metronome(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    val running = MutableStateFlow(false)
    val count = MutableStateFlow(0)
    var bpm = 110

    fun start() {
        if (running.value) return
        running.value = true
        count.value = 0
        job = scope.launch {
            val tone = try { ToneGenerator(AudioManager.STREAM_MUSIC, 100) } catch (_: Exception) { null }
            val vib = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            try {
                while (isActive) {
                    tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 70)
                    try { vib?.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE)) } catch (_: Exception) { }
                    count.value = count.value + 1
                    delay(60_000L / bpm)
                }
            } finally { tone?.release() }
        }
    }

    fun stop() { job?.cancel(); running.value = false }
}
