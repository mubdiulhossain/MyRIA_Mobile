package com.mubdiul.myriamobile.view_models

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.mubdiul.myriamobile.repository.ServiceRepository
import com.mubdiul.myriamobile.utility.ProcessingState
import com.mubdiul.myriamobile.utility.ProcessingTask

class MainViewModel(private val serviceRepository: ServiceRepository) : ViewModel() {

    private val TAG = "MainViewModel"
    val isServiceReady: LiveData<Boolean> = ServiceRepository.isServiceReady
    val processingState: LiveData<ProcessingState?>
        get() = serviceRepository.processingState

    val darkMode: LiveData<Int>
        get() = serviceRepository.darkMode

    fun loadModules() {
        try {
            if (isServiceReady.value == true) {
                serviceRepository.requestTask(ProcessingTask.LoadModules)
                Log.i(TAG, "Service is ready, starting module initialization.")
            }
        }
        catch (e: Exception) {
            Log.e(TAG, "loadModules: ", e)
        }
    }
}

class MainViewModelFactory(private val repository: ServiceRepository) : ViewModelProvider.Factory {

    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return MainViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
