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
    private var hasInitialized = false

    init {
        serviceRepository.isServiceReady.observeForever { isReady ->
            if (isReady && !hasInitialized) {
                serviceRepository.mainActivityObservers()
                serviceRepository.requestTask(ProcessingTask.LoadModules)
                Log.i("MainViewModel", "Service is ready, starting module initialization.")
                hasInitialized = true
            }
        }
    }

    val processingState: LiveData<ProcessingState>
        get() = serviceRepository.processingState

    val darkMode: LiveData<Int>
        get() = serviceRepository.darkMode // Assuming repository has a darkMode LiveData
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
