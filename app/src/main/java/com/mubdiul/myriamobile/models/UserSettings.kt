package com.mubdiul.myriamobile.models

import android.graphics.Color
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

object UserSettings {

    private val TAG = "UserSettings"
    var imageSettings: ImageSettings = ImageSettings()
    var maskColorSettings: LinkedHashMap<String, Int> = defaultMaskColorCodes()
    var uiSettings: UISettings = UISettings()

    val currentSettingsHashCode: Int
        get() = arrayOf(imageSettings, maskColorSettings, uiSettings).contentHashCode()


    val defaultIDsAndText: LinkedHashMap<String, String> = defaultIDsAndTextCodes()
    const val IMAGE_PROCESSING = "IMAGE_PROCESSING_FRAGMENT"
    const val CAMERA_FRAGMENT = "CAMERA_FRAGMENT"
    const val SETTINGS_FRAGMENT = "SETTINGS_FRAGMENT"
    const val ORIGINAL_IMAGE_FILE_NAME = "original_fundus.png"
    const val OVERLAY_IMAGE_FILE_NAME = "overlay_mask.png"

    const val MAX_ORIGINAL_IMAGE_SIZE = 4048
    const val FUNDUS_CLASSIFIER_IMAGE_SIZE = 256
    const val OD_IMAGE_SIZE = "PLACEHOLDER_INT"
    const val RBV_IMAGE_SIZE = "PLACEHOLDER_INT"
    const val LESION_IMAGE_SIZE = 640

    // we don't want to change imageDirs. but the paths are generated first. so no choice but to
    // use var
    var imageDirs: ImageDirectories? = null

    private val gson = Gson()

    init {
        Log.i(TAG, "UserSettings instance created: hashCode: ${hashCode()}")
    }

    fun resetMasksColorSettings() {
        this.maskColorSettings = defaultMaskColorCodes()
    }
    fun resetImageSettings() {
        this.imageSettings = ImageSettings()
    }

    fun initImageDirs(
        mRIACapturedPath: String,
        originalImagePath: String,
        rbvMaskFolderPath: String,
        odMaskFolderPath: String,
        lesionMaskFolderPath: String,
        overlayMaskSavePath: String,
        settingsPath: String
    ) {
        if (imageDirs == null) { // Prevent re-assignment
            imageDirs = ImageDirectories(
                mRIACapturedPath,
                originalImagePath,
                rbvMaskFolderPath,
                odMaskFolderPath,
                lesionMaskFolderPath,
                overlayMaskSavePath,
                settingsPath
            )
        } else {
            Log.w(TAG, "imageDirs already initialized, cant be re-assigned")
        }
    }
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
    private fun defaultIDsAndTextCodes(): LinkedHashMap<String, String> {
        return linkedMapOf(
            "bloodVesselMask" to "Blood Vessel",
            "opticCircleMask" to "Optic Disc Circle",
            "opticCenterMask" to "Optic Disc Center",
            "lesion_output_0" to "Hemorrhages",
            "lesion_output_1" to "Hard Exudates",
            "lesion_output_2" to "Microaneurysms",
            "lesion_output_3" to "Segmented Optic Disc",
            "lesion_output_4" to "Soft Exudates"
        )
    }

    /** Serialize current settings to JSON string */
    fun toJson(): String {
        return gson.toJson(
            mapOf(
                "imageSettings" to imageSettings,
                "maskColorSettings" to maskColorSettings,
                "uiSettings" to uiSettings,
            )
        )
    }

    /** Restore settings from JSON string */
    fun fromJson(json: String) {
        val type = object : TypeToken<Map<String, Any>>() {}.type
        val map: Map<String, Any> = gson.fromJson(json, type)

        // Parse ImageSettings
        val imageJson = gson.toJson(map["imageSettings"])
        imageSettings = gson.fromJson(imageJson, ImageSettings::class.java)

        // Parse Mask Colors
        val maskJson = gson.toJson(map["maskColorSettings"])
        val typeMask = object : TypeToken<LinkedHashMap<String, Int>>() {}.type
        maskColorSettings = gson.fromJson(maskJson, typeMask)

        val uiJson = gson.toJson(map["uiSettings"])
        uiSettings = gson.fromJson(uiJson, UISettings::class.java)

    }
}

data class ImageSettings(
    var odDlAssists: Boolean = true,
    var resizeFactor: Double = 1.0, // no resize, scale 0.0-1.0
    var doFundusClassification: Boolean = true,
    var identifyROI: Boolean = true,
    var autoCaptureFundusImage: Boolean = false
) {
    init {
        if (!doFundusClassification) autoCaptureFundusImage = false
        if (!doFundusClassification) identifyROI = false
    }

    fun setDoFundusClassificationSafe(value: Boolean) {
        doFundusClassification = value
        if (!value) autoCaptureFundusImage = false
        if (!value) identifyROI = false
    }
    fun setIdentifyROISafe(value: Boolean) {
        identifyROI = if (doFundusClassification) {
            value
        }
        else {
            false
        }
    }

    fun setAutoCaptureFundusImageSafe(value: Boolean) {
        if (doFundusClassification) autoCaptureFundusImage = value
    }
}

data class UISettings(
    var darkModeConfig: Int             = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, //android's default settings for dark mode (follow system)
    var autoHideErrorList: Boolean      = false,
    var autoHideCompleteStatus: Boolean = true,
    var vibration: Boolean = true
)


data class ModelSettings(
    var useGPU: Boolean = false,
)

data class ImageDirectories(
    val mRIACapturedPath: String,
    val originalImagePath: String,
    val rbvMaskFolderPath: String,
    val odMaskFolderPath: String,
    val lesionMaskFolderPath: String,
    val overlayMaskSavePath: String,
    val settingsPath : String
)