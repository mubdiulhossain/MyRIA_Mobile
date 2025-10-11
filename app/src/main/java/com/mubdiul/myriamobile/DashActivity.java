package com.mubdiul.myriamobile;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.view.MenuItem;
import android.view.View;
import android.widget.PopupMenu;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.mubdiul.myriamobile.databinding.ActivityDashBinding;
import com.mubdiul.myriamobile.fragments.CameraFragment;
import com.mubdiul.myriamobile.fragments.ImageProcessingFragment;
import com.mubdiul.myriamobile.fragments.SettingsFragment;
import com.mubdiul.myriamobile.repository.FileHandlingRepository;
import com.mubdiul.myriamobile.repository.ServiceRepository;
import com.mubdiul.myriamobile.utility.Constants;
import com.mubdiul.myriamobile.utility.ErrorListDialog;
import com.mubdiul.myriamobile.utility.ProcessingState;
import com.mubdiul.myriamobile.view_models.CameraState;
import com.mubdiul.myriamobile.view_models.CameraViewModel;
import com.mubdiul.myriamobile.view_models.CameraViewModelFactory;
import com.mubdiul.myriamobile.view_models.DashViewModelFactory;
import com.mubdiul.myriamobile.view_models.DashViewModelV2;
import com.mubdiul.myriamobile.view_models.SettingsViewModel;
import com.mubdiul.myriamobile.view_models.SettingsViewModelFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;

public class DashActivity extends AppCompatActivity {

    final private String TAG = "DashActivity";

    // The image capture and processing view was previously in this activity. now they are in
    // their own fragment with their own operation logic
    private ActivityDashBinding activityDashBinding;
    private ActivityResultLauncher<Intent> filePickerLauncher;
    private DashViewModelV2 dashViewModel;
    private CameraViewModel cameraViewModel;
    private SettingsViewModel settingsViewModel;

    private Boolean isAnyTaskRunning = false;
    private MenuItem galleryItem;
    private MenuItem settingItem;
    private MenuItem cameraItem;
    private final FragmentManager fragmentManager = getSupportFragmentManager();
    //to prevent user from interacting while app doing some heavy work in background

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        activityDashBinding = ActivityDashBinding.inflate(getLayoutInflater());
        setContentView(activityDashBinding.getRoot());

        ServiceRepository serviceRepository = ServiceRepository.INSTANCE;

        dashViewModel = new ViewModelProvider(
                this,
                new DashViewModelFactory(serviceRepository)
        ).get(DashViewModelV2.class);

        cameraViewModel = new ViewModelProvider(
                this,
                new CameraViewModelFactory(serviceRepository)
        ).get(CameraViewModel.class);

        FileHandlingRepository fileHandlingRepository =
                FileHandlingRepository.Companion.getInstance(getApplicationContext());

        SettingsViewModelFactory settingsViewModelFactory = new SettingsViewModelFactory(
                fileHandlingRepository
        );

        settingsViewModel = new ViewModelProvider(
                this, settingsViewModelFactory
        ).get(SettingsViewModel.class);

        galleryItem = activityDashBinding.bottomNavigation
                .getMenu()
                .findItem(R.id.nav_gallery);
        settingItem = activityDashBinding.bottomNavigation
                .getMenu()
                .findItem(R.id.nav_settings);
        cameraItem = activityDashBinding.bottomNavigation
                .getMenu()
                .findItem(R.id.nav_load);

        if (savedInstanceState == null) {
            CameraFragment cameraFragment = new CameraFragment();
            ImageProcessingFragment processingFragment = new ImageProcessingFragment();
            SettingsFragment settingsFragment = new SettingsFragment();

            fragmentManager.beginTransaction()
                    .add(R.id.fragmentContainer, cameraFragment, Constants.CAMERA_FRAGMENT)
                    .hide(cameraFragment) // Hide after camera initialized
                    .commitNow(); // Camera attaches safely

            fragmentManager.beginTransaction()
                    .add(R.id.fragmentContainer, settingsFragment, Constants.SETTINGS_FRAGMENT)
                    .hide(settingsFragment)
                    .commitNow();

            fragmentManager.beginTransaction()
                    .add(R.id.fragmentContainer, processingFragment, Constants.IMAGE_PROCESSING)
                    .commitNow();
            galleryItem.setChecked(true);

        }

        dashViewModel.isServiceReady().observe(this, isReady -> {
            if (isReady) {
                Log.i(TAG, "onCreate: isReady called");
                setupViewListeners();
                observers();
                dashViewModel.listenToService();
            }
        });

