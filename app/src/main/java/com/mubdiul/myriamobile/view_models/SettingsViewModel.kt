package com.mubdiul.myriamobile.view_models

import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mubdiul.myriamobile.repository.FileHandlingRepository
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val repositoryFile: FileHandlingRepository
) : ViewModel() {

    private val _settingsSaved = MutableLiveData<Boolean?>(null)
    val settingsSaved: MutableLiveData<Boolean?> = _settingsSaved

    fun saveSettingsToFile() {
        viewModelScope.launch {
            _settingsSaved.value = repositoryFile.saveSettings();
        }
    }

}
class SettingsViewModelFactory(
    private val repositoryFile: FileHandlingRepository
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(SettingsViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return SettingsViewModel(
                repositoryFile
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}