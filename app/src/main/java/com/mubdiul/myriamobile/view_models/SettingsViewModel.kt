package com.mubdiul.myriamobile.view_models

import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mubdiul.myriamobile.models.ImageSettings
import com.mubdiul.myriamobile.models.UserSettings
import com.mubdiul.myriamobile.repository.FileHandlingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val repositoryFile: FileHandlingRepository
) : ViewModel() {
    private val _settingsSaved = MutableLiveData<Boolean?>(null)
    val settingsSaved: MutableLiveData<Boolean?> = _settingsSaved

    private val _executeRestart = MutableLiveData(false)
    val executeRestart: MutableLiveData<Boolean?> = _executeRestart

    val userSettings = UserSettings
    val defaultImageSettings = ImageSettings()

    private var currentSettingsHashCode: Int = 0

    fun hashCodeBeforeAnyChange() {
        currentSettingsHashCode = userSettings.currentSettingsHashCode
    }

    fun saveSettingsToFile(restartRequired: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {

            if (currentSettingsHashCode != userSettings.currentSettingsHashCode) {
                _settingsSaved.postValue(
                    repositoryFile.saveSettings(userSettings)
                )
                hashCodeBeforeAnyChange()
            }

            _executeRestart.postValue(restartRequired)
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