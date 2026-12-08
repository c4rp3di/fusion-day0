package com.day0.survival.comms

import java.text.Normalizer
import kotlin.math.roundToInt

object MsgType {
    const val SOS = 1
    const val POS = 2
    const val MSG = 3
    const val ACK = 4
    const val HELLO = 5

    fun label(t: Int) = when (t) {
        SOS -> "SOS"; POS -> "POSICIÓN"; MSG -> "MENSAJE"; ACK -> "ACUSE"; HELLO -> "HOLA"; else -> "?"
    }
}

/** Mensajes rápidos de 1 byte: caben en cualquier transporte, incluido BLE. */
object QuickCodes {
    val map: Map<Int, String> = linkedMapOf(
        1 to "Necesito agua",
        2 to "Estoy herido",
        3 to "Estoy bien",
        4 to "Me desplazo",
        5 to "Necesito comida",
        6 to "Tengo refugio disponible",
        7 to "Peligro en esta zona",
        8 to "Necesito medicinas",
        9 to "Estoy perdido",
        10 to "Tengo recursos para compartir",
        11 to "Punto de encuentro aquí",
        12 to "Necesito evacuación",
        13 to "Hay un incendio",
        14 to "Agua potable disponible"
    )
    fun text(code: Int): String = map[code] ?: ""
}

data class MeshMessage(
    val type: Int,
    val nodeId: Int,
    val seq: Int,
    val ttl: Int,
    val lat: Double,
    val lon: Double,
    val battery: Int,
    val code: Int,
    val text: String,
    val name: String = "",
    val ts: Long = System.currentTimeMillis()
) {
    val key: String get() = "$nodeId:$seq:$type"
    val hasPos: Boolean get() = !lat.isNaN() && !lon.isNaN()
    fun nodeHex(): String = String.format(java.util.Locale.US, "%08x", nodeId)
    fun display(): String = buildString {
        if (code > 0) append(QuickCodes.text(code))
        if (text.isNotBlank()) { if (isNotEmpty()) append(" · "); append(text) }
        if (isEmpty()) append(MsgType.label(type))
    }
}

/** Codec compacto (24 bytes) para publicidad BLE de datos de fabricante. */
object BleCodec {
    const val COMPANY_ID = 0xD0D0
    const val MAGIC = 0xD0
    const val SIZE = 24

    fun ascii7(s: String): ByteArray {
        val n = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        val out = ByteArray(7)
        var i = 0
        for (ch in n) {
            if (i >= 7) break
            if (ch.code in 32..126) { out[i] = ch.code.toByte(); i++ }
        }
        return out
    }

    private fun putInt(b: ByteArray, off: Int, v: Int) {
        b[off] = (v ushr 24).toByte(); b[off + 1] = (v ushr 16).toByte()
        b[off + 2] = (v ushr 8).toByte(); b[off + 3] = v.toByte()
    }

    private fun getInt(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or (b[off + 3].toInt() and 0xFF)

    fun encode(m: MeshMessage): ByteArray {
        val b = ByteArray(SIZE)
        b[0] = MAGIC.toByte()
        b[1] = (((m.type and 0x0F) shl 4) or (m.ttl and 0x0F)).toByte()
        b[2] = (m.seq and 0xFF).toByte()
        putInt(b, 3, m.nodeId)
        putInt(b, 7, if (m.lat.isNaN()) Int.MIN_VALUE else (m.lat * 1e6).roundToInt())
        putInt(b, 11, if (m.lon.isNaN()) Int.MIN_VALUE else (m.lon * 1e6).roundToInt())
        b[15] = (if (m.battery in 0..100) m.battery else 255).toByte()
        b[16] = m.code.toByte()
        val t = ascii7(m.text)
        System.arraycopy(t, 0, b, 17, 7)
        return b
    }

    fun decode(b: ByteArray?): MeshMessage? {
        if (b == null || b.size < SIZE || (b[0].toInt() and 0xFF) != MAGIC) return null
        val type = (b[1].toInt() and 0xF0) ushr 4
        val ttl = b[1].toInt() and 0x0F
        val seq = b[2].toInt() and 0xFF
        val node = getInt(b, 3)
        val la = getInt(b, 7)
        val lo = getInt(b, 11)
        val bat = b[15].toInt() and 0xFF
        val code = b[16].toInt() and 0xFF
        val sb = StringBuilder()
        for (i in 17 until 24) if (b[i].toInt() != 0) sb.append((b[i].toInt() and 0xFF).toChar())
        return MeshMessage(
            type, node, seq, ttl,
            if (la == Int.MIN_VALUE) Double.NaN else la / 1e6,
            if (lo == Int.MIN_VALUE) Double.NaN else lo / 1e6,
            if (bat == 255) -1 else bat, code, sb.toString().trim()
        )
    }
}
