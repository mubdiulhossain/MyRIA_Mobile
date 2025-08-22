package com.mubdiul.myriamobile;

import android.app.AlertDialog;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;

import com.mubdiul.myriamobile.databinding.SettingsActivityBinding;
import com.mubdiul.myriamobile.utility.Utility;

import java.util.LinkedHashMap;
import java.util.Map;

import yuku.ambilwarna.AmbilWarnaDialog;

public class SettingsActivity extends AppCompatActivity {

    //private final String TAG = "SettingsActivity";
    private LinkedHashMap<String, String> textViewIdAndNames;
    private LinkedHashMap<String, Integer> colorValues;
    private LinkedHashMap<String, Double> imageSettings;
    private Utility utility;

    private SettingsActivityBinding settingsActivityBinding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settingsActivityBinding = SettingsActivityBinding.inflate(getLayoutInflater());

        setContentView(settingsActivityBinding.getRoot());

        utility = new Utility();

        textViewIdAndNames = utility.defaultTextViewIdAndNames();
        //imageSettings = utility.defaultImageSettings();

        colorValues   = utility.getMaskColor(SettingsActivity.this);
        imageSettings = utility.getImageSettings(SettingsActivity.this);

        initMaskColorSettingLayout();

        settingsActivityBinding.toolbar.setNavigationOnClickListener(view -> {
            getOnBackPressedDispatcher().onBackPressed();
        });

        settingsActivityBinding.colorResetButton.setOnClickListener(view -> initDefaultMaskColorView());
        settingsActivityBinding.resetImageSettingsButton.setOnClickListener(view -> initDefaultImageSettings());

