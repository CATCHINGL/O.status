package com.catch7ng.ostatus

import android.app.Dialog
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment

class AppearanceResetDialog : AppCompatDialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        AlertDialog.Builder(requireContext())
            .setMessage(R.string.reset_appearance_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.reset_appearance_confirm) { _, _ ->
                (requireActivity() as AppearanceActivity).resetAppearance()
            }
            .create()

    override fun onStart() {
        super.onStart()
        (requireDialog() as AlertDialog).applySettingsStyle()
    }
}
