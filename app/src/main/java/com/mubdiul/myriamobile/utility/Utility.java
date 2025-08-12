package com.mubdiul.myriamobile.utility;

import android.content.Context;
import android.content.ContextWrapper;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Environment;
import android.provider.OpenableColumns;
import android.util.Log;

import androidx.annotation.NonNull;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public class Utility {

    private final String TAG = "Utility";
    public String getFileName(String result)
    {
        int cut = result.lastIndexOf('/');
        if (cut != -1) {
            result = result.substring(cut + 1);
        }
        return result;
    }

    public Bitmap changeMaskColor(@NonNull Bitmap mask, Integer previousColor, Integer newColor)
    {
        //TODO: make color code for every class of mask
        int width = mask.getWidth();
        int height = mask.getHeight();

        int [] allPixels = new int [ height*width];

        mask.getPixels(allPixels, 0, width, 0, 0, width, height);

        for(int i =0; i<allPixels.length;i++)
        {
            if( allPixels[i] == previousColor)

                allPixels[i] = newColor;
        }

        return Bitmap.createBitmap(allPixels, width, height, Bitmap.Config.ARGB_8888);
    }

    public Bitmap byteArrayToBitMap(byte[] encodedBytes){
        try
        {
            //byte [] encodeByte = Base64.decode(encodedString,Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(encodedBytes, 0, encodedBytes.length);
        }
        catch(Exception e)
        {
            e.getMessage();
            return null;
        }
    }

    public byte[] getByteArrayImageFromBitmap(@NonNull Bitmap bitmap)
    {
        ByteArrayOutputStream byteArrayImage = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, byteArrayImage);

        //return android.util.Base64.encodeToString(byteArrayImage.toByteArray(), Base64.DEFAULT);
        return byteArrayImage.toByteArray();
    }

    public Bitmap resizedBitmap(@NonNull Bitmap bitmap, double resizeFactor)
    {
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        return Bitmap.createScaledBitmap(bitmap, (int)(w*resizeFactor), (int)(h*resizeFactor), false);
    }
    public String saveToInternalStorage(Bitmap bitmapImage, String imageID, Context context)
    {
        String savePath = null;
        ContextWrapper cw = new ContextWrapper(context);
        // path to /data/data/yourapp/app_data/imageDir
        File directory = cw.getDir("mask", Context.MODE_PRIVATE);
        // Create imageDir
        File mypath = new File(directory,imageID+".png");

        Log.i(TAG, "saveToInternalStorage: "+mypath.getAbsolutePath());

        FileOutputStream fos = null;
        try
        {
            fos = new FileOutputStream(mypath);
            // Use the compress method on the BitMap object to write image to the OutputStream
            bitmapImage.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        finally
        {
            try
            {
                if (fos != null)
                {
                    savePath = mypath.getAbsolutePath();
                    fos.flush();
                    fos.close();
                }
            }
            catch (IOException e)
            {
                e.printStackTrace();
            }
        }

        return savePath;
    }

    public boolean saveMaskColor(@NonNull LinkedHashMap<String, Integer> colorCodes, Context context)
    {
        ContextWrapper cw = new ContextWrapper(context);
        File directory = cw.getDir("maskColorPref", Context.MODE_PRIVATE);
        File mypath = new File(directory,"maskColorConfig.conf");

        BufferedWriter bw;
        try {
            bw = new BufferedWriter(new FileWriter(mypath, false));

            for (Map.Entry<String, Integer> colors : colorCodes.entrySet())
            {
                bw.write(colors.getKey()+":"+colors.getValue());
                bw.newLine();
            }

            bw.flush();
            bw.close();
        } catch (IOException e) {
            e.printStackTrace();
            return false;
        }
        return true;
    }
    public boolean saveImageSettings(@NonNull LinkedHashMap<String, Double> imageSettings, Context context)
    {
        ContextWrapper cw = new ContextWrapper(context);
        File directory = cw.getDir("imageSettingPref", Context.MODE_PRIVATE);
        File mypath = new File(directory,"imageSettingPref.conf");

        BufferedWriter bw;
        try {
            bw = new BufferedWriter(new FileWriter(mypath, false));

            for (Map.Entry<String, Double> settings : imageSettings.entrySet())
            {
                bw.write(settings.getKey()+":"+settings.getValue());
                bw.newLine();
            }

            bw.flush();
            bw.close();
        } catch (IOException e) {
            e.printStackTrace();
            return false;
        }
        return true;
    }
    public LinkedHashMap<String, Double> getImageSettings(Context context)
    {
        ContextWrapper cw = new ContextWrapper(context);
        File directory = cw.getDir("imageSettingPref", Context.MODE_PRIVATE);
        File mypath = new File(directory,"imageSettingPref.conf");

        LinkedHashMap<String, Double> imageSettings = null;

        BufferedReader br;
        try {
            br = new BufferedReader(new FileReader(mypath));

            imageSettings = new LinkedHashMap<>();

            String inputLine;

            try{
                while((inputLine = br.readLine()) !=null){
                    String[] keysAndValues = inputLine.split(":"); //split each line by : delimiter
                    imageSettings.put(keysAndValues[0], Double.valueOf(keysAndValues[1]));
                }

                br.close();
            }catch (IOException e){
                e.printStackTrace();
            }

        } catch (IOException e) {
            //e.printStackTrace();
            Log.i(TAG, "Failed to fetch image Settings");
        }
        return imageSettings;
    }
    public LinkedHashMap<String, Integer> getMaskColor(Context context)
    {
        ContextWrapper cw = new ContextWrapper(context);
        File directory = cw.getDir("maskColorPref", Context.MODE_PRIVATE);
        File mypath = new File(directory,"maskColorConfig.conf");

        LinkedHashMap<String, Integer> colorCodes = null;

        BufferedReader br;
        try {
            br = new BufferedReader(new FileReader(mypath));

            colorCodes = new LinkedHashMap<>();

            String inputLine;

            try{
                while((inputLine = br.readLine()) !=null){
                    String[] keysAndValues = inputLine.split(":"); //split each line by : delimiter
                    colorCodes.put(keysAndValues[0], Integer.valueOf(keysAndValues[1]));
                }

                br.close();
            }catch (IOException e){
                e.printStackTrace();
            }

        } catch (IOException e) {
            //e.printStackTrace();
            Log.i(TAG, "getMaskColor: default mask not saved, try saving default mask config");
        }
        return colorCodes;
    }

    public Bitmap loadImageFromStorage(String path)
    {
        try
        {
            File f=new File(path);
            return BitmapFactory.decodeStream(new FileInputStream(f));
        }
        catch (FileNotFoundException e)
        {
            e.printStackTrace();
        }
        return null;
    }
    public void deleteSavedImage(LinkedHashMap<String, String> imagesToBeDeleted)
    {
        for (Map.Entry<String, String> eachImage : imagesToBeDeleted.entrySet())
        {
            File f = new File(eachImage.getValue());
            boolean result = f.delete();
            if (result)
            {
                Log.i(TAG, "Deleted: "+eachImage.getValue());
            }
            else
            {
                Log.i(TAG, "Unsuccessful delete: "+eachImage.getValue());
            }

        }
    }
    public LinkedHashMap<String, Integer> defaultMaskColorCodes()
    {
        LinkedHashMap <String, Integer> colorValues = new LinkedHashMap<>();

        colorValues.put("bloodVesselMask", Color.rgb(97, 66, 16));
        colorValues.put("opticCircleMask", Color.rgb(148, 16, 139));
        colorValues.put("opticCenterMask", Color.rgb(77, 12, 138));
        colorValues.put("lesion_output_0", Color.RED);
        colorValues.put("lesion_output_1", Color.GREEN);
        colorValues.put("lesion_output_2", Color.BLUE);
        colorValues.put("lesion_output_3", Color.YELLOW);
        colorValues.put("lesion_output_4", Color.CYAN);

        return colorValues;
    }

    public LinkedHashMap<String, String> defaultTextViewIdAndNames()
    {
        LinkedHashMap <String, String> textViewIdAndNames = new LinkedHashMap<>();

        textViewIdAndNames.put("bloodVesselMask", "Blood Vessel");
        textViewIdAndNames.put("opticCircleMask", "Optic Disc Circle");
        textViewIdAndNames.put("opticCenterMask", "Optic Disc Center");
        textViewIdAndNames.put("lesion_output_0", "Hemorrhages");
        textViewIdAndNames.put("lesion_output_1", "Hard Excludes");
        textViewIdAndNames.put("lesion_output_2", "Microaneurysms");
        textViewIdAndNames.put("lesion_output_3", "Segmented Optic Disc");
        textViewIdAndNames.put("lesion_output_4", "Soft Excludes");

        return textViewIdAndNames;
    }
    public LinkedHashMap<String, Double> defaultImageSettings()
    {
        LinkedHashMap <String, Double> defaultImageSettings = new LinkedHashMap<>();

        defaultImageSettings.put("identify_roi", 1.0);
        defaultImageSettings.put("od_dl_assists", 0.0);
        defaultImageSettings.put("image_resize", 0.5);

        return defaultImageSettings;
    }
    public String SaveImage(Bitmap finalBitmap)
    {
        String savePath = null;
        String root = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_PICTURES).toString();
        File myDir = new File(root + "/MyRIASaved");
        if (!myDir.exists())
        {
            boolean result = myDir.mkdirs();
            Log.i(TAG, "SaveImage: "+result);
        }
        if (myDir.list() !=null)
        {
            int countFile = Objects.requireNonNull(myDir.list()).length;
            String fname = "Image_"+ (countFile+1) +".png";
            File file = new File (myDir, fname);
            if (file.exists ()) file.delete ();
            FileOutputStream out = null;
            try
            {
                out = new FileOutputStream(file);
                finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            catch (Exception e)
            {
                e.printStackTrace();
            }
            finally
            {
                try
                {
                    if (out != null)
                    {
                        savePath = file.getAbsolutePath();
                        out.flush();
                        out.close();
                    }
                }
                catch (IOException e)
                {
                    e.printStackTrace();
                }
            }
        }
        return savePath;
    }
    public String copyFileToInternalStorage(Context mContext, Uri uri, String newDirName)
    {
        Cursor returnCursor = mContext.getContentResolver().query(uri, new String[]{
                OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE
        }, null, null, null);


        int nameIndex = returnCursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
        int sizeIndex = returnCursor.getColumnIndex(OpenableColumns.SIZE);
        returnCursor.moveToFirst();
        String name = (returnCursor.getString(nameIndex));
        String size = (Long.toString(returnCursor.getLong(sizeIndex)));

        File output;
        if (!newDirName.equals("")) {
            File dir = new File(mContext.getFilesDir() + "/" + newDirName);
            if (!dir.exists()) {
                dir.mkdir();
            }
            output = new File(mContext.getFilesDir() + "/" + newDirName + "/" + name);
        } else {
            output = new File(mContext.getFilesDir() + "/" + name);
        }
        try {
            InputStream inputStream = mContext.getContentResolver().openInputStream(uri);
            FileOutputStream outputStream = new FileOutputStream(output);
            int read = 0;
            int bufferSize = 1024;
            final byte[] buffers = new byte[bufferSize];
            while ((read = inputStream.read(buffers)) != -1) {
                outputStream.write(buffers, 0, read);
            }

            inputStream.close();
            outputStream.close();

        } catch (Exception e) {

            Log.e("Exception", e.getMessage());
        }

        return output.getPath();
    }
}
