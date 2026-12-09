package com.day0.survival.core

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlin.random.Random

private val Context.dataStore by preferencesDataStore(name = "day0_prefs")

data class Settings(
    val mode: Mode = Mode.NORMAL,
    val people: Int = 1,
    val stepLengthM: Float = 0.72f,
    val nodeId: Int = 0,
    val nodeName: String = "Day0",
    val ghostEnabled: Boolean = true,
    val bleMesh: Boolean = true,
    val lanMesh: Boolean = true,
    val meshtasticHost: String = "",
    val meshtasticBleAddr: String = "",
    val webhookUrl: String = "",
    val sosMessage: String = "Necesito ayuda.",
    val sosSiren: Boolean = true,
    val sosStrobe: Boolean = true,
    val fallDetect: Boolean = true,
    val inactivityMin: Int = 30,
    val activeModel: String = "",
    val chatTemplate: ChatTemplate = ChatTemplate.GEMMA,
    val llmMaxTokens: Int = 1024,
    val autoStartService: Boolean = true,
    val startLat: Double = Double.NaN,
    val startLon: Double = Double.NaN,
    val lastLat: Double = Double.NaN,
    val lastLon: Double = Double.NaN,
    val lastFixTime: Long = 0L,
    val vaultSalt: String = "",
    val vaultCheck: String = "",
    val waterLPerPersonDay: Float = 3f,
    val kcalPerPersonDay: Int = 2000,
    val llamaCtx: Int = 2048,
    val redTheme: Boolean = false,
    val trackRecording: Boolean = false,
    val currentTrackId: Long = 0L,
    val ttsEnabled: Boolean = true,
    val onboarded: Boolean = false,
    val hfToken: String = ""
)

class Prefs(private val context: Context) {
    private object K {
        val mode = stringPreferencesKey("mode")
        val people = intPreferencesKey("people")
        val step = floatPreferencesKey("step")
        val nodeId = intPreferencesKey("nodeId")
        val nodeName = stringPreferencesKey("nodeName")
        val ghost = booleanPreferencesKey("ghost")
        val ble = booleanPreferencesKey("ble")
        val lan = booleanPreferencesKey("lan")
        val mtHost = stringPreferencesKey("mtHost")
        val mtBle = stringPreferencesKey("mtBle")
        val webhook = stringPreferencesKey("webhook")
        val sosMsg = stringPreferencesKey("sosMsg")
        val siren = booleanPreferencesKey("siren")
        val strobe = booleanPreferencesKey("strobe")
        val fall = booleanPreferencesKey("fall")
        val inact = intPreferencesKey("inact")
        val model = stringPreferencesKey("model")
        val tmpl = stringPreferencesKey("tmpl")
        val maxTok = intPreferencesKey("maxTok")
        val autoStart = booleanPreferencesKey("autoStart")
        val startLat = doublePreferencesKey("startLat")
        val startLon = doublePreferencesKey("startLon")
        val lastLat = doublePreferencesKey("lastLat")
        val lastLon = doublePreferencesKey("lastLon")
        val lastFix = longPreferencesKey("lastFix")
        val vaultSalt = stringPreferencesKey("vaultSalt")
        val vaultCheck = stringPreferencesKey("vaultCheck")
        val water = floatPreferencesKey("water")
        val kcal = intPreferencesKey("kcal")
        val ctx = intPreferencesKey("ctx")
        val red = booleanPreferencesKey("red")
        val rec = booleanPreferencesKey("rec")
        val trackId = longPreferencesKey("trackId")
        val tts = booleanPreferencesKey("tts")
        val onboarded = booleanPreferencesKey("onboarded")
        val hfToken = stringPreferencesKey("hfToken")
    }

