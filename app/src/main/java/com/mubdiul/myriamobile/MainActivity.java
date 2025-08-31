package com.mubdiul.myriamobile;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.ActivityCompat;
import androidx.lifecycle.ViewModelProvider;

import com.mubdiul.myriamobile.databinding.ActivityMainBinding;
import com.mubdiul.myriamobile.models.UserSettings;
import com.mubdiul.myriamobile.repository.FileHandlingRepository;
import com.mubdiul.myriamobile.utility.ProcessingState;
import com.mubdiul.myriamobile.view_models.MainViewModel;
import com.mubdiul.myriamobile.view_models.MainViewModelFactory;

public class MainActivity extends AppCompatActivity {

    private static final int WRITE_PERMISSION = 101;
    private MainViewModel mainViewModel;
    private ActivityMainBinding activityMainBinding;
    final private String TAG = "MainActivity";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Log.i(TAG, "onCreate: Check Skipped Before init()");
        activityMainBinding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(activityMainBinding.getRoot());
        activityMainBinding.loadingTextInfo.setText(R.string.checking_permission);

        checkPermissionsAndInit(); //checks and ask android read/write permissions if necessary
    }

    private void checkPermissionsAndInit() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            init();
            return;
        }

        if (checkCallingOrSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED ||
                checkCallingOrSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {

            ActivityCompat.requestPermissions(
                    this,
                    permissions(),
                    WRITE_PERMISSION
            );

            progressIssue(getString(R.string.permission_required_error));

        } else {
            init();
        }
    }
    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == WRITE_PERMISSION) {
            if (permissions[0].equals(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                if (grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    init();
                }
                else {
                    progressIssue(getString(R.string.permission_required_error));
                    finish();
                }
            }
        }
    }
    private void init()
    {
        activityMainBinding.circularProgressIndicator.setVisibility(View.VISIBLE);
        activityMainBinding.loadingTextInfo.setText(R.string.loading);
        activityMainBinding.progressText.setText(
                String.format(
                        getString(R.string.progress_percentage),
                        0f
                ));

        //repository init. all are singleton so only need to init once (application wide).
        // The context must be application context (not activity, to prevent memory leaks)

        FileHandlingRepository fileHandlingRepository =
                FileHandlingRepository.Companion.getInstance(getApplicationContext());

        //no need to pass PythonRepository, since its a kotlin object and python is initiated,
        // it can access other python module inside view model,
        // e.g., PythonRepository.initAndroidPythonHandler()

        MainViewModelFactory mainViewModelFactory =
                new MainViewModelFactory(
                        fileHandlingRepository
                );
        mainViewModel = new ViewModelProvider(
                this,
                mainViewModelFactory
        ).get(MainViewModel.class);
        activityMainBinding.circularProgressIndicator.setVisibility(View.VISIBLE);
        mainViewModel.initProcessingModules();
        observeHandlerProgress();
    }

    private void observeHandlerProgress()
    {

        mainViewModel.getDarkMode().observe(this, darkConfig-> {

            if (darkConfig == AppCompatDelegate.getDefaultNightMode()){
                return;
            }
            AppCompatDelegate.setDefaultNightMode(
                    UserSettings.INSTANCE.getUiSettings().getDarkModeConfig()
            );

            /*applyThemeWithFade(
                    ((ViewGroup) this.findViewById(android.R.id.content)).getChildAt(0)
            );*/
        });

        mainViewModel.getProcessingState().observe(this, state-> {
            switch (state) {
                case ProcessingState.CurrentProgress currentProgress -> {
                    activityMainBinding.loadingTextInfo.setText(currentProgress.getTitle());

                    activityMainBinding.progressText.setText(
                            String.format(
                                    getString(R.string.progress_percentage),
                                    currentProgress.getPercentage()
                            ));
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

                    startActivity(
                            new Intent(MainActivity.this, DashActivity.class
                            ));
                    finish();
                }
                default -> {
                }
            }
        });
    }
    public void applyThemeWithFade(final View root) {
        //final View root = ((ViewGroup) this.findViewById(android.R.id.content)).getChildAt(0);
        if (root != null) {
            root.animate()
                    .alpha(0f) // fade out
                    .setDuration(500)
                    .withEndAction(() -> {
                        // Switch theme
                        AppCompatDelegate.setDefaultNightMode(
                                UserSettings.INSTANCE.getUiSettings().getDarkModeConfig()
                        );

                        // Immediately reset alpha and fade in
                        root.setAlpha(0f);
                        root.animate()
                                .alpha(1f)
                                .setDuration(500)
                                .start();
                    })
                    .start();
        }
    }

    public static String[] storage_permissions = {
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
            android.Manifest.permission.READ_EXTERNAL_STORAGE
    };

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    public static String[] storage_permissions_33 = {
            android.Manifest.permission.READ_MEDIA_IMAGES
    };

    public static String[] permissions() {
        String[] p;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            p = storage_permissions_33;
        } else {
            p = storage_permissions;
        }
        return p;
    }
    private void progressDone(String text)
    {
        activityMainBinding.loadingTextInfo.setText(text);
        activityMainBinding.progressText.setText(
                String.format(
                        getString(R.string.progress_percentage),
                        100f
                ));
    }
    private void progressIssue(String text)
    {
        activityMainBinding.loadingTextInfo.setText(text);
        activityMainBinding.progressText.setText(
                String.format(
                        getString(R.string.progress_percentage),
                        0f
                ));
        activityMainBinding.circularProgressIndicator.setVisibility(View.INVISIBLE);
    }
}