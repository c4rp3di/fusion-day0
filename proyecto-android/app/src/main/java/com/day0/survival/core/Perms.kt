package com.day0.survival.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

object Perms {
    private fun has(c: Context, p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED

    fun location(c: Context) = has(c, Manifest.permission.ACCESS_FINE_LOCATION) || has(c, Manifest.permission.ACCESS_COARSE_LOCATION)
    fun fineLocation(c: Context) = has(c, Manifest.permission.ACCESS_FINE_LOCATION)
    fun backgroundLocation(c: Context) = Build.VERSION.SDK_INT < 29 || has(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    fun camera(c: Context) = has(c, Manifest.permission.CAMERA)
    fun mic(c: Context) = has(c, Manifest.permission.RECORD_AUDIO)
    fun sms(c: Context) = has(c, Manifest.permission.SEND_SMS)
    fun phoneState(c: Context) = has(c, Manifest.permission.READ_PHONE_STATE)
    fun notifications(c: Context) = Build.VERSION.SDK_INT < 33 || has(c, Manifest.permission.POST_NOTIFICATIONS)

    fun bleScan(c: Context) =
        if (Build.VERSION.SDK_INT >= 31) has(c, Manifest.permission.BLUETOOTH_SCAN) else location(c)
    fun bleAdvertise(c: Context) =
        if (Build.VERSION.SDK_INT >= 31) has(c, Manifest.permission.BLUETOOTH_ADVERTISE) else true
    fun bleConnect(c: Context) =
        if (Build.VERSION.SDK_INT >= 31) has(c, Manifest.permission.BLUETOOTH_CONNECT) else true

    /** Permisos que conviene pedir al arrancar (los de "solo en uso"). */
    fun runtimeBasics(): Array<String> {
        val l = ArrayList<String>()
        l.add(Manifest.permission.ACCESS_FINE_LOCATION)
        l.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 31) {
            l.add(Manifest.permission.BLUETOOTH_SCAN)
            l.add(Manifest.permission.BLUETOOTH_ADVERTISE)
            l.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS)
        return l.toTypedArray()
    }

    fun runtimeExtras(): Array<String> = arrayOf(
        Manifest.permission.CAMERA,
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.SEND_SMS,
        Manifest.permission.READ_PHONE_STATE
    )
}
