package com.aurascope

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class AuraScopeApplication : Application() {

    companion object {
        const val CHANNEL_ID_SERVICE = "aurascope_service"
        const val CHANNEL_ID_DONATION = "aurascope_donation"
        const val CHANNEL_ID_EVENTS = "aurascope_events"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)

            nm.createNotificationChannels(
                listOf(
                    NotificationChannel(
                        CHANNEL_ID_SERVICE,
                        getString(R.string.channel_service_name),
                        NotificationManager.IMPORTANCE_LOW
                    ).apply { description = getString(R.string.channel_service_desc) },

                    NotificationChannel(
                        CHANNEL_ID_DONATION,
                        getString(R.string.channel_donation_name),
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply { description = getString(R.string.channel_donation_desc) },

                    NotificationChannel(
                        CHANNEL_ID_EVENTS,
                        getString(R.string.channel_events_name),
                        NotificationManager.IMPORTANCE_LOW
                    ).apply { description = getString(R.string.channel_events_desc) }
                )
            )
        }
    }
}
