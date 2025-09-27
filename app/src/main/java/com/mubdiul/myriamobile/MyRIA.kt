package com.mubdiul.myriamobile

import android.util.Log
import com.chaquo.python.android.PyApplication
import com.mubdiul.myriamobile.repository.ServiceRepository

class MyRIA : PyApplication() {

    private val TAG = "MyRIA"
    // In your MyApp class
    //private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        try {
            System.loadLibrary("opencv_java4")  // or "opencv_java4120" depending on naming
            Log.d(TAG, "OpenCV loaded successfully")
        }
        catch (e: UnsatisfiedLinkError) {
            Log.e(TAG, "Failed something idk: ${e.message}")
        }
    }
    override fun onLowMemory() {
        super.onLowMemory()
    }
    override fun onTerminate() {
        super.onTerminate()
        Log.i(TAG, "onTerminate: mRIA closing")
        ServiceRepository.stopAndUnbindService(applicationContext)
    }
}