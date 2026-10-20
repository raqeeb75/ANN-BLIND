package com.programminghut.ann.ui

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.speech.tts.TextToSpeech
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.programminghut.ann.databinding.ActivityHomeMappingBinding
import com.programminghut.ann.models.HomeRoom
import com.programminghut.ann.models.RoomConnection
import com.programminghut.ann.models.SavedHome
import com.programminghut.ann.utils.HomeMapRepository
import java.util.*

class HomeMappingActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var binding: ActivityHomeMappingBinding
    private lateinit var repo: HomeMapRepository
    private var tts: TextToSpeech? = null

    private val roomsList = mutableListOf<HomeRoom>()
    private val connectionsList = mutableListOf<RoomConnection>()

    private lateinit var cameraDevice: CameraDevice
    private lateinit var cameraManager: CameraManager
    private lateinit var handler: Handler

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHomeMappingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        repo = HomeMapRepository(this)
        tts = TextToSpeech(this, this)

        // Pre-load existing saved map for House 1 if present
        val existingHome = repo.getHomeById("house_1")
        if (existingHome != null && existingHome.rooms.isNotEmpty()) {
            roomsList.addAll(existingHome.rooms)
            connectionsList.addAll(existingHome.connections)
            Log.d("VISIONGUIDE_MAP", "Pre-loaded ${roomsList.size} rooms for House 1")
        }

        val handlerThread = HandlerThread("mappingCameraThread")
        handlerThread.start()
        handler = Handler(handlerThread.looper)

        cameraManager = getSystemService(CAMERA_SERVICE) as CameraManager

        binding.textureViewMapping.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                openCamera()
            }
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                closeCamera()
                return true
            }
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
        }

        binding.btnMarkLocation.setOnClickListener {
            showRoomSelectionDialog()
        }

        binding.btnUndoMark.setOnClickListener {
            undoLastMark()
        }

        binding.btnFinishSave.setOnClickListener {
            saveHomeMap()
        }

        binding.btnViewHomeMap.setOnClickListener {
            showSavedLocationsListDialog()
        }

        updateMapOverlay()
    }

    private fun showRoomSelectionDialog() {
        val predefinedNames = arrayOf("Entrance", "Hall", "Living Room", "Kitchen", "Bedroom 1", "Bedroom 2", "Bathroom", "Dining Room", "Staircase", "Custom Name...")
        AlertDialog.Builder(this)
            .setTitle("Select Location Name")
            .setItems(predefinedNames) { _, which ->
                val selected = predefinedNames[which]
                if (selected == "Custom Name...") {
                    showCustomNameInput()
                } else {
                    addRoomNode(selected)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showCustomNameInput() {
        val input = EditText(this).apply { hint = "Enter location name" }
        AlertDialog.Builder(this)
            .setTitle("Custom Location Name")
            .setView(input)
            .setPositiveButton("Add") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) addRoomNode(name)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun addRoomNode(roomName: String) {
        val roomId = "room_${roomsList.size + 1}"
        val newRoom = HomeRoom(id = roomId, name = roomName, type = "room")

        if (roomsList.isNotEmpty()) {
            val previousRoom = roomsList.last()
            val connection = RoomConnection(fromRoomId = previousRoom.id, toRoomId = newRoom.id, connectionType = "doorway")
            connectionsList.add(connection)
        }

        roomsList.add(newRoom)
        updateMapOverlay()

        val announcement = "Marked $roomName. Walk to your next location and tap Mark Location."
        speak(announcement)
        binding.tvMappingStatus.text = "Marked ${roomsList.size} location(s): $roomName"
        Toast.makeText(this, "Marked $roomName", Toast.LENGTH_SHORT).show()
    }

    private fun undoLastMark() {
        if (roomsList.isNotEmpty()) {
            val removed = roomsList.removeAt(roomsList.size - 1)
            connectionsList.removeAll { it.fromRoomId == removed.id || it.toRoomId == removed.id }
            updateMapOverlay()
            speak("Undid last mark ${removed.name}.")
            binding.tvMappingStatus.text = "Removed ${removed.name}"
        } else {
            speak("No marked locations to undo.")
        }
    }

    private fun showSavedLocationsListDialog() {
        if (roomsList.isEmpty()) {
            Toast.makeText(this, "No saved locations in House 1 yet", Toast.LENGTH_SHORT).show()
            speak("No saved locations in House 1 map yet.")
            return
        }

        val roomDisplayArray = roomsList.map { it.name }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Saved Locations in House 1")
            .setItems(roomDisplayArray) { _, which ->
                val selectedRoom = roomsList[which]
                showLocationOptionsDialog(selectedRoom)
            }
            .setPositiveButton("Close", null)
            .show()
    }

    private fun showLocationOptionsDialog(room: HomeRoom) {
        val options = arrayOf("Rename Location", "Delete Location", "Connect To Another Location")
        AlertDialog.Builder(this)
            .setTitle("Location: ${room.name}")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> renameRoomDialog(room)
                    1 -> deleteRoom(room)
                    2 -> connectRoomDialog(room)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun renameRoomDialog(room: HomeRoom) {
        val input = EditText(this).apply { setText(room.name) }
        AlertDialog.Builder(this)
            .setTitle("Rename ${room.name}")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty()) {
                    val index = roomsList.indexOfFirst { it.id == room.id }
                    if (index != -1) {
                        roomsList[index] = room.copy(name = newName)
                        updateMapOverlay()
                        speak("Renamed location to $newName")
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteRoom(room: HomeRoom) {
        roomsList.removeAll { it.id == room.id }
        connectionsList.removeAll { it.fromRoomId == room.id || it.toRoomId == room.id }
        updateMapOverlay()
        speak("Deleted location ${room.name}")
        Toast.makeText(this, "Deleted ${room.name}", Toast.LENGTH_SHORT).show()
    }

    private fun connectRoomDialog(fromRoom: HomeRoom) {
        val otherRooms = roomsList.filter { it.id != fromRoom.id }
        if (otherRooms.isEmpty()) {
            Toast.makeText(this, "Need at least 2 locations to connect", Toast.LENGTH_SHORT).show()
            return
        }

        val namesArray = otherRooms.map { it.name }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Connect ${fromRoom.name} to:")
            .setItems(namesArray) { _, which ->
                val targetRoom = otherRooms[which]
                val connection = RoomConnection(fromRoomId = fromRoom.id, toRoomId = targetRoom.id, connectionType = "doorway")
                connectionsList.add(connection)
                updateMapOverlay()
                speak("Connected ${fromRoom.name} to ${targetRoom.name}")
                Toast.makeText(this, "Connected ${fromRoom.name} -> ${targetRoom.name}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun saveHomeMap() {
        if (roomsList.isEmpty()) {
            Toast.makeText(this, "Please mark at least one location before saving", Toast.LENGTH_SHORT).show()
            speak("Please mark at least one location before saving.")
            return
        }

        val savedHome = SavedHome(
            id = "house_1",
            name = "House 1",
            rooms = roomsList.toList(),
            connections = connectionsList.toList()
        )

        repo.saveHome(savedHome)
        speak("House 1 map saved successfully with ${roomsList.size} rooms.")
        Toast.makeText(this, "House 1 map saved successfully!", Toast.LENGTH_LONG).show()
        finish()
    }

    private fun updateMapOverlay() {
        val currentHome = SavedHome(id = "house_1", name = "House 1", rooms = roomsList.toList(), connections = connectionsList.toList())
        binding.homeMapView.setHomeMap(currentHome, roomsList.lastOrNull()?.id)
    }

    @SuppressLint("MissingPermission")
    private fun openCamera() {
        try {
            val cameraId = cameraManager.cameraIdList.getOrNull(0) ?: return
            cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(p0: CameraDevice) {
                    cameraDevice = p0
                    val st = binding.textureViewMapping.surfaceTexture ?: return
                    val surface = Surface(st)
                    val captureRequest = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                    captureRequest.addTarget(surface)
                    cameraDevice.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(p0: CameraCaptureSession) {
                            p0.setRepeatingRequest(captureRequest.build(), null, null)
                        }
                        override fun onConfigureFailed(p0: CameraCaptureSession) {}
                    }, handler)
                }
                override fun onDisconnected(p0: CameraDevice) {}
                override fun onError(p0: CameraDevice, p1: Int) {}
            }, handler)
        } catch (e: Exception) {
            Log.e("HomeMappingActivity", "Error opening camera", e)
        }
    }

    private fun closeCamera() {
        try {
            if (::cameraDevice.isInitialized) {
                cameraDevice.close()
            }
        } catch (e: Exception) {
            Log.e("HomeMappingActivity", "Error closing camera", e)
        }
    }

    private fun speak(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "MAPPING_TTS")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.US
            speak("Home mapping mode active. Walk through your home and tap Mark Location at each room.")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        closeCamera()
        tts?.stop()
        tts?.shutdown()
    }
}
