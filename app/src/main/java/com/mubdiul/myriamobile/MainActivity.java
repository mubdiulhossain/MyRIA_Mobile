package com.mubdiul.myriamobile;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.ActivityCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.mubdiul.myriamobile.databinding.ActivityMainBinding;
import com.mubdiul.myriamobile.models.UserSettings;
import com.mubdiul.myriamobile.repository.ServiceRepository;
import com.mubdiul.myriamobile.utility.Constants;
import com.mubdiul.myriamobile.utility.ProcessingState;
import com.mubdiul.myriamobile.view_models.MainViewModel;
import com.mubdiul.myriamobile.view_models.MainViewModelFactory;

public class MainActivity extends AppCompatActivity {

    private static final int WRITE_PERMISSION = 101;
    private ActivityMainBinding activityMainBinding;
    private MainViewModel mainViewModel;
    private final String TAG = "MainActivity";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        activityMainBinding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(activityMainBinding.getRoot());
        activityMainBinding.loadingTextInfo.setText(R.string.checking_permission);
        
        checkPermissionsAndInit();
        getOnBackPressedDispatcher().addCallback(this, onBackPressedCallback);
    }
    private final OnBackPressedCallback onBackPressedCallback
            = new OnBackPressedCallback(true) {
        @Override
        public void handleOnBackPressed() {
            requestExit();
        }
    };
    private void requestExit() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Confirm exit?")
                .setMessage("Are you sure you want to exit?")
                .setPositiveButton("Exit", (dialog, which) -> {
                    ServiceRepository.INSTANCE.stopAndUnbindService(this.getApplicationContext());
                    finishAffinity();
                })
                .setNegativeButton("Cancel", (dialog, which) -> {
                    dialog.dismiss();
                })
                .show();
    }

    private void checkPermissionsAndInit() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            if (checkCallingOrSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED ||
                    checkCallingOrSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(
                        this,
                        permissions(),
                        WRITE_PERMISSION
                );

                progressIssue(getString(R.string.permission_required_error));
                return;
            }
        }
        requestNotificationPermissionOrInit();
    }
    private void requestNotificationPermissionOrInit() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkCallingOrSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(
                        this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS},
                        Constants.NOTIFICATION_ID
                );
                return;
            }
        }
        init();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == WRITE_PERMISSION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                requestNotificationPermissionOrInit();
            } else {
                progressIssue(getString(R.string.permission_required_error));
            }
        } else if (requestCode == Constants.NOTIFICATION_ID) {
            init();
        }
    }

    private void init() {

        activityMainBinding.circularProgressIndicator.setVisibility(View.VISIBLE);
        activityMainBinding.loadingTextInfo.setText(R.string.loading);
        activityMainBinding.progressText.setText(
                String.format(getString(R.string.progress_percentage), 0f)
        );
        ServiceRepository serviceRepository = ServiceRepository.INSTANCE;
        serviceRepository.bindService(this.getApplicationContext());

        mainViewModel = new ViewModelProvider(
                this,
                new MainViewModelFactory(serviceRepository)
        ).get(MainViewModel.class);

        mainViewModel.isServiceReady().observe(this, isReady -> {
            Log.i(TAG, "init: isReady:"+isReady);
            if (isReady) {
                attachObservers();

                mainViewModel.loadModules();
            }
        });
    }

    public void attachObservers() {
        mainViewModel.getProcessingState().observe(this, state -> {
            if (state == null) {
                return;
            }
            switch (state) {
                case ProcessingState.CurrentProgress currentProgress -> {
                    activityMainBinding.loadingTextInfo.setText(currentProgress.getTitle());
                    activityMainBinding.progressText.setText(
                            String.format(getString(R.string.progress_percentage), currentProgress.getPercentage())
                    );
                }
                case ProcessingState.Issues issues -> {
                    activityMainBinding.circularProgressIndicator.setVisibility(View.GONE);
                    activityMainBinding.progressText.setVisibility(View.GONE);
                    activityMainBinding.loadingTextInfo.setVisibility(View.VISIBLE);
                    activityMainBinding.progressText.setText(null);
                    activityMainBinding.loadingTextInfo.setText(issues.getFailedModules().get(0));
                }
                case ProcessingState.CompletedProgress completedProgress -> {
                    progressDone(completedProgress.getTitle());
                    startActivity(new Intent(MainActivity.this, DashActivity.class));
                    finish();
                }
                default -> {
                }
            }
        });

        mainViewModel.getDarkMode().observe(this, mode -> {
            if (mode == AppCompatDelegate.getDefaultNightMode()) return;
            AppCompatDelegate.setDefaultNightMode(
                    UserSettings.INSTANCE.getUiSettings().getDarkModeConfig()
            );
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
    }

    public static String[] storage_permissions = {
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
            Manifest.permission.READ_EXTERNAL_STORAGE
    };

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    public static String[] storage_permissions_33 = {
            Manifest.permission.READ_MEDIA_IMAGES
    };

    public static String[] permissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return storage_permissions_33;
        } else {
            return storage_permissions;
        }
    }

    private void progressDone(String text) {
        activityMainBinding.loadingTextInfo.setText(text);
        activityMainBinding.progressText.setText(
                String.format(getString(R.string.progress_percentage), 100f)
        );
    }

    private void progressIssue(String text) {
        activityMainBinding.loadingTextInfo.setText(text);
        activityMainBinding.progressText.setText(
                String.format(getString(R.string.progress_percentage), 0f)
        );
        activityMainBinding.circularProgressIndicator.setVisibility(View.INVISIBLE);
    }
}