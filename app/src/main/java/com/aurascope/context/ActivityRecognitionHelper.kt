package com.aurascope.context

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityRecognitionResult
import com.google.android.gms.location.DetectedActivity
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.ActivityTransitionResult

class ActivityRecognitionHelper(private val context: Context) {

    companion object {
        private const val TAG = "ActivityRec"
        const val ACTION_TRANSITION = "com.aurascope.ACTIVITY_TRANSITION"
        private const val REQUEST_CODE = 2001

        var currentActivity: Int = DetectedActivity.UNKNOWN
            private set
        var currentConfidence: Int = 0
            private set
    }

    private val client = ActivityRecognition.getClient(context)

    private val pendingIntent: PendingIntent by lazy {
        val intent = Intent(context, ActivityTransitionReceiver::class.java).apply {
            action = ACTION_TRANSITION
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        else PendingIntent.FLAG_UPDATE_CURRENT
        PendingIntent.getBroadcast(context, REQUEST_CODE, intent, flags)
    }

    fun startTracking() {
        val transitions = listOf(
            DetectedActivity.IN_VEHICLE,
            DetectedActivity.ON_BICYCLE,
            DetectedActivity.RUNNING,
            DetectedActivity.WALKING,
            DetectedActivity.STILL,
            DetectedActivity.ON_FOOT
        ).flatMap { type ->
            listOf(
                ActivityTransition.Builder()
                    .setActivityType(type)
                    .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER)
                    .build(),
                ActivityTransition.Builder()
                    .setActivityType(type)
                    .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_EXIT)
                    .build()
            )
        }

        val request = ActivityTransitionRequest(transitions)
        client.requestActivityTransitionUpdates(request, pendingIntent)
            .addOnSuccessListener { Log.i(TAG, "Activity tracking started") }
            .addOnFailureListener { Log.e(TAG, "Activity tracking failed", it) }
    }

    fun stopTracking() {
        client.removeActivityTransitionUpdates(pendingIntent)
            .addOnSuccessListener { Log.i(TAG, "Activity tracking stopped") }
    }

    fun isDriving(): Boolean = currentActivity == DetectedActivity.IN_VEHICLE && currentConfidence >= 75
    fun isWalking(): Boolean = currentActivity == DetectedActivity.WALKING && currentConfidence >= 70
    fun isStill(): Boolean = currentActivity == DetectedActivity.STILL && currentConfidence >= 60

    class ActivityTransitionReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != ACTION_TRANSITION) return

            if (ActivityTransitionResult.hasResult(intent)) {
                val result = ActivityTransitionResult.extractResult(intent) ?: return
                result.transitionEvents.lastOrNull()?.let { event ->
                    if (event.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER) {
                        currentActivity = event.activityType
                        currentConfidence = 85
                        Log.d(TAG, "Activity changed: ${activityName(event.activityType)}")

                        // Notifica il ContextEngine
                        context.sendBroadcast(Intent("com.aurascope.CONTEXT_UPDATE"))
                    }
                }
            } else if (ActivityRecognitionResult.hasResult(intent)) {
                val result = ActivityRecognitionResult.extractResult(intent) ?: return
                result.mostProbableActivity.let {
                    currentActivity = it.type
                    currentConfidence = it.confidence
                }
            }
        }

        private fun activityName(type: Int): String = when (type) {
            DetectedActivity.IN_VEHICLE -> "IN_VEHICLE"
            DetectedActivity.ON_BICYCLE -> "ON_BICYCLE"
            DetectedActivity.RUNNING -> "RUNNING"
            DetectedActivity.WALKING -> "WALKING"
            DetectedActivity.STILL -> "STILL"
            DetectedActivity.ON_FOOT -> "ON_FOOT"
            else -> "UNKNOWN($type)"
        }
    }
}
