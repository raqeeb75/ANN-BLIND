package com.programminghut.ann.webrtc

import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.programminghut.ann.models.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.webrtc.IceCandidate
import org.webrtc.SessionDescription
import java.io.IOException

class CallRepository {

    private var db: FirebaseFirestore? = null
    private var auth: FirebaseAuth? = null

    init {
        try {
            db = FirebaseFirestore.getInstance()
            auth = FirebaseAuth.getInstance()
            try {
                val app = FirebaseApp.getInstance()
                val options = app.options
                Log.d("VISIONGUIDE_CALL", "Firebase Initialized. Project ID: ${options.projectId}, Application ID: ${options.applicationId}")
                if (options.apiKey.contains("DummyKey")) {
                    Log.e("VISIONGUIDE_CALL", "CRITICAL WARNING: app/google-services.json contains PLACEHOLDER API Key '${options.apiKey}'. Firebase Auth and Firestore network calls WILL HANG or FAIL!")
                } else {
                    Log.d("VISIONGUIDE_CALL", "Firebase API Key is valid: ${options.apiKey.take(8)}...")
                }
            } catch (e: Exception) {
                Log.e("VISIONGUIDE_CALL", "Error inspecting Firebase App Options", e)
            }
        } catch (e: Exception) {
            Log.e("VISIONGUIDE_CALL", "Firebase initialization exception", e)
        }
    }

    val currentUserId: String?
        get() = try { auth?.currentUser?.uid } catch (e: Exception) { null }

    fun ensureAnonymousSessionAndRole(role: String, onComplete: (Boolean, String?) -> Unit) {
        try {
            val firestore = db
            val firebaseAuth = auth
            if (firestore == null || firebaseAuth == null) {
                Log.e("VISIONGUIDE_CALL", "ensureAnonymousSessionAndRole failed: Firebase not initialized")
                return onComplete(false, "Firebase not initialized")
            }

            val currentUser = firebaseAuth.currentUser
            Log.d("VISIONGUIDE_CALL", "ensureAnonymousSessionAndRole for role: $role. Current UID: ${currentUser?.uid}")

            if (currentUser != null) {
                val displayName = if (role == UserRole.VOLUNTEER) "Sighted Volunteer" else "Visually Impaired User"
                val updates = mapOf(
                    "userId" to currentUser.uid,
                    "displayName" to displayName,
                    "role" to role,
                    "volunteerAvailable" to (role == UserRole.VOLUNTEER)
                )
                firestore.collection("users").document(currentUser.uid)
                    .set(updates, SetOptions.merge())
                    .addOnSuccessListener {
                        Log.d("VISIONGUIDE_CALL", "Successfully updated user profile in Firestore for UID: ${currentUser.uid}, role: $role")
                        onComplete(true, null)
                    }
                    .addOnFailureListener { e ->
                        Log.e("VISIONGUIDE_CALL", "Failed to update profile in Firestore: ${e.localizedMessage}", e)
                        onComplete(false, e.localizedMessage)
                    }
            } else {
                Log.d("VISIONGUIDE_CALL", "No current user, initiating signInAnonymously...")
                firebaseAuth.signInAnonymously()
                    .addOnSuccessListener { authResult ->
                        val uid = authResult.user?.uid ?: return@addOnSuccessListener onComplete(false, "No UID")
                        Log.d("VISIONGUIDE_CALL", "signInAnonymously succeeded with UID: $uid")
                        val displayName = if (role == UserRole.VOLUNTEER) "Sighted Volunteer" else "Visually Impaired User"
                        val profile = UserProfile(
                            userId = uid,
                            displayName = displayName,
                            email = "",
                            role = role,
                            volunteerAvailable = (role == UserRole.VOLUNTEER),
                            volunteerVerified = false
                        )
                        firestore.collection("users").document(uid).set(profile)
                            .addOnSuccessListener {
                                Log.d("VISIONGUIDE_CALL", "Created profile document for UID: $uid, role: $role")
                                onComplete(true, null)
                            }
                            .addOnFailureListener { e ->
                                Log.e("VISIONGUIDE_CALL", "Failed to set user document: ${e.localizedMessage}", e)
                                onComplete(false, e.localizedMessage)
                            }
                    }
                    .addOnFailureListener { e ->
                        Log.e("VISIONGUIDE_CALL", "signInAnonymously failed: ${e.localizedMessage}", e)
                        onComplete(false, e.localizedMessage)
                    }
            }
        } catch (e: Exception) {
            Log.e("VISIONGUIDE_CALL", "ensureAnonymousSessionAndRole exception: ${e.localizedMessage}", e)
            onComplete(false, e.localizedMessage)
        }
    }

