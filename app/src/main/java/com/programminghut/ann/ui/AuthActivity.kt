package com.programminghut.ann.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.programminghut.ann.MainActivity
import com.programminghut.ann.databinding.ActivityAuthBinding
import com.programminghut.ann.models.UserRole
import com.programminghut.ann.webrtc.CallRepository

class AuthActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAuthBinding
    private val auth: FirebaseAuth?
        get() = try { FirebaseAuth.getInstance() } catch (_: Exception) { null }
    private val repo = CallRepository()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAuthBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val firebaseAuth = auth
        if (firebaseAuth?.currentUser != null) {
            proceedToMain()
            return
        }

        binding.btnSubmitAuth.setOnClickListener {
            handleAuth()
        }
    }

    private fun handleAuth() {
        val name = binding.etName.text.toString().trim()
        val email = binding.etEmail.text.toString().trim()
        val password = binding.etPassword.text.toString().trim()

        if (email.isEmpty() || password.isEmpty()) {
            Toast.makeText(this, "Please fill in email and password", Toast.LENGTH_SHORT).show()
            return
        }

        binding.pbAuth.visibility = View.VISIBLE
        binding.btnSubmitAuth.isEnabled = false

        val firebaseAuth = auth
        if (firebaseAuth == null) {
            binding.pbAuth.visibility = View.GONE
            binding.btnSubmitAuth.isEnabled = true
            Toast.makeText(this, "Authentication service unavailable", Toast.LENGTH_SHORT).show()
            return
        }

        // Try login first
        firebaseAuth.signInWithEmailAndPassword(email, password)
            .addOnSuccessListener {
                binding.pbAuth.visibility = View.GONE
                proceedToMain()
            }
            .addOnFailureListener {
                // If login fails, attempt account registration
                if (name.isEmpty()) {
                    binding.pbAuth.visibility = View.GONE
                    binding.btnSubmitAuth.isEnabled = true
                    Toast.makeText(this, "Login failed. Enter full name to register a new account.", Toast.LENGTH_LONG).show()
                    return@addOnFailureListener
                }

                val role = if (binding.rbVolunteer.isChecked) UserRole.VOLUNTEER else UserRole.BLIND_USER

                firebaseAuth.createUserWithEmailAndPassword(email, password)
                    .addOnSuccessListener {
                        repo.createUserProfile(name, email, role) { success, err ->
                            binding.pbAuth.visibility = View.GONE
                            if (success) {
                                Toast.makeText(this, "Account created successfully", Toast.LENGTH_SHORT).show()
                                proceedToMain()
                            } else {
                                binding.btnSubmitAuth.isEnabled = true
                                Toast.makeText(this, "Profile error: $err", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                    .addOnFailureListener { e ->
                        binding.pbAuth.visibility = View.GONE
                        binding.btnSubmitAuth.isEnabled = true
                        Toast.makeText(this, "Auth failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                    }
            }
    }

    private fun proceedToMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
