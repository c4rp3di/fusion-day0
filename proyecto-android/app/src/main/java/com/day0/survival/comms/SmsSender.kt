package com.day0.survival.comms

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.day0.survival.core.Perms
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.text.Normalizer

object SmsSender {
    private const val ACTION = "com.day0.survival.SMS_SENT"
    private var counter = 0

    fun ascii(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("[^\\x20-\\x7E]"), "?")

    /** Envía un SMS (una sola parte, ASCII) y espera el resultado real de la operadora/radio. */
    @Suppress("DEPRECATION")
    suspend fun send(ctx: Context, phone: String, text: String): Boolean {
        if (!Perms.sms(ctx) || phone.isBlank()) return false
        val body = ascii(text).take(158)
        val done = CompletableDeferred<Boolean>()
        val id = synchronized(this) { counter++ }
        val action = "$ACTION.$id"
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { done.complete(resultCode == android.app.Activity.RESULT_OK) }
        }
        return try {
            ContextCompat.registerReceiver(ctx, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
            val pi = PendingIntent.getBroadcast(
                ctx, id, Intent(action).setPackage(ctx.packageName),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT
            )
            val sm: SmsManager = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(SmsManager::class.java) else SmsManager.getDefault()
            sm.sendTextMessage(phone.trim(), null, body, pi, null)
            withTimeoutOrNull(40_000L) { done.await() } ?: false
        } catch (_: Exception) {
            false
        } finally {
            try { ctx.unregisterReceiver(receiver) } catch (_: Exception) { }
        }
    }
}
