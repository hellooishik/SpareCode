package com.sparecode.app.updates

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.sparecode.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Where scripts/release-test.sh publishes each test build. */
private const val LatestUrl = "https://sparecode-app.web.app/updates/latest.json"

/**
 * A published test build. With [apkUrl] and [sha256] the app downloads and installs it itself;
 * otherwise it opens [releaseUrl], the build's page in Firebase App Tester.
 */
private data class TestRelease(
    val versionCode: Int,
    val versionName: String,
    val notes: String,
    val releaseUrl: String?,
    val apkUrl: String?,
    val sha256: String?,
)

/**
 * In-app updates for test builds. Reads latest.json from Firebase Hosting and offers the update.
 * When the APK is hosted it's downloaded with progress, its SHA-256 checked, and Android's installer
 * opened (Android also refuses any APK not signed with our key); otherwise Firebase App Tester
 * opens on the new build. Play builds skip all of this; Play handles their updates.
 */
class TesterUpdater(private val activity: ComponentActivity) {
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Call when the app comes to the front. Never throws. */
    fun check() {
        if (!BuildConfig.DEBUG || download?.isActive == true) return
        activity.lifecycleScope.launch {
            val release = runCatching { withContext(Dispatchers.IO) { fetchLatest() } }
                .onFailure { Log.w(Tag, "Couldn't check for updates", it) }
                .getOrNull() ?: return@launch
            latest = release
            _state.value = if (release.versionCode > BuildConfig.VERSION_CODE && release.versionCode != skippedVersion) {
                UpdateState.TesterAvailable(release.versionName, release.notes)
            } else {
                UpdateState.None
            }
        }
    }

    fun dismiss() {
        latest?.let { skippedVersion = it.versionCode }
        _state.value = UpdateState.None
    }

    /** Downloads and verifies the new build, then hands it to Android's installer. */
    fun install() {
        val release = latest ?: return
        if (release.apkUrl == null || release.sha256 == null) {
            openReleasePage(release)
            return
        }
        if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateState.AllowInstalls
            return
        }
        if (download?.isActive == true) return
        // Process-scoped, so rotating the screen doesn't cancel the download; the new Activity re-attaches to [state].
        val app = activity.applicationContext
        download = scope.launch {
            _state.value = UpdateState.Downloading(0f)
            try {
                val apk = withContext(Dispatchers.IO) { downloadVerified(app, release) }
                openInstaller(app, apk)
                _state.value = UpdateState.None
            } catch (e: Exception) {
                Log.w(Tag, "Update failed", e)
                FirebaseCrashlytics.getInstance().recordException(e)
                _state.value = UpdateState.TesterFailed("Update didn't download. Check your connection and try again.")
            }
        }
    }

    private fun openReleasePage(release: TestRelease) {
        _state.value = UpdateState.None
        val opened = release.releaseUrl?.let { url ->
            runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.isSuccess
        } ?: false
        if (!opened) _state.value = UpdateState.TesterFailed("Open Firebase App Tester to install SpareCode ${release.versionName}.")
    }

    /** Opens the system screen where the user allows SpareCode to install updates. */
    fun openInstallSettings() {
        _state.value = UpdateState.None
        runCatching {
            activity.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")),
            )
        }
    }

    private fun fetchLatest(): TestRelease {
        val json = JSONObject(get(LatestUrl).inputStream.bufferedReader().use { it.readText() })
        return TestRelease(
            versionCode = json.getInt("versionCode"),
            versionName = json.getString("versionName"),
            notes = json.optString("notes"),
            releaseUrl = json.optString("releaseUrl").ifBlank { null },
            apkUrl = json.optString("apkUrl").ifBlank { null },
            sha256 = json.optString("sha256").ifBlank { null }?.lowercase(),
        )
    }

    private suspend fun downloadVerified(context: Context, release: TestRelease): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "sparecode-${release.versionCode}.apk")
        val connection = get(checkNotNull(release.apkUrl))
        val total = connection.contentLengthLong.takeIf { it > 0 }
        val digest = MessageDigest.getInstance("SHA-256")
        connection.inputStream.use { input ->
            file.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var read = 0L
                var lastShown = -1
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                    digest.update(buffer, 0, n)
                    read += n
                    if (total != null) {
                        val pct = (read * 100 / total).toInt()
                        if (pct != lastShown) {
                            lastShown = pct
                            withContext(Dispatchers.Main) { _state.value = UpdateState.Downloading(pct / 100f) }
                        }
                    }
                }
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        if (hash != release.sha256) {
            file.delete()
            error("Downloaded update failed its integrity check")
        }
        return file
    }

    private fun openInstaller(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun get(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            useCaches = false
            if (responseCode !in 200..299) error("HTTP $responseCode for $url")
        }

    private companion object {
        const val Tag = "TesterUpdater"

        // Shared by every Activity instance for the life of the process.
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val _state = MutableStateFlow<UpdateState>(UpdateState.None)
        var latest: TestRelease? = null
        var skippedVersion = -1
        var download: Job? = null
    }
}
