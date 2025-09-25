package com.mubdiul.myriamobile.utility

import android.net.Uri

sealed class ProcessingTask {
    object LoadModules : ProcessingTask()
    data class LoadImage(val uri: Uri) : ProcessingTask()
    data class RunProcess(val isRBVChecked: Boolean, val isODChecked: Boolean, val isDRChecked: Boolean) : ProcessingTask()
    object StopService : ProcessingTask()
}