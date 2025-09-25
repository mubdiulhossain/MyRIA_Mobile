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
    val overlayableMask : LinkedHashMap<String, Boolean> = linkedMapOf(
        "bloodVesselMask" to true,
        "opticCircleMask" to true,
        "opticCenterMask" to true,
        "lesion_output_0" to true,
        "lesion_output_1" to true,
        "lesion_output_2" to true,
        "lesion_output_3" to true,
        "lesion_output_4" to true
    ),

    val maskColorVersion: Int = 0
)

data class ImageProcessingState( //vals in order
    val imageContentURI: Uri,
    val fundusClassification: LoadingState,

    // preprocessing
    val regionOfInterest: LoadingState,
    val imageResizeState: LoadingState,

    // processing modules
    val retinalBloodVessel: ModuleState,
    val opticDisc: ModuleState,
    val diabeticRetinopathy: ModuleState,
    // UI overlays
    val overLayState: OverLayState,

    val uiStatesCountsDefaults: UIStateCountDefaults = UIStateCountDefaults()

) {
    fun calculateTotalSteps(willLoadImage : Boolean): Int {
        var totalSteps = 0

        if (willLoadImage) {
            totalSteps += uiStatesCountsDefaults.loadImage
        }

        if (fundusClassification.selected) {
            totalSteps += uiStatesCountsDefaults.fundusClassification
        }

        if (regionOfInterest.selected && fundusClassification.selected) {
            totalSteps += uiStatesCountsDefaults.regionOfInterest
        }

        if (imageResizeState.selected) {
            totalSteps += uiStatesCountsDefaults.imageResizeState
        }

        if (willLoadImage) {
            totalSteps += uiStatesCountsDefaults.cacheAndLoad
        }

        if (retinalBloodVessel.selected) {
            totalSteps += uiStatesCountsDefaults.retinalBloodVessel
        }
        if (opticDisc.selected) {
            totalSteps += uiStatesCountsDefaults.opticDisc
        }
        if (diabeticRetinopathy.selected) {
            totalSteps += uiStatesCountsDefaults.diabeticRetinopathy
        }
        if (retinalBloodVessel.selected || opticDisc.selected || diabeticRetinopathy.selected) {
            totalSteps += uiStatesCountsDefaults.overLay
        }

        return totalSteps
    }
}
data class UIStateCountDefaults(
    val loadImage: Int = 2,
    val fundusClassification: Int = 2,
    val regionOfInterest: Int = 2,
    val imageResizeState: Int = 2,
    val cacheAndLoad: Int = 2,
    val retinalBloodVessel: Int = 2,
    val opticDisc: Int = 2,
    val diabeticRetinopathy: Int = 3,
    val overLay: Int = 2
)


