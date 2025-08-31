package com.mubdiul.myriamobile.models

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/**
 * CanonicalImage
 *
 * A single-source-of-truth class for managing one canonical OpenCV Mat.
 * - Maintains a single Mat instance (canonicalMat) as the master image.
 * - Provides conversion methods to Bitmap (for UI) and ByteBuffer (for ML models).
 * - Supports ROI cropping, resizing, and cache I/O (save/load).
 * - Ensures memory efficiency by avoiding duplicate long-lived image copies.
 * - Mats needs to be in RGB format
 */
class CanonicalImage(
    private var canonicalMat: Mat,
    val fileName : String
) {

    fun getMat(): Mat {
        return canonicalMat
    }
    /**
     * Converts the canonical Mat into a Bitmap for display in Android UI.
     *
     * @return Bitmap representation of the canonical Mat.
     */
    fun toBitmap(): Bitmap {
        val bitmap = createBitmap(canonicalMat.cols(), canonicalMat.rows())
        Utils.matToBitmap(canonicalMat, bitmap)
        return bitmap
    }

    /**
     * Converts the canonical Mat into a ByteBuffer for ML model inference.
     * - Resizes the Mat to the target width & height before conversion.
     * - Normalizes pixel values to [0,1] range as Float.
     *
     * @param width  Desired width for the model input.
     * @param height Desired height for the model input.
     * @return Direct ByteBuffer containing normalized pixel data in RGB order.
     */
    fun toByteBufferFloat(width: Int, height: Int): ByteBuffer {
        val resized = Mat()
        Imgproc.resize(canonicalMat, resized, Size(width.toDouble(), height.toDouble()))
        val bitmap = createBitmap(width, height)
        Utils.matToBitmap(resized, bitmap)
        resized.release()

        val buffer = ByteBuffer.allocateDirect(width * height * 3 * 4) // 3 channels * float32
        buffer.order(ByteOrder.nativeOrder())

        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        for (pixel in pixels) {
            buffer.putFloat(((pixel shr 16) and 0xFF) / 255f) // R
            buffer.putFloat(((pixel shr 8) and 0xFF) / 255f)  // G
            buffer.putFloat((pixel and 0xFF) / 255f)          // B
        }

        buffer.rewind()
        return buffer
    }

    /**
     * Converts the canonical Mat into a ByteBuffer for ML model inference.
     * - Resizes the Mat to the target width & height before conversion.
     * - Normalizes pixel values to [0,1] range as Float.
     *
     * @param width  Desired width for the model input.
     * @param height Desired height for the model input.
     * @return Direct ByteBuffer containing normalized pixel data in RGB order.
     */
    fun toByteBufferUInt8(width: Int, height: Int): ByteBuffer {

        val resizedMat = Mat()
        Imgproc.resize(canonicalMat, resizedMat, Size(width.toDouble(), height.toDouble()))

        val pixelBytes = ByteArray(resizedMat.total().toInt() * resizedMat.elemSize().toInt())
        resizedMat.get(0, 0, pixelBytes)
        val inputBuffer = ByteBuffer.allocateDirect(pixelBytes.size)
        inputBuffer.put(pixelBytes)
        inputBuffer.rewind()

        resizedMat.release()
        return inputBuffer
    }

    /**
     * Saves the canonical Mat to the given file path (cache).
     *
     * @param path Absolute path to save the image (e.g., cacheDir + "/filename.png").
     */
    fun saveToCache(path: String): Boolean {
        val bgr = Mat()
        Imgproc.cvtColor(canonicalMat, bgr, Imgproc.COLOR_RGB2BGR)
        val result = Imgcodecs.imwrite(path, bgr)
        bgr.release()
        return result
    }

    /**
     * Loads a Mat from the given file path and wraps it inside a CanonicalImage.
     *
     * @param path Absolute path to load the image from.
     * @return CanonicalImage containing the loaded Mat.
     */
    companion object {
        fun loadFromCache(path: String, fileName: String): CanonicalImage {
            val mat = Imgcodecs.imread(path, Imgcodecs.IMREAD_COLOR) // CV_8UC3, BGR
            val rgbMat = Mat()
            Imgproc.cvtColor(mat, rgbMat, Imgproc.COLOR_BGR2RGB)
            rgbMat.release()
            return CanonicalImage(rgbMat, fileName)
        }
    }

    /**
     * Crops the canonical Mat using the given ROI rectangle.
     *
     * @param roi OpenCV Rect specifying the crop region.
     */
    fun applyROI(roi: Rect) {
        canonicalMat = Mat(canonicalMat, roi).clone()
    }

    /**
     * Resizes the canonical Mat if:
     * - The resize factor < 1.0 (downscaling), OR
     * - The largest dimension (width or height) exceeds maxSize.
     *
     * The aspect ratio of the image is preserved.
     *
     * @param maxSize     Maximum allowed size for the largest dimension (width or height).
     * @param resizeFactor Optional additional resize factor (<1.0 means shrink further).
     */

    fun resizeCanonicalMat(maxSize: Int, resizeFactor: Double = 1.0) {
        val width = canonicalMat.width()
        val height = canonicalMat.height()

        // Determine scaling factor to keep aspect ratio
        val scale = resizeFactor * (maxSize.toDouble() / max(width, height))

        // Only resize if scale < 1 (smaller than original)
        if (scale < 1.0) {
            val newWidth = (width * scale).toInt()
            val newHeight = (height * scale).toInt()

            val resized = Mat()
            Imgproc.resize(
                canonicalMat,
                resized,
                Size(newWidth.toDouble(),
                    newHeight.toDouble())
            )
            canonicalMat.release()
            canonicalMat = resized
        }
    }

    /**
     * Identifies a region of interest (ROI) in the canonical Mat and crops to it.
     * - Uses LAB L-channel thresholding with Otsu to generate a mask.
     * - Applies morphological operations based on thresholdOffset.
     * - Finds the largest contour and crops the canonicalMat to its bounding box.
     *
     * @param thresholdOffset Optional factor to tweak the mask:
     *                        >1.0 → erode, <1.0 → dilate, 1.0 → no change.
     */
    fun identifyAndCropROI(thresholdOffset: Double = 1.0) {
        require(!canonicalMat.empty()) { "Canonical Mat is empty" }

        // Convert to LAB
        val lab = Mat()
        Imgproc.cvtColor(canonicalMat, lab, Imgproc.COLOR_RGB2Lab) // canonicalMat is RGB

        // Extract L channel
        val channels = ArrayList<Mat>(3)
        Core.split(lab, channels)
        val lChannel = channels[0]

        // Threshold using Otsu
        val th = Mat()
        Imgproc.threshold(lChannel, th, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)

        // Apply offset
        if (thresholdOffset > 1.0) {
            val k = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(3.0, 3.0))
            Imgproc.erode(th, th, k)
        } else if (thresholdOffset < 1.0) {
            val k = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(3.0, 3.0))
            Imgproc.dilate(th, th, k)
        }

        // Clean mask
        val cleaned = Mat()
        Imgproc.morphologyEx(th, cleaned, Imgproc.MORPH_OPEN, Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0)))

        // Find contours
        val contours = ArrayList<MatOfPoint>()
        Imgproc.findContours(cleaned, contours, Mat(), Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)

        if (contours.isNotEmpty()) {
            val largest = contours.maxBy { Imgproc.contourArea(it) }
            val rect = Imgproc.boundingRect(largest)
            canonicalMat = Mat(canonicalMat, rect).clone() // crop in place
        }

        // Release intermediate Mats
        lab.release()
        lChannel.release()
        th.release()
        cleaned.release()
        channels.forEach { it.release() }
    }

    /**
     * Releases the canonical Mat to free native memory.
     * IMPORTANT: Call this when the CanonicalImage is no longer needed.
     */
    fun release() {
        canonicalMat.release()
    }
}
