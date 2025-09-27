package com.mubdiul.myriamobile.utility

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Environment
import android.util.Log
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import androidx.core.graphics.createBitmap
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.util.Objects

object FundusProcessingAndroid {

    private val TAG = "FundusProcessingAndroid"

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

    @SuppressLint("UseKtx")
    fun overlayMasks(
        allProcessedMasksMat: LinkedHashMap<String, Mat>,
        overlayableMask: LinkedHashMap<String, Boolean>,
        maskColorSettings: LinkedHashMap<String, Int>,
        width: Int,
        height: Int
    ): Bitmap {
        // Create transparent overlay (BGRA, 4 channels)
        val overlay = Mat.zeros(height, width, CvType.CV_8UC4)

        try {
            for ((key, mask) in allProcessedMasksMat) {

                if (overlayableMask[key] != true) continue // skip if not enabled
                if (mask.empty()) continue
                val colorInt = maskColorSettings[key] ?: continue

                // Extract RGBA from the int color
                val a = (colorInt shr 24) and 0xFF
                val r = (colorInt shr 16) and 0xFF
                val g = (colorInt shr 8) and 0xFF
                val b = colorInt and 0xFF
                // RGB → BGRA (because OpenCV uses BGR internally)
                val color = Scalar(r.toDouble(), g.toDouble(), b.toDouble(), a.toDouble())
                // Ensure mask is single-channel (binary)
                val grayMask = if (mask.channels() > 1) {
                    val temp = Mat()
                    Imgproc.cvtColor(mask, temp, Imgproc.COLOR_BGR2GRAY)
                    temp
                } else {
                    mask.clone()
                }

                // Create a 4-channel colored mask (BGRA)
                val coloredMask = Mat.zeros(mask.size(), CvType.CV_8UC4)
                val maskIndices = Mat()

                // Select pixels equal to 0 (true positives)
                Core.compare(grayMask, Scalar(0.0), maskIndices, Core.CMP_EQ)

                // Set color where mask is true
                coloredMask.setTo(color, maskIndices)

                // Add colored mask to overlay
                Core.add(overlay, coloredMask, overlay)

                // Release intermediate Mats
                grayMask.release()
                coloredMask.release()
                maskIndices.release()
            }

            // Convert overlay Mat to Bitmap
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(overlay, bitmap)
            return bitmap
        } finally {
            overlay.release()
        }
    }

