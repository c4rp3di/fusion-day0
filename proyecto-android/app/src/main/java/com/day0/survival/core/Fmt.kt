package com.day0.survival.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Fmt {
    fun time(ms: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))
    fun dateTime(ms: Long): String = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(ms))
    fun date(ms: Long): String = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(ms))

    fun parseDate(s: String): Long {
        val t = s.trim()
        if (t.isEmpty()) return 0L
        for (p in listOf("dd/MM/yyyy", "d/M/yyyy", "yyyy-MM-dd", "dd-MM-yyyy", "MM/yyyy")) {
            try {
                val f = SimpleDateFormat(p, Locale.getDefault()); f.isLenient = false
                return f.parse(t)?.time ?: 0L
            } catch (_: Exception) { }
        }
        return 0L
    }

    fun ago(ms: Long, now: Long = System.currentTimeMillis()): String {
        if (ms <= 0) return "nunca"
        val s = (now - ms) / 1000
        return when {
            s < 60 -> "hace ${s}s"
            s < 3600 -> "hace ${s / 60} min"
            s < 86400 -> "hace ${s / 3600} h"
            else -> "hace ${s / 86400} d"
        }
    }

    fun hours(h: Double): String = when {
        h.isNaN() || h.isInfinite() -> "—"
        h < 1 -> "${(h * 60).toInt()} min"
        h < 48 -> String.format(Locale.US, "%.1f h", h)
        else -> String.format(Locale.US, "%.1f días", h / 24)
    }

    fun days(d: Double): String = when {
        d.isNaN() || d.isInfinite() -> "—"
        d < 1 -> String.format(Locale.US, "%.1f d", d)
        d < 60 -> String.format(Locale.US, "%.0f d", d)
        else -> String.format(Locale.US, "%.1f meses", d / 30)
    }
}
