package com.programminghut.ann

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.*
import android.provider.MediaStore
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.firebase.auth.FirebaseAuth
import com.programminghut.ann.ml.SsdMobilenetV11Metadata1
import com.programminghut.ann.models.UserRole
import com.programminghut.ann.ui.CallActivity
import com.programminghut.ann.ui.FallAlertActivity
import com.programminghut.ann.ui.HomeMappingActivity
import com.programminghut.ann.utils.EmergencyManager
import com.programminghut.ann.utils.FallDetectionManager
import com.programminghut.ann.utils.HomeMapRepository
import com.programminghut.ann.utils.SettingsHelper
import com.programminghut.ann.utils.UserRoleManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.tensorflow.lite.support.common.FileUtil
import org.tensorflow.lite.support.image.ImageProcessor
import org.tensorflow.lite.support.image.TensorImage
import org.tensorflow.lite.support.image.ops.ResizeOp
import java.util.*

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private var labels: List<String> = emptyList()
    private lateinit var imageProcessor: ImageProcessor
    private lateinit var textureView: TextureView
    private lateinit var visionOverlay: VisionOverlayView
    private lateinit var aliaUi: View
    private lateinit var aliaBars: View
    private lateinit var tvAliaSubtitle: TextView
    private lateinit var tvAliaTranscription: TextView
    
    private lateinit var cameraDevice: CameraDevice
    private lateinit var handler: Handler
    private lateinit var cameraManager: CameraManager
    private var model: SsdMobilenetV11Metadata1? = null

    // VisionGuide Core
    private val memory = NavigationMemory()
    private val predictor = CollisionPredictor()
    private val depthEstimator = DepthEstimator()
    private val riskEngine = RiskAssessmentEngine()
    private val pathPlanner = SafePathPlanner()
    private val blueprintManager = BlueprintManager()
    private val roomRecognizer = RoomRecognizer(blueprintManager)
    private val sceneContext = SceneContextEngine()
    
    // Latest State for Voice Queries
    private var latestTrackedObstacles: List<NavigationMemory.TrackedObstacle> = emptyList()
    private var latestPlan: PathPlan? = null
    
    private lateinit var guidanceManager: GuidanceManager
    private lateinit var hapticManager: HapticManager
    private lateinit var ocrManager: OcrManager
    private lateinit var aliaAgent: AliaAgent
    private val bookingManager = BookingManager()
    private var tts: TextToSpeech? = null
    private lateinit var fallDetectionManager: FallDetectionManager
    private lateinit var emergencyManager: EmergencyManager
    
    // Voice/Interactivity
    private var speechRecognizer: SpeechRecognizer? = null
    private var isWaitingForDestination = false
    private var isWaitingForUberConfirmation = false
    private var uberDestination = ""
    private var currentDetectedRoom: BlueprintManager.Room? = null
    private var isProcessing = false
    private var isSpeechListening = false
    private var isAliaActive = false 
    private var forceAliaProcess = false
    private var toneGenerator: ToneGenerator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        checkPermissions()

        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100)
        } catch (e: Exception) {
            Log.e("MainActivity", "ToneGenerator init failed", e)
        }

        tts = TextToSpeech(this, this)
        guidanceManager = GuidanceManager(tts)
        ocrManager = OcrManager()
        aliaAgent = AliaAgent()
        emergencyManager = EmergencyManager(this)
        guidanceManager.setOnArrivalListener(object : GuidanceManager.OnArrivalListener {
            override fun onArrivedAtTarget(roomName: String) {
                // Arrival logic handled by guidanceManager
            }
        })
        hapticManager = HapticManager(this)
        
        try {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
            setupSpeechRecognizer()
        } catch (e: Exception) {
            Log.e("MainActivity", "SpeechRecognizer init failed", e)
        }

        try {
            labels = FileUtil.loadLabels(this, "labels.txt")
            imageProcessor = ImageProcessor.Builder().add(ResizeOp(300, 300, ResizeOp.ResizeMethod.BILINEAR)).build()
            model = SsdMobilenetV11Metadata1.newInstance(this)
        } catch (e: Exception) {
            Log.e("MainActivity", "ML Model or labels load failed", e)
        }
        
        val handlerThread = HandlerThread("visionThread"); handlerThread.start()
        handler = Handler(handlerThread.looper)

        fallDetectionManager = FallDetectionManager(this, object : FallDetectionManager.FallListener {
            override fun onPossibleFallDetected(confidence: Float) {
                val intent = Intent(this@MainActivity, FallAlertActivity::class.java)
                startActivity(intent)
            }
        })

        visionOverlay = findViewById(R.id.visionOverlay)
        textureView = findViewById(R.id.textureView)
        aliaUi = findViewById(R.id.aliaUi)
        aliaBars = findViewById(R.id.aliaBars)
        tvAliaSubtitle = findViewById(R.id.tvAliaSubtitle)
        tvAliaTranscription = findViewById(R.id.tvAliaTranscription)

        findViewById<FloatingActionButton>(R.id.btnAliaTrigger).setOnClickListener {
            activateAlia()
        }

        findViewById<ExtendedFloatingActionButton>(R.id.btnMarkHome).setOnClickListener {
            val intent = Intent(this, HomeMappingActivity::class.java)
            startActivity(intent)
        }

        findViewById<ExtendedFloatingActionButton>(R.id.btnHumanHelp).setOnClickListener {
            initiateHumanAssistanceCall()
        }

        findViewById<FloatingActionButton>(R.id.btnProfile).setOnClickListener {
            openProfileOrAuth()
        }

        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(p0: SurfaceTexture, p1: Int, p2: Int) { openCamera() }
            override fun onSurfaceTextureSizeChanged(p0: SurfaceTexture, p1: Int, p2: Int) {}
            override fun onSurfaceTextureDestroyed(p0: SurfaceTexture): Boolean = false

            override fun onSurfaceTextureUpdated(p0: SurfaceTexture) {
                if (isProcessing) return
                
                val currentBitmap = textureView.bitmap ?: return
                val currentModel = model ?: return
                isProcessing = true
                
                handler.post {
                    try {
                        val isBlocked = checkCameraBlockage(currentBitmap)

                        var image = TensorImage.fromBitmap(currentBitmap)
                        image = imageProcessor.process(image)

                        val outputs = currentModel.process(image)
                        val locations = outputs.locationsAsTensorBuffer.floatArray
                        val classes = outputs.classesAsTensorBuffer.floatArray
                        val scores = outputs.scoresAsTensorBuffer.floatArray

                        val instantaneousObstacles = mutableListOf<VisionObstacle>()
                        val hazardLabels = setOf("person", "car", "bus", "truck", "motorcycle", "bicycle", "chair", "couch", "bed", "dining table", "toilet")

                        for (i in scores.indices) {
                            if (scores[i] > 0.35f) {
                                var label = if (classes[i].toInt() in labels.indices) labels[classes[i].toInt()] else "Obstacle"
                                if (label == "???") label = "Obstacle"
                                
                                val rect = RectF(locations[i * 4 + 1], locations[i * 4], locations[i * 4 + 3], locations[i * 4 + 2])
                                val distance = depthEstimator.estimateDistance(label, rect)
                                
                                val isHighRisk = (hazardLabels.contains(label) && distance < 4.0f) || distance < 3.5f
                                
                                if (isHighRisk) {
                                    val riskScore = riskEngine.assessRisk(label, rect, distance)
                                    instantaneousObstacles.add(VisionObstacle(label, rect, distance, riskScore + 100f)) 
                                } else if (distance < 12.0f) {
                                    val riskScore = riskEngine.assessRisk(label, rect, distance)
                                    instantaneousObstacles.add(VisionObstacle(label, rect, distance, riskScore))
                                }
                            }
                        }

                        val trackedObstacles = memory.update(instantaneousObstacles, 0f, 0f, 0f)
                        latestTrackedObstacles = trackedObstacles
                        currentDetectedRoom = roomRecognizer.processDetections(trackedObstacles)

                        val prediction = predictor.predict(trackedObstacles)
                        val plan = pathPlanner.planPath(trackedObstacles)
                        latestPlan = plan

                        val isAliaBusy = isAliaActive || (tts?.isSpeaking == true) || (aliaUi.visibility == View.VISIBLE)
                        val primaryObstacle = trackedObstacles.maxByOrNull { it.riskScore }
                        
                        guidanceManager.provideGuidance(plan, primaryObstacle, trackedObstacles, prediction, isBlocked, currentDetectedRoom, isAliaBusy)
                        
                        val maxHazard = riskEngine.getHazardLevel(primaryObstacle?.riskScore ?: 0f)
                        if (!isAliaBusy) {
                            hapticManager.playFeedback(maxHazard, plan.steeringAngle)
                        }

                        runOnUiThread {
                            visionOverlay.updateOrientation(0f, 0f)
                            visionOverlay.updateData(plan, trackedObstacles)
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    } finally {
                        isProcessing = false
                    }
                }
            }
        }
        cameraManager = getSystemService(CAMERA_SERVICE) as CameraManager
    }

    private fun setupSpeechRecognizer() {
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isSpeechListening = true
            }
            override fun onBeginningOfSpeech() {
                if (aliaUi.visibility == View.VISIBLE || isWaitingForDestination || isWaitingForUberConfirmation) {
                    runOnUiThread { tvAliaSubtitle.text = "Hearing..." }
                }
            }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                isSpeechListening = false
            }
            override fun onError(error: Int) {
                isSpeechListening = false
                if (isAliaActive) startListening()
            }
            override fun onResults(results: Bundle?) {
                isSpeechListening = false
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!matches.isNullOrEmpty()) {
                    val spokenText = matches[0]
                    runOnUiThread { tvAliaTranscription.text = spokenText }
                    processAliaCommand(spokenText.lowercase(Locale.getDefault()))
                } else if (isAliaActive) {
                    startListening()
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
    }

    private fun processAliaCommand(text: String) {
        if (isWaitingForDestination) {
            isWaitingForDestination = false
            uberDestination = text
            askForUberConfirmation()
            return
        }

        if (isWaitingForUberConfirmation) {
            handleUberConfirmation(text)
            return
        }

        when {
            text.contains("house") || text.contains("inside") || text.contains("reached home") || text.contains("guide me") || text.contains("take me to") || text.contains("where am i") || text.contains("marked locations") || text.contains("home map") -> {
                deactivateAlia()
                handleIndoorGuidanceVoiceCommand(text)
            }
            text.contains("emergency") || text.contains("sos") || text.contains("call contact") || (text.contains("need") && text.contains("help")) -> {
                deactivateAlia()
                handleVoiceEmergencyCall()
            }
            text.contains("human") || text.contains("volunteer") || text.contains("call human") -> {
                deactivateAlia()
                initiateHumanAssistanceCall()
            }
            text.contains("read") || text.contains("text") || text.contains("ocr") -> performOCR()
            text.contains("describe") || text.contains("what do you see") || text.contains("around me") -> describeScene(text)
            text.contains("status") || text.contains("check connection") || text.contains("api") -> checkApiStatus()
            text.contains("uber") || text.contains("cab") || text.contains("ride") -> handleUberVoiceCommand(text)
            text.contains("stop") || text.contains("cancel") || text.contains("dismiss") -> {
                speakWithAlia("Okay, stopping.", "ALIA_DISMISS")
            }
            else -> describeScene(text)
        }
    }

    private fun handleIndoorGuidanceVoiceCommand(text: String) {
        val homeRepo = HomeMapRepository(this)
        val savedHome = homeRepo.getHomeById("house_1")

        if (savedHome == null || savedHome.rooms.isEmpty()) {
            speakWithAlia("No saved map found for House 1. Please tap Mark My Home on the main screen to map your house first.", "NO_HOUSE_MAP")
            Toast.makeText(this, "Please map your home first using Mark My Home", Toast.LENGTH_LONG).show()
            return
        }

        when {
            text.contains("reached home") || text.contains("inside house") || text.contains("inside house 1") -> {
                val roomListString = savedHome.rooms.joinToString(", ") { it.name }
                speakWithAlia("Welcome home. House 1 map loaded with ${savedHome.rooms.size} marked locations: $roomListString. Where would you like to go?", "HOME_ARRIVED")
                Toast.makeText(this, "House 1 map loaded (${savedHome.rooms.size} rooms)", Toast.LENGTH_SHORT).show()
            }

            text.contains("read") || text.contains("marked locations") || text.contains("show my home map") || text.contains("all rooms") -> {
                val roomListString = savedHome.rooms.joinToString(", ") { it.name }
                speakWithAlia("House 1 contains ${savedHome.rooms.size} marked locations: $roomListString.", "READ_LOCATIONS")
                Toast.makeText(this, "House 1 Rooms: $roomListString", Toast.LENGTH_LONG).show()
            }

            text.contains("where am i") -> {
                val currentRoomName = currentDetectedRoom?.name ?: savedHome.rooms.firstOrNull()?.name ?: "Entrance"
                speakWithAlia("You are inside House 1. Your estimated current location is $currentRoomName.", "LOCATION_ANN")
            }

            else -> {
                val targetRoom = savedHome.rooms.firstOrNull { room -> text.contains(room.name.lowercase(Locale.getDefault())) }
                if (targetRoom != null) {
                    val startRoomName = currentDetectedRoom?.name ?: savedHome.rooms.firstOrNull()?.name ?: "Entrance"
                    val announcement = "Navigating in House 1 from $startRoomName to ${targetRoom.name}. Walk forward carefully."
                    speakWithAlia(announcement, "INDOOR_NAV_START")
                    Toast.makeText(this, "Navigating to ${targetRoom.name}", Toast.LENGTH_SHORT).show()
                } else {
                    val roomNames = savedHome.rooms.joinToString(", ") { it.name }
                    speakWithAlia("House 1 map is active. Available locations are: $roomNames. Where would you like to go?", "INDOOR_NAV_PROMPT")
                }
            }
        }
    }

    private fun handleVoiceEmergencyCall() {
        if (!emergencyManager.hasEmergencyContact()) {
            speakWithAlia("No emergency contact configured in Settings. Please open Settings to add an emergency contact.", "NO_EMERGENCY_CONTACT")
            Toast.makeText(this, "Please configure Emergency Contact in Settings", Toast.LENGTH_LONG).show()
            return
        }

        val contactName = emergencyManager.getEmergencyContactName()
        speakWithAlia("Emergency command recognized. Placing call to $contactName now.", "VOICE_EMERGENCY_CALL")

        Handler(Looper.getMainLooper()).postDelayed({
            emergencyManager.escalateEmergency("Voice command emergency trigger") { success, details ->
                Log.d("VISIONGUIDE_SOS", "Voice emergency call status: $details")
            }
        }, 2500)
    }

    private fun checkApiStatus() {
        speakWithAlia("Checking my connection to the cloud. Please wait.", "API_CHECK_START")
        CoroutineScope(Dispatchers.Main).launch {
            try {
                val working = aliaAgent.testApiConnection()
                if (working) {
                    speakWithAlia("Connection successful. Artificial intelligence is online and ready.", "API_CHECK_SUCCESS")
                } else {
                    speakWithAlia("Cloud AI is currently offline. Operating in on-device vision mode.", "API_CHECK_FAIL")
                }
            } catch (e: Exception) {
                speakWithAlia("Operating in on-device vision mode.", "API_CHECK_ERROR")
            }
        }
    }

    private fun describeScene(userQuery: String? = null) {
        runOnUiThread { tvAliaSubtitle.text = "Processing..." }
        CoroutineScope(Dispatchers.Main).launch {
            try {
                val summary = aliaAgent.analyzeScene(latestTrackedObstacles, currentDetectedRoom?.name, userQuery)
                speakWithAlia(summary, "SCENE_SUMMARY")
            } catch (e: Exception) {
                speakWithAlia("Area in front of you detected. Please proceed with caution.", "SCENE_SUMMARY_ERROR")
            }
        }
    }

    private fun handleUberConfirmation(text: String) {
        val confirmed = listOf("yes", "confirm", "yeah", "ok", "book it", "correct", "sure", "do it")
        val cancelled = listOf("no", "cancel", "stop", "don't", "wait")
        
        if (confirmed.any { text.contains(it) }) {
            isWaitingForUberConfirmation = false
            bookUber(uberDestination)
            if (currentDetectedRoom?.name != "Front Door") startNavigatingToExit()
        } else if (cancelled.any { text.contains(it) }) {
            speakWithAlia("Uber booking cancelled.", "UBER_CANCEL")
        }
    }

    private fun activateAlia() {
        isAliaActive = true
        forceAliaProcess = true
        
        speechRecognizer?.stopListening()
        try {
            toneGenerator?.startTone(ToneGenerator.TONE_PROP_ACK, 100)
        } catch (e: Exception) {
            e.printStackTrace()
        }

        runOnUiThread {
            if (aliaUi.visibility != View.VISIBLE) {
                aliaUi.visibility = View.VISIBLE
                tvAliaSubtitle.text = "I'm listening..."
                tvAliaTranscription.text = ""
                startAliaAnimation()
                hapticManager.stop()
            }
        }
        Handler(Looper.getMainLooper()).postDelayed({ startListening() }, 500)
    }

    private fun startAliaAnimation() {
        if (!isAliaActive) return
        
        aliaBars.animate()
            .scaleY(1.3f)
            .scaleX(1.1f)
            .setDuration(400)
            .withEndAction {
                aliaBars.animate()
                    .scaleY(0.9f)
                    .scaleX(0.95f)
                    .setDuration(450)
                    .withEndAction { startAliaAnimation() }
                    .start()
            }.start()
    }

    private fun speakWithAlia(message: String, id: String) {
        runOnUiThread {
            tvAliaSubtitle.text = "Speaking..."
            tvAliaTranscription.text = message
        }
        val params = Bundle()
        params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, params, id)
    }

    private fun deactivateAlia() {
        isAliaActive = false
        isWaitingForDestination = false
        isWaitingForUberConfirmation = false
        runOnUiThread {
            aliaUi.animate()
                .alpha(0f)
                .setDuration(300)
                .withEndAction { 
                    aliaUi.visibility = View.GONE
                    aliaUi.alpha = 1f
                }.start()
        }
    }

    private fun startListening() {
        if (isSpeechListening) return 
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
        
        runOnUiThread { 
            try {
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                isSpeechListening = false
            }
        }
    }

    private fun startNavigatingToExit() {
        val currentRoomId = currentDetectedRoom?.id ?: "living_room"
        val path = blueprintManager.findPath(currentRoomId, "exit")
        if (path != null) guidanceManager.setNavigationPath(path, "Front Door")
    }

    private fun handleUberVoiceCommand(text: String) {
        runOnUiThread { 
            aliaUi.visibility = View.VISIBLE
            tvAliaSubtitle.text = "Booking Mode Active"
        }
        val toIndex = text.indexOf(" to ")
        if (toIndex != -1) {
            uberDestination = text.substring(toIndex + 4).trim()
            if (uberDestination.isNotEmpty()) askForUberConfirmation() else promptForDestination()
        } else promptForDestination()
    }

    private fun promptForDestination() {
        isWaitingForDestination = true
        runOnUiThread {
            latestPlan?.let { 
                visionOverlay.updateData(it.copy(steeringAngle = 0f, suggestedAction = Action.MOVE_FORWARD), emptyList())
            } ?: visionOverlay.updateData(PathPlan(0f, 1f, Action.MOVE_FORWARD, FloatArray(0)), emptyList())
            aliaUi.visibility = View.VISIBLE
            tvAliaSubtitle.text = "Where would you like to go?"
        }
        speakWithAlia("Where would you like to go?", "DEST_ASK")
    }

    private fun askForUberConfirmation() {
        isWaitingForUberConfirmation = true
        runOnUiThread {
            latestPlan?.let { 
                visionOverlay.updateData(it.copy(steeringAngle = 0f, suggestedAction = Action.MOVE_FORWARD), emptyList())
            } ?: visionOverlay.updateData(PathPlan(0f, 1f, Action.MOVE_FORWARD, FloatArray(0)), emptyList())
            aliaUi.visibility = View.VISIBLE
            tvAliaSubtitle.text = "Confirm Uber to $uberDestination?"
        }
        speakWithAlia("I found a ride to $uberDestination. Should I confirm this booking?", "UBER_CONFIRM")
    }

    private fun performOCR() {
        val bitmap = textureView.bitmap ?: return
        speakWithAlia("Reading. Please hold still.", "OCR_START")
        ocrManager.detectText(bitmap, object : OcrManager.OcrCallback {
            override fun onTextDetected(text: String) { guidanceManager.speakOCRResult(text) }
            override fun onError(e: Exception) { speakWithAlia("Sorry, I couldn't read the text.", "OCR_ERROR") }
        })
    }

    private fun bookUber(destination: String) {
        runOnUiThread {
            aliaUi.visibility = View.VISIBLE
            tvAliaSubtitle.text = "BOOKING IN PROGRESS..."
        }
        speakWithAlia("Okay, I'm booking your ride to $destination now. One moment.", "UBER_BOOK_START")
        CoroutineScope(Dispatchers.Main).launch {
            try {
                val ride = bookingManager.bookRide(destination)
                runOnUiThread {
                    tvAliaSubtitle.text = "RIDE CONFIRMED"
                    tvAliaTranscription.text = "${ride.carModel}\nETA: ${ride.etaMinutes} mins"
                }
                val announcement = "Success. I've booked your ride. Driver ${ride.driverName} is in a ${ride.carModel}. They will arrive in ${ride.etaMinutes} minutes."
                speakWithAlia(announcement, "UBER_BOOK_SUCCESS")
                Handler(Looper.getMainLooper()).postDelayed({ deactivateAlia() }, 8000)
            } catch (e: Exception) {
                speakWithAlia("I'm sorry, I couldn't complete the booking.", "UBER_BOOK_ERROR")
                runOnUiThread { tvAliaSubtitle.text = "BOOKING FAILED" }
            }
        }
    }

    private fun initiateHumanAssistanceCall() {
        try {
            speechRecognizer?.stopListening()
            tts?.stop()
            deactivateAlia()
            closeCamera()
        } catch (e: Exception) {
            Log.e("MainActivity", "Error preparing for call", e)
        }

        val intent = Intent(this, CallActivity::class.java).apply {
            putExtra("isCaller", true)
        }
        startActivity(intent)
    }

    private fun openProfileOrAuth() {
        SettingsHelper.showSettingsDialog(this)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1001 && resultCode == RESULT_OK && data != null) {
            val bitmap = MediaStore.Images.Media.getBitmap(this.contentResolver, data.data)
            blueprintManager.scanBlueprintImage(bitmap)
            Toast.makeText(this, "Blueprint scanned.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun closeCamera() {
        try {
            if (::cameraDevice.isInitialized) {
                cameraDevice.close()
            }
        } catch (e: Exception) {
            Log.e("MainActivity", "Error closing camera", e)
        }
    }

    override fun onResume() {
        super.onResume()
        if (textureView.isAvailable) {
            openCamera()
        }
        startListening()
        if (::fallDetectionManager.isInitialized) {
            fallDetectionManager.startMonitoring()
        }
    }

    override fun onPause() {
        super.onPause()
        speechRecognizer?.stopListening()
        closeCamera()
        if (::fallDetectionManager.isInitialized) {
            fallDetectionManager.stopMonitoring()
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.US
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { runOnUiThread { speechRecognizer?.stopListening() } }
                override fun onDone(utteranceId: String?) {
                    if (utteranceId == "ALIA_DISMISS" || utteranceId == "UBER_BOOK_SUCCESS" || utteranceId == "UBER_CANCEL") {
                        deactivateAlia()
                    }
                    runOnUiThread { startListening() }
                }
                override fun onError(utteranceId: String?) { 
                    Log.e("MainActivity", "TTS Error: $utteranceId")
                    runOnUiThread { 
                        tvAliaSubtitle.text = "Error speaking response."
                        startListening() 
                    }
                }
            })
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        closeCamera()
        try { model?.close() } catch (e: Exception) {}
        try { tts?.stop(); tts?.shutdown() } catch (e: Exception) {}
        try { hapticManager.stop() } catch (e: Exception) {}
        try { speechRecognizer?.destroy() } catch (e: Exception) {}
        try { toneGenerator?.release() } catch (e: Exception) {}
    }

    @SuppressLint("MissingPermission")
    private fun openCamera() {
        val cameraId = cameraManager.cameraIdList.getOrNull(0) ?: return
        cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
            override fun onOpened(p0: CameraDevice) {
                cameraDevice = p0
                val st = textureView.surfaceTexture ?: return
                val surface = Surface(st)
                val captureRequest = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                captureRequest.addTarget(surface)
                cameraDevice.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(p0: CameraCaptureSession) { p0.setRepeatingRequest(captureRequest.build(), null, null) }
                    override fun onConfigureFailed(p0: CameraCaptureSession) {}
                }, handler)
            }
            override fun onDisconnected(p0: CameraDevice) {}
            override fun onError(p0: CameraDevice, p1: Int) {}
        }, handler)
    }

    private fun checkPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.SEND_SMS,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = permissions.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 101)
    }

    private fun checkCameraBlockage(bitmap: Bitmap): Boolean {
        val step = 40; var total = 0L; var count = 0
        for (y in 0 until bitmap.height step step) {
            for (x in 0 until bitmap.width step step) {
                val p = bitmap.getPixel(x, y)
                total += (0.299 * Color.red(p) + 0.587 * Color.green(p) + 0.114 * Color.blue(p)).toLong()
                count++
            }
        }
        return (if (count > 0) total / count else 255) < 15
    }
}
