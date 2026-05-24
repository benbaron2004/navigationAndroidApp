package com.example.benapp.rtk

import android.content.Context
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.*
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket

class NtripClient(
    private val context: Context,
    private val host: String,
    private val port: Int,
    private val mountPoint: String,
    private val username: String,
    private val password: String
) {

    companion object {
        private const val TAG = "NTRIP"
    }

    private var socket: Socket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null

    private var rtcmFile: FileOutputStream? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var isRunning = false

    var onRtcmDataReceived: ((ByteArray) -> Unit)? = null

    fun startStream() {
        if (isRunning) return
        isRunning = true

        scope.launch {
            try {
                Log.d(TAG, "Connecting to $host:$port")

                socket = Socket(host, port)

                input = socket?.getInputStream()
                output = socket?.getOutputStream()

                val credentials = "$username:$password"
                val encodedAuth = Base64.encodeToString(
                    credentials.toByteArray(),
                    Base64.NO_WRAP
                )

                val request = buildString {
                    append("GET /$mountPoint HTTP/1.0\r\n")
                    append("User-Agent: NTRIP AndroidClient\r\n")
                    append("Authorization: Basic $encodedAuth\r\n")
                    append("\r\n")
                }

                output?.write(request.toByteArray())
                output?.flush()

                Log.d(TAG, "NTRIP request sent")

                val responseBuffer = ByteArray(4096)

                // Read HTTP response first
                val responseBytes = input?.read(responseBuffer) ?: -1

                if (responseBytes <= 0) {
                    Log.e(TAG, "No response from caster")
                    stop()
                    return@launch
                }

                val responseText = String(responseBuffer, 0, responseBytes)

                Log.d(TAG, "Caster response:$responseText")

                if (!responseText.contains("200")) {
                    Log.e(TAG, "NTRIP connection rejected")
                    stop()
                    return@launch
                }

                Log.d(TAG, "NTRIP stream started")

                val file = File(context.getExternalFilesDir(null), "rtcm_log.rtcm3")

                rtcmFile = FileOutputStream(file, true)

                Log.d(TAG, "Saving RTCM to: ${file.absolutePath}")

                val rtcmBuffer = ByteArray(4096)

                while (isRunning) {
                    val bytesRead = input?.read(rtcmBuffer) ?: -1

                    if (bytesRead == -1) {
                        Log.e(TAG, "Caster closed connection")
                        break
                    }

                    if (bytesRead > 0) {
                        val data = rtcmBuffer.copyOf(bytesRead)
                        Log.d(TAG, "RTCM received: $bytesRead bytes")

                        rtcmFile?.write(data)
                        onRtcmDataReceived?.invoke(data)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "NTRIP error: ${e.message}", e)
            } finally {
                stop()
            }
        }
    }

    fun stop() {
        isRunning = false

        try {
            socket?.close()
            rtcmFile?.flush()
            rtcmFile?.close()
        } catch (_: Exception) {
        }

        socket = null
        input = null
        output = null
        rtcmFile = null

        Log.d(TAG, "NTRIP stopped")
    }
}