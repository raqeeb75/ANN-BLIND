package com.programminghut.ann.models

import com.google.firebase.firestore.PropertyName

object UserRole {
    const val BLIND_USER = "BLIND_USER"
    const val VOLUNTEER = "VOLUNTEER"
}

object CallStatus {
    const val SEARCHING = "SEARCHING"
    const val RINGING = "RINGING"
    const val ACCEPTED = "ACCEPTED"
    const val DECLINED = "DECLINED"
    const val CANCELLED = "CANCELLED"
    const val ENDED = "ENDED"
    const val NO_VOLUNTEER_AVAILABLE = "NO_VOLUNTEER_AVAILABLE"
}

data class UserProfile(
    @get:PropertyName("userId") @set:PropertyName("userId") var userId: String = "",
    @get:PropertyName("displayName") @set:PropertyName("displayName") var displayName: String = "",
    @get:PropertyName("email") @set:PropertyName("email") var email: String = "",
    @get:PropertyName("role") @set:PropertyName("role") var role: String = UserRole.BLIND_USER,
    @get:PropertyName("volunteerAvailable") @set:PropertyName("volunteerAvailable") var volunteerAvailable: Boolean = false,
    @get:PropertyName("volunteerVerified") @set:PropertyName("volunteerVerified") var volunteerVerified: Boolean = false,
    @get:PropertyName("fcmToken") @set:PropertyName("fcmToken") var fcmToken: String = "",
    @get:PropertyName("createdAt") @set:PropertyName("createdAt") var createdAt: Long = System.currentTimeMillis()
)

data class AssistanceRequest(
    @get:PropertyName("requestId") @set:PropertyName("requestId") var requestId: String = "",
    @get:PropertyName("callerId") @set:PropertyName("callerId") var callerId: String = "",
    @get:PropertyName("callerName") @set:PropertyName("callerName") var callerName: String = "",
    @get:PropertyName("assignedVolunteerId") @set:PropertyName("assignedVolunteerId") var assignedVolunteerId: String? = null,
    @get:PropertyName("assignedVolunteerName") @set:PropertyName("assignedVolunteerName") var assignedVolunteerName: String? = null,
    @get:PropertyName("status") @set:PropertyName("status") var status: String = CallStatus.SEARCHING,
    @get:PropertyName("createdAt") @set:PropertyName("createdAt") var createdAt: Long = System.currentTimeMillis(),
    @get:PropertyName("updatedAt") @set:PropertyName("updatedAt") var updatedAt: Long = System.currentTimeMillis(),
    @get:PropertyName("offer") @set:PropertyName("offer") var offer: Map<String, Any>? = null,
    @get:PropertyName("answer") @set:PropertyName("answer") var answer: Map<String, Any>? = null
)

data class IceCandidateModel(
    @get:PropertyName("sdp") @set:PropertyName("sdp") var sdp: String = "",
    @get:PropertyName("sdpMid") @set:PropertyName("sdpMid") var sdpMid: String = "",
    @get:PropertyName("sdpMLineIndex") @set:PropertyName("sdpMLineIndex") var sdpMLineIndex: Int = 0,
    @get:PropertyName("timestamp") @set:PropertyName("timestamp") var timestamp: Long = System.currentTimeMillis()
)

data class CallHistoryItem(
    @get:PropertyName("id") @set:PropertyName("id") var id: String = "",
    @get:PropertyName("otherPartyName") @set:PropertyName("otherPartyName") var otherPartyName: String = "",
    @get:PropertyName("roleName") @set:PropertyName("roleName") var roleName: String = "",
    @get:PropertyName("timestamp") @set:PropertyName("timestamp") var timestamp: Long = System.currentTimeMillis(),
    @get:PropertyName("status") @set:PropertyName("status") var status: String = ""
)
