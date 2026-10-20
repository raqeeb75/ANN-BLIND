package com.programminghut.ann.ui

import android.content.Intent
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import com.programminghut.ann.databinding.ActivityIncomingCallBinding
import com.programminghut.ann.models.CallStatus
import com.programminghut.ann.webrtc.CallRepository
import java.util.*

class IncomingCallActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var binding: ActivityIncomingCallBinding
    private val repo = CallRepository()
    private val auth: FirebaseAuth?
        get() = try { FirebaseAuth.getInstance() } catch (_: Exception) { null }

    private var requestId: String? = null
    private var callerName: String? = null
    private var ringtone: Ringtone? = null
    private var tts: TextToSpeech? = null
    private var requestListener: ListenerRegistration? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityIncomingCallBinding.inflate(layoutInflater)
        setContentView(binding.root)

        requestId = intent.getStringExtra("requestId")
        callerName = intent.getStringExtra("callerName") ?: "Visually Impaired User"

        binding.tvCallerName.text = callerName

        tts = TextToSpeech(this, this)
        playRingtone()

        requestId?.let { listenToRequestStatus(it) }

        binding.btnAcceptCall.setOnClickListener {
            stopRingtone()
            val id = requestId ?: return@setOnClickListener
            repo.acceptCall(id) { success ->
                if (success) {
                    val intent = Intent(this, CallActivity::class.java).apply {
                        putExtra("requestId", id)
                        putExtra("isCaller", false)
                    }
                    startActivity(intent)
                    finish()
                } else {
                    Toast.makeText(this, "Failed to accept call", Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.btnDeclineCall.setOnClickListener {
            stopRingtone()
            val id = requestId ?: return@setOnClickListener
            val uid = auth?.currentUser?.uid ?: ""
            repo.declineCall(id, uid) {
                finish()
            }
        }
    }

    private fun listenToRequestStatus(reqId: String) {
        requestListener?.remove()
        requestListener = repo.listenToAssistanceRequest(reqId) { request ->
            if (request.status == CallStatus.CANCELLED || request.status == CallStatus.ENDED) {
                stopRingtone()
                Toast.makeText(this, "Call cancelled", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    private fun playRingtone() {
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringtone = RingtoneManager.getRingtone(applicationContext, uri)
            ringtone?.play()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun stopRingtone() {
        try {
            ringtone?.stop()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.US
            tts?.speak("Incoming assistance call from $callerName", TextToSpeech.QUEUE_FLUSH, null, "INCOMING_CALL_TTS")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        requestListener?.remove()
        stopRingtone()
        tts?.stop()
        tts?.shutdown()
    }
}
