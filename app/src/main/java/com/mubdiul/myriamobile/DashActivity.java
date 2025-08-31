package com.mubdiul.myriamobile;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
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
import com.mubdiul.myriamobile.utility.AnimationHelpers;
import com.mubdiul.myriamobile.utility.ErrorListDialog;
import com.mubdiul.myriamobile.utility.ProcessingState;
import com.mubdiul.myriamobile.view_models.CameraState;
import com.mubdiul.myriamobile.view_models.DashViewModelStateFactory;
import com.mubdiul.myriamobile.view_models.DashViewModelV2;

import java.util.LinkedHashMap;
import java.util.List;

public class DashActivity extends AppCompatActivity {

    final private String TAG = "DashActivity";

    // The image capture and processing view was previously in this activity. now they are in
    // their own fragment with their own operation logic
    private ActivityDashBinding activityDashBinding;
    private ActivityResultLauncher<Intent> filePickerLauncher;
    private DashViewModelV2 dashViewModel;
    private final FragmentManager fragmentManager
            = getSupportFragmentManager();
    //to prevent user from interacting while app doing some heavy work in background

    //for progress status rest
    private final Handler resetHandler = new Handler(Looper.getMainLooper());
    private final Runnable resetRunnable = this::resetProgressStatusFadeOut;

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

        }

        buttonListeners();
        //viewmodel and image loading (android) result observers
        observers();
    }

    private void buttonListeners() {
        activityDashBinding.settingButton.setOnClickListener(view -> {
            Intent intent = new Intent(DashActivity.this, SettingsActivity.class);
            startActivity(intent);
        });
        //will launch default camera when camera image button pressed
        //this will get an URI (will be stored inside App's data storage /MyRIACaptured)
        //once camera button is pressed
        activityDashBinding.cameraButton.setOnClickListener(view -> {
            toggleCameraFragment();
            //dashViewModel.getCameraUri();
        });  // then we will observe

        //will launch file opener when choose image button pressed
        //we don't need to generate an URI since the picked stored image already have one.
        activityDashBinding.chooseImageButton.setOnClickListener(v -> {

            switchToImageProcessingFragment();

            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("image/*");
            filePickerLauncher.launch(intent); // so we just pass the intent which contains the URI
        });
    }


    private void toggleCameraFragment() {

        Fragment cameraFragment = fragmentManager.findFragmentByTag(UserSettings.CAMERA_FRAGMENT);
        Fragment processingFragment = fragmentManager.findFragmentByTag(UserSettings.IMAGE_PROCESSING);

        FragmentTransaction transaction = fragmentManager.beginTransaction();

        if (cameraFragment == null) {
            Log.i(TAG, "toggleCameraFragment: "+cameraFragment);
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
            dashViewModel.getCameraState().setValue(CameraState.START); // Start camera
        } else {
            transaction.hide(cameraFragment).show(processingFragment);
            dashViewModel.getCameraState().setValue(CameraState.STOP); // Start camera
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
            dashViewModel.getCameraState().setValue(CameraState.STOP); // Start camera
        }

        transaction.show(processingFragment);
        transaction.commit();
    }

    private void observers(){

        dashViewModel.getSwitchToImageProcessingFragment().observe(this, isImageProcessing -> {
            if (isImageProcessing) {
                switchToImageProcessingFragment();
                dashViewModel.resetSwitchFlag(); // prevent repeated switching
            }
            // don't really need to toggle to camera from here. but possible if needed
        });

        //File Picker
        filePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        onResultFound(result.getData().getData()); // same as camera
                    }
                });

        dashViewModel.getProcessingState().observe(this, state-> {

            switch (state) {
                case ProcessingState.CurrentProgress currentProgress -> progressStatusUpdateText(
                        currentProgress.getTitle(),
                        currentProgress.getMessage(),
                        currentProgress.getPercentage(),
                        currentProgress.getHideEnabled()
                );
                case ProcessingState.Issues issues -> {
                    boolean issueHideEnabled =
                            UserSettings.INSTANCE.getUiSettings().getAutoHideCompleteStatus();

                    List<String> issueList = issues.getFailedModules();

                    if (issueList.size() > 1) {

                        activityDashBinding.processStatusLinearLayout.requestFocus();

                        ErrorListDialog errorListDialog = new ErrorListDialog(
                                this, issueList
                        );

                        activityDashBinding.processStatusLinearLayout.setOnClickListener(
                                v -> errorListDialog.show()
                        );


                        progressStatusUpdateText(
                                "Multiple errors occurred!",
                                "Click to see details.",
                                -1,
                                issueHideEnabled
                        );

                    } else if (issueList.size() == 1) {
                        activityDashBinding.processStatusLinearLayout.requestFocus();

                        progressStatusUpdateText(
                                "An error occurred!",
                                issueList.get(0),
                                -1,
                                issueHideEnabled
                        );
                    }
                }
                case ProcessingState.CompletedProgress completedProgress ->
                        progressStatusUpdateText(
                                completedProgress.getTitle(),
                                null,
                                100,
                                UserSettings.INSTANCE.getUiSettings().getAutoHideCompleteStatus()
                        );
                default -> {
                }
            }
        });
        dashViewModel.getShowProgressEvent().observe(this, runnable -> {
            resetProgressStatusView();
            runnable.run();
        });
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
    }
    @Override
    public void onResume()
    {
        super.onResume();
        //dashViewModel.fetchSettings(); //TODO() verify works
    }

    private void onResultFound(Uri uri) {
        showProgressStatusView(() -> {
            Log.i(TAG, "Fade-in finished, now starting next operation...");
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
    private void progressStatusUpdateText(
            String mainProcessText,
            @Nullable String subProcessText,
            float percentage,
            boolean enableHide
    ) {
        resetHandler.removeCallbacks(resetRunnable);

        if (percentage <= 0f) {
            activityDashBinding.progressPercentage.setText(null);
            activityDashBinding.linearProgressStatus.setProgress(0);

            activityDashBinding.progressPercentage.setVisibility(View.INVISIBLE);
            activityDashBinding.linearProgressStatus.setVisibility(View.INVISIBLE);
        }
        else {
            activityDashBinding.progressPercentage.setText(
                    getResources().getString(
                            R.string.progress_percentage,
                            percentage
                    ));

            activityDashBinding.linearProgressStatus.setProgress((int) percentage);
        }
        if (!mainProcessText.isBlank()) {
            AnimationHelpers.INSTANCE.animateTextRoll(
                    activityDashBinding.processStatus,
                    mainProcessText,
                    20
            );
        }

        if (subProcessText == null) {
            activityDashBinding.processProgressStatus.setVisibility(View.INVISIBLE);
        }
        else if (!subProcessText.isBlank()) {
            activityDashBinding.processProgressStatus.setVisibility(View.VISIBLE);
            AnimationHelpers.INSTANCE.animateTextRoll(
                    activityDashBinding.processProgressStatus,
                    subProcessText,
                    50
            );
        }
        if (enableHide) {
            resetHandler.postDelayed(resetRunnable, 6000);
        } else {
            resetHandler.removeCallbacks(resetRunnable);
        }
    }
    private void resetProgressStatusView(){

        activityDashBinding.processStatusLinearLayout.clearFocus();
        activityDashBinding.processStatusLinearLayout.setOnClickListener(null);

        activityDashBinding.processStatus.setText(null);
        activityDashBinding.processStatus.setVisibility(View.VISIBLE);

        activityDashBinding.processProgressStatus.setText(null);
        activityDashBinding.processProgressStatus.setVisibility(View.VISIBLE);

        activityDashBinding.linearProgressStatus.setProgress(0);
        activityDashBinding.linearProgressStatus.setVisibility(View.VISIBLE);

        activityDashBinding.progressPercentage.setText(null);
        activityDashBinding.progressPercentage.setVisibility(View.VISIBLE);

    }


    //ANIMATION

    private void resetProgressStatusFadeOut() {

        Animation fadeOut = AnimationUtils.loadAnimation(
                activityDashBinding.linearProgressStatus.getContext(), R.anim.fade_out);

        activityDashBinding.linearProgressStatus.startAnimation(fadeOut);

        fadeOut.setAnimationListener(new Animation.AnimationListener() {

            @Override public void onAnimationStart(Animation animation) { }
            @Override public void onAnimationRepeat(Animation animation) { }

            @Override public void onAnimationEnd(Animation animation) {
                resetProgressStatusView();
            }
        });
    }
    private void showProgressStatusView(Runnable onFadeInComplete) {

        resetProgressStatusView();

        activityDashBinding.processStatusLinearLayout.setVisibility(View.VISIBLE);

        Animation fadeIn = AnimationUtils.loadAnimation(this, R.anim.fade_in);
        activityDashBinding.processStatusLinearLayout.startAnimation(fadeIn);

        fadeIn.setAnimationListener(new Animation.AnimationListener() {
            @Override public void onAnimationStart(Animation animation) { }
            @Override public void onAnimationRepeat(Animation animation) { }

            @Override public void onAnimationEnd(Animation animation) {
                if (onFadeInComplete != null) {
                    onFadeInComplete.run();
                }
            }
        });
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