package com.day0.survival.comms

import java.io.ByteArrayOutputStream

/** Mini codificador/decodificador protobuf (lo justo para hablar con un nodo Meshtastic). */
class PbWriter {
    private val out = ByteArrayOutputStream()

    private fun rawVarint(v0: Long) {
        var v = v0
        while (true) {
            if ((v and 0x7FL.inv()) == 0L) { out.write(v.toInt()); return }
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
    }

    fun varint(field: Int, v: Long): PbWriter { rawVarint(((field shl 3) or 0).toLong()); rawVarint(v); return this }
    fun fixed32(field: Int, v: Int): PbWriter {
        rawVarint(((field shl 3) or 5).toLong())
        out.write(v and 0xFF); out.write((v ushr 8) and 0xFF); out.write((v ushr 16) and 0xFF); out.write((v ushr 24) and 0xFF)
        return this
    }
    fun bytes(field: Int, b: ByteArray): PbWriter {
        rawVarint(((field shl 3) or 2).toLong()); rawVarint(b.size.toLong()); out.write(b, 0, b.size); return this
    }
    fun message(field: Int, w: PbWriter): PbWriter = bytes(field, w.toByteArray())
    fun toByteArray(): ByteArray = out.toByteArray()
}

class PbReader(private val b: ByteArray) {
    private var p = 0
    var field = 0
    var wire = 0
    var num = 0L
    var data: ByteArray = ByteArray(0)

    private fun readVarint(): Long {
        var shift = 0
        var r = 0L
        while (p < b.size) {
            val c = b[p++].toInt() and 0xFF
            r = r or ((c and 0x7F).toLong() shl shift)
            if ((c and 0x80) == 0) return r
            shift += 7
            if (shift > 63) break
        }
        throw IllegalStateException("varint inválido")
    }

    /** Avanza al siguiente campo; false al terminar o si el mensaje es inválido. */
    fun next(): Boolean {
        if (p >= b.size) return false
        return try {
            val tag = readVarint()
            field = (tag ushr 3).toInt()
            wire = (tag and 7).toInt()
            when (wire) {
                0 -> num = readVarint()
                1 -> { if (p + 8 > b.size) return false; num = 0; for (i in 0 until 8) num = num or ((b[p + i].toLong() and 0xFF) shl (8 * i)); p += 8 }
                2 -> {
                    val len = readVarint().toInt()
                    if (len < 0 || p + len > b.size) return false
                    data = b.copyOfRange(p, p + len); p += len
                }
                5 -> {
                    if (p + 4 > b.size) return false
                    var v = 0
                    for (i in 0 until 4) v = v or ((b[p + i].toInt() and 0xFF) shl (8 * i))
                    num = v.toLong(); p += 4
                }
                else -> return false
            }
            true
        } catch (_: Exception) { false }
    }
}
