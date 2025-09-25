package com.mubdiul.myriamobile

import android.util.Log
import com.mubdiul.myriamobile.repository.FundusClassificationRepository
import com.mubdiul.myriamobile.repository.PythonRepository
import com.mubdiul.myriamobile.repository.Res50UNetRepository
import com.mubdiul.myriamobile.repository.ServiceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MyRIA : com.chaquo.python.android.PyApplication() {

    private val TAG = "MyRIA"
    // In your MyApp class
    //private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        try {
            System.loadLibrary("opencv_java4")  // or "opencv_java4120" depending on naming
            Log.d(TAG, "OpenCV loaded successfully")
            ServiceRepository.bindService(applicationContext)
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
        ServiceRepository.unbindService(applicationContext)
    }
}