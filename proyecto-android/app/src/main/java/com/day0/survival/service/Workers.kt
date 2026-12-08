package com.day0.survival.service

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.day0.survival.Day0App
import com.day0.survival.core.Mode
import com.day0.survival.core.Notifier
import com.day0.survival.data.Supplies
import com.day0.survival.data.WeatherService
import java.util.concurrent.TimeUnit

object Workers {
    fun schedule(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        wm.enqueueUniquePeriodicWork(
            "day0-daily", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<DailyCheckWorker>(12, TimeUnit.HOURS).build()
        )
        wm.enqueueUniquePeriodicWork(
            "day0-weather", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<WeatherWorker>(3, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        )
    }
}

/** Revisión periódica de caducidades y niveles de suministro (funciona aunque la app esté cerrada). */
class DailyCheckWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val app = applicationContext as Day0App
        val s = app.prefs.current()
        val items = app.db.inventory().allNow()
        val rep = Supplies.compute(items, s)
        if (rep.expired.isNotEmpty())
            Notifier.post(applicationContext, Notifier.CH_ALERT, 4001, "Suministros caducados", rep.expired.take(6).joinToString { it.name }, "resources")
        else if (rep.expiringSoon.isNotEmpty())
            Notifier.post(applicationContext, Notifier.CH_ALERT, 4002, "Caducan pronto", rep.expiringSoon.take(6).joinToString { it.name }, "resources")
        if (s.mode == Mode.LARGO_PLAZO || s.mode == Mode.CRISIS) {
            Notifier.post(
                applicationContext, Notifier.CH_ALERT, 4003, "Rutina diaria Day0",
                "Autonomía: " + rep.summary() + ". Revisa agua, salud, energía y comunicaciones.", "resources"
            )
        }
        app.db.messages().prune(System.currentTimeMillis() - 30L * 86_400_000L)
        app.db.weather().prune(System.currentTimeMillis() - 14L * 86_400_000L)
        return Result.success()
    }
}

/** Descarga meteo cuando hay red para disponer de tendencias offline. */
class WeatherWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val app = applicationContext as Day0App
        val s = app.prefs.current()
        if (s.lastLat.isNaN()) return Result.success()
        val r = WeatherService.fetch(s.lastLat, s.lastLon) ?: return Result.retry()
        app.db.weather().insert(r.first)
        return Result.success()
    }
}
