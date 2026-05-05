package com.example.benapp.rtk

class RtkEngine {
    init {
        System.loadLibrary("rtklib_bridge")
    }

    external fun startRtkServer(geoIdPath: String): Boolean
    external fun feedRoverData(data: ByteArray)
    external fun feedBaseData(data: ByteArray)
    external fun getSolution(): DoubleArray
    external fun stopRtkServer()
    external fun test(): Double
}