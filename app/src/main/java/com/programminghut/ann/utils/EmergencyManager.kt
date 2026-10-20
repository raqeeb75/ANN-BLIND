package com.programminghut.ann.utils

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.telephony.SmsManager
import android.util.Log
import androidx.core.content.ContextCompat

class EmergencyManager(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("ann_emergency_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_EMERGENCY_NAME = "key_emergency_name"
        private const val KEY_EMERGENCY_CONTACT = "key_emergency_contact"
        private const val DEFAULT_EMERGENCY_NUMBER = ""
    }

    fun getEmergencyContactName(): String {
        return prefs.getString(KEY_EMERGENCY_NAME, "Emergency Contact") ?: "Emergency Contact"
    }

    fun getEmergencyContactNumber(): String {
        return prefs.getString(KEY_EMERGENCY_CONTACT, DEFAULT_EMERGENCY_NUMBER) ?: DEFAULT_EMERGENCY_NUMBER
    }

    fun saveEmergencyContact(name: String, number: String) {
        prefs.edit()
            .putString(KEY_EMERGENCY_NAME, name.trim())
            .putString(KEY_EMERGENCY_CONTACT, number.trim())
            .apply()
    }

    fun hasEmergencyContact(): Boolean {
        return getEmergencyContactNumber().isNotEmpty()
    }

    fun escalateEmergency(reason: String, onResult: (Boolean, String) -> Unit) {
        val contactName = getEmergencyContactName()
        val contactNumber = getEmergencyContactNumber()
        Log.d("VISIONGUIDE_SOS", "Escalating emergency. Reason: $reason, Name: '$contactName', Contact Number: '$contactNumber'")

        val location = getLastKnownLocation()
        val locationString = if (location != null) {
            "Location: https://maps.google.com/?q=${location.latitude},${location.longitude}"
        } else {
            "Location unavailable"
        }

        val message = "EMERGENCY ALERT: VisionGuide AI user needs help. Reason: $reason. $locationString"

        var smsSent = false
        var callInitiated = false
        val statusDetails = StringBuilder()

        if (contactNumber.isNotEmpty()) {
            // Attempt SMS
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
                try {
                    val smsManager = SmsManager.getDefault()
                    val parts = smsManager.divideMessage(message)
                    smsManager.sendMultipartTextMessage(contactNumber, null, parts, null, null)
                    smsSent = true
                    statusDetails.append("Emergency SMS sent to $contactName ($contactNumber). ")
                    Log.d("VISIONGUIDE_SOS", "Successfully sent SMS to $contactNumber")
                } catch (e: Exception) {
                    Log.e("VISIONGUIDE_SOS", "Error sending SMS", e)
                    statusDetails.append("SMS failed: ${e.localizedMessage}. ")
                }
            } else {
                statusDetails.append("SMS permission not granted. ")
            }

            // Attempt Direct Call via ACTION_CALL
            try {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                    val callIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$contactNumber")).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    context.startActivity(callIntent)
                    callInitiated = true
                    statusDetails.append("Direct phone call placed to $contactName ($contactNumber).")
                    Log.d("VISIONGUIDE_SOS", "Successfully placed direct ACTION_CALL to $contactNumber")
                } else {
                    val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$contactNumber")).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    context.startActivity(dialIntent)
                    callInitiated = true
                    statusDetails.append("Call permission missing. Opened dialer for $contactNumber.")
                    Log.w("VISIONGUIDE_SOS", "CALL_PHONE permission missing, fallback to ACTION_DIAL")
                }
            } catch (e: Exception) {
                Log.e("VISIONGUIDE_SOS", "Error starting emergency call", e)
                statusDetails.append("Call failed: ${e.localizedMessage}")
            }
        } else {
            statusDetails.append("No emergency contact configured in Settings. ")
            try {
                val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:911")).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(dialIntent)
                statusDetails.append("Opened emergency dialer.")
            } catch (e: Exception) {
                Log.e("VISIONGUIDE_SOS", "Error opening fallback dialer", e)
            }
        }

        val success = smsSent || callInitiated
        onResult(success, statusDetails.toString())
    }

    @SuppressLint("MissingPermission")
    private fun getLastKnownLocation(): Location? {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        if (!hasFine && !hasCoarse) {
            Log.w("VISIONGUIDE_SOS", "Location permissions not granted")
            return null
        }

        try {
            val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val gpsLocation = if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            } else null

            val networkLocation = if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            } else null

            return gpsLocation ?: networkLocation
        } catch (e: Exception) {
            Log.e("VISIONGUIDE_SOS", "Error fetching location", e)
            return null
        }
    }
}
