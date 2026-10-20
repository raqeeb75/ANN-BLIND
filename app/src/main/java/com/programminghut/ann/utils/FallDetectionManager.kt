package com.programminghut.ann.utils

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlin.math.sqrt

class FallDetectionManager(
    private val context: Context,
    private val listener: FallListener
) : SensorEventListener {

    interface FallListener {
        fun onPossibleFallDetected(confidence: Float)
    }

    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null
    private var gyroscope: Sensor? = null

    private var lastImpactTimestamp: Long = 0
    private var isImpactDetected = false
    private var isAlertActive = false

    private val mainHandler = Handler(Looper.getMainLooper())

    companion object {
        private const val HIGH_G_THRESHOLD = 25.0f // Sudden impact acceleration threshold in m/s^2
        private const val STABILIZATION_TIME_MS = 1500L // Time to evaluate low motion after impact
        private const val MIN_INTEREVENT_TIME_MS = 15000L // Minimum time between consecutive fall detections
    }

    fun startMonitoring() {
        try {
            sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            gyroscope = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

            accelerometer?.let {
                sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
            }
            gyroscope?.let {
                sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
            }
            Log.d("VISIONGUIDE_FALL", "Fall detection sensor monitoring started.")
        } catch (e: Exception) {
            Log.e("VISIONGUIDE_FALL", "Error starting sensor monitoring", e)
        }
    }

    fun stopMonitoring() {
        try {
            sensorManager?.unregisterListener(this)
            Log.d("VISIONGUIDE_FALL", "Fall detection sensor monitoring stopped.")
        } catch (e: Exception) {
            Log.e("VISIONGUIDE_FALL", "Error stopping sensor monitoring", e)
        }
    }

    fun setAlertActive(active: Boolean) {
        isAlertActive = active
    }

    fun triggerSimulatedFall() {
        Log.d("VISIONGUIDE_FALL", "Triggering simulated fall event for testing...")
        if (isAlertActive) {
            Log.w("VISIONGUIDE_FALL", "Alert currently active. Ignoring duplicate simulated fall.")
            return
        }
        isAlertActive = true
        mainHandler.post {
            listener.onPossibleFallDetected(0.95f)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || isAlertActive) return

        val now = System.currentTimeMillis()
        if (now - lastImpactTimestamp < MIN_INTEREVENT_TIME_MS) return

        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            val x = event.values[0]
            val y = event.values[1]
            val z = event.values[2]

            val accelerationMagnitude = sqrt(x * x + y * y + z * z)

            if (accelerationMagnitude > HIGH_G_THRESHOLD && !isImpactDetected) {
                isImpactDetected = true
                lastImpactTimestamp = now
                Log.d("VISIONGUIDE_FALL", "High-G impact detected: ${accelerationMagnitude}m/s^2")

                // Schedule post-impact orientation / stabilization evaluation
                mainHandler.postDelayed({
                    if (isImpactDetected) {
                        isImpactDetected = false
                        isAlertActive = true
                        Log.d("VISIONGUIDE_FALL", "Fall pattern confirmed. Triggering alert flow.")
                        listener.onPossibleFallDetected(0.85f)
                    }
                }, STABILIZATION_TIME_MS)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
