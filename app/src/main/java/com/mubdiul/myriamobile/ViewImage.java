package com.mubdiul.myriamobile;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.media.MediaScannerConnection;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.github.chrisbanes.photoview.PhotoView;
import com.mubdiul.myriamobile.models.UserSettings;
import com.mubdiul.myriamobile.repository.FileHandlingRepository;
import com.mubdiul.myriamobile.utility.FundusProcessingAndroid;
import com.mubdiul.myriamobile.utility.ZoomableRelativeLayout;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ViewImage extends AppCompatActivity {

    private LinearLayout controlsLinearLayout;
    private LinearLayout checkboxControlLinearLayout;
    private ZoomableRelativeLayout photoViewRelativeLayout;
    private SeekBar seekBar;
    private CheckBox deselectAllCheckBox;
    private TextView progressSeekBarTextView;
    private ImageButton saveCurrentImageStateButton;

    private final String TAG = "ViewImage";
    private LinkedHashMap<String, String> checkBoxIdAndNames;

    private LinkedHashMap<String, Integer> colorValues;
    private Long doubleTapLastClickTime;

    private FileHandlingRepository fileHandlingRepository;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        supportRequestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        setContentView(R.layout.activity_view_image);

        fileHandlingRepository =
                FileHandlingRepository.Companion.getInstance(getApplicationContext());

        controlsLinearLayout = findViewById(R.id.controlsLinearLayout);
        checkboxControlLinearLayout = findViewById(R.id.checkboxControlLinearLayout);
        photoViewRelativeLayout = findViewById(R.id.photoViewRelativeLayout);

        seekBar = findViewById(R.id.seekBar);
        deselectAllCheckBox = findViewById(R.id.deselectAllCheckBox);
        progressSeekBarTextView = findViewById(R.id.progressSeekBarTextView);
        saveCurrentImageStateButton = findViewById(R.id.saveCurrentImageStateButton);

        doubleTapLastClickTime = 0L;

        colorValues = UserSettings.INSTANCE.getMaskColorSettings();

        checkBoxIdAndNames = UserSettings.INSTANCE.getDefaultIDsAndText();

        deactivateControlLayout();
        seekBarUpdates();
        layoutZoom();

        String originalImagePath = getIntent().getStringExtra("originalImage");

        HashMap<String, String> imageIDAndSavePathInHashMap = (HashMap<String, String>) getIntent().getSerializableExtra("image_hashmap");

        LinkedHashMap<String, String> imageIDAndSavePathInLinkedHashMap = new LinkedHashMap<>();

        imageIDAndSavePathInLinkedHashMap.put("originalImage", originalImagePath);

        if (imageIDAndSavePathInHashMap != null)
        {
            for (Map.Entry<String, String> eachMap : checkBoxIdAndNames.entrySet())
            {
                if (imageIDAndSavePathInHashMap.containsKey(eachMap.getKey()))
                {
                    imageIDAndSavePathInLinkedHashMap.put(eachMap.getKey(), imageIDAndSavePathInHashMap.get(eachMap.getKey()));
                }
            }
            initView(imageIDAndSavePathInLinkedHashMap);
        }
        else
        {
            Toast.makeText(ViewImage.this, "Error fetching image data.", Toast.LENGTH_SHORT).show();
        }

    }
    @Override
    public void onBackPressed() {
        //to free up some memories
        super.onBackPressed();
        photoViewRelativeLayout.removeAllViews();
        checkboxControlLinearLayout.removeAllViews();
        finish();
    }
    @SuppressLint("ClickableViewAccessibility")
    private void layoutZoom()
    {
        ScaleGestureDetector scaleGestureDetector = new ScaleGestureDetector(this, new OnPinchListener());

        photoViewRelativeLayout.setOnTouchListener((v, event) -> {
            // TODO Auto-generated method stub
            scaleGestureDetector.onTouchEvent(event);
            return true;
        });

    }
    private void seekBarUpdates()
    {
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                // TODO Auto-generated method stub
                Log.i(TAG, "onProgressChanged: "+seekBar.getProgress());
                for(int i = 0; i < checkboxControlLinearLayout.getChildCount(); i++)
                {
                    CheckBox checkBox = (CheckBox) checkboxControlLinearLayout.getChildAt(i);
                    if (checkBox.isChecked())
                    {
                        photoViewRelativeLayout.getChildAt(i+1).setAlpha((float) 0.01*seekBar.getProgress());
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                // TODO Auto-generated method stub
            }

            @Override
            public void onProgressChanged(SeekBar seekBar, int progress,boolean fromUser) {
                // TODO Auto-generated method stub
                progressSeekBarTextView.setText(progress+"%");
            }
        });
    }
    private void imageViewInit(String imageID, Bitmap image)
    {
        Log.i(TAG, "imageViewInit: "+imageID);

        RelativeLayout.LayoutParams photoViewLayoutParams = new RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.MATCH_PARENT,
                RelativeLayout.LayoutParams.MATCH_PARENT);

        PhotoView photoView = new PhotoView(ViewImage.this);
        photoView.setZoomable(false);  // I cant zoom all the mask so disabled it.
        photoView.setLayoutParams(photoViewLayoutParams);
        photoView.setTag(imageID);

        Glide.with(this)
                .load(image)
                //.apply(new RequestOptions().centerCrop())
                .into(photoView);

        photoViewRelativeLayout.addView(photoView);
    }
    private void checkBoxViewInit(String imageID)
    {
        LinearLayout.LayoutParams checkBoxlayoutParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);

        CheckBox checkBox = new CheckBox(ViewImage.this);

        checkBox.setLayoutParams(checkBoxlayoutParams);
        checkBox.setTextColor(Color.WHITE);
        checkBox.setButtonTintList(ColorStateList.valueOf(colorValues.get(imageID)));
        checkBox.setText(checkBoxIdAndNames.get(imageID));
        checkBox.setEnabled(true);
        checkBox.setChecked(true);
        checkBox.setTag(imageID);

        checkBox.setOnCheckedChangeListener((buttonView, isChecked) -> {

            View child = null;
            for(int i = 0; i < photoViewRelativeLayout.getChildCount(); i++)
            {
                if (photoViewRelativeLayout.getChildAt(i).getTag().equals(buttonView.getTag()))
                {
                    child = photoViewRelativeLayout.getChildAt(i);
                    break;
                }

            }
            if (child != null)
            {
                if (isChecked)
                {
                    float alphaValue = (float) 0.01*seekBar.getProgress();
                    Log.i(TAG, "checkBoxViewInit: "+alphaValue);
                    child.setAlpha(alphaValue);
                }
                else
                {
                    child.setAlpha(0);
                }
            }

        });
        checkboxControlLinearLayout.addView(checkBox);
    }
    private void initView(LinkedHashMap<String, String> imageIDAndSavePath)
    {

        ProgressDialog pdLoading = new ProgressDialog(ViewImage.this);

        pdLoading.setMessage("\tLoading Image...");
        pdLoading.setCancelable(false);
        pdLoading.show();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        Handler handler = new Handler(Looper.getMainLooper());

        executor.execute(() -> {
            LinkedHashMap<String, Bitmap> imageIDAndBitMapLinkedHashMap = new LinkedHashMap<>();
            for (Map.Entry<String, String> pair : imageIDAndSavePath.entrySet())
            {
                //TODO() this will moved to viewmodel
                Bitmap Image = FundusProcessingAndroid.INSTANCE.loadImageFromStorage(pair.getValue());

                if (!pair.getKey().equals("originalImage"))
                {
                    assert Image != null;
                    Image = FundusProcessingAndroid.INSTANCE.changeMaskColor(
                            Image,
                            Color.BLACK,
                            UserSettings.INSTANCE.getMaskColorSettings().get(pair.getKey())
                    );
                }

                imageIDAndBitMapLinkedHashMap.put(pair.getKey(), Image);
            }
            handler.post(() -> {
                for (Map.Entry<String, Bitmap> pair : imageIDAndBitMapLinkedHashMap.entrySet())
                {
                    Log.i(TAG, pair.getKey());
                    imageViewInit(pair.getKey(), pair.getValue());

                    if (!pair.getKey().equals("originalImage"))
                    {
                        checkBoxViewInit(pair.getKey());
                    }
                }
                if (imageIDAndBitMapLinkedHashMap.size()>1)
                {
                    activateControlLayout();
                }
                imageIDAndBitMapLinkedHashMap.clear();
                saveCurrentImageStateButton.setOnClickListener(view -> savePermissionConfirmation());
                pdLoading.dismiss();
            });
        });
    }
    private void activateControlLayout()
    {
        controlsLinearLayout.setVisibility(View.VISIBLE);
        controlsLinearLayout.setEnabled(true);

        photoViewRelativeLayout.setOnClickListener(view -> {
            if (SystemClock.elapsedRealtime() - doubleTapLastClickTime < 500){
                if (controlsLinearLayout.getVisibility() == View.VISIBLE)
                {
                    deactivateControlLayout();
                    saveCurrentImageStateButton.setVisibility(View.GONE);
                    saveCurrentImageStateButton.setEnabled(false);
                }
                else
                {
                    activateControlLayout();
                    saveCurrentImageStateButton.setVisibility(View.VISIBLE);
                    saveCurrentImageStateButton.setEnabled(true);
                }
            }
            doubleTapLastClickTime = SystemClock.elapsedRealtime();
        });
        deselectAllCheckBox.setOnCheckedChangeListener((compoundButton, b) -> {
            for(int i = 0; i < checkboxControlLinearLayout.getChildCount(); i++)
            {
                CheckBox checkBox = (CheckBox) checkboxControlLinearLayout.getChildAt(i);
                checkBox.setChecked(!b);
            }
        });
    }
    private void deactivateControlLayout()
    {
        controlsLinearLayout.setVisibility(View.GONE);
        controlsLinearLayout.setEnabled(false);
    }
    private void savePermissionConfirmation()
    {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R)
        {
            if (ContextCompat.checkSelfPermission(ViewImage.this,
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            {
                Toast.makeText(ViewImage.this, "Allow write permission to save image.", Toast.LENGTH_SHORT).show();
                return;
            }
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setMessage("Confirm Save?")
                .setCancelable(true)
                .setPositiveButton("Yes", (dialog, id) -> onSaveButtonPressed())
                .setNegativeButton("No", (dialog, id) -> {
                })
        ;
        AlertDialog alert = builder.create();
        alert.show();
    }
    private void onSaveButtonPressed()
    {
        ProgressDialog pdLoading = new ProgressDialog(ViewImage.this);

        pdLoading.setMessage("\tSaving Image...");
        pdLoading.setCancelable(false);
        pdLoading.show();

        Bitmap returnedBitmap = Bitmap.createBitmap(photoViewRelativeLayout.getWidth(), photoViewRelativeLayout.getHeight(),Bitmap.Config.ARGB_8888);

        Canvas canvas = new Canvas(returnedBitmap);
        photoViewRelativeLayout.draw(canvas);

        ExecutorService executor = Executors.newSingleThreadExecutor();
        Handler handler = new Handler(Looper.getMainLooper());

        executor.execute(() -> {

            String savePath = FundusProcessingAndroid.INSTANCE.saveImage(returnedBitmap);

            handler.post(() -> {
                pdLoading.dismiss();
                if (savePath!=null)
                {
                    MediaScannerConnection.scanFile(this,
                            new String[] {
                            savePath
                            },
                            null,
                            (path, uri) -> {
                                Intent intent = new Intent(Intent.ACTION_VIEW);
                                intent.setDataAndType(uri, "image/*");
                                this.startActivity(intent);
                            });
                    Toast.makeText(ViewImage.this, "Saved To: "+savePath, Toast.LENGTH_SHORT).show();
                }
                else
                {
                    Toast.makeText(ViewImage.this, "Unable to save image", Toast.LENGTH_SHORT).show();
                }

            });
        });

    }
    private class OnPinchListener extends ScaleGestureDetector.SimpleOnScaleGestureListener
    {
        float currentSpan;
        float startFocusX;
        float startFocusY;

        public boolean onScaleBegin(ScaleGestureDetector detector)
        {
            currentSpan = detector.getCurrentSpan();
            startFocusX = detector.getFocusX();
            startFocusY = detector.getFocusY();
            return true;
        }

        public boolean onScale(ScaleGestureDetector detector)
        {

            photoViewRelativeLayout.relativeScale(detector.getCurrentSpan() / currentSpan, startFocusX, startFocusY);

            currentSpan = detector.getCurrentSpan();

            return true;
        }

        public void onScaleEnd(ScaleGestureDetector detector)
        {
            photoViewRelativeLayout.release();
        }
    }
}