        filePickerObserver();
        getOnBackPressedDispatcher().addCallback(this, onBackPressedCallback);
    }

    private final OnBackPressedCallback onBackPressedCallback = new OnBackPressedCallback(true) {
        @Override
        public void handleOnBackPressed() {

            if (!isProcessingFragmentInView()) {
                switchToImageProcessingFragment();
            }
            else {
                requestExit();
            }
        }
    };
    private void requestExit() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Confirm exit?")
                .setMessage("Are you sure you want to exit?\n\nAny current process will be terminated.")
                .setPositiveButton("Exit", (dialog, which) -> {
                    closeOrRestartApplication(false);
                })
                .setNegativeButton("Cancel", (dialog, which) -> {
                    dialog.dismiss();
                })
                .show();
    }

    private boolean isProcessingFragmentInView(){
        Fragment processingFragment = fragmentManager.findFragmentByTag(
                Constants.IMAGE_PROCESSING
        );
        return (processingFragment != null) && (!processingFragment.isHidden());
    }

    private void setupViewListeners() {

        activityDashBinding.progressStatusView.setOnHiddenChangedListener(isProgressHidden -> {
            Log.i(TAG, "setupViewListeners: "+isProgressHidden);
            if (isProgressHidden) {
                activityDashBinding.toolbarTitle.setVisibility(View.VISIBLE);
            }
            else {
                activityDashBinding.toolbarTitle.setVisibility(View.GONE);
            }
        });

        PopupMenu popup = new PopupMenu(DashActivity.this, findViewById(R.id.nav_load));
        popup.getMenuInflater().inflate(R.menu.menu_import_options, popup.getMenu());
        // Force icons to show
        try {
            @SuppressLint("DiscouragedPrivateApi") Field mPopupField = PopupMenu.class.getDeclaredField("mPopup");
            mPopupField.setAccessible(true);
            Object menuPopupHelper = mPopupField.get(popup);
            if (menuPopupHelper != null) {

                Class<?> classPopupHelper = Class.forName(menuPopupHelper.getClass().getName());
                Method setForceIcons = classPopupHelper.getMethod("setForceShowIcon", boolean.class);
                setForceIcons.invoke(menuPopupHelper, true);
            }

        }
        catch (Exception e) {
            Log.e(TAG, "setupBottomNav: ", e);
        }
        final boolean[] isAnySubMenuSelected = {false};
        popup.setOnMenuItemClickListener(subItem -> {
            if (subItem.getItemId() == R.id.action_camera) {
                if (isAnyTaskRunning) {
                    return false;
                }
                isAnySubMenuSelected[0] = true;
                switchToCameraFragment();
                return true;
            }
            else if (subItem.getItemId() == R.id.action_gallery) {
                if (isAnyTaskRunning) {
                    return false;
                }
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.setType("image/*");
                filePickerLauncher.launch(intent);
                return true;
            }
            return false;
        });
        popup.setOnDismissListener(menu -> {
            Log.i(TAG, "setupViewListeners: isAnySubMenuSelected[0]" + isAnySubMenuSelected[0]);
            if(!isAnySubMenuSelected[0]) {
                setSelectionForLoadedFragment();
            }
            isAnySubMenuSelected[0] = false;
        });

        activityDashBinding.bottomNavigation.setOnItemSelectedListener(item -> {

            int id = item.getItemId();
            //toggleCameraFragment();

            if (id == R.id.nav_load) {
                if (isAnyTaskRunning) {
                    Toast.makeText(
                            this,
                            "Please wait, a task is running",
                            Toast.LENGTH_SHORT
                    ).show();
                    return false;
                }
                popup.show();
                return true;

            } else if (id == R.id.nav_gallery) {
                switchToImageProcessingFragment();
                return true;

            } else if (id == R.id.nav_settings) {
                switchToSettingsFragment();
                return true;
            }

            setSelectionForLoadedFragment();
            return false;
        });
    }

    private void switchToCameraFragment() {

        activityDashBinding.toolbarTitle.setText(R.string.camera_text);

        //TODO() optimization may be possible by refactoring the bellow inits
        Fragment cameraFragment = fragmentManager.findFragmentByTag(
                Constants.CAMERA_FRAGMENT
        );
        Fragment processingFragment = fragmentManager.findFragmentByTag(
                Constants.IMAGE_PROCESSING
        );
        Fragment settingsFragment = fragmentManager.findFragmentByTag(
                Constants.SETTINGS_FRAGMENT
        );

        FragmentTransaction transaction = fragmentManager.beginTransaction();

        if (cameraFragment == null) {

            cameraFragment = new CameraFragment();
            transaction.add(R.id.fragmentContainer, cameraFragment, Constants.CAMERA_FRAGMENT)
                    .show(cameraFragment);
        }
        else if (cameraFragment.isHidden()) {
            transaction.show(cameraFragment);
            cameraViewModel.getCameraState().setValue(CameraState.START); // Start camera
        }

        if (settingsFragment != null) {
            settingsViewModel.saveSettingsToFile(false);
            transaction.hide(settingsFragment);
        }

        if (processingFragment != null) {
            transaction.hide(processingFragment);
        }
        transaction.commit();
    }

    private void switchToImageProcessingFragment() {

        activityDashBinding.toolbarTitle.setText(R.string.app_name);

        Fragment cameraFragment = fragmentManager.findFragmentByTag(
                Constants.CAMERA_FRAGMENT
        );
        Fragment processingFragment = fragmentManager.findFragmentByTag(
                Constants.IMAGE_PROCESSING
        );
        Fragment settingsFragment = fragmentManager.findFragmentByTag(
                Constants.SETTINGS_FRAGMENT
        );

        FragmentTransaction transaction = fragmentManager.beginTransaction();

        if (processingFragment == null) {
            processingFragment = new ImageProcessingFragment();
            transaction.add(
                R.id.fragmentContainer,
                processingFragment,
                Constants.IMAGE_PROCESSING
            );
        } else if (processingFragment.isHidden()) {
            transaction.show(processingFragment);
        }

        if (cameraFragment != null && !cameraFragment.isHidden()) {
            transaction.hide(cameraFragment);
            cameraViewModel.getCameraState().setValue(CameraState.STOP); // Start camera
        }
        if (settingsFragment != null && !settingsFragment.isHidden()) {
            settingsViewModel.saveSettingsToFile(false);
            transaction.hide(settingsFragment);
        }
        transaction.commit();
    }

    private void switchToSettingsFragment() {

        activityDashBinding.toolbarTitle.setText(R.string.settings_text);

        Fragment cameraFragment = fragmentManager.findFragmentByTag(
                Constants.CAMERA_FRAGMENT
        );
        Fragment processingFragment = fragmentManager.findFragmentByTag(
                Constants.IMAGE_PROCESSING
        );
        Fragment settingsFragment = fragmentManager.findFragmentByTag(
                Constants.SETTINGS_FRAGMENT
        );

        FragmentTransaction transaction = fragmentManager.beginTransaction();

        if (settingsFragment == null) {
            settingsFragment = new SettingsFragment();
            transaction.add(
                R.id.fragmentContainer,
                settingsFragment,
                Constants.SETTINGS_FRAGMENT
            );
        } else if (settingsFragment.isHidden()) {
            transaction.show(settingsFragment);
        }

        if (cameraFragment != null && !cameraFragment.isHidden()) {
            transaction.hide(cameraFragment);
            cameraViewModel.getCameraState().setValue(CameraState.STOP); // Start camera
        }

        if (processingFragment != null && !processingFragment.isHidden()) {
            transaction.hide(processingFragment);
        }
        transaction.commit();

    }

    private void setSelectionForLoadedFragment() {
        Fragment cameraFragment = fragmentManager.findFragmentByTag(
                Constants.CAMERA_FRAGMENT
        );
        Fragment processingFragment = fragmentManager.findFragmentByTag(
                Constants.IMAGE_PROCESSING
        );
        Fragment settingsFragment = fragmentManager.findFragmentByTag(
                Constants.SETTINGS_FRAGMENT
        );
        if (cameraFragment != null && !cameraFragment.isHidden()) {
            cameraItem.setChecked(true);
        }
        if (processingFragment != null && !processingFragment.isHidden()) {
            galleryItem.setChecked(true);
        }
        if (settingsFragment != null && !settingsFragment.isHidden()) {
            settingItem.setChecked(true);
        }
    }

    private void filePickerObserver() {
        filePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        onResultFound(result.getData().getData()); // same as camera
                    }
                });
    }

    private void observers(){

        cameraViewModel.getLoadRequestFromCameraFragment().observe(this, this::onResultFound);

        dashViewModel.getProcessingState().observe(this, state-> {

            if (state == null) {
                activityDashBinding.progressStatusView.hideProgressStatus(false);
                return; // Exit the observer, as there's no state to process yet.
            }

            switch (state) {
                case ProcessingState.CurrentProgress currentProgress ->{

                    activityDashBinding.progressStatusView.setClickable(false);
                    activityDashBinding.progressStatusView.setEnabled(false);
                    activityDashBinding.progressStatusView.setFocusable(false);

                    activityDashBinding.progressStatusView.progressStatusUpdateText(
                        currentProgress.getTitle(),
                        currentProgress.getMessage(),
                        currentProgress.getPercentage()
                    );

                    currentProgress.getHideEnabled();
                }
                case ProcessingState.Issues issues -> {
                    boolean issueHideEnabled = dashViewModel
                            .getUserSettings()
                            .getUiSettings()
                            .getAutoHideCompleteStatus();

                    List<String> issueList = issues.getFailedModules();

                    if (issueList.size() > 1) {

                        activityDashBinding.progressStatusView.requestFocus();

                        ErrorListDialog errorListDialog = new ErrorListDialog(
                                this, issueList
                        );

                        activityDashBinding.progressStatusView.setClickable(true);
                        activityDashBinding.progressStatusView.setEnabled(true);
                        activityDashBinding.progressStatusView.setFocusable(true);

                        activityDashBinding.progressStatusView.setOnClickListener(
                                v -> errorListDialog.show()
                        );

                        activityDashBinding.progressStatusView.progressStatusUpdateText(
                                "Multiple errors occurred!",
                                "Click to see details.",
                                -1
                        );

                    } else if (issueList.size() == 1) {
                        activityDashBinding.progressStatusView.requestFocus();

                        activityDashBinding.progressStatusView.setClickable(false);
                        activityDashBinding.progressStatusView.setEnabled(false);
                        activityDashBinding.progressStatusView.setFocusable(false);


                        activityDashBinding.progressStatusView.progressStatusUpdateText(
                                "An error occurred!",
                                issueList.get(0),
                                -1
                        );
                    }

                    activityDashBinding.progressStatusView.hideProgressStatus(issueHideEnabled);

                }
                case ProcessingState.CompletedProgress completedProgress ->{
                        activityDashBinding.progressStatusView.progressStatusUpdateText(
                                completedProgress.getTitle(),
                                "Click on the image to manage.",
                                100
                        );
                        activityDashBinding.progressStatusView.hideProgressStatus(
                                dashViewModel
                                        .getUserSettings()
                                        .getUiSettings()
                                        .getAutoHideCompleteStatus()
                        );
                }
                default -> {
                }
            }
        });
        dashViewModel.getShowProgressEvent().observe(this, runnable -> {
            // this is where process button is run
            activityDashBinding.toolbarTitle.setVisibility(View.GONE);
            activityDashBinding.progressStatusView.activateProgressStatus();
            runnable.run();
        });
        dashViewModel.isAnyTaskRunning().observe(this, isRunning-> {
            isAnyTaskRunning = isRunning;
        });
        settingsViewModel.getSettingsSaved().observe(this, saved -> {

            if (saved!=null) {
                if (saved) {
                    Toast.makeText(this, "Settings Saved", Toast.LENGTH_SHORT).show();
                }
                else {
                    Toast.makeText(
                            this,
                            "Failed to save in local storage!",
                            Toast.LENGTH_SHORT
                    ).show();
                    settingsViewModel.getSettingsSaved().setValue(null);
                }
            }
        });
        settingsViewModel.getExecuteRestart().observe(this, execute -> {
            Log.i(TAG, "observers getExecuteRestart: "+execute);
            if (execute!=null && execute) {
                closeOrRestartApplication(true);
            }
        });
    }
    private void closeOrRestartApplication(Boolean isRestart) {
        ServiceRepository.INSTANCE.stopAndUnbindService(this.getApplicationContext());
        if (isRestart) {
            Intent intent = getPackageManager().getLaunchIntentForPackage(getPackageName());

            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finishAffinity();
            } else {
                Log.e("AppControl", "Could not find launch intent for restart.");
            }

        } else {
            finishAffinity();
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        //TODO() May need to close threads
    }
    @Override
    public void onResume() {
        super.onResume();
        //dashViewModel.fetchSettings(); //TODO() verify works
    }
    private void onResultFound(Uri uri) {
        activityDashBinding.bottomNavigation.setSelectedItemId(R.id.nav_gallery);
        activityDashBinding.progressStatusView.showProgressStatusView(() -> {
            Log.i(TAG, "onResultFound: Fade-in finished, now starting next operation...");
            dashViewModel.loadNewImage(uri);
        });
    }


    private void viewFullScreenImage (LinkedHashMap<String, String> processedOutputs) {

        Intent intent = new Intent(this, ViewImage.class);
        Bundle bundle = new Bundle();

        bundle.putSerializable("image_hashmap", processedOutputs);
        //intent.putExtra("originalImage", dashViewModel.getOriginalImagePath()); //TODO()

        intent.putExtras(bundle);

        startActivity(intent);
    }

    private void statsAndVibrateDevice(Boolean vibrationEnabled) {
        if (vibrationEnabled) {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            v.vibrate(VibrationEffect.createOneShot(
                    200,
                    VibrationEffect.DEFAULT_AMPLITUDE
            ));
        }
    }
}