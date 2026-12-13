package com.srm.app.update


import com.srm.app.S
import com.srm.app.R
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

const val GITHUB_REPO = "alijonzardov97-cmyk/SRM"

data class UpdateInfo(val versionCode: Int, val versionName: String, val apkUrl: String, val notes: String)

sealed class UpdateState {
    object Idle : UpdateState()
    object Checking : UpdateState()
    object UpToDate : UpdateState()
    data class Available(val info: UpdateInfo) : UpdateState()
    data class Downloading(val percent: Int) : UpdateState()
    data class Failed(val message: String) : UpdateState()
    object NeedInstallPermission : UpdateState()
}

/**
 * Обновление с GitHub Releases. CI на каждый пуш в main создаёт релиз с тегом v0.1.<номер сборки>
 * и файлом SRM.apk; номер сборки равен versionCode приложения.
 */
class Updater(private val ctx: Context) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    @Suppress("DEPRECATION")
    val currentCode: Int get() = ctx.packageManager.getPackageInfo(ctx.packageName, 0).let {
        if (Build.VERSION.SDK_INT >= 28) it.longVersionCode.toInt() else it.versionCode
    }
    val currentName: String get() = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"

    suspend fun check() {
        _state.value = UpdateState.Checking
        _state.value = try {
            val info = withContext(Dispatchers.IO) { fetchLatest() }
            if (info != null && info.versionCode > currentCode) UpdateState.Available(info) else UpdateState.UpToDate
        } catch (e: Exception) {
            UpdateState.Failed(S(R.string.s437, e.message ?: S(R.string.s436)))
        }
    }

    private fun fetchLatest(): UpdateInfo? {
        val c = URL("https://api.github.com/repos/${GITHUB_REPO}/releases/latest").openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            if (c.responseCode == 404) return null // релизов ещё нет
            if (c.responseCode != 200) throw IllegalStateException("HTTP ${c.responseCode}")
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            val tag = j.getString("tag_name")           // v0.1.12
            val code = tag.substringAfterLast('.').toIntOrNull() ?: return null
            val assets = j.getJSONArray("assets")
            var url: String? = null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) url = a.getString("browser_download_url")
            }
            return UpdateInfo(code, tag.removePrefix("v"), url ?: return null, j.optString("body"))
        } finally {
            c.disconnect()
        }
    }

    /** Скачивает APK через DownloadManager и запускает установщик. */
    suspend fun downloadAndInstall(info: UpdateInfo) {
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateState.NeedInstallPermission
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        val dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: run {
            _state.value = UpdateState.Failed(S(R.string.s457)); return
        }
        val file = File(dir, "SRM-update.apk").also { it.delete() }
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val id = dm.enqueue(
            DownloadManager.Request(Uri.parse(info.apkUrl))
                .setTitle("SRM ${info.versionName}")
                .setDestinationUri(Uri.fromFile(file))
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
        )
        _state.value = UpdateState.Downloading(0)
        while (true) {
            delay(500)
            val q = dm.query(DownloadManager.Query().setFilterById(id))
            q.use {
                if (!it.moveToFirst()) { _state.value = UpdateState.Failed(S(R.string.s458)); return }
                val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                val got = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> { install(file); _state.value = UpdateState.Idle; return }
                    DownloadManager.STATUS_FAILED -> { _state.value = UpdateState.Failed(S(R.string.s459)); return }
                    else -> _state.value = UpdateState.Downloading(if (total > 0) (got * 100 / total).toInt() else 0)
                }
            }
        }
    }

    private fun install(file: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun dismiss() { _state.value = UpdateState.Idle }
}
