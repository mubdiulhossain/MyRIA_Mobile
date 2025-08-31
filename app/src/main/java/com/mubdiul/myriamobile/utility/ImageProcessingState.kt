package com.mubdiul.myriamobile.utility

import android.net.Uri


interface BaseState {
    val selected: Boolean
    val settingsVersion: Int
}

data class LoadingState(
    override val selected: Boolean,
    override val settingsVersion: Int = 0
) : BaseState

data class ModuleState(
    override val selected: Boolean,
    override val settingsVersion: Int = 0
) : BaseState

data class OverLayState(
    val currentOverlayableMaskPaths : LinkedHashMap<String, String> = linkedMapOf(),
    val maskColorVersion: Int = 0
)


data class ImageProcessingState( //vals in order
    val imageContentURI: Uri,
    val imageAppScopePath: String? = null,
    val fundusClassification: LoadingState,

    // preprocessing
    val regionOfInterest: LoadingState,
    val imageResizeState: LoadingState,

    // processing modules
    val retinalBloodVessel: ModuleState,
    val opticDisc: ModuleState,
    val diabeticRetinopathy: ModuleState,

    val allProcessedMaskPaths : LinkedHashMap<String, String> = linkedMapOf(),
    // UI overlays
    val overLayState: OverLayState
)


