package com.trend.app.util

import com.trend.app.data.Net

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.trend.app.data.Reel
import okhttp3.Request
import java.io.File

/**
 * A thumbnail for the share sheet, so a shared reel is recognisable before it is sent. Best effort:
 * anything that goes wrong returns null and the reel is shared as plain text, exactly as before.
 */
object Share {

    fun thumbnail(context: Context, reel: Reel): Uri? {
        return try {
            val dir = File(context.cacheDir, "shared").apply { mkdirs() }
            val file = File(dir, reel.id + ".jpg")
            if (!file.exists() || file.length() == 0L) {
                val request = Request.Builder()
                    .url(reel.cover)
                    .header("Referer", Net.WEB)
                    .header("User-Agent", Net.UA)
                    .build()
                Net.defaultClient().newCall(request).execute().use { response ->
                    val body = response.body ?: return null
                    if (!response.isSuccessful) return null
                    body.byteStream().use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
            if (file.length() == 0L) return null
            FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        } catch (e: Exception) {
            null
        }
    }
}
