package com.mubdiul.myriamobile.utility

object Constants {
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

    const val USE_GPU_TAG = "USE_GPU"

    const val CHANNEL_ID = "com.mubdiul.mria.image_processing_channel"
    const val CHANNEL_NAME = "mRIA Progress Status Notifications"
    const val CHANNEL_DESCRIPTION = "Shows notifications for ongoing tasks."
    const val NOTIFICATION_ID = 1001
}