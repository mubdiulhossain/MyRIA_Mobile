package com.mubdiul.myriamobile;

import android.app.AlertDialog;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;

import com.mubdiul.myriamobile.utility.Utility;

import java.util.LinkedHashMap;
import java.util.Map;

import yuku.ambilwarna.AmbilWarnaDialog;

public class SettingsActivity extends AppCompatActivity {

    //private final String TAG = "SettingsActivity";

    private LinearLayout maskColorSettingsLinearLayout;
    private LinkedHashMap<String, String> textViewIdAndNames;
    private LinkedHashMap<String, Integer> colorValues;

    private LinkedHashMap<String, Double> imageSettings;

    SeekBar seekBarResizeSetting;
    TextView textViewResizeSeekLabel;

    CheckBox identifyROICheckbox;
    CheckBox odDLAssistCheckBox;
    private Utility utility;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.settings_activity);

        maskColorSettingsLinearLayout = findViewById(R.id.maskColorSettingsLinearLayout);

        ImageButton backArrowButton = findViewById(R.id.backArrowButton);
        ImageButton colorResetButton = findViewById(R.id.colorResetButton);
        ImageButton imageSettingResetButton = findViewById(R.id.resetImageSettingsButton);

        identifyROICheckbox = findViewById(R.id.identifyROICheckbox);
        odDLAssistCheckBox  = findViewById(R.id.odDLAssistCheckBox);

        textViewResizeSeekLabel = findViewById(R.id.textViewResizeSeekLabel);

        seekBarResizeSetting = findViewById(R.id.seekBarResizeSetting);

        utility = new Utility();

        textViewIdAndNames = utility.defaultTextViewIdAndNames();
        //imageSettings = utility.defaultImageSettings();

        colorValues   = utility.getMaskColor(SettingsActivity.this);
        imageSettings = utility.getImageSettings(SettingsActivity.this);

        initMaskColorSettingLayout();

        backArrowButton.setOnClickListener(view -> {
            onBackPressed();
        });

        colorResetButton.setOnClickListener(view -> initDefaultMaskColorView());
        imageSettingResetButton.setOnClickListener(view -> initDefaultImageSettings());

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
        identifyROICheckbox.setChecked(imageSettings.get("identify_roi") == 1d);
        odDLAssistCheckBox.setChecked(imageSettings.get("od_dl_assists") == 1d);

        int resize_value = (int) ((imageSettings.get("image_resize"))*100);
        seekBarResizeSetting.setProgress(resize_value-25);
        textViewResizeSeekLabel.setText((resize_value)+"%");
    }
    private void imageSettingUpdates()
    {
        identifyROICheckbox.setOnCheckedChangeListener((compoundButton, b) -> {
            imageSettings.put("identify_roi", (b ? 1d : 0d));
        });

        odDLAssistCheckBox.setOnCheckedChangeListener((compoundButton, b) -> {
            imageSettings.put("od_dl_assists", (b ? 1d : 0d));
        });

        seekBarResizeSetting.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {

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
                textViewResizeSeekLabel.setText((progress+25)+"%");
            }
        });
    }
    private void initDefaultMaskColorView()
    {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setMessage("Reset Mask to default?")
                .setCancelable(true)
                .setPositiveButton("Yes", (dialog, id) -> {
                    maskColorSettingsLinearLayout.removeAllViews();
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

            maskColorSettingsLinearLayout.addView(colorMaskInfoLayout);

            View view = new View(SettingsActivity.this);

            LinearLayout.LayoutParams viewParam = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    1);

            view.setLayoutParams(viewParam);
            view.setBackgroundColor(getResources().getColor(R.color.dark_gray));

            maskColorSettingsLinearLayout.addView(view);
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