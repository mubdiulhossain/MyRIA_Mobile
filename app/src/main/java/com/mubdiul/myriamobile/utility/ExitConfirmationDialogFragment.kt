package com.mubdiul.myriamobile.utility

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import androidx.fragment.app.DialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class ExitConfirmationDialogFragment : DialogFragment() {

    interface ExitConfirmationListener {
        fun onExitConfirmed()
    }

    private var listener: ExitConfirmationListener? = null

    override fun onAttach(context: Context) {
        super.onAttach(context)
        try {
            listener = context as ExitConfirmationListener
        } catch (e: ClassCastException) {
            throw ClassCastException("$context must implement ExitConfirmationListener")
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        return MaterialAlertDialogBuilder(requireContext())
            .setTitle("Exit Application")
            .setMessage("Are you sure you want to exit?")
            .setNegativeButton("Cancel") { dialog, which ->
            }
            .setPositiveButton("Exit") { dialog, which ->
                listener?.onExitConfirmed()
            }
            .create()
    }
}