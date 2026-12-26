package com.trend.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.trend.app.util.Sound

class TrendApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Sound.init(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(
                CHANNEL_DOWNLOADS,
                getString(R.string.notif_channel_downloads),
                NotificationManager.IMPORTANCE_LOW
            )
            mgr.createNotificationChannel(ch)
        }
    }

    companion object {
        const val CHANNEL_DOWNLOADS = "downloads"
    }
}
