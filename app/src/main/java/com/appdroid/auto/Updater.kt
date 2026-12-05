package com.appdroid.auto

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Procura versões novas nas Releases do GitHub e instala o APK. */
object Updater {

    private const val LATEST_URL =
        "https://api.github.com/repos/zericardo0802-afk/appdroid-auto/releases/latest"
    private const val APK_NAME = "AppdroidAuto.apk"

    data class Release(val build: Int, val tag: String, val apkUrl: String)

    /** Roda fora da thread principal. Devolve a release se for mais nova que a instalada. */
    fun findNewer(): Release? {
        val conn = URL(LATEST_URL).openConnection() as HttpURLConnection
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        try {
            if (conn.responseCode != 200) return null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val tag = json.optString("tag_name")
            val build = tag.removePrefix("build-").toIntOrNull() ?: return null
            val assets = json.optJSONArray("assets") ?: return null
            var url: String? = null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name") == APK_NAME) url = a.optString("browser_download_url")
            }
            if (url.isNullOrEmpty()) return null
            return if (build > BuildConfig.VERSION_CODE) Release(build, tag, url) else null
        } finally {
            conn.disconnect()
        }
    }

    /** Roda fora da thread principal. Baixa o APK para o cache do app. */
    fun download(context: Context, release: Release): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val file = File(dir, APK_NAME)
        var url = URL(release.apkUrl)
        // O GitHub redireciona o download para outro domínio; segue os redirecionamentos.
        repeat(5) {
            val conn = url.openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            val code = conn.responseCode
            if (code in 300..399) {
                url = URL(url, conn.getHeaderField("Location"))
                conn.disconnect()
                return@repeat
            }
            if (code != 200) {
                conn.disconnect()
                throw IllegalStateException("Download falhou (HTTP $code)")
            }
            conn.inputStream.use { input -> file.outputStream().use { input.copyTo(it) } }
            conn.disconnect()
            return file
        }
        throw IllegalStateException("Download falhou (redirecionamentos demais)")
    }

    /** O Android pede permissão uma vez para o app instalar atualizações. */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        context.startActivity(
            Intent(
                AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            )
        )
    }

    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
