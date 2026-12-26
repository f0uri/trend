package com.trend.app.ota

import com.trend.app.data.Net

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

object Ota {

    data class Update(val version: String, val apkUrl: String, val pageUrl: String)

    private const val API = "https://api.github.com/repos/f0uri/trend/releases/latest"

    suspend fun check(context: Context): Update? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(API)
                .header("User-Agent", Net.UA)
                .header("Accept", "application/vnd.github+json")
                .build()
            val body = Net.defaultClient().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                resp.body?.string() ?: return@withContext null
            }
            val json = JSONObject(body)
            val tag = json.optString("tag_name")
            val pageUrl = json.optString("html_url")
            val assets = json.optJSONArray("assets")
            var apk: String? = null
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val name = a.optString("name")
                    if (name.endsWith(".apk")) {
                        apk = a.optString("browser_download_url")
                        break
                    }
                }
            }
            if (apk.isNullOrBlank()) return@withContext null
            val remote = tag.filter { it.isDigit() }.toIntOrNull() ?: return@withContext null
            val current = context.packageManager
                .getPackageInfo(context.packageName, 0).versionCode
            if (remote > current) Update(tag, apk, pageUrl) else null
        } catch (e: Exception) {
            null
        }
    }

    /**
     * The key is public in the repository, so this is the control that still holds: an APK signed
     * with any other key is refused before the installer is ever offered it.
     */
    private fun signerDigest(context: Context, path: String, flags: Int): String? {
        val info = context.packageManager.getPackageArchiveInfo(path, flags) ?: return null
        val signers = info.signingInfo?.apkContentsSigners ?: return null
        if (signers.isEmpty()) return null
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(signers[0].toByteArray()).joinToString("") { String.format(java.util.Locale.US, "%02x", it) }
    }

    private fun installedSigner(context: Context): String? {
        val pi = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val signers = pi.signingInfo?.apkContentsSigners ?: return null
        if (signers.isEmpty()) return null
        return MessageDigest.getInstance("SHA-256")
            .digest(signers[0].toByteArray())
            .joinToString("") { String.format(java.util.Locale.US, "%02x", it) }
    }

    private fun signedWithSameKey(context: Context, apk: File): Boolean {
        val archive = signerDigest(context, apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            ?: return false
        val installed = installedSigner(context) ?: return false
        return archive == installed
    }

    suspend fun install(context: Context, update: Update): Boolean = withContext(Dispatchers.IO) {
        try {
            val dir = File(context.cacheDir, "ota").apply { mkdirs() }
            val file = File(dir, "trend.apk")
            val req = Request.Builder().url(update.apkUrl).header("User-Agent", Net.UA).build()
            Net.defaultClient().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext false
                resp.body?.byteStream()?.use { input ->
                    file.outputStream().use { out -> input.copyTo(out) }
                }
            }
            if (!signedWithSameKey(context, file)) {
                file.delete()
                return@withContext false
            }
            val uri: Uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }
}
