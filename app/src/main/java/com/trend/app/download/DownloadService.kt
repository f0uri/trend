package com.trend.app.download

import android.app.Notification
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.trend.app.TrendApp
import com.trend.app.R
import com.trend.app.data.Net
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val url = intent?.getStringExtra(EXTRA_URL)
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "video"
        val bvid = intent?.getStringExtra(EXTRA_BVID) ?: ""
        if (url.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }
        val id = if (bvid.isBlank()) 1 else (bvid.hashCode() and 0x7fffffff)
        val notification = buildNotification(getString(R.string.notif_downloading), 0)
        ServiceCompat.startForeground(
            this, id, notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        )
        scope.launch {
            try {
                save(url, title, bvid, id)
                Downloads.done(bvid)
                notifyDone(id, getString(R.string.download_done))
            } catch (e: Exception) {
                Downloads.fail(bvid)
                notifyDone(id, getString(R.string.download_failed))
            } finally {
                ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun save(url: String, title: String, bvid: String, id: Int) {
        val client = Net.defaultClient()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", Net.UA)
            .header("Referer", Net.WEB)
            .build()
        val response = client.newCall(request).execute()
        if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
        val body = response.body ?: throw IllegalStateException("empty body")
        val total = body.contentLength()
        val name = safeName(title) + ".mp4"
        var lastPost = 0L
        var written = 0L

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Trend")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("insert failed")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            written += read
                            if (total > 0) {
                                val now = System.currentTimeMillis()
                                if (now - lastPost > 200) {
                                    lastPost = now
                                    Downloads.update(bvid, written.toFloat() / total)
                                }
                            }
                        }
                        out.flush()
                    }
                } ?: throw IllegalStateException("no stream")
                val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Trend")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, name)
            FileOutputStream(file).use { out ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        written += read
                        if (total > 0) {
                            val now = System.currentTimeMillis()
                            if (now - lastPost > 200) {
                                lastPost = now
                                Downloads.update(bvid, written.toFloat() / total)
                            }
                        }
                    }
                }
            }
            android.media.MediaScannerConnection.scanFile(this, arrayOf(file.absolutePath), arrayOf("video/mp4"), null)
        }
        Downloads.update(bvid, 1f)
    }

    private fun safeName(title: String): String {
        val base = title.replace(Regex("[\\\\/:*?\"<>|\\n\\r]"), " ").trim()
        val trimmed = if (base.length > 60) base.substring(0, 60) else base
        return if (trimmed.isBlank()) "trend" else trimmed
    }

    private fun buildNotification(text: String, progress: Int): Notification {
        val builder = NotificationCompat.Builder(this, TrendApp.CHANNEL_DOWNLOADS)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (progress > 0) builder.setProgress(100, progress, false)
        return builder.build()
    }

    private fun notifyDone(id: Int, text: String) {
        val notif = NotificationCompat.Builder(this, TrendApp.CHANNEL_DOWNLOADS)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_download)
            .setAutoCancel(true)
            .build()
        val mgr = getSystemService(android.app.NotificationManager::class.java)
        mgr?.notify(id + 1, notif)
    }

    companion object {
        const val EXTRA_URL = "url"
        const val EXTRA_TITLE = "title"
        const val EXTRA_BVID = "bvid"

        fun enqueue(context: Context, url: String, title: String, bvid: String) {
            val intent = Intent(context, DownloadService::class.java).apply {
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_BVID, bvid)
            }
            context.startForegroundService(intent)
        }
    }
}
