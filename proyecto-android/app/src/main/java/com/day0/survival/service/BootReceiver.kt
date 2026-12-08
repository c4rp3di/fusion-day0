package com.day0.survival.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.day0.survival.core.Prefs
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val s = runBlocking { withTimeoutOrNull(2500L) { Prefs(context).current() } } ?: return
        Workers.schedule(context)
        if (s.autoStartService) Day0Service.start(context)
    }
}
