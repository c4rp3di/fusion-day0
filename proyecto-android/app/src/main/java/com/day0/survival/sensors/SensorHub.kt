package com.day0.survival.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Qué sensores y a qué ritmo (microsegundos; 0 = apagado). */
data class SensorProfile(
    val accelPeriodUs: Int = 0,
    val rotationPeriodUs: Int = 0,
    val magnetometer: Boolean = false,
    val light: Boolean = false,
    val pressure: Boolean = false
)

/**
 * Centraliza los sensores con reparto por "propietario": cada pantalla o servicio pide un perfil
 * y el hub registra solo lo necesario al ritmo más exigente.
 */
class SensorHub(context: Context) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    private val accel: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val rot: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val mag: Sensor? = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    private val lightS: Sensor? = sm.getDefaultSensor(Sensor.TYPE_LIGHT)
    private val pressS: Sensor? = sm.getDefaultSensor(Sensor.TYPE_PRESSURE)

    val hasPressure: Boolean get() = pressS != null
    val hasRotation: Boolean get() = rot != null
    val hasLight: Boolean get() = lightS != null
    val hasAccel: Boolean get() = accel != null

    /** Azimut magnético 0..360 suavizado. NaN si no hay dato. */
    val heading = MutableStateFlow(Float.NaN)
    val pitchDeg = MutableStateFlow(0f)
    val rollDeg = MutableStateFlow(0f)
    val magAccuracy = MutableStateFlow(SensorManager.SENSOR_STATUS_UNRELIABLE)
    val magStrengthUt = MutableStateFlow(0f)
    val accelMag = MutableStateFlow(9.81f)
    val lightLux = MutableStateFlow(-1f)
    val pressureHpa = MutableStateFlow(Float.NaN)
    val stepCount = MutableStateFlow(0L)
    val stationary = MutableStateFlow(false)
    val lastMotionMs = MutableStateFlow(System.currentTimeMillis())
    val stepEvents = MutableSharedFlow<Long>(extraBufferCapacity = 64)

    /** Consumidores de muestras de aceleración (tNanos, magnitud m/s²). */
    private val accelConsumers = ArrayList<(Long, Float) -> Unit>()
    fun addAccelConsumer(c: (Long, Float) -> Unit) { synchronized(accelConsumers) { accelConsumers.add(c) } }
    fun removeAccelConsumer(c: (Long, Float) -> Unit) { synchronized(accelConsumers) { accelConsumers.remove(c) } }

    private val requests = LinkedHashMap<String, SensorProfile>()
    private var registered = false

    @Synchronized
    fun request(owner: String, profile: SensorProfile) {
        requests[owner] = profile
        apply()
    }

    @Synchronized
    fun release(owner: String) {
        if (requests.remove(owner) != null) apply()
    }

    private fun minPositive(a: Int, b: Int): Int = when {
        a == 0 -> b
        b == 0 -> a
        else -> minOf(a, b)
    }

    private fun apply() {
        if (registered) { sm.unregisterListener(this); registered = false }
        var acc = 0; var rv = 0; var m = false; var l = false; var p = false
        requests.values.forEach {
            acc = minPositive(acc, it.accelPeriodUs)
            rv = minPositive(rv, it.rotationPeriodUs)
            m = m || it.magnetometer; l = l || it.light; p = p || it.pressure
        }
        try {
            if (acc > 0) accel?.let { sm.registerListener(this, it, acc); registered = true }
            if (rv > 0) rot?.let { sm.registerListener(this, it, rv); registered = true }
            if (m) mag?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI); registered = true }
            if (l) lightS?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL); registered = true }
            if (p) pressS?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL); registered = true }
        } catch (_: Exception) { }
    }

    // --- estado interno para pasos y quietud ---
    private val rotMat = FloatArray(9)
    private val remap = FloatArray(9)
    private val ori = FloatArray(3)
    private var sinAcc = 0.0
    private var cosAcc = 1.0
    private var smoothMag = 9.81f
    private var avgMag = 9.81f
    private var lastStepNs = 0L
    private var prevAbove = false
    private var winSum = 0.0
    private var winSumSq = 0.0
    private var winN = 0
    private var winStartNs = 0L

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotMat, e.values)
                val flat = abs(rotMat[8]) > 0.7f
                val m = if (flat) rotMat else {
                    SensorManager.remapCoordinateSystem(rotMat, SensorManager.AXIS_X, SensorManager.AXIS_Z, remap)
                    remap
                }
                SensorManager.getOrientation(m, ori)
                val az = Math.toDegrees(ori[0].toDouble())
                // filtro paso bajo circular
                val a = 0.18
                sinAcc += a * (sin(Math.toRadians(az)) - sinAcc)
                cosAcc += a * (cos(Math.toRadians(az)) - cosAcc)
                heading.value = ((Math.toDegrees(atan2(sinAcc, cosAcc)) + 360.0) % 360.0).toFloat()
                pitchDeg.value = Math.toDegrees(ori[1].toDouble()).toFloat()
                rollDeg.value = Math.toDegrees(ori[2].toDouble()).toFloat()
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                magAccuracy.value = e.accuracy
                val v = e.values
                magStrengthUt.value = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
            }
            Sensor.TYPE_ACCELEROMETER -> handleAccel(e)
            Sensor.TYPE_LIGHT -> lightLux.value = e.values[0]
            Sensor.TYPE_PRESSURE -> pressureHpa.value = e.values[0]
        }
    }

    private fun handleAccel(e: SensorEvent) {
        val x = e.values[0]; val y = e.values[1]; val z = e.values[2]
        val mg = sqrt(x * x + y * y + z * z)
        accelMag.value = mg
        val t = e.timestamp

        synchronized(accelConsumers) { accelConsumers.forEach { it(t, mg) } }

        // detección de pasos por cruce de umbral dinámico
        smoothMag = smoothMag * 0.75f + mg * 0.25f
        avgMag = avgMag * 0.985f + smoothMag * 0.015f
        val above = smoothMag > avgMag + 1.1f
        if (above && !prevAbove) {
            val dt = t - lastStepNs
            if (dt in 280_000_000L..2_000_000_000L || lastStepNs == 0L) {
                if (!stationary.value || lastStepNs == 0L || dt < 1_200_000_000L) {
                    stepCount.value = stepCount.value + 1
                    stepEvents.tryEmit(stepCount.value)
                }
                lastStepNs = t
            } else if (dt > 2_000_000_000L) {
                lastStepNs = t
            }
        }
        prevAbove = above

        // quietud: varianza de la magnitud en ventanas de 3 s
        if (winStartNs == 0L) winStartNs = t
        winSum += mg; winSumSq += mg * mg; winN++
        if (t - winStartNs >= 3_000_000_000L && winN > 3) {
            val mean = winSum / winN
            val variance = winSumSq / winN - mean * mean
            val still = variance < 0.04
            stationary.value = still
            if (!still) lastMotionMs.value = System.currentTimeMillis()
            winSum = 0.0; winSumSq = 0.0; winN = 0; winStartNs = t
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) magAccuracy.value = accuracy
    }

    fun resetSteps() { stepCount.value = 0 }

    val headingState: StateFlow<Float> get() = heading
}
