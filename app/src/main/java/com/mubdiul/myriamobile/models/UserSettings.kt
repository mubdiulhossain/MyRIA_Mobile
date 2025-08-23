package com.mubdiul.myriamobile.models

import android.graphics.Color

object UserSettings {
    var imageSettings : ImageSettings = ImageSettings()
    var maskColorSettings : LinkedHashMap<String, Int> = defaultMaskColorCodes()

    const val IMAGE_PROCESSING = "IMAGE_PROCESSING_FRAGMENT"
    const val CAMERA_FRAGMENT = "CAMERA_FRAGMENT"


    private fun defaultMaskColorCodes(): LinkedHashMap<String, Int> {
        return linkedMapOf(
            "bloodVesselMask" to Color.rgb(97, 66, 16),
            "opticCircleMask" to Color.rgb(148, 16, 139),
            "opticCenterMask" to Color.rgb(77, 12, 138),
            "lesion_output_0" to Color.RED,
            "lesion_output_1" to Color.GREEN,
            "lesion_output_2" to Color.BLUE,
            "lesion_output_3" to Color.YELLOW,
            "lesion_output_4" to Color.CYAN
        )
    }
}

data class ImageSettings (
    var forceFundusClassification : Boolean = true,
    var odDlAssists : Boolean = true,
    var resizeImage : Double = 1.0 // no resize
)