    fun saveMasksToCache(
        mapOfLesionMats: LinkedHashMap<String, Mat>,
        allProcessedMasksPath : LinkedHashMap<String, String>,
        folderPath: String
    ): LinkedHashMap<String, String> {
        val savedPaths = LinkedHashMap<String, String>()

        for ((key, mat) in mapOfLesionMats) {
            if (allProcessedMasksPath.containsKey(key)) continue
            try {
                val filePath = "$folderPath/$key.png"

                // Save as grayscale PNG
                val success = Imgcodecs.imwrite(filePath, mat)
                if (success) {
                    savedPaths[key] = filePath
                } else {
                    Log.i(TAG, "Failed to save mask: $key")
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return savedPaths
    }


    //TODO() legacy. will be removed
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

    //TODO() legacy. will be removed and moved to File repo
    fun loadImageFromStorage(path: String): Bitmap? {
        try {
            val f = File(path)
            return BitmapFactory.decodeStream(FileInputStream(f))
        } catch (e: FileNotFoundException) {
            e.printStackTrace()
        }
        return null
    }
    //TODO() legacy. will be removed and moved to File repo
    fun saveImage(finalBitmap: Bitmap): String? {
        var savePath: String? = null
        val root: String? = Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_PICTURES
        ).toString()
        val myDir = File("$root/MyRIASaved")
        if (!myDir.exists()) {
            val result = myDir.mkdirs()
            //Log.i(TAG, "SaveImage: " + result)
        }
        if (myDir.list() != null) {
            val countFile = Objects.requireNonNull(myDir.list()).size
            val fname = "Image_" + (countFile + 1) + ".png"
            val file = File(myDir, fname)
            if (file.exists()) file.delete()
            var out: FileOutputStream? = null
            try {
                out = FileOutputStream(file)
                finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                try {
                    if (out != null) {
                        savePath = file.absolutePath
                        out.flush()
                        out.close()
                    }
                } catch (e: IOException) {
                    e.printStackTrace()
                }
            }
        }
        return savePath
    }

    fun bitmapToMat(bitmap : Bitmap): Mat {
        // Convert Bitmap (ARGB_8888) -> Mat (RGB)
        val tmpMat = Mat()
        Utils.bitmapToMat(bitmap, tmpMat) // tmpMat will be CV_8UC4

        val canonicalMat = Mat()
        Imgproc.cvtColor(tmpMat, canonicalMat, Imgproc.COLOR_RGBA2RGB)
        tmpMat.release()
        return canonicalMat
    }

    fun resizeBaseToWorking(srcBgr8u: Mat, target: Size2D): Mat {
        val dst = Mat()
        val fx = target.w.toDouble() / srcBgr8u.cols()
        val fy = target.h.toDouble() / srcBgr8u.rows()
        val interp = if (fx < 1.0 || fy < 1.0) Imgproc.INTER_AREA else Imgproc.INTER_LANCZOS4
        Imgproc.resize(srcBgr8u, dst,
            Size(target.w.toDouble(), target.h.toDouble()), 0.0, 0.0, interp)
        return dst
    }



    fun composeOverlayBitmap(
        baseBgr8u: Mat,
        masks8u: List<Mat>,          // CV_8UC1, 0/255
        colorsBgr255: List<Scalar>,  // e.g., Scalar(0.0,255.0,0.0) for green
        opacities: List<Float>,      // 0f..1f
        enabled: List<Boolean>       // per-mask toggle
    ): Bitmap {
        require(masks8u.size == colorsBgr255.size && masks8u.size == opacities.size && masks8u.size == enabled.size)

        // Convert base to float [0..1]
        val base32 = Mat()
        baseBgr8u.convertTo(base32, CvType.CV_32FC3, 1.0 / 255.0)

        // Start with the base as our "dest"
        val dest32 = base32.clone()

        val tmpMask32 = Mat()
        val tmpMask3 = Mat()
        val color3 = Mat(dest32.size(), CvType.CV_32FC3)
        val invMask3 = Mat()
        val term1 = Mat()
        val term2 = Mat()

        for (i in masks8u.indices) {
            if (!enabled[i]) continue
            val m = masks8u[i]
            val opacity = opacities[i].coerceIn(0f, 1f)
            if (opacity == 0f) continue

            // a(x) = opacity * (mask/255) → CV_32F single-channel [0..1]
            m.convertTo(tmpMask32, CvType.CV_32F, (1.0 / 255.0) * opacity)

            // replicate to 3 channels
            Imgproc.cvtColor(tmpMask32, tmpMask3, Imgproc.COLOR_GRAY2BGR)

            // color in [0..1]
            val (b, g, r, _) = colorsBgr255[i].`val`
            color3.setTo(Scalar(b / 255.0, g / 255.0, r / 255.0))

            // dest = dest*(1 - a) + color*a
            Core.bitwise_not(tmpMask3, invMask3)   // (1 - a)
            Core.multiply(dest32, invMask3, term1)       // dest*(1-a)
            Core.multiply(color3, tmpMask3, term2)       // color*a
            Core.add(term1, term2, dest32)               // new dest
        }

        // Convert back to 8U and to ARGB_8888 bitmap
        val dest8u = Mat()
        dest32.convertTo(dest8u, CvType.CV_8UC3, 255.0)

        // BGR->RGBA for Bitmap
        val destRgba = Mat()
        Imgproc.cvtColor(dest8u, destRgba, Imgproc.COLOR_BGR2RGBA)

        val bmp = createBitmap(destRgba.cols(), destRgba.rows())
        Utils.matToBitmap(destRgba, bmp)

        // Release temps
        listOf(base32, dest32, tmpMask32, tmpMask3, color3, invMask3, term1, term2, dest8u, destRgba).forEach { it.release() }

        return bmp
    }

    fun applyMasksOnImage(
        baseImage: Mat,
        maskMap: LinkedHashMap<String, Mat>,   // same keys as defaultMaskColorCodes
        colorMap: LinkedHashMap<String, Int>   // key → Android Color int
    ): Mat {
        // Convert base image to float for blending
        val blendedImage = Mat()
        baseImage.convertTo(blendedImage, CvType.CV_32FC3)

        for ((maskKey, mask8u) in maskMap) {
            val maskColorInt = colorMap[maskKey] ?: continue

            // Convert Android int color → OpenCV Scalar (BGR order!)
            val maskColorScalar = Scalar(
                (maskColorInt and 0xFF).toDouble(),            // Blue
                ((maskColorInt shr 8) and 0xFF).toDouble(),   // Green
                ((maskColorInt shr 16) and 0xFF).toDouble()   // Red
            )

            // Convert mask to float 0.0 or 1.0
            val maskFloat = Mat()
            mask8u.convertTo(maskFloat, CvType.CV_32FC1, 1.0 / 255.0)

            // Inverse mask (1 - mask)
            val invMaskFloat = Mat()
            Core.subtract(Mat.ones(maskFloat.size(), CvType.CV_32FC1), maskFloat, invMaskFloat)

            // Expand mask channels to 3 for RGB
            val mask3Channel = ArrayList<Mat>(3)
            val invMask3Channel = ArrayList<Mat>(3)
            for (i in 0 until 3) {
                mask3Channel.add(maskFloat)
                invMask3Channel.add(invMaskFloat)
            }

            val mask3 = Mat()
            val invMask3 = Mat()
            Core.merge(mask3Channel, mask3)
            Core.merge(invMask3Channel, invMask3)

            // Term1: base * (1 - mask)
            val baseTerm = Mat()
            Core.multiply(blendedImage, invMask3, baseTerm)

            // Term2: color * mask
            val colorMat = Mat(mask3.size(), CvType.CV_32FC3, maskColorScalar)
            val colorTerm = Mat()
            Core.multiply(colorMat, mask3, colorTerm)

            // Combine both
            Core.add(baseTerm, colorTerm, blendedImage)

            // Release temp mats
            maskFloat.release()
            invMaskFloat.release()
            mask3.release()
            invMask3.release()
            baseTerm.release()
            colorMat.release()
            colorTerm.release()
        }

        // Convert back to 8-bit image for display
        val outputImage = Mat()
        blendedImage.convertTo(outputImage, CvType.CV_8UC3)

        blendedImage.release()
        return outputImage
    }

    fun upscaleMaskToWorking(mask8u: Mat, target: Size2D): Mat {
        val dst = Mat()
        Imgproc.resize(
            mask8u, dst,
            Size(target.w.toDouble(), target.h.toDouble()),
            0.0, 0.0, Imgproc.INTER_NEAREST
        )
        return dst // CV_8UC1 with values 0 or 255
    }

    fun computeWorkingSize(origW: Int, origH: Int, maxSide: Int = 2048): Size2D {
        val longSide = maxOf(origW, origH)
        if (longSide <= maxSide) return Size2D(origW, origH)
        val scale = maxSide.toDouble() / longSide
        return Size2D((origW * scale).toInt().coerceAtLeast(1), (origH * scale).toInt().coerceAtLeast(1))
    }

    data class Size2D(val w: Int, val h: Int)
}
