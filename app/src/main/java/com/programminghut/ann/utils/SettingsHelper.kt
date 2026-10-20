package com.programminghut.ann.utils

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.view.LayoutInflater
import android.widget.Toast
import com.programminghut.ann.MainActivity
import com.programminghut.ann.databinding.DialogSettingsBinding
import com.programminghut.ann.models.UserRole
import com.programminghut.ann.ui.FallAlertActivity
import com.programminghut.ann.ui.VolunteerActivity
import com.programminghut.ann.webrtc.CallRepository

object SettingsHelper {

    fun showSettingsDialog(activity: Activity, isCallActive: Boolean = false) {
        val roleManager = UserRoleManager(activity)
        val emergencyManager = EmergencyManager(activity)
        val repo = CallRepository()
        val currentRole = roleManager.getSavedRole()

        val binding = DialogSettingsBinding.inflate(LayoutInflater.from(activity))
        val dialog = AlertDialog.Builder(activity)
            .setView(binding.root)
            .create()

        binding.tvSettingsCurrentRole.text = "Current Role: ${if (currentRole == UserRole.VOLUNTEER) "Sighted Volunteer" else "Visually Impaired User"}"
        binding.etSettingsEmergencyName.setText(emergencyManager.getEmergencyContactName())
        binding.etSettingsEmergencyContact.setText(emergencyManager.getEmergencyContactNumber())

        if (currentRole == UserRole.VOLUNTEER) {
            binding.rbSettingsVolunteer.isChecked = true
        } else {
            binding.rbSettingsBlind.isChecked = true
        }

        binding.btnTestFallDetection.setOnClickListener {
            dialog.dismiss()
            val intent = Intent(activity, FallAlertActivity::class.java)
            activity.startActivity(intent)
        }

        binding.btnSettingsCancel.setOnClickListener {
            dialog.dismiss()
        }

        binding.btnSettingsSave.setOnClickListener {
            val contactName = binding.etSettingsEmergencyName.text.toString().trim()
            val contactNumber = binding.etSettingsEmergencyContact.text.toString().trim()
            emergencyManager.saveEmergencyContact(contactName, contactNumber)

            val selectedRole = if (binding.rbSettingsVolunteer.isChecked) UserRole.VOLUNTEER else UserRole.BLIND_USER

            if (selectedRole == currentRole) {
                dialog.dismiss()
                return@setOnClickListener
            }

            if (isCallActive) {
                AlertDialog.Builder(activity)
                    .setTitle("Active Call Warning")
                    .setMessage("Switching roles will terminate your current active assistance call. Are you sure you want to proceed?")
                    .setPositiveButton("Yes, Switch Role") { _, _ ->
                        dialog.dismiss()
                        applyRoleSwitch(activity, roleManager, repo, selectedRole)
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            } else {
                dialog.dismiss()
                applyRoleSwitch(activity, roleManager, repo, selectedRole)
            }
        }

        dialog.show()
    }

    private fun applyRoleSwitch(activity: Activity, roleManager: UserRoleManager, repo: CallRepository, newRole: String) {
        roleManager.saveRole(newRole)
        repo.ensureAnonymousSessionAndRole(newRole) { _, _ -> }

        Toast.makeText(activity, "Switched role to ${if (newRole == UserRole.VOLUNTEER) "Sighted Volunteer" else "Visually Impaired User"}", Toast.LENGTH_SHORT).show()

        if (newRole == UserRole.VOLUNTEER) {
            val intent = Intent(activity, VolunteerActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            activity.startActivity(intent)
        } else {
            val intent = Intent(activity, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            activity.startActivity(intent)
        }
        activity.finish()
    }
}
