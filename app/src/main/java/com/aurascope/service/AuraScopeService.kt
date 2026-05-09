package com.aurascope.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.aurascope.AuraScopeApplication
import com.aurascope.MainActivity
import com.aurascope.R
import com.aurascope.context.ActivityRecognitionHelper
import com.aurascope.context.ContextEngine
import com.aurascope.db.AppDatabase
import com.aurascope.db.PermissionEvent
import com.aurascope.ml.ContextPredictor
import com.aurascope.shizuku.ShizukuPermissionHelper
import com.aurascope.worker.DonationReminderWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

class AuraScopeService : Service() {

    companion object {
        private const val TAG = "AuraScopeService"
        private const val FOREGROUND_ID = 1000

        fun start(context: Context) {
            val intent = Intent(context, AuraScopeService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AuraScopeService::class.java))
        }
    }

    private val job = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.IO + job)

    private lateinit var contextEngine: ContextEngine
    private lateinit var contextPredictor: ContextPredictor
    private lateinit var db: AppDatabase

    // Shizuku listeners
    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        Log.i(TAG, "Shizuku binder received")
    }
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        Log.w(TAG, "Shizuku binder dead")
    }
    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { _, result ->
        Log.i(TAG, "Shizuku permission result: $result")
    }

    // Riceve broadcast quando ActivityRecognition cambia
    private val contextUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == "com.aurascope.CONTEXT_UPDATE") {
                scope.launch { onContextChanged() }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        db = AppDatabase.getInstance(this)
        contextEngine = ContextEngine(this)
        contextPredictor = ContextPredictor(this)

        // Inizia come foreground service immediatamente
        startForeground(FOREGROUND_ID, buildForegroundNotification())

        // Shizuku
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)

        // Ricevi aggiornamenti contesto
        registerReceiver(
            contextUpdateReceiver,
            IntentFilter("com.aurascope.CONTEXT_UPDATE"),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                RECEIVER_NOT_EXPORTED else 0
        )

        // Avvia il motore contestuale e il predictor TFLite
        contextPredictor.init()
        contextEngine.start()

        // Pianifica il reminder donazione (solo se non già pianificato)
        DonationReminderWorker.schedule(this)

        // Salva l'orario di installazione se non presente
        val prefs = getSharedPreferences("aurascope", MODE_PRIVATE)
        if (!prefs.contains("install_time")) {
            prefs.edit().putLong("install_time", System.currentTimeMillis()).apply()
        }

        Log.i(TAG, "AuraScopeService started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        contextEngine.stop()
        contextPredictor.close()
        job.cancel()

        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionResultListener)

        unregisterReceiver(contextUpdateReceiver)
        super.onDestroy()
        Log.i(TAG, "AuraScopeService stopped")
    }

    // ── Context change handler ────────────────────────────────────────────────

    private suspend fun onContextChanged() {
        val ctx = contextEngine.currentContext()
        updateNotification(ctx.name)
    }

    // ── Notifications ─────────────────────────────────────────────────────────

    private fun buildForegroundNotification(statusText: String = ""): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                PendingIntent.FLAG_IMMUTABLE else 0
        )
        return NotificationCompat.Builder(this, AuraScopeApplication.CHANNEL_ID_SERVICE)
            .setContentTitle(getString(R.string.service_notification_title))
            .setContentText(
                if (statusText.isNotBlank())
                    getString(R.string.service_notification_context, statusText)
                else getString(R.string.service_notification_active)
            )
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(contextName: String) {
        val nm = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
        nm.notify(FOREGROUND_ID, buildForegroundNotification(contextName))
    }
}
