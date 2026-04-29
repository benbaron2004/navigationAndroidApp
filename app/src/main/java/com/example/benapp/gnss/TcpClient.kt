package com.example.benapp.gnss

import android.util.Log
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread

class TcpClient(private val host: String, private val port: Int) {

    private var socket: Socket? = null
    private var out: OutputStream? = null
    private var input: InputStream? = null

    private val sendQueue = LinkedBlockingQueue<ByteArray>()

    @Volatile
    private var isConnected = false

    // Callback for incoming data
    var onServerDataReceived: ((ByteArray) -> Unit)? = null

    fun start() {
        // Thread 1: Connection & Writing (The "Sender" Loop)
        Log.e("TCP_DEBUG", "TcpClient start() called for $host:$port")
        thread(start = true, name = "TcpWrite-$port") {
            Log.e("TCP_DEBUG", "TcpClient thread started for port $port")
            try {
                socket = Socket(host, port)
                Log.d("TCP", "Connected to $port from phone IP=${socket?.localAddress}")

                socket?.tcpNoDelay = true

                out = socket!!.getOutputStream()
                input = socket!!.getInputStream()
                isConnected = true

                // Start the Reader Thread immediately after connection
                startReaderThread()

                while (isConnected) {
                    // This blocks until there is data to SEND
                    val payload = sendQueue.take()

                    out?.write(payload)
                    out?.flush()
                }

            } catch (e: Exception) {
                Log.e("TCP", "Connection Error ($port): ${e.message}")
                close()
            }
        }
    }

    // Thread 2: Reading (The "Listener" Loop)
    private fun startReaderThread() {
        thread(start = true, name = "TcpRead-$port") {
            val buffer = ByteArray(4096)
            try {
                while (isConnected && input != null) {
                    // This blocks until data ARRIVES from server
                    val bytesRead = input!!.read(buffer)

                    if (bytesRead == -1) {
                        Log.d("TCP", "Server closed connection ($port)")
                        close()
                        break
                    }

                    if (bytesRead > 0) {
                        val validData = buffer.copyOf(bytesRead)
                        onServerDataReceived?.invoke(validData)
                    }
                }
            } catch (e: Exception) {
                if (isConnected) Log.e("TCP", "Read Error ($port): ${e.message}")
            }
        }
    }

    fun send(payload: ByteArray) {
        sendQueue.offer(payload)
    }

    fun stopClient() {
        close()
    }

    private fun close() {
        isConnected = false
        try {
            socket?.close()
        } catch (e: Exception) {
        }
        sendQueue.offer(ByteArray(0))
    }
}