    // User Profile management
    fun createUserProfile(displayName: String, email: String, role: String, onComplete: (Boolean, String?) -> Unit) {
        try {
            val firestore = db ?: return onComplete(false, "Firestore not available")
            val uid = currentUserId ?: return onComplete(false, "Not authenticated")
            val profile = UserProfile(
                userId = uid,
                displayName = displayName,
                email = email,
                role = role,
                volunteerAvailable = (role == UserRole.VOLUNTEER),
                volunteerVerified = true
            )

            firestore.collection("users").document(uid).set(profile)
                .addOnSuccessListener { onComplete(true, null) }
                .addOnFailureListener { e -> onComplete(false, e.localizedMessage) }
        } catch (e: Exception) {
            onComplete(false, e.localizedMessage)
        }
    }

    fun getUserProfile(userId: String, onResult: (UserProfile?) -> Unit) {
        try {
            val firestore = db ?: return onResult(null)
            firestore.collection("users").document(userId).get()
                .addOnSuccessListener { doc ->
                    if (doc.exists()) {
                        onResult(doc.toObject(UserProfile::class.java))
                    } else {
                        onResult(null)
                    }
                }
                .addOnFailureListener { onResult(null) }
        } catch (e: Exception) {
            onResult(null)
        }
    }

    fun updateUserRole(newRole: String, onComplete: (Boolean) -> Unit) {
        try {
            val firestore = db ?: return onComplete(false)
            val uid = currentUserId ?: return onComplete(false)
            val updates = mutableMapOf<String, Any>(
                "role" to newRole,
                "volunteerAvailable" to (newRole == UserRole.VOLUNTEER)
            )
            firestore.collection("users").document(uid).update(updates)
                .addOnSuccessListener { onComplete(true) }
                .addOnFailureListener { onComplete(false) }
        } catch (e: Exception) {
            onComplete(false)
        }
    }

    fun updateVolunteerAvailability(available: Boolean, onComplete: (Boolean) -> Unit) {
        try {
            val firestore = db ?: return onComplete(false)
            val uid = currentUserId ?: return onComplete(false)
            firestore.collection("users").document(uid).update("volunteerAvailable", available)
                .addOnSuccessListener { onComplete(true) }
                .addOnFailureListener { onComplete(false) }
        } catch (e: Exception) {
            onComplete(false)
        }
    }

    fun updateVolunteerVerification(verified: Boolean, onComplete: (Boolean) -> Unit) {
        try {
            val firestore = db ?: return onComplete(false)
            val uid = currentUserId ?: return onComplete(false)
            firestore.collection("users").document(uid).update("volunteerVerified", verified)
                .addOnSuccessListener { onComplete(true) }
                .addOnFailureListener { onComplete(false) }
        } catch (e: Exception) {
            onComplete(false)
        }
    }

    fun updateFcmToken(token: String) {
        try {
            val firestore = db ?: return
            val uid = currentUserId ?: return
            firestore.collection("users").document(uid).update("fcmToken", token)
        } catch (e: Exception) {
            Log.e("CallRepository", "Error updating FCM token", e)
        }
    }

