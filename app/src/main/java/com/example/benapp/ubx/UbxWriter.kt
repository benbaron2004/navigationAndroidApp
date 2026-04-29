package com.example.benapp.ubx

import java.io.File
import java.io.FileOutputStream
import kotlin.experimental.and

class UbxWriter(file: File?) {
    private val out = FileOutputStream(file)

    fun writeRawx(payload: ByteArray) {
        val header = byteArrayOf(0xB5.toByte(), 0x62.toByte(), 0x02.toByte(), 0x15.toByte())
        val length = payload.size.toShort()
        val lengthBytes =
            byteArrayOf((length and 0xFF).toByte(), ((length.toInt() shr 8) and 0xFF).toByte())
        val ck = calcChecksum(byteArrayOf(0x02, 0x15) + lengthBytes + payload)
        out.write(header + lengthBytes + payload + byteArrayOf(ck.first, ck.second))
    }

    fun flush() = out.flush()
    fun close() = out.close()

    private fun calcChecksum(data: ByteArray): Pair<Byte, Byte> {
        var ckA = 0
        var ckB = 0
        for (b in data) {
            ckA = (ckA + (b.toInt() and 0xFF)) % 256
            ckB = (ckB + ckA) % 256
        }
        return ckA.toByte() to ckB.toByte()
    }
}
