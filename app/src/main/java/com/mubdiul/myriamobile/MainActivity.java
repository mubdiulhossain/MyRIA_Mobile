package com.mubdiul.myriamobile;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

import androidx.annotation.RequiresApi;
import androidx.core.app.ActivityCompat;

import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import com.mubdiul.myriamobile.utility.Utility;

public class MainActivity extends Activity {

    private static final int WRITE_PERMISSION = 101;
    private Utility utility;
    final private String TAG = "MainActivity";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        //setContentView(R.layout.custom_progress_bar);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        {
            init();
        }
        else
        {
            if (this.checkCallingOrSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED ||
                    this.checkCallingOrSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            {
                ActivityCompat.requestPermissions(MainActivity.this,
                        permissions(),
                        WRITE_PERMISSION);

                Toast.makeText(MainActivity.this, "Permission required to use this application", Toast.LENGTH_SHORT).show();
            }
            else
            {
                init();
            }
        }
    }

    private void init()
    {
        utility = new Utility();
        if (!Python.isStarted()) {
            Python.start(new AndroidPlatform(MainActivity.this));
        }

        createMaskSettingsIfNotExists();
        configureImageSettings();

        Intent intent = new Intent(MainActivity.this, DashActivity.class);
        startActivity(intent);

        finish();
    }
    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == WRITE_PERMISSION) {
            if (permissions[0].equals(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                if (grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    init();

                } else {
                    Toast.makeText(MainActivity.this, "Hello. Permission required to use this application", Toast.LENGTH_SHORT).show();
                    finish();
                }
            }
        }
    }
    @Override
    protected void onStart() {
        super.onStart();
    }
    private void createMaskSettingsIfNotExists() //init default mask colors
    {
        if (utility.getMaskColor(MainActivity.this) == null)
        {
            boolean isSavedSuccessfully = utility.saveMaskColor(utility.defaultMaskColorCodes(), MainActivity.this);

            if (!isSavedSuccessfully)
            {
                Toast.makeText(MainActivity.this, "Unable to save mask color settings.", Toast.LENGTH_SHORT).show();
            }
        }
    }
    private void configureImageSettings()
    {
        if (utility.getImageSettings(MainActivity.this) == null)
        {
            boolean isSavedSuccessfully = utility.saveImageSettings(utility.defaultImageSettings(), MainActivity.this);

            if (!isSavedSuccessfully)
            {
                Toast.makeText(MainActivity.this, "Unable to save mask color settings.", Toast.LENGTH_SHORT).show();
            }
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
}