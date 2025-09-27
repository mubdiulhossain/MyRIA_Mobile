package com.mubdiul.myriamobile.dialogs

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.fragment.app.DialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.mubdiul.myriamobile.utility.Constants

class SettingsPendingRestartDialog(private val settingsTag : String) : DialogFragment() {

    interface RestartConfirmationListener {
        fun onRestartConfirmed(confirmed: Boolean, settingsTag : String)
    }

    private var listener: RestartConfirmationListener? = null

    override fun onAttach(context: Context) {
        super.onAttach(context)
        if (parentFragment is RestartConfirmationListener) {
            listener = parentFragment as RestartConfirmationListener
            Log.d("SettingsPendingRestartDialog", "Listener attached from parentFragment: $parentFragment")
        }
        else if (context is RestartConfirmationListener) {
            listener = context as RestartConfirmationListener
            Log.d("SettingsPendingRestartDialog", "Listener attached from host Activity: $context")
        }
        else {
            val errorMessage = "Host Activity or Parent Fragment must implement RestartConfirmationListener. " +
                    "ParentFragment: ${parentFragment?.javaClass?.simpleName}, " +
                    "HostActivity: ${context.javaClass.simpleName}"
            Log.e("SettingsPendingRestartDialog", errorMessage)
            throw ClassCastException(errorMessage)
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val message = if (settingsTag == Constants.USE_GPU_TAG) {
            "DL model needs to be reloaded to apply this change.\nRestart?"
        } else {
            "mRIA needs to be restarted to apply this change.\nRestart?"
        }

        return MaterialAlertDialogBuilder(requireContext())
            .setTitle("App restart required")
            .setMessage(message)
            .setNegativeButton("Cancel") { dialog, which ->
                listener?.onRestartConfirmed(false, settingsTag)
            }
            .setPositiveButton("Restart") { dialog, which ->
                listener?.onRestartConfirmed(true, settingsTag)
            }
            .create()
    }
}