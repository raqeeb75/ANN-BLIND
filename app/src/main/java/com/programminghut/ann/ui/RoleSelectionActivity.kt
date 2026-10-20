package com.programminghut.ann.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.programminghut.ann.databinding.ActivityRoleSelectionBinding
import com.programminghut.ann.models.UserRole
import com.programminghut.ann.webrtc.CallRepository

class RoleSelectionActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRoleSelectionBinding
    private val repo = CallRepository()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRoleSelectionBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.cardBlindUser.setOnClickListener {
            handleRoleSelection(UserRole.BLIND_USER)
        }

        binding.cardVolunteer.setOnClickListener {
            handleRoleSelection(UserRole.VOLUNTEER)
        }
    }

    private fun handleRoleSelection(role: String) {
        binding.pbRoleSelection.visibility = View.VISIBLE
        binding.cardBlindUser.isEnabled = false
        binding.cardVolunteer.isEnabled = false

        repo.ensureAnonymousSessionAndRole(role) { success, error ->
            binding.pbRoleSelection.visibility = View.GONE
            binding.cardBlindUser.isEnabled = true
            binding.cardVolunteer.isEnabled = true

            if (success) {
                if (role == UserRole.BLIND_USER) {
                    val intent = Intent(this, CallActivity::class.java).apply {
                        putExtra("isCaller", true)
                    }
                    startActivity(intent)
                } else {
                    val intent = Intent(this, VolunteerActivity::class.java)
                    startActivity(intent)
                }
                finish()
            } else {
                Toast.makeText(this, "Connection error: $error", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
