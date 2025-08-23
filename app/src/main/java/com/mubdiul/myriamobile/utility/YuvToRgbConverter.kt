package com.mubdiul.myriamobile.utility


import android.graphics.Bitmap
import androidx.camera.core.ExperimentalGetImage

import androidx.camera.core.ImageProxy
import androidx.core.graphics.createBitmap

class YuvToRgbConverter{
    @ExperimentalGetImage
    fun yuvToRgb(imageProxy: ImageProxy): Bitmap {
        val image = imageProxy.image ?: throw IllegalArgumentException("ImageProxy has no image")
        val width = image.width
        val height = image.height
        val bitmap = createBitmap(width, height)

        val yPlane = image.planes[0].buffer
        val uPlane = image.planes[1].buffer
        val vPlane = image.planes[2].buffer
        val yRowStride = image.planes[0].rowStride
        val uvRowStride = image.planes[1].rowStride
        val uvPixelStride = image.planes[1].pixelStride

        val argb = IntArray(width * height)
        var outputIndex = 0

        for (j in 0 until height) {
            val yOffset = yRowStride * j
            val uvRow = uvRowStride * (j shr 1)
            for (i in 0 until width) {
                val uvOffset = uvRow + (i shr 1) * uvPixelStride

                val y = yPlane.get(yOffset + i).toInt() and 0xFF
                val u = uPlane.get(uvOffset).toInt() and 0xFF
                val v = vPlane.get(uvOffset).toInt() and 0xFF

                argb[outputIndex++] = yuvToArgb(y, u, v)
            }
        }

        bitmap.setPixels(argb, 0, width, 0, 0, width, height)
        return bitmap
    }

    private fun yuvToArgb(y: Int, u: Int, v: Int): Int {
        var r = (y + 1.370705f * (v - 128)).toInt()
        var g = (y - 0.337633f * (u - 128) - 0.698001f * (v - 128)).toInt()
        var b = (y + 1.732446f * (u - 128)).toInt()

        r = r.coerceIn(0, 255)
        g = g.coerceIn(0, 255)
        b = b.coerceIn(0, 255)

        return -0x1000000 or (r shl 16) or (g shl 8) or b
    }
}