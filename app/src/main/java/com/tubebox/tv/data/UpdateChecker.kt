package com.tubebox.tv.data

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.tubebox.tv.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File

data class UpdateInfo(
    val latestVersion: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val isDirectApk: Boolean = false,
    val sizeBytes: Long = 0L
)

object UpdateChecker {

    private const val RELEASES_API =
        "https://api.github.com/repos/DevTETEU/TubeBoxTV/releases/latest"

    suspend fun checkForUpdate(): UpdateInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(RELEASES_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "TubeBoxTV/${BuildConfig.VERSION_NAME}")
                .build()

            OkHttpDownloader.instance.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string() ?: return@runCatching null
                val json = JSONObject(body)
                val tag = json.optString("tag_name").removePrefix("v").removePrefix("V").trim()
                if (tag.isBlank() || !isNewer(tag, BuildConfig.VERSION_NAME)) {
                    return@runCatching null
                }

                var apkUrl = json.optString("html_url")
                var isApk = false
                var size = 0L
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url", apkUrl)
                            size = asset.optLong("size", 0L)
                            isApk = true
                            break
                        }
                    }
                }

                UpdateInfo(
                    latestVersion = tag,
                    releaseNotes = json.optString("body").take(350),
                    downloadUrl = apkUrl,
                    isDirectApk = isApk,
                    sizeBytes = size
                )
            }
        }.getOrNull()
    }

    fun downloadAndInstall(activity: AppCompatActivity, update: UpdateInfo) {
        if (!update.isDirectApk) {
            runCatching {
                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.downloadUrl)))
            }
            return
        }

        val density = activity.resources.displayMetrics.density
        val pad = (22 * density).toInt()
        val status = TextView(activity).apply {
            text = "Baixando atualização... 0%"
            textSize = 16f
            gravity = Gravity.CENTER
        }
        val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = update.sizeBytes <= 0L
        }
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            addView(status)
            addView(
                bar,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = pad / 2 }
            )
        }
        val dialog = AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Atualizando TubeBox (v${update.latestVersion})")
            .setView(container)
            .setCancelable(false)
            .show()

        activity.lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val dir = File(activity.cacheDir, "updates").apply { mkdirs() }
                    dir.listFiles()?.forEach { it.delete() }
                    val target = File(dir, "TubeBox-${update.latestVersion}.apk")

                    val req = Request.Builder()
                        .url(update.downloadUrl)
                        .header("User-Agent", "TubeBoxTV/${BuildConfig.VERSION_NAME}")
                        .build()

                    OkHttpDownloader.instance.client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("HTTP ${resp.code}")
                        val body = resp.body ?: error("Resposta vazia")
                        val total = body.contentLength().takeIf { it > 0L } ?: update.sizeBytes
                        body.byteStream().use { input ->
                            target.outputStream().use { output ->
                                val buffer = ByteArray(64 * 1024)
                                var read: Int
                                var done = 0L
                                var lastPercent = -1
                                while (input.read(buffer).also { read = it } != -1) {
                                    output.write(buffer, 0, read)
                                    done += read
                                    if (total > 0L) {
                                        val percent = ((done * 100L) / total).toInt().coerceIn(0, 100)
                                        if (percent != lastPercent) {
                                            lastPercent = percent
                                            withContext(Dispatchers.Main) {
                                                bar.isIndeterminate = false
                                                bar.progress = percent
                                                status.text = "Baixando atualização... $percent%"
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    target
                }
            }

            if (!activity.isFinishing && !activity.isDestroyed) {
                dialog.dismiss()
            }

            result.onSuccess { file -> installApk(activity, file) }
                .onFailure { err ->
                    Toast.makeText(
                        activity,
                        "Erro ao baixar: ${err.localizedMessage ?: "tente novamente"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
        }
    }

    private fun installApk(activity: AppCompatActivity, file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !activity.packageManager.canRequestPackageInstalls()
        ) {
            Toast.makeText(
                activity,
                "Autorize a instalação pelo TubeBox e tente novamente.",
                Toast.LENGTH_LONG
            ).show()
            activity.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${activity.packageName}")
                )
            )
            return
        }

        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activity.startActivity(intent)
    }

    private fun isNewer(remote: String, current: String): Boolean {
        val rParts = remote.substringBefore("-").split(".").map { it.toIntOrNull() ?: 0 }
        val cParts = current.substringBefore("-").split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }
}
