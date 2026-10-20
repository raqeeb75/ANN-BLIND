package com.programminghut.ann.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.programminghut.ann.databinding.ActivityProfileBinding
import com.programminghut.ann.models.UserProfile
import com.programminghut.ann.models.UserRole
import com.programminghut.ann.webrtc.CallRepository

class ProfileActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProfileBinding
    private val repo = CallRepository()
    private val auth: FirebaseAuth?
        get() = try { FirebaseAuth.getInstance() } catch (_: Exception) { null }
    private var currentProfile: UserProfile? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)

        loadProfile()

        binding.btnSwitchRole.setOnClickListener {
            val newRole = if (currentProfile?.role == UserRole.VOLUNTEER) UserRole.BLIND_USER else UserRole.VOLUNTEER
            repo.updateUserRole(newRole) { success ->
                if (success) {
                    Toast.makeText(this, "Role updated to $newRole", Toast.LENGTH_SHORT).show()
                    loadProfile()
                } else {
                    Toast.makeText(this, "Failed to update role", Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.switchVerification.setOnCheckedChangeListener { _, isChecked ->
            repo.updateVolunteerVerification(isChecked) { success ->
                if (success) {
                    Toast.makeText(this, "Verification status updated", Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.btnVolunteerDashboard.setOnClickListener {
            startActivity(Intent(this, VolunteerActivity::class.java))
        }

        binding.btnLogout.setOnClickListener {
            auth?.signOut()
            startActivity(Intent(this, AuthActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            })
            finish()
        }
    }

    private fun loadProfile() {
        val uid = auth?.currentUser?.uid ?: return
        repo.getUserProfile(uid) { profile ->
            if (profile != null) {
                currentProfile = profile
                binding.tvProfileName.text = "Name: ${profile.displayName}"
                binding.tvProfileEmail.text = "Email: ${profile.email}"
                binding.tvCurrentRole.text = "Current Role: ${if (profile.role == UserRole.VOLUNTEER) "Volunteer Helper" else "Visually Impaired User"}"

                val isVolunteer = (profile.role == UserRole.VOLUNTEER)
                binding.switchVerification.visibility = if (isVolunteer) View.VISIBLE else View.GONE
                binding.btnVolunteerDashboard.visibility = if (isVolunteer) View.VISIBLE else View.GONE
                binding.switchVerification.isChecked = profile.volunteerVerified
            }
        }
    }
}
