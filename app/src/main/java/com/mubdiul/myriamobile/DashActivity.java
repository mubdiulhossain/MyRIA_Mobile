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
import android.view.View;
import android.widget.PopupMenu;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.view.menu.MenuBuilder;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.ViewModelProvider;

import com.mubdiul.myriamobile.databinding.ActivityDashBinding;
import com.mubdiul.myriamobile.fragments.CameraFragment;
import com.mubdiul.myriamobile.fragments.ImageProcessingFragment;
import com.mubdiul.myriamobile.models.UserSettings;
import com.mubdiul.myriamobile.repository.FileHandlingRepository;
import com.mubdiul.myriamobile.repository.PythonRepository;
import com.mubdiul.myriamobile.repository.Res50UNetRepository;
import com.mubdiul.myriamobile.utility.ErrorListDialog;
import com.mubdiul.myriamobile.utility.ProcessingState;
import com.mubdiul.myriamobile.view_models.CameraState;
import com.mubdiul.myriamobile.view_models.CameraViewModel;
import com.mubdiul.myriamobile.view_models.DashViewModelStateFactory;
import com.mubdiul.myriamobile.view_models.DashViewModelV2;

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
    private final FragmentManager fragmentManager
            = getSupportFragmentManager();
    //to prevent user from interacting while app doing some heavy work in background

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        activityDashBinding = ActivityDashBinding.inflate(getLayoutInflater());
        setContentView(activityDashBinding.getRoot());

        FileHandlingRepository fileHandlingRepository =
                FileHandlingRepository.Companion.getInstance(getApplicationContext());

        DashViewModelStateFactory dashViewModelFactory =
                new DashViewModelStateFactory(
                    fileHandlingRepository,
                    PythonRepository.INSTANCE,
                    Res50UNetRepository.INSTANCE
                );

        dashViewModel = new ViewModelProvider(
                this,
                dashViewModelFactory
        ).get(DashViewModelV2.class);

        cameraViewModel = new ViewModelProvider(this).get(CameraViewModel.class);


        if (savedInstanceState == null) {
            CameraFragment cameraFragment = new CameraFragment();
            ImageProcessingFragment processingFragment = new ImageProcessingFragment();

            fragmentManager.beginTransaction()
                    .add(R.id.fragmentContainer, cameraFragment, UserSettings.CAMERA_FRAGMENT)
                    .hide(cameraFragment) // Hide after camera initialized
                    .commitNow(); // Camera attaches safely

            fragmentManager.beginTransaction()
                    .add(R.id.fragmentContainer, processingFragment, UserSettings.IMAGE_PROCESSING)
                    .commitNow();
            activityDashBinding.bottomNavigation.getMenu().findItem(R.id.nav_gallery).setChecked(true);

        }

        setupViewListeners();
        observers(); //viewmodel and image loading (android) result observers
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

        popup.setOnMenuItemClickListener(subItem -> {
            if (subItem.getItemId() == R.id.action_camera) {
                toggleCameraFragment();
                return true;
            }
            else if (subItem.getItemId() == R.id.action_gallery) {
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.setType("image/*");
                filePickerLauncher.launch(intent);
                return true;
            }
            return false;
        });

        activityDashBinding.bottomNavigation.setOnItemSelectedListener(item -> {

            int id = item.getItemId();
            //toggleCameraFragment();

            if (id == R.id.nav_load) {
                popup.show();
                return true;

            } else if (id == R.id.nav_gallery) {
                switchToImageProcessingFragment();
                return true;

            } else if (id == R.id.nav_settings) {
                startActivity(new Intent(DashActivity.this, SettingsActivity.class));
                return true;
            }
            return false;
        });
    }

    private void toggleCameraFragment() {

        //TODO() optimization may be possible by refactoring the bellow inits
        Fragment cameraFragment = fragmentManager.findFragmentByTag(UserSettings.CAMERA_FRAGMENT);
        Fragment processingFragment = fragmentManager.findFragmentByTag(UserSettings.IMAGE_PROCESSING);

        FragmentTransaction transaction = fragmentManager.beginTransaction();

        if (cameraFragment == null) {

            cameraFragment = new CameraFragment();
            transaction.add(R.id.fragmentContainer, cameraFragment, UserSettings.CAMERA_FRAGMENT)
                    .show(cameraFragment);
        }
        else if (cameraFragment.isHidden()) {
            transaction.show(cameraFragment);
        }

        if (processingFragment == null) {
            // First time: create ImageProcessingFragment
            processingFragment = new ImageProcessingFragment();
            transaction.add(R.id.fragmentContainer, processingFragment, UserSettings.IMAGE_PROCESSING);
        }

        // Toggle logic
        if (cameraFragment.isHidden()) {
            transaction.hide(processingFragment).show(cameraFragment);
            cameraViewModel.getCameraState().setValue(CameraState.START); // Start camera
        } else {
            transaction.hide(cameraFragment).show(processingFragment);
            cameraViewModel.getCameraState().setValue(CameraState.STOP); // Start camera
        }
        transaction.commit();
    }

    private void switchToImageProcessingFragment() {

        Fragment cameraFragment = fragmentManager.findFragmentByTag(
                UserSettings.CAMERA_FRAGMENT
        );
        Fragment processingFragment = fragmentManager.findFragmentByTag(
                UserSettings.IMAGE_PROCESSING
        );

        FragmentTransaction transaction = fragmentManager.beginTransaction();

        if (processingFragment == null) {

            processingFragment = new ImageProcessingFragment();
            transaction.add(
                R.id.fragmentContainer,
                processingFragment,
                UserSettings.IMAGE_PROCESSING
            );
        }

        if (cameraFragment != null) {
            transaction.hide(cameraFragment);
            cameraViewModel.getCameraState().setValue(CameraState.STOP); // Start camera
        }

        transaction.show(processingFragment);
        transaction.commit();

    }

    private void observers(){
        //File Picker
        filePickerLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    onResultFound(result.getData().getData()); // same as camera
                }
            });

        cameraViewModel.getLoadRequestFromCameraFragment().observe(this, this::onResultFound);

        dashViewModel.getProcessingState().observe(this, state-> {
            switch (state) {
                case ProcessingState.CurrentProgress currentProgress ->{

                        activityDashBinding.progressStatusView.progressStatusUpdateText(
                            currentProgress.getTitle(),
                            currentProgress.getMessage(),
                            currentProgress.getPercentage()
                        );
                    currentProgress.getHideEnabled();
                }
                case ProcessingState.Issues issues -> {
                    boolean issueHideEnabled =
                            UserSettings.INSTANCE.getUiSettings().getAutoHideCompleteStatus();

                    List<String> issueList = issues.getFailedModules();

                    if (issueList.size() > 1) {

                        activityDashBinding.progressStatusView.requestFocus();

                        ErrorListDialog errorListDialog = new ErrorListDialog(
                                this, issueList
                        );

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
                                null,
                                100
                        );
                        activityDashBinding.progressStatusView.hideProgressStatus(
                                UserSettings.INSTANCE.getUiSettings().getAutoHideCompleteStatus()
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
        Log.i(TAG, "onResultFound: ran");
        //switchToImageProcessingFragment();

        activityDashBinding.bottomNavigation.setSelectedItemId(R.id.nav_gallery);
        activityDashBinding.bottomNavigation.getMenu().findItem(R.id.nav_gallery).setChecked(true);

        activityDashBinding.progressStatusView.showProgressStatusView(() -> {
            Log.i(TAG, "onResultFound: Fade-in finished, now starting next operation...");
            dashViewModel.loadPreprocessOriginal(uri);
        });
    }


    private void viewFullScreenImage (LinkedHashMap<String, String> processedOutputs) {

        Intent intent = new Intent(this, ViewImage.class);
        Bundle bundle = new Bundle();

        bundle.putSerializable("image_hashmap", processedOutputs);
        intent.putExtra("originalImage", dashViewModel.getOriginalImagePath()); //TODO()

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