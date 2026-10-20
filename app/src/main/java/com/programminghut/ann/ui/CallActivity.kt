package com.programminghut.ann.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import com.programminghut.ann.databinding.ActivityCallBinding
import com.programminghut.ann.models.CallStatus
import com.programminghut.ann.models.UserRole
import com.programminghut.ann.webrtc.CallRepository
import com.programminghut.ann.webrtc.WebRtcClient
import org.webrtc.*
import java.util.*

class CallActivity : AppCompatActivity(), TextToSpeech.OnInitListener, WebRtcClient.Listener {

    private lateinit var binding: ActivityCallBinding
    private val repo = CallRepository()
    private val auth: FirebaseAuth?
        get() = try { FirebaseAuth.getInstance() } catch (_: Exception) { null }

    private var eglBase: EglBase? = null
    private var webRtcClient: WebRtcClient? = null

    private var requestId: String? = null
    private var isCaller: Boolean = true
    private var assignedVolunteerId: String? = null

    private var requestListener: ListenerRegistration? = null
    private var iceCandidateListener: ListenerRegistration? = null

    private var tts: TextToSpeech? = null

    private var hasCreatedOffer = false
    private var hasSetRemoteOffer = false
    private var hasSetRemoteAnswer = false

    private val timeoutHandler = Handler(Looper.getMainLooper())
    private var timeoutRunnable: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCallBinding.inflate(layoutInflater)
        setContentView(binding.root)

        requestId = intent.getStringExtra("requestId")
        isCaller = intent.getBooleanExtra("isCaller", true)

        tts = TextToSpeech(this, this)

        try {
            eglBase = EglBase.create()
            webRtcClient = WebRtcClient(this, eglBase!!, this)
            webRtcClient?.initLocalMedia(binding.localVideoView)
            webRtcClient?.initRemoteRenderer(binding.remoteVideoView)
        } catch (e: Exception) {
            Log.e("CallActivity", "Error initializing WebRTC client", e)
            Toast.makeText(this, "WebRTC init error: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
        }

        setupControls()

        if (isCaller) {
            initiateCallAsBlindUser()
        } else {
            joinCallAsVolunteer()
        }
    }

