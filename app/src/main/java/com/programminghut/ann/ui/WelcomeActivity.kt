package com.programminghut.ann.ui

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.programminghut.ann.MainActivity
import com.programminghut.ann.databinding.ActivityWelcomeBinding
import com.programminghut.ann.models.UserRole
import com.programminghut.ann.utils.UserRoleManager
import com.programminghut.ann.webrtc.CallRepository

class WelcomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityWelcomeBinding
    private val repo = CallRepository()
    private lateinit var roleManager: UserRoleManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        roleManager = UserRoleManager(this)

        if (roleManager.hasSelectedRole()) {
            val savedRole = roleManager.getSavedRole()
            if (savedRole == UserRole.VOLUNTEER) {
                startActivity(Intent(this, VolunteerActivity::class.java))
            } else {
                startActivity(Intent(this, MainActivity::class.java))
            }
            finish()
            return
        }

        binding = ActivityWelcomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.welcomeCardBlind.setOnClickListener {
            selectRole(UserRole.BLIND_USER)
        }

        binding.welcomeCardVolunteer.setOnClickListener {
            selectRole(UserRole.VOLUNTEER)
        }
    }

    private fun selectRole(role: String) {
        roleManager.saveRole(role)

        // Non-blocking background initialization so the UI transitions immediately even if offline
        try {
            repo.ensureAnonymousSessionAndRole(role) { _, _ -> }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        if (role == UserRole.VOLUNTEER) {
            startActivity(Intent(this, VolunteerActivity::class.java))
        } else {
            startActivity(Intent(this, MainActivity::class.java))
        }
        finish()
    }
}