        initImageSettingsView();
        imageSettingUpdates();

    }

    @Override
    public void onBackPressed()
    {
        boolean isSaved =  storeSettings();
        if(isSaved)
        {
            super.onBackPressed();
        }
        else
        {
            Toast.makeText(SettingsActivity.this, "Failed to save in local storage!", Toast.LENGTH_LONG).show();
        }
    }
    private void initImageSettingsView()
    {
        settingsActivityBinding.identifyROICheckbox.setChecked(imageSettings.get("identify_roi") == 1d);
        settingsActivityBinding.odDLAssistCheckBox.setChecked(imageSettings.get("od_dl_assists") == 1d);

        int resize_value = (int) ((imageSettings.get("image_resize"))*100);
        settingsActivityBinding.seekBarResizeSetting.setProgress(resize_value-25);
        settingsActivityBinding.textViewResizeSeekLabel.setText((resize_value)+"%");
    }
    private void imageSettingUpdates()
    {
        settingsActivityBinding.identifyROICheckbox.setOnCheckedChangeListener((compoundButton, b) -> {
            imageSettings.put("identify_roi", (b ? 1d : 0d));
        });

        settingsActivityBinding.odDLAssistCheckBox.setOnCheckedChangeListener((compoundButton, b) -> {
            imageSettings.put("od_dl_assists", (b ? 1d : 0d));
        });

        settingsActivityBinding.seekBarResizeSetting.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                // TODO Auto-generated method stub
                double resize_value = (((double) seekBar.getProgress())+25)/100;
                imageSettings.put("image_resize", resize_value);

            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                // TODO Auto-generated method stub
            }

            @Override
            public void onProgressChanged(SeekBar seekBar, int progress,boolean fromUser) {
                // TODO Auto-generated method stub
                settingsActivityBinding.textViewResizeSeekLabel.setText((progress+25)+"%");
            }
        });
    }
    private void initDefaultMaskColorView()
    {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setMessage("Reset Mask to default?")
                .setCancelable(true)
                .setPositiveButton("Yes", (dialog, id) -> {
                    settingsActivityBinding.maskColorSettingsLinearLayout.removeAllViews();
                    colorValues = utility.defaultMaskColorCodes();
                    initMaskColorSettingLayout();
                })
                .setNegativeButton("No", (dialog, id) -> {

                })
        ;
        AlertDialog alert = builder.create();
        alert.show();
    }
    private void initDefaultImageSettings()
    {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setMessage("Reset Image Settings to default?")
                .setCancelable(true)
                .setPositiveButton("Yes", (dialog, id) -> {
                    imageSettings = utility.defaultImageSettings();
                    initImageSettingsView();
                })
                .setNegativeButton("No", (dialog, id) -> {

                })
        ;
        AlertDialog alert = builder.create();
        alert.show();
    }
    private boolean storeSettings()
    {
        boolean isMaskSuccessful          = utility.saveMaskColor(colorValues, SettingsActivity.this);
        boolean isImageSettingsSuccessful = utility.saveImageSettings(imageSettings, SettingsActivity.this);

        String toastText = "";

        if (isMaskSuccessful && isImageSettingsSuccessful)
        {
            toastText = "All Saved!";
        }
        else
        {
            if (!isMaskSuccessful)
            {
                toastText = "Failed to save mask color data.";
            }
            if (!isImageSettingsSuccessful)
            {
                toastText = "Failed to save image settings.";
            }
        }
        Toast.makeText(SettingsActivity.this, toastText, Toast.LENGTH_LONG).show();
        return isMaskSuccessful && isImageSettingsSuccessful;
    }

    private void initMaskColorSettingLayout()
    {
        for (Map.Entry<String, Integer> pair : colorValues.entrySet())
        {
            LinearLayout colorMaskInfoLayout = new LinearLayout(SettingsActivity.this);

            LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.HORIZONTAL);

            layoutParams.setMargins(10, 20, 10, 20);
            colorMaskInfoLayout.setLayoutParams(layoutParams);

            TextView maskNameText = new TextView(SettingsActivity.this);

            LinearLayout.LayoutParams textViewParam = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1.0f);
            maskNameText.setLayoutParams(textViewParam);
            maskNameText.setTextSize(TypedValue.COMPLEX_UNIT_SP,15);
            maskNameText.setText(textViewIdAndNames.get(pair.getKey())+": ");
            maskNameText.setTag(pair.getKey());

            colorMaskInfoLayout.addView(maskNameText);

            CardView maskColorPicker = new CardView(SettingsActivity.this);

            LinearLayout.LayoutParams colorPickerParam = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.MATCH_PARENT);

            colorPickerParam.setMargins(5,5, 5, 5);

            maskColorPicker.setLayoutParams(colorPickerParam);
            maskColorPicker.setMinimumWidth(144);
            maskColorPicker.setUseCompatPadding(true);
            maskColorPicker.setCardElevation(10);
            maskColorPicker.setRadius(10);
            maskColorPicker.setBackgroundColor(pair.getValue());
            maskColorPicker.setTag(pair.getKey());

            maskColorPicker.setOnClickListener(view -> showColorPickerDialog(view, pair.getValue()));

            colorMaskInfoLayout.addView(maskColorPicker);

            settingsActivityBinding.maskColorSettingsLinearLayout.addView(colorMaskInfoLayout);

            View view = new View(SettingsActivity.this);

            LinearLayout.LayoutParams viewParam = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    1);

            view.setLayoutParams(viewParam);
            //view.setBackgroundColor(getResources().getColor(R.color.dark_gray));

            settingsActivityBinding.maskColorSettingsLinearLayout.addView(view);
        }
    }
    private void showColorPickerDialog(View view, Integer defaultColor)
    {
        new AmbilWarnaDialog(SettingsActivity.this, defaultColor, new AmbilWarnaDialog.OnAmbilWarnaListener() {
            @Override
            public void onCancel(AmbilWarnaDialog dialog) {
                //do nothing
            }

            @Override
            public void onOk(AmbilWarnaDialog dialog, int color) {
                colorValues.put(String.valueOf(view.getTag()), color);
                view.setBackgroundColor(color);
            }
        }).show();
    }
}