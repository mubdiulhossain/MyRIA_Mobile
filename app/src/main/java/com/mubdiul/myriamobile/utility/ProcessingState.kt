package com.mubdiul.myriamobile.utility

sealed class ProcessingState {
    data class CurrentProgress(
        val title: String,
        val message: String,
        val percentage: Float,
        val hideEnabled: Boolean
    ) : ProcessingState()
    data class Issues(
        val failedModules: List<String>
    ) : ProcessingState()
    data class CompletedProgress(
        val title: String
    ) : ProcessingState()
}