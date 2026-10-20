package com.programminghut.ann.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.messaging.FirebaseMessaging
import com.programminghut.ann.MainActivity
import com.programminghut.ann.databinding.ActivityVolunteerBinding
import com.programminghut.ann.models.UserRole
import com.programminghut.ann.utils.SettingsHelper
import com.programminghut.ann.utils.UserRoleManager
import com.programminghut.ann.webrtc.CallRepository

class VolunteerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityVolunteerBinding
    private val repo = CallRepository()
    private val auth: FirebaseAuth?
        get() = try { FirebaseAuth.getInstance() } catch (e: Exception) { null }

    private var incomingRequestListener: ListenerRegistration? = null
    private lateinit var adapter: CallHistoryAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val roleManager = UserRoleManager(this)
        if (!roleManager.hasSelectedRole()) {
            roleManager.saveRole(UserRole.VOLUNTEER)
        } else if (roleManager.getSavedRole() == UserRole.BLIND_USER) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }

        try {
            binding = ActivityVolunteerBinding.inflate(layoutInflater)
            setContentView(binding.root)

            adapter = CallHistoryAdapter(emptyList())
            binding.rvCallHistory.layoutManager = LinearLayoutManager(this)
            binding.rvCallHistory.adapter = adapter

            binding.btnVolunteerSettings.setOnClickListener {
                SettingsHelper.showSettingsDialog(this)
            }

            checkNotificationPermission()
            setupUI()
        } catch (e: Exception) {
            Log.e("VolunteerActivity", "Error during onCreate initialization", e)
            Toast.makeText(this, "Notice: Volunteer screen initialized: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }

    private fun checkNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 102)
            }
        }
    }

    private fun setupUI() {
        val uid = auth?.currentUser?.uid
        Log.d("VISIONGUIDE_CALL", "VolunteerActivity setupUI -> Current Volunteer UID: $uid")
        if (uid == null) {
            repo.ensureAnonymousSessionAndRole(UserRole.VOLUNTEER) { success, error ->
                if (success) {
                    loadVolunteerData()
                    startIncomingRequestListener()
                    refreshFcmToken()
                } else {
                    Log.e("VISIONGUIDE_CALL", "Failed to ensure session in VolunteerActivity: $error")
                }
            }
        } else {
            loadVolunteerData()
            startIncomingRequestListener()
            refreshFcmToken()
        }
    }

    private fun refreshFcmToken() {
        try {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (task.isSuccessful && task.result != null) {
                    val token = task.result
                    repo.updateFcmToken(token)
                    Log.d("VISIONGUIDE_CALL", "FCM token retrieved & updated for Volunteer UID: ${auth?.currentUser?.uid}")
                } else {
                    Log.e("VISIONGUIDE_CALL", "Failed to get FCM token", task.exception)
                }
            }
        } catch (e: Exception) {
            Log.e("VISIONGUIDE_CALL", "Error refreshing FCM token", e)
        }
    }

    private fun loadVolunteerData() {
        val uid = auth?.currentUser?.uid ?: return

        repo.getUserProfile(uid) { profile ->
            if (profile != null) {
                if (!profile.volunteerAvailable) {
                    repo.updateVolunteerAvailability(true) {}
                }
                binding.tvIncomingCallStatus.text = "Active & listening for live assistance requests..."
            } else {
                repo.ensureAnonymousSessionAndRole(UserRole.VOLUNTEER) { success, _ ->
                    if (success) {
                        binding.tvIncomingCallStatus.text = "Active & listening for live assistance requests..."
                    }
                }
            }
        }

        loadHistory()
    }

    private fun startIncomingRequestListener() {
        val uid = auth?.currentUser?.uid ?: return
        incomingRequestListener?.remove()

        incomingRequestListener = repo.listenToIncomingRequests(uid) { request ->
            binding.tvIncomingCallStatus.text = "Incoming assistance call from ${request.callerName}!"
            val intent = Intent(this, IncomingCallActivity::class.java).apply {
                putExtra("requestId", request.requestId)
                putExtra("callerName", request.callerName)
            }
            startActivity(intent)
        }
    }

    private fun loadHistory() {
        val uid = auth?.currentUser?.uid ?: return
        repo.getCallHistory(uid) { items ->
            adapter.updateData(items)
        }
    }

    override fun onResume() {
        super.onResume()
        setupUI()
    }

    override fun onDestroy() {
        super.onDestroy()
        incomingRequestListener?.remove()
    }
}
