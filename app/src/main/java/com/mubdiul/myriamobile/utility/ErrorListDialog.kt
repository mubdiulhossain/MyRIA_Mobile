package com.mubdiul.myriamobile.utility

import android.content.Context
import android.view.LayoutInflater
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textview.MaterialTextView
import com.mubdiul.myriamobile.R
import com.mubdiul.myriamobile.databinding.ErrorDialogLayoutBinding

class ErrorListDialog(context: Context, errors: List<String>) {
    val binding = ErrorDialogLayoutBinding.inflate(LayoutInflater.from(context))
    private val dialog = MaterialAlertDialogBuilder(context)
        .setView(binding.root)
        .setCancelable(false)
        .create()

    init {
        for (error in errors) {
            val errorText = MaterialTextView(context).apply {
                text = context.resources.getString(R.string.list_errors, error)
                textSize = 14f
                setPadding(0, 8, 0, 8)
            }
            binding.errorContainer.addView(errorText)
        }

        binding.okButton.setOnClickListener { dialog.dismiss() }
    }

    fun show() {
        dialog.show()
    }
}