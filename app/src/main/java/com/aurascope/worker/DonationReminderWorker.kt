package com.aurascope.worker

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.aurascope.AuraScopeApplication
import com.aurascope.MainActivity
import com.aurascope.R
import java.util.concurrent.TimeUnit

class DonationReminderWorker(
    private val context: Context,
    params: WorkerParameters
) : Worker(context, params) {

    companion object {
        private const val WORK_NAME = "donation_reminder"
        private const val NOTIF_ID = 9001
        const val DONATION_URL = "https://buymeacoffee.com/aurascope"

        fun schedule(context: Context) {
            val prefs = context.getSharedPreferences("aurascope", Context.MODE_PRIVATE)
            val alreadyScheduled = prefs.getBoolean("donation_scheduled", false)
            if (alreadyScheduled) return

            val request = OneTimeWorkRequestBuilder<DonationReminderWorker>()
                .setInitialDelay(7, TimeUnit.DAYS)
                .build()

            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)

            prefs.edit().putBoolean("donation_scheduled", true).apply()
        }

        fun cancelIfAlreadyDonated(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }

    override fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("aurascope", Context.MODE_PRIVATE)
        val alreadyAsked = prefs.getBoolean("donation_shown", false)
        if (alreadyAsked) return Result.success()

        showDonationNotification()
        prefs.edit().putBoolean("donation_shown", true).apply()
        return Result.success()
    }

    private fun showDonationNotification() {
        val donateIntent = PendingIntent.getActivity(
            context, 0,
            Intent(Intent.ACTION_VIEW, Uri.parse(DONATION_URL)),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                PendingIntent.FLAG_IMMUTABLE else 0
        )

        val laterIntent = PendingIntent.getActivity(
            context, 1,
            Intent(context, MainActivity::class.java),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                PendingIntent.FLAG_IMMUTABLE else 0
        )

        val notification = NotificationCompat.Builder(context, AuraScopeApplication.CHANNEL_ID_DONATION)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.donation_notif_title))
            .setContentText(context.getString(R.string.donation_notif_message))
            .setStyle(NotificationCompat.BigTextStyle()
                .bigText(context.getString(R.string.donation_notif_big_text)))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.donation_btn_donate), donateIntent)
            .addAction(0, context.getString(R.string.donation_btn_later), laterIntent)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, notification)
    }
}
