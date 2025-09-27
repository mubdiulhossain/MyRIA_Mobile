package com.mubdiul.myriamobile.fragments

import android.app.AlertDialog
import android.os.Bundle
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.view.ContextThemeWrapper
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.google.android.material.card.MaterialCardView
import com.google.android.material.textview.MaterialTextView
import com.mubdiul.myriamobile.R
import com.mubdiul.myriamobile.databinding.FragmentSettingsBinding
import com.mubdiul.myriamobile.dialogs.SettingsPendingRestartDialog
import com.mubdiul.myriamobile.utility.Constants
import com.mubdiul.myriamobile.view_models.SettingsViewModel
import yuku.ambilwarna.AmbilWarnaDialog

class SettingsFragment : Fragment(), SettingsPendingRestartDialog.RestartConfirmationListener {

    private val TAG = "SettingsFragment"
    private var _binding: FragmentSettingsBinding? = null
    private val viewModel: SettingsViewModel by activityViewModels()
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        listeners()
    }

    override fun onResume() {
        super.onResume()
        viewModel.hashCodeBeforeAnyChange()

        initMaskColorSettingLayout()
        initImageSettingsView()
        imageSettingUpdates()
        initUISettings()
    }
    private fun listeners() {
        binding.themeModeGroup.setOnCheckedChangeListener { _, checkedId ->
            val mode = when (checkedId) {
                R.id.radioSystem -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                R.id.radioDark -> AppCompatDelegate.MODE_NIGHT_YES
                R.id.radioLight -> AppCompatDelegate.MODE_NIGHT_NO
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
            viewModel.userSettings.uiSettings.darkModeConfig = mode
            AppCompatDelegate.setDefaultNightMode(mode)
        }

        binding.colorResetButton.setOnClickListener { initDefaultMaskColorView() }
        binding.resetImageSettingsButton.setOnClickListener { initDefaultImageSettings() }
    }

    private fun initImageSettingsView() {
        binding.identifyROICheckbox.isChecked = viewModel.userSettings.imageSettings.identifyROI
        binding.odDLAssistCheckBox.isChecked = viewModel.userSettings.imageSettings.odDlAssists
        binding.useGPUForLesion.isChecked = viewModel.userSettings.imageSettings.useGPUForLesion

        val resizeValue = (viewModel.userSettings.imageSettings.resizeFactor * 100).toInt()
        binding.seekBarResizeSetting.progress = resizeValue - 25
        binding.textViewResizeSeekLabel.text = "$resizeValue%"
    }
    override fun onRestartConfirmed(confirmed : Boolean, settingsTag: String) {
        if (settingsTag == Constants.USE_GPU_TAG) {
            if (confirmed) {
                viewModel.userSettings.imageSettings.useGPUForLesion = binding.useGPUForLesion.isChecked
                viewModel.saveSettingsToFile(true)
            }
            else {
                binding.useGPUForLesion.isChecked =
                    viewModel.userSettings.imageSettings.useGPUForLesion
            }
        }
    }
    private fun imageSettingUpdates() {
        binding.identifyROICheckbox.setOnCheckedChangeListener { button, checked ->
            viewModel.userSettings.imageSettings.setIdentifyROISafe(checked)
            if (button.isChecked != viewModel.userSettings.imageSettings.identifyROI) {
                button.isChecked = viewModel.userSettings.imageSettings.identifyROI
            }
        }
        binding.useGPUForLesion.setOnCheckedChangeListener { _, checked ->
            val currentValue = viewModel.userSettings.imageSettings.useGPUForLesion

            if (checked != currentValue) {
                SettingsPendingRestartDialog(Constants.USE_GPU_TAG)
                    .show(childFragmentManager, "SettingsPendingRestartDialog")
            } else {
                viewModel.userSettings.imageSettings.useGPUForLesion = checked
            }
        }

        binding.odDLAssistCheckBox.setOnCheckedChangeListener { _, checked ->
            viewModel.userSettings.imageSettings.odDlAssists = checked
        }

        binding.seekBarResizeSetting.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStopTrackingTouch(seekBar: SeekBar) {
                val resizeValue = (seekBar.progress + 25) / 100.0
                viewModel.userSettings.imageSettings.resizeFactor = resizeValue
            }
            override fun onStartTrackingTouch(seekBar: SeekBar) {}
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                binding.textViewResizeSeekLabel.text = "${progress + 25}%"
            }
        })
    }
    private fun initDefaultImageSettings() {
        AlertDialog.Builder(requireContext())
            .setMessage("Reset Image Settings to default?")
            .setPositiveButton("Yes") { _, _ ->
                viewModel.userSettings.resetImageSettings()
                initImageSettingsView()
            }
            .setNegativeButton("No", null)
            .show()
    }

    private fun initDefaultMaskColorView() {
        AlertDialog.Builder(requireContext())
            .setMessage("Reset Mask to default?")
            .setPositiveButton("Yes") { _, _ ->

                viewModel.userSettings.resetMasksColorSettings()
                initMaskColorSettingLayout()
            }
            .setNegativeButton("No", null)
            .show()
    }
    private fun initMaskColorSettingLayout() {
        binding.maskColorSettingsLinearLayout.removeAllViews()
        for ((key, value) in viewModel.userSettings.maskColorSettings) {
            val layout = LinearLayout(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(5, 0, 5, 0) }
                setPadding(10, 10, 10, 10)
            }

            val maskNameText = MaterialTextView(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                text = "${viewModel.userSettings.defaultIDsAndText[key]}: "
                tag = key
            }

            layout.addView(maskNameText)
            layout.addView(getMaterialCardView(key, value))

            binding.maskColorSettingsLinearLayout.addView(layout)
            binding.maskColorSettingsLinearLayout.addView(View(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 1
                )
            })
        }
    }

    private fun getMaterialCardView(tag: String, color: Int): MaterialCardView {
        return MaterialCardView(
            ContextThemeWrapper(requireContext(), R.style.Widget_MyRIAMobile_CardButton)
        ).apply {
            setCardBackgroundColor(color)
            this.tag = tag
            setOnClickListener { showColorPickerDialog(this, color) }
        }
    }

    private fun showColorPickerDialog(view: View, defaultColor: Int) {
        AmbilWarnaDialog(requireContext(), defaultColor, object : AmbilWarnaDialog.OnAmbilWarnaListener {
            override fun onCancel(dialog: AmbilWarnaDialog) {}
            override fun onOk(dialog: AmbilWarnaDialog, color: Int) {
                if (viewModel.userSettings.maskColorSettings.containsKey(view.tag.toString())) {
                    viewModel.userSettings.maskColorSettings[view.tag.toString()] = color
                }
                view.setBackgroundColor(color)
            }
        }).show()
    }

    private fun initUISettings() {
        when (viewModel.userSettings.uiSettings.darkModeConfig) {
            AppCompatDelegate.MODE_NIGHT_YES -> binding.radioDark.isChecked = true
            AppCompatDelegate.MODE_NIGHT_NO -> binding.radioLight.isChecked = true
            else -> binding.radioSystem.isChecked = true
        }
        binding.autoHideErrorStatus.isChecked = viewModel.userSettings.uiSettings.autoHideErrorList
        binding.autoHideCompletedProgress.isChecked = viewModel.userSettings.uiSettings.autoHideCompleteStatus
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
