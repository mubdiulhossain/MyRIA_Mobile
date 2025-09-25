package com.mubdiul.myriamobile.models

import android.util.Log
import org.opencv.core.CvType
import org.opencv.core.Mat
import kotlin.collections.set

class CanonicalMasks {

    private val TAG = "CanonicalMasks"
    val allProcessedMasksMat = LinkedHashMap<String, Mat>()
    val allProcessedMasksPath= LinkedHashMap<String, String>()

    fun getMaskByKeyList(maskKeys: List<String>): LinkedHashMap<String, Mat> {
        val selectedMasks = LinkedHashMap<String, Mat>()
        for (key in maskKeys) {
            val mat = allProcessedMasksMat[key]
            if (mat != null) {
                selectedMasks[key] = mat
            }
        }
        return selectedMasks
    }

    fun addByMatMasks(mapOfLesionMats : LinkedHashMap<String, Mat>){
        for ((key, mat) in mapOfLesionMats) {

            allProcessedMasksMat[key]?.let { oldMat ->
                if (!oldMat.empty()) oldMat.release()
            }

            allProcessedMasksMat[key] = mat.clone()
            // Release the original Mat from mapOfLesionMats
            if (!mat.empty()) mat.release()
        }
    }


    fun addByteArrayMasks(byteArrayMasks: LinkedHashMap<String, ByteArray>, rows: Int, cols: Int) {
        for ((key, byteArray) in byteArrayMasks) {
            // Release previous Mat if exists
            allProcessedMasksMat[key]?.let { oldMat ->
                if (!oldMat.empty()) oldMat.release()
            }

            // Convert ByteArray to single-channel Mat
            val tempMat = Mat(rows, cols, CvType.CV_8UC1)
            tempMat.put(0, 0, byteArray)

            // Store a clone to prevent future release issues
            allProcessedMasksMat[key] = tempMat.clone()
            tempMat.release() // free temporary Mat

            Log.i(TAG, "addByteArrayMasks: ${allProcessedMasksMat.keys}")
        }
    }

    fun releaseAllMasks() {
        for ((_, mat) in allProcessedMasksMat) {
            if (!mat.empty()) {
                mat.release()
            }
        }
        allProcessedMasksMat.clear()
        allProcessedMasksPath.clear()
    }
    fun releaseMaskByList(maskList: List<String>) {
        for (key in maskList) {
            val mat = allProcessedMasksMat[key]
            if (mat != null && !mat.empty()) {
                mat.release()
                allProcessedMasksMat.remove(key)
                allProcessedMasksPath.remove(key)
            }
        }
    }
}