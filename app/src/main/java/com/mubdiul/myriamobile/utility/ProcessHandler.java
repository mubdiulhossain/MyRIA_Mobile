package com.mubdiul.myriamobile.utility;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;

import com.chaquo.python.PyObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

public class ProcessHandler {

    private final LinkedHashMap<String, Bitmap> processedOutputs;
    private final LinkedHashMap<String, String> imageIDAndSavePath;
    private final LinkedHashMap<String, String> imagesSavedToBeDeletedFromStorage;
    PyObject pyMain;

    private final Utility utility;
    private final boolean od_dl_assist;
    Context context;

    public ProcessHandler(PyObject pyMain, LinkedHashMap<String, String> imagesSavedToBeDeletedFromStorage, boolean od_dl_assist, Context context)
    {
        this.processedOutputs = new LinkedHashMap<>();
        this.imageIDAndSavePath = new LinkedHashMap<>();

        this.pyMain = pyMain;
        this.imagesSavedToBeDeletedFromStorage = imagesSavedToBeDeletedFromStorage;

        this.utility = new Utility();
        this.context = context;
        this.od_dl_assist = od_dl_assist;
    }
    public LinkedHashMap<String, Bitmap> getProcessedOutputs()
    {
        return this.processedOutputs;
    }
    public LinkedHashMap<String, String> imageIDAndSavePath()
    {
        return this.imageIDAndSavePath;
    }
    public void performTask(String pythonMethodName, String imageKey)
    {
        if (imagesSavedToBeDeletedFromStorage.containsKey(imageKey))
        {
            ArrayList<String> featureNames = new ArrayList<>();

            switch (imageKey) {
                case "bloodVesselMask":
                    featureNames.add("bloodVesselMask");
                    break;
                case "opticCircleMask":
                    featureNames.add("opticCircleMask");
                    featureNames.add("opticCenterMask");
                    break;
                case "lesion_output_0":
                    for (int i = 0; i <= 4; i++) {
                        featureNames.add("lesion_output_" + i);
                    }
                    break;
            }
            loadCached(featureNames);
        }
        else
        {
            callPython(pythonMethodName);
        }
    }
    private void callPython(String pythonMethodName)
    {
        Map<PyObject, PyObject> returnedLesionPackage;
        if (od_dl_assist && pythonMethodName.equals("apply_OD_Loc"))
        {
            returnedLesionPackage = pyMain.callAttr(pythonMethodName, true).asMap();
        }
        else
        {
            returnedLesionPackage = pyMain.callAttr(pythonMethodName).asMap();
        }

        for (Map.Entry<PyObject, PyObject> pair : returnedLesionPackage.entrySet())
        {
            Bitmap transparentMask = utility.changeMaskColor(utility.byteArrayToBitMap(pair.getValue().toJava(byte[].class)), Color.WHITE, Color.TRANSPARENT);
            String keyID = pair.getKey().toString();

            String imageSavePath = utility.saveToInternalStorage(transparentMask,
                    keyID,
                    context);

            this.imageIDAndSavePath.put(keyID, imageSavePath);
            this.processedOutputs.put(keyID, transparentMask);
            this.imagesSavedToBeDeletedFromStorage.put(keyID, imageSavePath);
        }
    }

    private void loadCached(ArrayList<String> featureNames)
    {
        for (String name : featureNames)
        {
            Bitmap cached_lesion = utility.changeMaskColor(utility.loadImageFromStorage(imagesSavedToBeDeletedFromStorage.get(name)), Color.WHITE, Color.TRANSPARENT);
            this.imageIDAndSavePath.put(name, imagesSavedToBeDeletedFromStorage.get(name));
            this.processedOutputs.put(name, cached_lesion);
        }
    }
}
