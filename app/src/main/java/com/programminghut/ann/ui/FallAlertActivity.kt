package com.programminghut.ann.ui

import android.content.Intent
import android.os.Bundle
import android.os.CountDownTimer
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.programminghut.ann.databinding.ActivityFallAlertBinding
import com.programminghut.ann.utils.EmergencyManager
import java.util.*

class FallAlertActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var binding: ActivityFallAlertBinding
    private lateinit var emergencyManager: EmergencyManager
    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var countDownTimer: CountDownTimer? = null
    private var isHandled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFallAlertBinding.inflate(layoutInflater)
        setContentView(binding.root)

        emergencyManager = EmergencyManager(this)
        tts = TextToSpeech(this, this)

        setupSpeechRecognizer()

        binding.btnFallYes.setOnClickListener {
            handleUserResponse(isSafe = true)
        }

        binding.btnFallNo.setOnClickListener {
            handleUserResponse(isSafe = false)
        }

        startCountdownTimer()
    }

    private fun startCountdownTimer() {
        countDownTimer?.cancel()
        countDownTimer = object : CountDownTimer(10000, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                if (isHandled) return
                val secondsLeft = (millisUntilFinished / 1000).toInt()
                binding.pbFallCountdown.progress = secondsLeft
                binding.tvFallTimerText.text = "Auto Emergency SOS in $secondsLeft seconds..."
            }

            override fun onFinish() {
                if (!isHandled) {
                    Log.d("VISIONGUIDE_FALL", "10-second countdown elapsed with no response. Escalating emergency.")
                    speakAndEscalate("No response after fall detection timeout")
                }
            }
        }.start()
    }

    private fun handleUserResponse(isSafe: Boolean) {
        if (isHandled) return
        isHandled = true
        countDownTimer?.cancel()
        speechRecognizer?.stopListening()

        if (isSafe) {
            Log.d("VISIONGUIDE_FALL", "User acknowledged safe after fall prompt.")
            speak("Glad you are okay. Returning to VisionGuide.")
            Toast.makeText(this, "Incident acknowledged. Emergency cancelled.", Toast.LENGTH_SHORT).show()
            finish()
        } else {
            Log.d("VISIONGUIDE_FALL", "User selected NO / NEED HELP after fall prompt.")
            speakAndEscalate("User indicated help needed after fall")
        }
    }

    private fun speakAndEscalate(reason: String) {
        isHandled = true
        countDownTimer?.cancel()
        speak("Triggering emergency SOS...")

        emergencyManager.escalateEmergency(reason) { success, details ->
            Toast.makeText(this, details, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private fun setupSpeechRecognizer() {
        try {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
            speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {}

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    if (!matches.isNullOrEmpty() && !isHandled) {
                        val text = matches[0].lowercase(Locale.getDefault())
                        Log.d("VISIONGUIDE_FALL", "Spoken response in fall prompt: $text")
                        if (text.contains("yes") || text.contains("okay") || text.contains("fine")) {
                            handleUserResponse(isSafe = true)
                        } else if (text.contains("no") || text.contains("help") || text.contains("sos")) {
                            handleUserResponse(isSafe = false)
                        }
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            }
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e("FallAlertActivity", "SpeechRecognizer setup error", e)
        }
    }

    private fun speak(message: String) {
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "FALL_TTS")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.US
            speak("A possible fall has been detected. Are you okay? Say yes, or press Yes or No.")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        countDownTimer?.cancel()
        speechRecognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
    }
}