    private fun Preferences.toSettings(): Settings {
        val d = Settings()
        return Settings(
            mode = Mode.from(this[K.mode]),
            people = this[K.people] ?: d.people,
            stepLengthM = this[K.step] ?: d.stepLengthM,
            nodeId = this[K.nodeId] ?: 0,
            nodeName = this[K.nodeName] ?: d.nodeName,
            ghostEnabled = this[K.ghost] ?: d.ghostEnabled,
            bleMesh = this[K.ble] ?: d.bleMesh,
            lanMesh = this[K.lan] ?: d.lanMesh,
            meshtasticHost = this[K.mtHost] ?: "",
            meshtasticBleAddr = this[K.mtBle] ?: "",
            webhookUrl = this[K.webhook] ?: "",
            sosMessage = this[K.sosMsg] ?: d.sosMessage,
            sosSiren = this[K.siren] ?: d.sosSiren,
            sosStrobe = this[K.strobe] ?: d.sosStrobe,
            fallDetect = this[K.fall] ?: d.fallDetect,
            inactivityMin = this[K.inact] ?: d.inactivityMin,
            activeModel = this[K.model] ?: "",
            chatTemplate = ChatTemplate.from(this[K.tmpl]),
            llmMaxTokens = this[K.maxTok] ?: d.llmMaxTokens,
            autoStartService = this[K.autoStart] ?: d.autoStartService,
            startLat = this[K.startLat] ?: Double.NaN,
            startLon = this[K.startLon] ?: Double.NaN,
            lastLat = this[K.lastLat] ?: Double.NaN,
            lastLon = this[K.lastLon] ?: Double.NaN,
            lastFixTime = this[K.lastFix] ?: 0L,
            vaultSalt = this[K.vaultSalt] ?: "",
            vaultCheck = this[K.vaultCheck] ?: "",
            waterLPerPersonDay = this[K.water] ?: d.waterLPerPersonDay,
            kcalPerPersonDay = this[K.kcal] ?: d.kcalPerPersonDay,
            llamaCtx = this[K.ctx] ?: d.llamaCtx,
            redTheme = this[K.red] ?: d.redTheme,
            trackRecording = this[K.rec] ?: d.trackRecording,
            currentTrackId = this[K.trackId] ?: 0L,
            ttsEnabled = this[K.tts] ?: d.ttsEnabled,
            onboarded = this[K.onboarded] ?: d.onboarded,
            hfToken = this[K.hfToken] ?: ""
        )
    }

    val settings: Flow<Settings> = context.dataStore.data.map { it.toSettings() }

    suspend fun current(): Settings = settings.first()

    suspend fun update(transform: (Settings) -> Settings) {
        context.dataStore.edit { p ->
            val s = transform(p.toSettings())
            p[K.mode] = s.mode.name
            p[K.people] = s.people.coerceIn(1, 99)
            p[K.step] = s.stepLengthM
            p[K.nodeId] = s.nodeId
            p[K.nodeName] = s.nodeName
            p[K.ghost] = s.ghostEnabled
            p[K.ble] = s.bleMesh
            p[K.lan] = s.lanMesh
            p[K.mtHost] = s.meshtasticHost
            p[K.mtBle] = s.meshtasticBleAddr
            p[K.webhook] = s.webhookUrl
            p[K.sosMsg] = s.sosMessage
            p[K.siren] = s.sosSiren
            p[K.strobe] = s.sosStrobe
            p[K.fall] = s.fallDetect
            p[K.inact] = s.inactivityMin
            p[K.model] = s.activeModel
            p[K.tmpl] = s.chatTemplate.name
            p[K.maxTok] = s.llmMaxTokens
            p[K.autoStart] = s.autoStartService
            if (!s.startLat.isNaN()) p[K.startLat] = s.startLat else p.remove(K.startLat)
            if (!s.startLon.isNaN()) p[K.startLon] = s.startLon else p.remove(K.startLon)
            if (!s.lastLat.isNaN()) p[K.lastLat] = s.lastLat
            if (!s.lastLon.isNaN()) p[K.lastLon] = s.lastLon
            p[K.lastFix] = s.lastFixTime
            p[K.vaultSalt] = s.vaultSalt
            p[K.vaultCheck] = s.vaultCheck
            p[K.water] = s.waterLPerPersonDay
            p[K.kcal] = s.kcalPerPersonDay
            p[K.ctx] = s.llamaCtx
            p[K.red] = s.redTheme
            p[K.rec] = s.trackRecording
            p[K.trackId] = s.currentTrackId
            p[K.tts] = s.ttsEnabled
            p[K.onboarded] = s.onboarded
            p[K.hfToken] = s.hfToken
        }
    }

    suspend fun ensureNodeId() {
        if (current().nodeId == 0) update { it.copy(nodeId = Random.nextInt(1, Int.MAX_VALUE)) }
    }
}
