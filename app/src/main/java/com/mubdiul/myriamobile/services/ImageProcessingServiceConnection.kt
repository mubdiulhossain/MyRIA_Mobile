package com.mubdiul.myriamobile.services

import android.content.ComponentName
import android.content.ServiceConnection
import android.os.IBinder
import android.util.Log

class ImageProcessingServiceConnection(
    private val callback: ServiceConnectionCallback
) : ServiceConnection {
    private val TAG = "ImageProcessingServiceConnection"
    var boundService: ImageProcessingService? = null
        private set

    var isBound: Boolean = false
        private set

    override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
        val binder = service as? ImageProcessingService.LocalBinder
        boundService = binder?.getService()
        if (boundService != null) {
            isBound = true
            callback.onServiceConnected(boundService!!)
        }
    }

    override fun onServiceDisconnected(name: ComponentName?) {
        boundService = null
        isBound = false
        Log.i(TAG, "Service disconnected")
    }
}
interface ServiceConnectionCallback {
    fun onServiceConnected(service: ImageProcessingService)
}