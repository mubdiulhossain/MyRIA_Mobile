package com.mubdiul.myriamobile.repository

import android.graphics.Bitmap
import android.graphics.Color

object ImageRepository {

    fun changeMaskColor(mask: Bitmap, previousColor: Int, newColor: Int): Bitmap {
        val width = mask.width
        val height = mask.height
        val allPixels = IntArray(width * height)
        mask.getPixels(allPixels, 0, width, 0, 0, width, height)

        for (i in allPixels.indices) {
            if (allPixels[i] == previousColor) {
                allPixels[i] = newColor
            }
        }

        return Bitmap.createBitmap(allPixels, width, height, Bitmap.Config.ARGB_8888)
    }

/*

    //Preprocessing equivalent of Res50UNet Preprocessing.
    suspend fun preprocessFundusImage(bitmap: Bitmap, height: Int, width: Int): Array<Array<Array<FloatArray>>>
    = withContext(Dispatchers.Default) {
        val resized = bitmap.scale(width, height)
        val input = Array(1) { Array(height) { Array(width) { FloatArray(3) } } }

        val mean = floatArrayOf(103.939f, 116.779f, 123.68f) // ResNet50 ImageNet means

        for (y in 0 until height) {
            for (x in 0 until width) {
                val pixel = resized[x, y]

                // Extract RGB channels
                val r = ((pixel shr 16) and 0xFF).toFloat()
                val g = ((pixel shr 8) and 0xFF).toFloat()
                val b = (pixel and 0xFF).toFloat()

                // Apply preprocessing (subtract ImageNet mean)
                input[0][y][x][0] = r - mean[0]  // R
                input[0][y][x][1] = g - mean[1]  // G
                input[0][y][x][2] = b - mean[2]  // B
            }
        }

        return@withContext input
    }

    suspend fun preprocessFundusImageFast(bitmap: Bitmap, height: Int, width: Int): ByteBuffer
    =withContext(Dispatchers.Default){
        val resized = bitmap.scale(width, height)

        val inputBuffer = ByteBuffer.allocateDirect(4 * width * height * 3) // float = 4 bytes
        inputBuffer.order(ByteOrder.nativeOrder())

        val mean = floatArrayOf(103.939f, 116.779f, 123.68f) // ResNet50

        val pixels = IntArray(width * height)
        resized.getPixels(pixels, 0, width, 0, 0, width, height)

        var pixelIndex = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                val pixel = pixels[pixelIndex++]
                val r = ((pixel shr 16) and 0xFF).toFloat() - mean[0]
                val g = ((pixel shr 8) and 0xFF).toFloat() - mean[1]
                val b = (pixel and 0xFF).toFloat() - mean[2]
                inputBuffer.putFloat(r)
                inputBuffer.putFloat(g)
                inputBuffer.putFloat(b)
            }
        }

        inputBuffer.rewind()
        return@withContext inputBuffer
    }

fun byteArrayToBitmap(encodedBytes: ByteArray): Bitmap? {
        return try {
            BitmapFactory.decodeByteArray(encodedBytes, 0, encodedBytes.size)
        } catch (e: Exception) {
            null
        }
    }

    fun getByteArrayImageFromBitmap(bitmap: Bitmap): ByteArray {
        val byteArrayImage = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, byteArrayImage)
        return byteArrayImage.toByteArray()
    }

    fun resizedBitmap(bitmap: Bitmap, resizeFactor: Double): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        return bitmap.scale((w * resizeFactor).toInt(), (h * resizeFactor).toInt(), false)
    }
*/
    fun defaultMaskColorCodes(): LinkedHashMap<String, Int> {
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

    fun defaultTextViewIdAndNames(): LinkedHashMap<String, String> {
        return linkedMapOf(
            "bloodVesselMask" to "Blood Vessel",
            "opticCircleMask" to "Optic Disc Circle",
            "opticCenterMask" to "Optic Disc Center",
            "lesion_output_0" to "Hemorrhages",
            "lesion_output_1" to "Hard Excludes",
            "lesion_output_2" to "Microaneurysms",
            "lesion_output_3" to "Segmented Optic Disc",
            "lesion_output_4" to "Soft Excludes"
        )
    }

    fun defaultImageSettings(): LinkedHashMap<String, Double> {
        return linkedMapOf(
            "identify_roi" to 1.0,
            "od_dl_assists" to 0.0,
            "image_resize" to 0.5
        )
    }
}