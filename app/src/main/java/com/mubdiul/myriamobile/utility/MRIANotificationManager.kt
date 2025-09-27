package com.mubdiul.myriamobile.utility

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresPermission
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.mubdiul.myriamobile.R

class MRIANotificationManager(private val context: Context) {

    private val notificationManager = NotificationManagerCompat.from(context)
    private val TAG = "NotificationManager" // Use a relevant tag

    init {
        createNotificationChannel()
    }

    // ------------------- Channel Setup (From your createNotificationChannel) -------------------

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                Constants.CHANNEL_ID,
                Constants.CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = Constants.CHANNEL_DESCRIPTION
            }

            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(serviceChannel)
        }
    }

    // ------------------- Initial Notification (From your startForegroundServiceNotification) -------------------

    fun getInitialNotification(content: String): Notification {

        return NotificationCompat.Builder(context, Constants.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_myria_mobile) // Use your constant
            .setContentTitle("mRIA Progress Status")
            .setContentText(content)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    // ------------------- Permission Check -------------------

    private fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    // ------------------- Core Update Logic (From your updateNotification) -------------------

    @RequiresPermission(Manifest.permission.POST_NOTIFICATIONS)
    fun updateNotification(state: ProcessingState) {
        if (!hasNotificationPermission()) {
            Log.w(TAG, "Notification permission not granted. Cannot update notification.")
            return
        }

        // Base builder initialization
        val notificationBuilder = NotificationCompat.Builder(context, Constants.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_myria_mobile_splash_icon)
            .setAutoCancel(true) // Default auto-cancel for final states

        // Use 'when' to handle different states
        when (state) {
            is ProcessingState.CurrentProgress -> {
                val progress = state.percentage.toInt()

                notificationBuilder
                    .setContentTitle(state.title)
                    .setContentText(state.message)
                    .setOngoing(true)
                    .setPriority(NotificationCompat.PRIORITY_LOW)

                if (progress > 0) {
                    notificationBuilder.setProgress(100, progress, false)
                } else {
                    notificationBuilder.setProgress(0, 0, true) // Indeterminate
                }
            }

            is ProcessingState.CompletedProgress -> {
                notificationBuilder
                    .setContentTitle(state.title)
                    .setOngoing(false)
                    .setProgress(0, 0, false) // Remove progress bar
                    .setPriority(NotificationCompat.PRIORITY_LOW)
            }

            is ProcessingState.Issues -> {
                val status = if (state.failedModules.size > 1) {
                    "Multiple issues occurred"
                } else {
                    "An issue occurred"
                }

                notificationBuilder
                    .setContentTitle(status)
                    .setContentText("Click to open mRIA")
                    .setOngoing(false) // Allow dismiss
                    .setProgress(0, 0, false)
                    .setPriority(NotificationCompat.PRIORITY_HIGH) // Higher priority for errors
            }
        }

        notificationManager.notify(
            Constants.NOTIFICATION_ID,
            notificationBuilder.build()
        )
    }

    // ------------------- Dismissal -------------------

    fun dismissNotification() {
        notificationManager.cancel(Constants.NOTIFICATION_ID)
    }
}