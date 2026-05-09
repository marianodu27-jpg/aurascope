package com.aurascope.context

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.CalendarContract
import android.util.Log
import com.aurascope.shizuku.ShizukuPermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar

enum class UserContext {
    DRIVING,
    AT_HOME,
    IN_MEETING,
    WALKING,
    UNKNOWN
}

data class PermissionRule(
    val context: UserContext,
    val packageName: String,
    val permission: String,
    val grant: Boolean   // true = grant, false = revoke
)

class ContextEngine(private val appContext: Context) {

    companion object {
        private const val TAG = "ContextEngine"
        private const val POLL_INTERVAL_MS = 30_000L  // 30 secondi
    }

    private val activityHelper = ActivityRecognitionHelper(appContext)
    private val networkHelper = NetworkContextHelper(appContext)
    private val scope = CoroutineScope(Dispatchers.IO)
    private var pollingJob: Job? = null

    // Regole predefinite — estendibili dall'utente via UI
    private val defaultRules: List<PermissionRule> = listOf(
        // In macchina: concedi posizione a Maps, revoca microfono
        PermissionRule(UserContext.DRIVING, "com.google.android.apps.maps",
            "android.permission.ACCESS_FINE_LOCATION", grant = true),
        PermissionRule(UserContext.DRIVING, "com.google.android.apps.maps",
            "android.permission.RECORD_AUDIO", grant = false),

        // A casa di notte: concedi microfono all'assistente vocale
        PermissionRule(UserContext.AT_HOME, "com.google.android.googlequicksearchbox",
            "android.permission.RECORD_AUDIO", grant = true),

        // In riunione: revoca microfono a tutte le app non di conferenza
        PermissionRule(UserContext.IN_MEETING, "com.instagram.android",
            "android.permission.RECORD_AUDIO", grant = false),
        PermissionRule(UserContext.IN_MEETING, "com.whatsapp",
            "android.permission.ACCESS_FINE_LOCATION", grant = false),
    )

    fun start() {
        activityHelper.startTracking()
        pollingJob = scope.launch {
            while (isActive) {
                evaluateContext()
                delay(POLL_INTERVAL_MS)
            }
        }
        Log.i(TAG, "ContextEngine started")
    }

    fun stop() {
        activityHelper.stopTracking()
        pollingJob?.cancel()
        Log.i(TAG, "ContextEngine stopped")
    }

    fun currentContext(): UserContext {
        return when {
            activityHelper.isDriving() || networkHelper.isConnectedToCarBluetooth() ->
                UserContext.DRIVING
            isInMeeting() -> UserContext.IN_MEETING
            activityHelper.isStill() &&
                    (networkHelper.isConnectedToHomeSsid() || networkHelper.isConnectedToHomeBluetooth()) ->
                UserContext.AT_HOME
            activityHelper.isWalking() -> UserContext.WALKING
            else -> UserContext.UNKNOWN
        }
    }

    private fun evaluateContext() {
        val ctx = currentContext()
        Log.d(TAG, "Current context: $ctx")

        val applicableRules = defaultRules.filter { it.context == ctx }
        for (rule in applicableRules) {
            applyRule(rule)
        }

        // Revoca permessi non necessari fuori contesto
        if (ctx != UserContext.DRIVING) {
            revokeUnusedForContext(UserContext.DRIVING)
        }
    }

    private fun applyRule(rule: PermissionRule) {
        val success = if (rule.grant) {
            ShizukuPermissionHelper.grantRuntimePermission(rule.packageName, rule.permission)
        } else {
            ShizukuPermissionHelper.revokeRuntimePermission(rule.packageName, rule.permission)
        }
        val action = if (rule.grant) "GRANT" else "REVOKE"
        Log.i(TAG, "$action ${rule.permission} → ${rule.packageName}: $success")
    }

    private fun revokeUnusedForContext(ctx: UserContext) {
        defaultRules
            .filter { it.context == ctx && it.grant }
            .forEach { rule ->
                ShizukuPermissionHelper.revokeRuntimePermission(rule.packageName, rule.permission)
            }
    }

    // ── Calendar ──────────────────────────────────────────────────────────────

    private fun isInMeeting(): Boolean {
        return try {
            val now = System.currentTimeMillis()
            val projection = arrayOf(
                CalendarContract.Events._ID,
                CalendarContract.Events.TITLE,
                CalendarContract.Events.DTSTART,
                CalendarContract.Events.DTEND,
                CalendarContract.Events.AVAILABILITY
            )
            val selection = "${CalendarContract.Events.DTSTART} <= ? AND ${CalendarContract.Events.DTEND} >= ? " +
                    "AND ${CalendarContract.Events.AVAILABILITY} = ?"
            val args = arrayOf(now.toString(), now.toString(),
                CalendarContract.Events.AVAILABILITY_BUSY.toString())

            val cursor: Cursor? = appContext.contentResolver.query(
                CalendarContract.Events.CONTENT_URI, projection, selection, args, null
            )
            val result = (cursor?.count ?: 0) > 0
            cursor?.close()
            result
        } catch (e: SecurityException) {
            Log.w(TAG, "No calendar permission")
            false
        } catch (e: Exception) {
            Log.e(TAG, "isInMeeting error", e)
            false
        }
    }

    private fun isNightTime(): Boolean {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return hour in 22..23 || hour in 0..6
    }
}