    private fun setupControls() {
        binding.btnMuteAudio.setOnClickListener {
            val muted = webRtcClient?.toggleAudioMute() ?: false
            val msg = if (muted) "Microphone muted" else "Microphone unmuted"
            speak(msg)
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        binding.btnToggleVideo.setOnClickListener {
            val videoOn = webRtcClient?.toggleVideo() ?: true
            val msg = if (videoOn) "Camera enabled" else "Camera disabled"
            speak(msg)
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        binding.btnSwitchCamera.setOnClickListener {
            webRtcClient?.switchCamera()
            speak("Switched camera")
        }

        binding.btnEndCall.setOnClickListener {
            terminateCall()
        }

        binding.btnCancelCall.setOnClickListener {
            terminateCall()
        }
    }

    private fun initiateCallAsBlindUser() {
        val uid = auth?.currentUser?.uid
        Log.d("VISIONGUIDE_CALL", "initiateCallAsBlindUser started -> Current Caller UID: $uid")

        if (uid == null) {
            Log.d("VISIONGUIDE_CALL", "Caller UID is null, ensuring anonymous session...")
            repo.ensureAnonymousSessionAndRole(UserRole.BLIND_USER) { success, err ->
                if (success) {
                    initiateCallAsBlindUser()
                } else {
                    Log.e("VISIONGUIDE_CALL", "Failed to authenticate caller session: $err")
                    binding.tvCallStatusTitle.text = "Authentication Error"
                    binding.tvCallStatusSubtitle.text = err ?: "Could not establish user session."
                }
            }
            return
        }

        speak("Searching for an available volunteer...")

        // Set safety timeout for request creation (12s limit for searching phase)
        val searchTimeoutRunnable = Runnable {
            if (requestId == null) {
                Log.w("VISIONGUIDE_CALL", "Searching for volunteer timed out after 12s without doc creation")
                binding.tvCallStatusTitle.text = "No Volunteer Responded"
                binding.tvCallStatusSubtitle.text = "No active volunteer found online. Please ensure Redmi phone is open as Sighted Volunteer."
                speak("No volunteer responded. Please try again.")
            }
        }
        timeoutHandler.postDelayed(searchTimeoutRunnable, 12000)

        repo.getUserProfile(uid) { profile ->
            val callerName = profile?.displayName ?: "Visually Impaired User"
            Log.d("VISIONGUIDE_CALL", "Fetched profile for caller: $callerName. Creating assistance request...")

            repo.createAssistanceRequest(callerName) { request, error ->
                timeoutHandler.removeCallbacks(searchTimeoutRunnable)

                if (error != null || request == null) {
                    Log.w("VISIONGUIDE_CALL", "createAssistanceRequest returned error: $error")
                    binding.tvCallStatusTitle.text = "No Volunteer Available"
                    binding.tvCallStatusSubtitle.text = error ?: "Please try again shortly."
                    speak(error ?: "No volunteer available right now")
                    return@createAssistanceRequest
                }

                requestId = request.requestId
                assignedVolunteerId = request.assignedVolunteerId
                Log.d("VISIONGUIDE_CALL", "Assistance request created successfully! Request ID: $requestId, Assigned Volunteer UID: $assignedVolunteerId")

                binding.tvCallStatusTitle.text = "Ringing Volunteer..."
                binding.tvCallStatusSubtitle.text = "Waiting for ${request.assignedVolunteerName} to accept."
                speak("Calling ${request.assignedVolunteerName}")

                listenToRequestChanges(request.requestId)

                // 30-second ring timeout for volunteer response
                timeoutRunnable = Runnable {
                    Log.w("VISIONGUIDE_CALL", "30s ring timeout reached without volunteer answer")
                    speak("No answer from volunteer. Cancelling request.")
                    terminateCall()
                }
                timeoutHandler.postDelayed(timeoutRunnable!!, 30000)
            }
        }
    }

    private fun joinCallAsVolunteer() {
        val reqId = requestId ?: return
        binding.callStatusOverlay.visibility = View.GONE
        speak("Call connected. Preparing video feed.")

        listenToRequestChanges(reqId)
    }

    private fun listenToRequestChanges(reqId: String) {
        requestListener?.remove()
        requestListener = repo.listenToAssistanceRequest(reqId) { request ->
            assignedVolunteerId = request.assignedVolunteerId

            when (request.status) {
                CallStatus.ACCEPTED -> {
                    timeoutRunnable?.let { timeoutHandler.removeCallbacks(it) }

                    binding.callStatusOverlay.visibility = View.GONE

                    if (isCaller && !hasCreatedOffer) {
                        hasCreatedOffer = true
                        speak("Volunteer connected. Live video call active.")
                        startWebRtcAsOfferer(reqId)
                    }

                    if (isCaller && request.answer != null && !hasSetRemoteAnswer) {
                        hasSetRemoteAnswer = true
                        try {
                            val answerMap = request.answer
                            val sdpString = answerMap?.get("sdp")?.toString() ?: ""
                            val sdp = SessionDescription(
                                SessionDescription.Type.ANSWER,
                                sdpString
                            )
                            webRtcClient?.setRemoteDescription(sdp)
                        } catch (e: Exception) {
                            Log.e("CallActivity", "Error setting remote answer", e)
                        }
                    }

                    if (!isCaller && request.offer != null && !hasSetRemoteOffer) {
                        hasSetRemoteOffer = true
                        try {
                            val offerMap = request.offer
                            val sdpString = offerMap?.get("sdp")?.toString() ?: ""
                            val sdp = SessionDescription(
                                SessionDescription.Type.OFFER,
                                sdpString
                            )
                            webRtcClient?.setRemoteDescription(sdp)
                            startWebRtcAsAnswerer(reqId)
                        } catch (e: Exception) {
                            Log.e("CallActivity", "Error setting remote offer", e)
                        }
                    }
                }
                CallStatus.DECLINED -> {
                    timeoutRunnable?.let { timeoutHandler.removeCallbacks(it) }
                    speak("Volunteer declined the request.")
                    Toast.makeText(this, "Call declined", Toast.LENGTH_SHORT).show()
                    finish()
                }
                CallStatus.CANCELLED -> {
                    timeoutRunnable?.let { timeoutHandler.removeCallbacks(it) }
                    speak("Call cancelled.")
                    Toast.makeText(this, "Call cancelled", Toast.LENGTH_SHORT).show()
                    finish()
                }
                CallStatus.ENDED -> {
                    timeoutRunnable?.let { timeoutHandler.removeCallbacks(it) }
                    speak("Call ended.")
                    Toast.makeText(this, "Call ended", Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        }

        // Listen for remote ICE candidates
        iceCandidateListener?.remove()
        iceCandidateListener = repo.listenToIceCandidates(reqId, listenForCallerCandidates = !isCaller) { candidate ->
            webRtcClient?.addRemoteIceCandidate(candidate)
        }
    }

    private fun startWebRtcAsOfferer(reqId: String) {
        webRtcClient?.createOffer { sdp ->
            repo.sendOffer(reqId, sdp)
        }
    }

    private fun startWebRtcAsAnswerer(reqId: String) {
        webRtcClient?.createAnswer { sdp ->
            repo.sendAnswer(reqId, sdp)
        }
    }

    override fun onLocalIceCandidate(candidate: IceCandidate) {
        val reqId = requestId ?: return
        repo.sendIceCandidate(reqId, isCaller, candidate)
    }

    override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
        runOnUiThread {
            if (state == PeerConnection.IceConnectionState.CONNECTED) {
                webRtcClient?.toggleSpeaker(true)
                speak("Video stream connected successfully.")
            } else if (state == PeerConnection.IceConnectionState.DISCONNECTED || state == PeerConnection.IceConnectionState.FAILED) {
                speak("Connection lost.")
            }
        }
    }

    override fun onAddStream(mediaStream: MediaStream) {
        runOnUiThread {
            val videoTrack = mediaStream.videoTracks.firstOrNull()
            videoTrack?.addSink(binding.remoteVideoView)
        }
    }

    private fun terminateCall() {
        timeoutRunnable?.let { timeoutHandler.removeCallbacks(it) }
        speak("Ending call...")
        val reqId = requestId
        if (reqId != null) {
            repo.endCall(reqId, assignedVolunteerId) {}
        }
        finish()
    }

    private fun speak(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "CALL_TTS")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.US
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        timeoutRunnable?.let { timeoutHandler.removeCallbacks(it) }
        requestListener?.remove()
        iceCandidateListener?.remove()
        webRtcClient?.close()
        eglBase?.release()
        tts?.stop()
        tts?.shutdown()
    }
}