    private fun sendFcmNotification(fcmToken: String, requestId: String, callerName: String) {
        if (fcmToken.isEmpty()) return
        try {
            val client = OkHttpClient()
            val json = JSONObject().apply {
                put("to", fcmToken)
                put("priority", "high")
                put("data", JSONObject().apply {
                    put("type", "INCOMING_CALL")
                    put("requestId", requestId)
                    put("callerName", callerName)
                })
            }

            val requestBody = json.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url("https://fcm.googleapis.com/fcm/send")
                .post(requestBody)
                .build()

            client.newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    Log.e("CallRepository", "Failed to send FCM notification", e)
                }
                override fun onResponse(call: Call, response: Response) {
                    Log.d("CallRepository", "FCM notification response: ${response.code}")
                    response.close()
                }
            })
        } catch (e: Exception) {
            Log.e("CallRepository", "Error building/sending FCM notification", e)
        }
    }

    // Assistance Request Routing
    fun createAssistanceRequest(callerName: String, onResult: (AssistanceRequest?, String?) -> Unit) {
        try {
            val firestore = db ?: return onResult(null, "Database offline")
            val uid = currentUserId ?: return onResult(null, "User not logged in")

            Log.d("VISIONGUIDE_CALL", "Initiating assistance request from $callerName (Caller UID: $uid)")

            // Query volunteers and filter safely
            firestore.collection("users")
                .whereEqualTo("role", UserRole.VOLUNTEER)
                .get()
                .addOnSuccessListener { snapshot ->
                    val volunteers = snapshot.documents.mapNotNull { it.toObject(UserProfile::class.java) }
                    Log.d("VISIONGUIDE_CALL", "Total volunteer profiles found in Firestore: ${volunteers.size}")

                    for (v in volunteers) {
                        Log.d("VISIONGUIDE_CALL", "Volunteer found in DB -> UID: ${v.userId}, Name: ${v.displayName}, Role: ${v.role}, Available: ${v.volunteerAvailable}")
                    }

                    val availableVolunteers = volunteers.filter {
                        it.volunteerAvailable && it.userId.isNotEmpty() && it.userId != uid
                    }

                    if (availableVolunteers.isEmpty()) {
                        Log.w("VISIONGUIDE_CALL", "No eligible available volunteers online (total volunteers=${volunteers.size}, callerUid=$uid)")
                        onResult(null, "No available volunteers right now. Please ensure Phone 2 is open as Sighted Volunteer.")
                        return@addOnSuccessListener
                    }

                    // Pick first available volunteer
                    val selectedVolunteer = availableVolunteers.first()
                    Log.d("VISIONGUIDE_CALL", "Selected volunteer: ${selectedVolunteer.displayName} (Volunteer UID: ${selectedVolunteer.userId})")
                    val requestId = firestore.collection("assistance_requests").document().id

                    val request = AssistanceRequest(
                        requestId = requestId,
                        callerId = uid,
                        callerName = callerName,
                        assignedVolunteerId = selectedVolunteer.userId,
                        assignedVolunteerName = selectedVolunteer.displayName,
                        status = CallStatus.RINGING,
                        createdAt = System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis()
                    )

                    // Atomically reserve volunteer and create request
                    firestore.runTransaction { transaction ->
                        val userRef = firestore.collection("users").document(selectedVolunteer.userId)
                        val reqRef = firestore.collection("assistance_requests").document(requestId)

                        transaction.update(userRef, "volunteerAvailable", false)
                        transaction.set(reqRef, request)
                    }.addOnSuccessListener {
                        Log.d("VISIONGUIDE_CALL", "Successfully created assistance_request docId: $requestId assigned to volunteer UID: ${selectedVolunteer.userId}")
                        recordCallHistory(uid, selectedVolunteer.displayName, "Volunteer", CallStatus.RINGING)
                        recordCallHistory(selectedVolunteer.userId, callerName, "Blind User", CallStatus.RINGING)
                        sendFcmNotification(selectedVolunteer.fcmToken, requestId, callerName)
                        onResult(request, null)
                    }.addOnFailureListener { e ->
                        Log.e("VISIONGUIDE_CALL", "Transaction failed creating request: ${e.localizedMessage}", e)
                        onResult(null, "Failed to connect: ${e.localizedMessage}")
                    }
                }
                .addOnFailureListener { e ->
                    Log.e("VISIONGUIDE_CALL", "Query failed finding volunteers: ${e.localizedMessage}", e)
                    onResult(null, "Failed to find volunteer: ${e.localizedMessage}")
                }
        } catch (e: Exception) {
            Log.e("VISIONGUIDE_CALL", "Error in createAssistanceRequest: ${e.localizedMessage}", e)
            onResult(null, "Error: ${e.localizedMessage}")
        }
    }

    fun listenToAssistanceRequest(requestId: String, onUpdate: (AssistanceRequest) -> Unit): ListenerRegistration? {
        return try {
            val firestore = db ?: return null
            firestore.collection("assistance_requests").document(requestId)
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
                    val request = snapshot.toObject(AssistanceRequest::class.java)
                    request?.let { onUpdate(it) }
                }
        } catch (e: Exception) {
            null
        }
    }

    fun listenToIncomingRequests(volunteerId: String, onRequest: (AssistanceRequest) -> Unit): ListenerRegistration? {
        return try {
            val firestore = db ?: return null
            Log.d("VisionGuide_Debug", "Attaching listenToIncomingRequests for volunteer UID: $volunteerId")
            firestore.collection("assistance_requests")
                .whereEqualTo("assignedVolunteerId", volunteerId)
                .whereEqualTo("status", CallStatus.RINGING)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        Log.e("VisionGuide_Debug", "Error in listenToIncomingRequests snapshot listener: ${error.localizedMessage}", error)
                        return@addSnapshotListener
                    }
                    if (snapshot == null || snapshot.isEmpty) {
                        Log.d("VisionGuide_Debug", "listenToIncomingRequests snapshot update: 0 ringing requests for volunteer $volunteerId")
                        return@addSnapshotListener
                    }
                    Log.d("VisionGuide_Debug", "listenToIncomingRequests snapshot received ${snapshot.documents.size} ringing document(s)")
                    for (doc in snapshot.documents) {
                        val request = doc.toObject(AssistanceRequest::class.java)
                        if (request != null) {
                            Log.d("VisionGuide_Debug", "Triggering onRequest for requestId: ${request.requestId}, callerName: ${request.callerName}")
                            onRequest(request)
                        }
                    }
                }
        } catch (e: Exception) {
            Log.e("VisionGuide_Debug", "listenToIncomingRequests exception: ${e.localizedMessage}", e)
            null
        }
    }

    fun acceptCall(requestId: String, onComplete: (Boolean) -> Unit) {
        try {
            val firestore = db ?: return onComplete(false)
            firestore.collection("assistance_requests").document(requestId).update(
                mapOf(
                    "status" to CallStatus.ACCEPTED,
                    "updatedAt" to System.currentTimeMillis()
                )
            ).addOnSuccessListener { onComplete(true) }
                .addOnFailureListener { onComplete(false) }
        } catch (e: Exception) {
            onComplete(false)
        }
    }

    fun declineCall(requestId: String, volunteerId: String, onComplete: (Boolean) -> Unit) {
        try {
            val firestore = db ?: return onComplete(false)
            firestore.runTransaction { transaction ->
                val reqRef = firestore.collection("assistance_requests").document(requestId)
                val userRef = firestore.collection("users").document(volunteerId)

                transaction.update(reqRef, "status", CallStatus.DECLINED, "updatedAt", System.currentTimeMillis())
                transaction.update(userRef, "volunteerAvailable", true)
            }.addOnSuccessListener { onComplete(true) }
                .addOnFailureListener { onComplete(false) }
        } catch (e: Exception) {
            onComplete(false)
        }
    }

    fun cancelCall(requestId: String, volunteerId: String?, onComplete: (Boolean) -> Unit) {
        try {
            val firestore = db ?: return onComplete(false)
            firestore.runTransaction { transaction ->
                val reqRef = firestore.collection("assistance_requests").document(requestId)
                transaction.update(reqRef, "status", CallStatus.CANCELLED, "updatedAt", System.currentTimeMillis())
                if (!volunteerId.isNullOrEmpty()) {
                    val userRef = firestore.collection("users").document(volunteerId)
                    transaction.update(userRef, "volunteerAvailable", true)
                }
            }.addOnSuccessListener { onComplete(true) }
                .addOnFailureListener { onComplete(false) }
        } catch (e: Exception) {
            onComplete(false)
        }
    }

    fun endCall(requestId: String, volunteerId: String?, onComplete: (Boolean) -> Unit) {
        try {
            val firestore = db ?: return onComplete(false)
            firestore.runTransaction { transaction ->
                val reqRef = firestore.collection("assistance_requests").document(requestId)
                transaction.update(reqRef, "status", CallStatus.ENDED, "updatedAt", System.currentTimeMillis())
                if (!volunteerId.isNullOrEmpty()) {
                    val userRef = firestore.collection("users").document(volunteerId)
                    transaction.update(userRef, "volunteerAvailable", true)
                }
            }.addOnSuccessListener { onComplete(true) }
                .addOnFailureListener { onComplete(false) }
        } catch (e: Exception) {
            onComplete(false)
        }
    }

    // WebRTC Signaling
    fun sendOffer(requestId: String, sdp: SessionDescription) {
        try {
            val firestore = db ?: return
            val offerMap = mapOf("sdp" to sdp.description, "type" to sdp.type.canonicalForm())
            firestore.collection("assistance_requests").document(requestId).update("offer", offerMap)
        } catch (e: Exception) {
            Log.e("CallRepository", "Error sending offer", e)
        }
    }

    fun sendAnswer(requestId: String, sdp: SessionDescription) {
        try {
            val firestore = db ?: return
            val answerMap = mapOf("sdp" to sdp.description, "type" to sdp.type.canonicalForm())
            firestore.collection("assistance_requests").document(requestId).update("answer", answerMap)
        } catch (e: Exception) {
            Log.e("CallRepository", "Error sending answer", e)
        }
    }

    fun sendIceCandidate(requestId: String, isCaller: Boolean, candidate: IceCandidate) {
        try {
            val firestore = db ?: return
            val collectionName = if (isCaller) "callerCandidates" else "volunteerCandidates"
            val model = IceCandidateModel(
                sdp = candidate.sdp,
                sdpMid = candidate.sdpMid,
                sdpMLineIndex = candidate.sdpMLineIndex
            )
            firestore.collection("assistance_requests").document(requestId)
                .collection(collectionName).add(model)
        } catch (e: Exception) {
            Log.e("CallRepository", "Error sending ICE candidate", e)
        }
    }

    fun listenToIceCandidates(requestId: String, listenForCallerCandidates: Boolean, onCandidate: (IceCandidate) -> Unit): ListenerRegistration? {
        return try {
            val firestore = db ?: return null
            val collectionName = if (listenForCallerCandidates) "callerCandidates" else "volunteerCandidates"
            firestore.collection("assistance_requests").document(requestId)
                .collection(collectionName)
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null) return@addSnapshotListener
                    for (change in snapshot.documentChanges) {
                        if (change.type == DocumentChange.Type.ADDED) {
                            val data = change.document.toObject(IceCandidateModel::class.java)
                            val candidate = IceCandidate(data.sdpMid, data.sdpMLineIndex, data.sdp)
                            onCandidate(candidate)
                        }
                    }
                }
        } catch (e: Exception) {
            null
        }
    }

    private fun recordCallHistory(userId: String, otherParty: String, role: String, status: String) {
        try {
            val firestore = db ?: return
            val item = CallHistoryItem(
                id = firestore.collection("users").document(userId).collection("call_history").document().id,
                otherPartyName = otherParty,
                roleName = role,
                timestamp = System.currentTimeMillis(),
                status = status
            )
            firestore.collection("users").document(userId).collection("call_history").document(item.id).set(item)
        } catch (e: Exception) {
            Log.e("CallRepository", "Error recording call history", e)
        }
    }

    fun getCallHistory(userId: String, onResult: (List<CallHistoryItem>) -> Unit) {
        try {
            val firestore = db ?: return onResult(emptyList())
            firestore.collection("users").document(userId).collection("call_history")
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .limit(20)
                .get()
                .addOnSuccessListener { snapshot ->
                    val list = snapshot.documents.mapNotNull { it.toObject(CallHistoryItem::class.java) }
                    onResult(list)
                }
                .addOnFailureListener { onResult(emptyList()) }
        } catch (e: Exception) {
            onResult(emptyList())
        }
    }
}
