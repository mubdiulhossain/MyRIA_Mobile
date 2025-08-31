package com.mubdiul.myriamobile;

import android.app.AlertDialog;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.view.ContextThemeWrapper;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textview.MaterialTextView;
import com.mubdiul.myriamobile.databinding.SettingsActivityBinding;
import com.mubdiul.myriamobile.models.UserSettings;
import com.mubdiul.myriamobile.repository.FileHandlingRepository;
import com.mubdiul.myriamobile.view_models.SettingsViewModel;
import com.mubdiul.myriamobile.view_models.SettingsViewModelFactory;

import java.util.Map;

import yuku.ambilwarna.AmbilWarnaDialog;

public class SettingsActivity extends AppCompatActivity {

    private SettingsActivityBinding settingsActivityBinding;
    private SettingsViewModel viewModel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settingsActivityBinding = SettingsActivityBinding.inflate(getLayoutInflater());

        setContentView(settingsActivityBinding.getRoot());


        FileHandlingRepository fileHandlingRepository =
                FileHandlingRepository.Companion.getInstance(getApplicationContext());

        SettingsViewModelFactory viewModelFactory =
                new SettingsViewModelFactory(
                        fileHandlingRepository
                );


        viewModel = new ViewModelProvider(
                this,
                viewModelFactory
        ).get(SettingsViewModel.class);

        initMaskColorSettingLayout();

        settingsActivityBinding.toolbar.setNavigationOnClickListener(view -> {
            getOnBackPressedDispatcher().onBackPressed();
        });

        settingsActivityBinding.colorResetButton.setOnClickListener(view -> initDefaultMaskColorView());
        settingsActivityBinding.resetImageSettingsButton.setOnClickListener(view -> initDefaultImageSettings());

        initImageSettingsView();
        imageSettingUpdates();
        initUISettings();


