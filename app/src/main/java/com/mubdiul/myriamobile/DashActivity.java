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
import android.widget.Toast;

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
import com.mubdiul.myriamobile.repository.FileHandlingRepository;
import com.mubdiul.myriamobile.utility.AnimationHelpers;
import com.mubdiul.myriamobile.utility.ErrorListDialog;
import com.mubdiul.myriamobile.utility.ProcessingState;
import com.mubdiul.myriamobile.view_models.DashViewModel;
import com.mubdiul.myriamobile.view_models.DashViewModelFactory;

import java.util.LinkedHashMap;
import java.util.List;

public class DashActivity extends AppCompatActivity {

    final private String TAG = "DashActivity";

    // The image capture and processing view was previously in this activity. now they are in
    // their own fragment with their own operation logic
    private static final String IMAGE_PROCESSING_TAG = "IMAGE_PROCESSING_FRAGMENT_TAG";
    private static final String CAMERA_FRAGMENT_TAG = "CAMERA_FRAGMENT_TAG";

    private ActivityDashBinding activityDashBinding;
    private ActivityResultLauncher<Uri> cameraLauncher;
    private ActivityResultLauncher<Intent> filePickerLauncher;
    private DashViewModel dashViewModel;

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

        DashViewModelFactory dashViewModelFactory =
                new DashViewModelFactory(fileHandlingRepository);

        dashViewModel = new ViewModelProvider(
                this,
                dashViewModelFactory
        ).get(DashViewModel.class);


        if (savedInstanceState == null) {

            getSupportFragmentManager().beginTransaction()
                    //.add(R.id.fragmentContainer, new ImageProcessingFragment(), IMAGE_PROCESSING_TAG)
                    .add(R.id.fragmentContainer, new CameraFragment(), CAMERA_FRAGMENT_TAG)
                    //.hide(ObjectsCompat.requireNonNull(getSupportFragmentManager().findFragmentByTag(CAMERA_FRAGMENT_TAG)))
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
            switchToCameraFragment();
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

/*    private void initCameraFragment() {
        getSupportFragmentManager().beginTransaction()
                .add(R.id.fragmentContainer, new CameraFragment(), CAMERA_FRAGMENT_TAG)
                .commit();
    }

    private void initImageProcessingFragment() {
        getSupportFragmentManager().beginTransaction()
                .add(R.id.fragmentContainer, new ImageProcessingFragment(), IMAGE_PROCESSING_TAG)
                .commit();
    }*/

    public void switchToCameraFragment() {
        FragmentManager fragmentManager = getSupportFragmentManager();
        FragmentTransaction transaction = fragmentManager.beginTransaction();

        Fragment currentFragment = fragmentManager.findFragmentByTag(IMAGE_PROCESSING_TAG);
        Fragment cameraFragment = fragmentManager.findFragmentByTag(CAMERA_FRAGMENT_TAG);

        if (currentFragment != null) {
            transaction.hide(currentFragment);
        }

        if (cameraFragment != null) {
            transaction.show(cameraFragment);
        }

        transaction.commit();
    }

    public void switchToImageProcessingFragment() {
        FragmentManager fragmentManager = getSupportFragmentManager();
        FragmentTransaction transaction = fragmentManager.beginTransaction();

        Fragment currentFragment = fragmentManager.findFragmentByTag(CAMERA_FRAGMENT_TAG);
        Fragment imageProcessingFragment = fragmentManager.findFragmentByTag(IMAGE_PROCESSING_TAG);

        if (currentFragment != null) {
            transaction.hide(currentFragment);
        }

        if (imageProcessingFragment != null) {
            transaction.show(imageProcessingFragment);
        }

        transaction.commit();
    }

    private void observers(){
        dashViewModel.getPathsReady().observe(this, ready -> {
            if (ready != null) {
                if (ready) {
                    dashViewModel.fetchSettings();
                }
                else {
                    // Failed, show error instead of closing
                    Toast.makeText(
                            this,
                            "Unable to create feature folders.", Toast.LENGTH_LONG
                    ).show();

                    finish();
                }
            }
        });
        //Camera Launcher
        cameraLauncher = registerForActivityResult(
                new ActivityResultContracts.TakePicture(),
                result -> {
                    if (result) {
                        Uri uri = dashViewModel.getCameraUriLiveData().getValue();
                        if (uri!=null){ // i don't know if null check matters here but just in case
                            onResultFound(uri);
                        }
                    }
                });

        //File Picker
        filePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        onResultFound(result.getData().getData()); // same as camera
                    }
                });
        // Observe camera URI
        dashViewModel.getCameraUriLiveData().observe(this, uri -> {
            if (uri != null) {
                cameraLauncher.launch(uri); // launch camera with URI from repo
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
                    boolean issueHideEnabled = dashViewModel.getIssuesHideEnabled();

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
                                dashViewModel.getCompletedHideEnabled()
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
        //TODO() utility.deleteSavedImage(imagesSavedToBeDeletedFromStorage);
        super.onDestroy();
    }
    @Override
    public void onResume()
    {
        super.onResume();
        dashViewModel.fetchSettings(); //TODO() verify works
    }

    private void onResultFound(Uri uri) {
        showProgressStatusView(() -> {
            Log.i(TAG, "Fade-in finished, now starting next operation...");
            dashViewModel.loadAndPreprocessChosenImage(uri);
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

        if (percentage < 0) {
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