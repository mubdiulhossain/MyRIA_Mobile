package com.mubdiul.myriamobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import com.bumptech.glide.Glide;
import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import com.mubdiul.myriamobile.utility.ProcessHandler;
import com.mubdiul.myriamobile.utility.ScalableImageView;
import com.mubdiul.myriamobile.utility.Utility;

import org.beyka.tiffbitmapfactory.TiffBitmapFactory;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class DashActivity extends AppCompatActivity {

    final private String TAG = "DashActivity";

    //private Bitmap currentBitmapImage;
    private TextView fileNameText;
    private TextView processCompleteStatus;
    private Button processImageButton;
    private CheckBox checkboxSeg;
    private CheckBox checkboxOD;
    private CheckBox checkboxLesion;
    private ImageView imageView;
    private ImageButton cameraButton;
    private Button chooseImageButton;
    private LinearLayout processImageLinearLayout;
    private LinearLayout processImageInformationLinearLayout;
    private RelativeLayout showProcessedImagesLayout;
    private Utility utility;
    private LinkedHashMap<String, String> imagesSavedToBeDeletedFromStorage;
    private String originalImageSavePath;
    private Long viewImageLastClickTime;

    private boolean roi_identify;
    private boolean od_dl_assists;
    private double resize_value;
    private PyObject pyMain;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_dash);

        initAndroidPythonHandler();

        fileNameText = findViewById(R.id.fileNameText);
        processCompleteStatus = findViewById(R.id.processCompleteStatus);
        processImageButton = findViewById(R.id.processImageButton);
        checkboxSeg = findViewById(R.id.checkboxSeg);
        checkboxOD = findViewById(R.id.checkboxOD);
        checkboxLesion = findViewById(R.id.checkboxLesion);
        imageView = findViewById(R.id.imageView);

        processImageLinearLayout = findViewById(R.id.processImageLinearLayout);
        processImageInformationLinearLayout = findViewById(R.id.processImageInformationLinearLayout);
        showProcessedImagesLayout = findViewById(R.id.showProcessedImages);

        chooseImageButton = findViewById(R.id.chooseImageButton);
        ImageView settingButton = findViewById(R.id.settingButton);
        cameraButton = findViewById(R.id.cameraButton);

        roi_identify = true;
        od_dl_assists = false;
        resize_value = 1.0;

        utility = new Utility();
        viewImageLastClickTime = 0L;
        imagesSavedToBeDeletedFromStorage = new LinkedHashMap<>();
        originalImageSavePath = "";

        deactivateImageLayout();

        if (! Python.isStarted()) {
            Python.start(new AndroidPlatform(DashActivity.this));
        }
        settingButton.setOnClickListener(view -> {
            Intent intent = new Intent(DashActivity.this, SettingsActivity.class);
            startActivity(intent);
        });

        initActivityCameraLauncher(); //will launch default camera when camera image button pressed
        initActivityFileExplorerLauncher(); //will launch file opener when choose image button pressed

        // this button will start process the retinal image
        processImageButton.setOnClickListener(
                v -> processButtonPressed()
        );

    }
    private void initAndroidPythonHandler()
    {
        ProgressDialog pdLoading = new ProgressDialog(DashActivity.this);

        pdLoading.setMessage("\tCompiling DL model...\n\tPlease wait.");
        pdLoading.setCancelable(false);
        pdLoading.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        pdLoading.show();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        Handler handler = new Handler(Looper.getMainLooper());
        executor.execute(() -> {

            pyMain = Python.getInstance().getModule("androidPythonHandler").callAttr("AndroidPythonHandler");

            handler.post(() -> {
                Toast.makeText(DashActivity.this, "Finished Initialization.", Toast.LENGTH_SHORT).show();
                pdLoading.dismiss();
            });
        });

    }
    private void fetchImageSettings()
    {
        Log.i(TAG, "fetchImageSettings: ");
        LinkedHashMap<String, Double> imageSettings = utility.getImageSettings(DashActivity.this);

        if (imageSettings == null)
        {
            Log.i(TAG, "fetchImageSettings: Null found");
            boolean isSavedSuccessfully = utility.saveImageSettings(utility.defaultImageSettings(), DashActivity.this);

            if (!isSavedSuccessfully)
            {
                Toast.makeText(DashActivity.this, "Unable to configure Image settings.", Toast.LENGTH_SHORT).show();
            }
            imageSettings = utility.defaultImageSettings();
        }
        try
        {
            roi_identify = imageSettings.get("identify_roi") == 1d;

            boolean odAssistSettings = imageSettings.get("od_dl_assists") == 1d;
            if (odAssistSettings != od_dl_assists)
            {
                od_dl_assists = odAssistSettings;

                if (imagesSavedToBeDeletedFromStorage.containsKey("opticCircleMask")) // removes the
                {
                    LinkedHashMap<String, String> tempDelete= new LinkedHashMap<>();
                    tempDelete.put("opticCircleMask", imagesSavedToBeDeletedFromStorage.get("opticCircleMask"));
                    tempDelete.put("opticCenterMask", imagesSavedToBeDeletedFromStorage.get("opticCenterMask"));
                    utility.deleteSavedImage(tempDelete);

                    imagesSavedToBeDeletedFromStorage.remove("opticCircleMask");
                    imagesSavedToBeDeletedFromStorage.remove("opticCenterMask");
                }

            }
            resize_value = imageSettings.get("image_resize");
        }
        catch (NullPointerException e)
        {
            Log.i(TAG, "fetchImageSettings: "+e);
        }
    }

    @Override
    public void onDestroy() {
        utility.deleteSavedImage(imagesSavedToBeDeletedFromStorage);
        super.onDestroy();
    }
    @Override
    public void onResume()
    {
        super.onResume();
        fetchImageSettings();
    }
    private void processButtonPressed()
    {
        if (!checkboxSeg.isChecked() && !checkboxOD.isChecked() && !checkboxLesion.isChecked())
        {
            AlertDialog.Builder builder = new AlertDialog.Builder(this);
            builder.setMessage("Select at least one option!")
                    .setCancelable(false)
                    .setPositiveButton("OK", (dialog, id) -> {

                    });
            AlertDialog alert = builder.create();
            alert.show();

            return;
        }

        showProcessedImagesLayout.removeAllViews();
        processCompleteStatus.setVisibility(View.GONE);
        processCompleteStatus.setText(null);
        processImageInformationLinearLayout.setVisibility(View.VISIBLE);
        processImageInformationLinearLayout.setEnabled(true);
        ExecuteInBackground();
    }
    private void deactivateImageLayout()
    {
        if (processImageLinearLayout.isEnabled())
        {
            utility.deleteSavedImage(imagesSavedToBeDeletedFromStorage);
            imagesSavedToBeDeletedFromStorage = new LinkedHashMap<>();

            processImageLinearLayout.setVisibility(View.GONE);
            processImageInformationLinearLayout.setVisibility(View.GONE);
            imageView.setVisibility(View.GONE);
            processImageButton.setVisibility(View.GONE);
            fileNameText.setVisibility(View.GONE);
            checkboxSeg.setVisibility(View.GONE);
            checkboxOD.setVisibility(View.GONE);
            checkboxLesion.setVisibility(View.GONE);
            fileNameText.setVisibility(View.GONE);
            processCompleteStatus.setVisibility(View.GONE);

            processImageLinearLayout.setEnabled(false);
            processImageInformationLinearLayout.setEnabled(false);
            imageView.setEnabled(false);
            processImageButton.setEnabled(false);
            checkboxSeg.setEnabled(false);
            checkboxOD.setEnabled(false);
            checkboxLesion.setEnabled(false);
            checkboxSeg.setChecked(false);
            checkboxOD.setChecked(false);
            checkboxLesion.setChecked(false);
            fileNameText.setText(null);
            processCompleteStatus.setText(null);
            //currentBitmapImage = null;
            showProcessedImagesLayout.removeAllViews();
        }
    }
    private void activateImageLayout()
    {
        if (!processImageLinearLayout.isEnabled())
        {
            processImageLinearLayout.setEnabled(true);
            imageView.setEnabled(true);
            processImageButton.setEnabled(true);
            checkboxSeg.setEnabled(true);
            checkboxOD.setEnabled(true);
            checkboxLesion.setEnabled(true);
            processCompleteStatus.setText(null);

            processImageLinearLayout.setVisibility(View.VISIBLE);
            fileNameText.setVisibility(View.VISIBLE);
            checkboxSeg.setVisibility(View.VISIBLE);
            checkboxOD.setVisibility(View.VISIBLE);
            checkboxLesion.setVisibility(View.VISIBLE);
            imageView.setVisibility(View.VISIBLE);
            processImageButton.setVisibility(View.VISIBLE);
            fileNameText.setVisibility(View.VISIBLE);
            processCompleteStatus.setVisibility(View.VISIBLE);
        }
    }
    private void initActivityCameraLauncher()
    {

        File directory = new File(this.getFilesDir(), "MyRiaCaptured");
        if (!directory.exists())
        {
            boolean isOk = directory.mkdirs();
            if(!isOk)
            {
                Toast.makeText(DashActivity.this, "Unable to create directory to save image.", Toast.LENGTH_SHORT).show();
            }
        }
        File save_path = new File(directory,"last_captured.png");

        Uri uri = FileProvider.getUriForFile(DashActivity.this, getApplicationContext().getPackageName()+".provider", save_path);

        ActivityResultLauncher<Uri> onTakeImageActivityResult = registerForActivityResult(
                new ActivityResultContracts.TakePicture(),
                result -> {
                    if (result)
                    {
                        onResultFound(uri);
                    }
                });

        cameraButton.setOnClickListener(view -> onTakeImageActivityResult.launch(uri));
    }
    private void initActivityFileExplorerLauncher()
    {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");

        ActivityResultLauncher<Intent> onChooseImageActivityResult = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {

                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null)
                    {
                        // There are no request codes
                        onResultFound(result.getData().getData());
                    }
                    else
                    {
                        Log.i(TAG, "resultCode: " + result.getResultCode());
                        //Toast.makeText(DashActivity.this, "Something went wrong selecting image.", Toast.LENGTH_SHORT).show();
                    }
                });
        chooseImageButton.setOnClickListener(
                v -> onChooseImageActivityResult.launch(intent)
        );

    }
    private void onResultFound(Uri uri) {
        deactivateImageLayout();

        ProgressDialog pdLoading = new ProgressDialog(DashActivity.this);

        pdLoading.setMessage("\tLoading Image...");
        pdLoading.setCancelable(false);
        pdLoading.show();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        Handler handler = new Handler(Looper.getMainLooper());

        executor.execute(() -> {
            //Run in background
            String path = utility.copyFileToInternalStorage(DashActivity.this, uri, "ChosenImageTemp");
            Bitmap currentBitmapImage = null;
            try
            {
                String[] fileNameSplit = utility.getFileName(path).split("\\.") ;

                if (fileNameSplit[fileNameSplit.length-1].equals("tiff") || fileNameSplit[fileNameSplit.length-1].equals("tif"))
                {
                    currentBitmapImage = TiffBitmapFactory.decodeFile(new File(path));
                }
                else
                {
                    currentBitmapImage = BitmapFactory.decodeFile(path); //.decodeStream(parcelFileDescriptor);
                }
                Log.i(TAG, "onResultFound: " + path);

                LinkedHashMap<String, String> tempDelete = new LinkedHashMap<>();
                tempDelete.put("ChosenImageTemp", path);

                utility.deleteSavedImage(tempDelete);
                tempDelete.clear();
            }
            catch (Exception e)
            {
                e.printStackTrace();
            }

            if (currentBitmapImage != null)
            {

                if (resize_value != 1.0) //resizes if user sets the image size settings to less than 1
                {
                    handler.post(() -> pdLoading.setMessage("\tLoading Image...\n\tResizing."));
                    currentBitmapImage = utility.resizedBitmap(currentBitmapImage, resize_value);
                }

                if (roi_identify)
                {
                    handler.post(() -> pdLoading.setMessage("\tLoading Image...\n\tTrying to extract retinal region."));
                    PyObject image_roi = pyMain.callAttr("identify_roi", (Object) utility.getByteArrayImageFromBitmap(currentBitmapImage));

                    if (image_roi != null)
                    {
                        handler.post(() -> pdLoading.setMessage("\tLoading Image...\n\tRegion of interest identified."));
                        currentBitmapImage = utility.byteArrayToBitMap(image_roi.toJava(byte[].class));

                    }
                    else
                    {
                        handler.post(() -> pdLoading.setMessage("\tLoading Image...\n\tFailed to identify region of interest."));
                    }
                }
                else
                {
                    handler.post(() -> pdLoading.setMessage("\tLoading Image...\n\tImage loaded. Initializing."));
                    pyMain.callAttr("setFundus", (Object) utility.getByteArrayImageFromBitmap(currentBitmapImage));
                }
                originalImageSavePath   = utility.saveToInternalStorage(currentBitmapImage,
                        "originalImage",
                        DashActivity.this);
                imagesSavedToBeDeletedFromStorage.put("originalImage", originalImageSavePath);
            }

            Bitmap finalCurrentBitmapImage = currentBitmapImage;
            handler.post(() -> {
                //Run in UI Thread
                if (finalCurrentBitmapImage != null)
                {
                    fileNameText.setText(utility.getFileName(path));

                    Glide.with(this)
                            .load(utility.resizedBitmap(finalCurrentBitmapImage, 0.5))
                            //.apply(new RequestOptions().centerCrop())
                            .into(imageView);

                    imageView.setOnClickListener(v-> {
                        if (SystemClock.elapsedRealtime() - viewImageLastClickTime < 1000){
                            return;
                        }
                        viewImageLastClickTime = SystemClock.elapsedRealtime();
                        viewFullScreenImage(new LinkedHashMap<>());
                    });
                    activateImageLayout();
                }
                else
                {
                    Toast.makeText(DashActivity.this, "Sorry. Unable to load image.", Toast.LENGTH_SHORT).show();
                }
                pdLoading.dismiss();
            });
        });
    }
    private void viewFullScreenImage (LinkedHashMap<String, String> processedOutputs)
    {
        Intent intent = new Intent(this, ViewImage.class);
        Bundle bundle = new Bundle();

        bundle.putSerializable("image_hashmap", processedOutputs);

        intent.putExtra("originalImage", originalImageSavePath);
        intent.putExtras(bundle);

        startActivity(intent);
    }
    private void statsAndVibrateDevice(Long oldTime)
    {
        Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE));
        }
        else
        {
            v.vibrate(200);
        }

        long seconds = TimeUnit.MILLISECONDS.toSeconds((System.nanoTime() - oldTime) / 1000000);

        Toast.makeText(DashActivity.this, "Process Completed. Took " + seconds + " seconds.", Toast.LENGTH_SHORT).show();
    }

    private void ExecuteInBackground()
    {
        //UI handle Before background task
        ProgressDialog pdLoading = new ProgressDialog(DashActivity.this);

        pdLoading.setMessage("\tExtracting...\n\tThis may take some time.");
        pdLoading.setCancelable(false);
        pdLoading.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        pdLoading.show();

        Long startTime = System.nanoTime();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        Handler handler = new Handler(Looper.getMainLooper());

        boolean odOption     = checkboxOD.isChecked();
        boolean segOption    = checkboxSeg.isChecked();
        boolean lesionOption = checkboxLesion.isChecked();

        executor.execute(() -> {
            //Backend operation
            ProcessHandler processHandler = new ProcessHandler(pyMain, imagesSavedToBeDeletedFromStorage, od_dl_assists,DashActivity.this);

            if (segOption)
            {
                handler.post(() -> pdLoading.setMessage("\tExtracting...\n\tBlood Vessels"));
                processHandler.performTask("apply_RBV_seg","bloodVesselMask");
            }
            if (odOption)
            {
                handler.post(() -> pdLoading.setMessage("\tExtracting...\n\tOD center and radius."+ (od_dl_assists ? "\n\t(using DL Assists)" : "")));
                processHandler.performTask("apply_OD_Loc","opticCircleMask");
            }
            if (lesionOption)
            {
                handler.post(() -> pdLoading.setMessage("\tExtracting...\n\tDiabetic Retinopathy Lesions"));
                processHandler.performTask("apply_lesion_seg","lesion_output_0");
            }
            handler.post(() -> {
                //UI Thread work here

                for (Map.Entry<String, Bitmap> pair : processHandler.getProcessedOutputs().entrySet())
                {
                    Log.i(TAG, pair.getKey());
                    ScalableImageView img = new ScalableImageView(DashActivity.this);

                    RelativeLayout.LayoutParams layoutParams = new RelativeLayout.LayoutParams(
                            RelativeLayout.LayoutParams.MATCH_PARENT,
                            RelativeLayout.LayoutParams.MATCH_PARENT);

                    layoutParams.setMargins(10, 10, 10, 10);
                    img.setLayoutParams(layoutParams);

                    img.setImageBitmap(utility.resizedBitmap(pair.getValue(), .50));
                    showProcessedImagesLayout.addView(img);
                }

                showProcessedImagesLayout.setOnClickListener(v-> {

                    if (SystemClock.elapsedRealtime() - viewImageLastClickTime < 1000){
                        return;
                    }
                    viewImageLastClickTime = SystemClock.elapsedRealtime();
                    viewFullScreenImage(processHandler.imageIDAndSavePath());
                });

                processImageInformationLinearLayout.setVisibility(View.VISIBLE);
                processCompleteStatus.setVisibility(View.VISIBLE);

                processImageInformationLinearLayout.setEnabled(true);
                processCompleteStatus.setText(R.string.process_complete);

                Log.i(TAG, "ExecuteInBackground: "+ imagesSavedToBeDeletedFromStorage.toString());

                processHandler.getProcessedOutputs().clear();
                statsAndVibrateDevice(startTime);
                pdLoading.dismiss();

            });
        });
    }
}