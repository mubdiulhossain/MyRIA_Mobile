package com.mubdiul.myriamobile.fragments

import android.app.AlertDialog
import android.os.Bundle
import android.util.TypedValue
import android.view.*
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.view.ContextThemeWrapper
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.card.MaterialCardView
import com.google.android.material.textview.MaterialTextView
import com.mubdiul.myriamobile.R
import com.mubdiul.myriamobile.databinding.FragmentSettingsBinding
import com.mubdiul.myriamobile.models.UserSettings
import com.mubdiul.myriamobile.repository.FileHandlingRepository
import com.mubdiul.myriamobile.view_models.SettingsViewModel
import com.mubdiul.myriamobile.view_models.SettingsViewModelFactory
import yuku.ambilwarna.AmbilWarnaDialog

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: SettingsViewModel

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val repo = FileHandlingRepository.getInstance(requireContext())
        val factory = SettingsViewModelFactory(repo)
        viewModel = ViewModelProvider(this, factory)[SettingsViewModel::class.java]

        initMaskColorSettingLayout()
        initImageSettingsView()
        imageSettingUpdates()
        initUISettings()
        listeners()
    }

    private fun initUISettings() {
        when (UserSettings.uiSettings.darkModeConfig) {
            AppCompatDelegate.MODE_NIGHT_YES -> binding.radioDark.isChecked = true
            AppCompatDelegate.MODE_NIGHT_NO -> binding.radioLight.isChecked = true
            else -> binding.radioSystem.isChecked = true
        }
        binding.autoHideErrorStatus.isChecked = UserSettings.uiSettings.autoHideErrorList
        binding.autoHideCompletedProgress.isChecked = UserSettings.uiSettings.autoHideCompleteStatus
    }

    private fun listeners() {
        binding.themeModeGroup.setOnCheckedChangeListener { _, checkedId ->
            val mode = when (checkedId) {
                R.id.radioSystem -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                R.id.radioDark -> AppCompatDelegate.MODE_NIGHT_YES
                R.id.radioLight -> AppCompatDelegate.MODE_NIGHT_NO
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
            UserSettings.uiSettings.darkModeConfig = mode
            AppCompatDelegate.setDefaultNightMode(mode)
        }

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) {
            isEnabled = false
            viewModel.saveSettingsToFile()
        }

        binding.toolbar.setNavigationOnClickListener {
            requireActivity().onBackPressedDispatcher.onBackPressed()
        }

        binding.colorResetButton.setOnClickListener { initDefaultMaskColorView() }
        binding.resetImageSettingsButton.setOnClickListener { initDefaultImageSettings() }

        viewModel.settingsSaved.observe(viewLifecycleOwner) { saved ->
            saved?.let {
                if (it) {
                    Toast.makeText(requireContext(), "All Saved", Toast.LENGTH_LONG).show()
                    requireActivity().supportFragmentManager.popBackStack()
                } else {
                    Toast.makeText(requireContext(), "Failed to save in local storage!", Toast.LENGTH_LONG).show()
                }
                viewModel.settingsSaved.value = null
            }
        }
    }

    private fun initImageSettingsView() {
        binding.identifyROICheckbox.isChecked = UserSettings.imageSettings.identifyROI
        binding.odDLAssistCheckBox.isChecked = UserSettings.imageSettings.odDlAssists

        val resizeValue = (UserSettings.imageSettings.resizeFactor * 100).toInt()
        binding.seekBarResizeSetting.progress = resizeValue - 25
        binding.textViewResizeSeekLabel.text = "$resizeValue%"
    }

    private fun imageSettingUpdates() {
        binding.identifyROICheckbox.setOnCheckedChangeListener { button, checked ->
            UserSettings.imageSettings.setIdentifyROISafe(checked)
            if (button.isChecked != UserSettings.imageSettings.identifyROI) {
                button.isChecked = UserSettings.imageSettings.identifyROI
            }
        }

        binding.odDLAssistCheckBox.setOnCheckedChangeListener { _, checked ->
            UserSettings.imageSettings.odDlAssists = checked
        }

        binding.seekBarResizeSetting.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStopTrackingTouch(seekBar: SeekBar) {
                val resizeValue = (seekBar.progress + 25) / 100.0
                UserSettings.imageSettings.resizeFactor = resizeValue
            }
            override fun onStartTrackingTouch(seekBar: SeekBar) {}
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                binding.textViewResizeSeekLabel.text = "${progress + 25}%"
            }
        })
    }

    private fun initDefaultMaskColorView() {
        AlertDialog.Builder(requireContext())
            .setMessage("Reset Mask to default?")
            .setPositiveButton("Yes") { _, _ ->
                binding.maskColorSettingsLinearLayout.removeAllViews()
                UserSettings.resetMasksColorSettings()
                initMaskColorSettingLayout()
            }
            .setNegativeButton("No", null)
            .show()
    }

    private fun initDefaultImageSettings() {
        AlertDialog.Builder(requireContext())
            .setMessage("Reset Image Settings to default?")
            .setPositiveButton("Yes") { _, _ ->
                UserSettings.resetImageSettings()
                initImageSettingsView()
            }
            .setNegativeButton("No", null)
            .show()
    }

    private fun initMaskColorSettingLayout() {
        for ((key, value) in UserSettings.maskColorSettings) {
            val layout = LinearLayout(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(10, 0, 10, 0) }
                setPadding(10, 10, 10, 10)
            }

            val maskNameText = MaterialTextView(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                text = "${UserSettings.defaultIDsAndText[key]}: "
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
                UserSettings.maskColorSettings[view.tag as String] = color
                view.setBackgroundColor(color)
            }
        }).show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