        listeners();
    }

    private void initUISettings(){
        int mode = UserSettings.INSTANCE.getUiSettings().getDarkModeConfig();

        switch (mode) {
            case AppCompatDelegate.MODE_NIGHT_YES:
                settingsActivityBinding.radioDark.setChecked(true);
                break;

            case AppCompatDelegate.MODE_NIGHT_NO:
                settingsActivityBinding.radioLight.setChecked(true);
                break;

            case AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM:
            default:
                settingsActivityBinding.radioSystem.setChecked(true);
                break;
        }

        settingsActivityBinding.autoHideErrorStatus.setChecked(
                UserSettings.INSTANCE.getUiSettings().getAutoHideErrorList()
        );
        settingsActivityBinding.autoHideCompletedProgress.setChecked(
                UserSettings.INSTANCE.getUiSettings().getAutoHideCompleteStatus()
        );
;
    }
    private void listeners(){

        settingsActivityBinding.themeModeGroup.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.radioSystem) {
                UserSettings.INSTANCE
                        .getUiSettings()
                        .setDarkModeConfig(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
            } else if (checkedId == R.id.radioDark) {
                UserSettings.INSTANCE
                        .getUiSettings().setDarkModeConfig(AppCompatDelegate.MODE_NIGHT_YES);
            } else if (checkedId == R.id.radioLight) {
                UserSettings.INSTANCE
                        .getUiSettings().setDarkModeConfig(AppCompatDelegate.MODE_NIGHT_NO);
            }
            // Apply immediately
            AppCompatDelegate.setDefaultNightMode(
                    UserSettings.INSTANCE.getUiSettings().getDarkModeConfig()
            );
        });

        // Add the callback
        OnBackPressedCallback callback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                setEnabled(false); // disable to prevent double press
                viewModel.saveSettingsToFile();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, callback);
        // Toolbar navigation click
        settingsActivityBinding.toolbar.setNavigationOnClickListener(v -> {
            v.setEnabled(false); // disable toolbar button to prevent double press
            getOnBackPressedDispatcher().onBackPressed();
        });
        // Observe result from ViewModel
        viewModel.getSettingsSaved().observe(this, saved -> {
            if (saved != null) {
                if (saved) {
                    Toast.makeText(SettingsActivity.this, "All Saved", Toast.LENGTH_LONG).show();
                    finish(); // finish activity instead of super.onBackPressed()

                } else {
                    Toast.makeText(SettingsActivity.this, "Failed to save in local storage!", Toast.LENGTH_LONG).show();
                }
                // Re-enable after handling
                settingsActivityBinding.toolbar.setEnabled(true);
                callback.setEnabled(true);
                viewModel.getSettingsSaved().setValue(null); // reset
            }
        });
    }
    private void initImageSettingsView()
    {
        settingsActivityBinding.identifyROICheckbox.setChecked(
                UserSettings.INSTANCE.getImageSettings().getIdentifyROI()
        );
        settingsActivityBinding.odDLAssistCheckBox.setChecked(
                UserSettings.INSTANCE.getImageSettings().getOdDlAssists()
        );

        int resize_value = (int) (
                (UserSettings.INSTANCE.getImageSettings().getResizeFactor())*100
        );
        settingsActivityBinding.seekBarResizeSetting.setProgress(resize_value-25);
        settingsActivityBinding.textViewResizeSeekLabel.setText((resize_value)+"%");
    }
    private void imageSettingUpdates()
    {
        settingsActivityBinding.identifyROICheckbox.setOnCheckedChangeListener((compoundButton, b) -> {
            UserSettings.INSTANCE.getImageSettings().setIdentifyROISafe(b);
            if (compoundButton.isChecked() != UserSettings.INSTANCE.getImageSettings().getIdentifyROI()) {
                compoundButton.setChecked(UserSettings.INSTANCE.getImageSettings().getIdentifyROI());
            }
        });


        settingsActivityBinding.odDLAssistCheckBox.setOnCheckedChangeListener((compoundButton, b) -> {
            UserSettings.INSTANCE.getImageSettings().setOdDlAssists(b);
        });

        settingsActivityBinding.seekBarResizeSetting.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                // TODO Auto-generated method stub
                double resize_value = (((double) seekBar.getProgress())+25)/100;
                UserSettings.INSTANCE.getImageSettings().setResizeFactor(resize_value);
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
                    UserSettings.INSTANCE.resetMasksColorSettings();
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
                    UserSettings.INSTANCE.resetImageSettings();
                    initImageSettingsView();
                })
                .setNegativeButton("No", (dialog, id) -> {

                })
        ;
        AlertDialog alert = builder.create();
        alert.show();
    }
    private void initMaskColorSettingLayout()
    {
        for (Map.Entry<String, Integer> pair : UserSettings.INSTANCE.getMaskColorSettings().entrySet())
        {
            LinearLayout colorMaskInfoLayout = new LinearLayout(SettingsActivity.this);

            LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.HORIZONTAL);

            layoutParams.setMargins(10, 0, 10, 0);

            colorMaskInfoLayout.setLayoutParams(layoutParams);
            colorMaskInfoLayout.setPadding(10,10,10,10);
            MaterialTextView maskNameText = new MaterialTextView(SettingsActivity.this);

            LinearLayout.LayoutParams textViewParam = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1.0f);
            textViewParam.gravity = Gravity.CENTER;
            maskNameText.setLayoutParams(textViewParam);
            maskNameText.setMinHeight(0);
            maskNameText.setTextSize(TypedValue.COMPLEX_UNIT_SP,15);
            maskNameText.setText(UserSettings.INSTANCE.getDefaultIDsAndText().get(pair.getKey())+": ");
            maskNameText.setTag(pair.getKey());

            colorMaskInfoLayout.addView(maskNameText);

            MaterialCardView maskColorPicker = getMaterialCardView(pair);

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

    @NonNull
    private MaterialCardView getMaterialCardView(Map.Entry<String, Integer> pair) {
        MaterialCardView maskColorPicker = new MaterialCardView(
                new ContextThemeWrapper(
                        SettingsActivity.this,
                        R.style.Widget_MyRIAMobile_CardButton
                )
        );
        // Use card background color instead of view background
        maskColorPicker.setCardBackgroundColor(pair.getValue());


        maskColorPicker.setOnClickListener(view ->
                showColorPickerDialog(view, pair.getValue())
        );
        return maskColorPicker;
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
                UserSettings.INSTANCE.getMaskColorSettings().put(String.valueOf(view.getTag()), color);
                view.setBackgroundColor(color);
            }
        }).show();
    }
}