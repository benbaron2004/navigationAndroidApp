package com.example.benapp.ubx

class UbxFrameBuilder {

    fun buildRawx(payload: ByteArray): ByteArray {
        val len = payload.size

        val frame = ByteArray(6 + len + 2)

        frame[0] = 0xB5.toByte()
        frame[1] = 0x62.toByte()
        frame[2] = 0x02.toByte()
        frame[3] = 0x15.toByte()
        frame[4] = (len and 0xFF).toByte()
        frame[5] = ((len shr 8) and 0xFF).toByte()

        System.arraycopy(payload, 0, frame, 6, len)

        var ckA = 0
        var ckB = 0
        for (i in 2 until 6 + len) {
            ckA = (ckA + (frame[i].toInt() and 0xFF)) and 0xFF
            ckB = (ckB + ckA) and 0xFF
        }

        frame[6 + len] = ckA.toByte()
        frame[6 + len + 1] = ckB.toByte()

        return frame
    }
}
