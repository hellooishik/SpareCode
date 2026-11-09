package com.sparecode.app.data

import android.util.Log
import androidx.compose.runtime.staticCompositionLocalOf
import com.google.firebase.Firebase
import com.google.firebase.remoteconfig.ConfigUpdate
import com.google.firebase.remoteconfig.ConfigUpdateListener
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigException
import com.google.firebase.remoteconfig.remoteConfig
import com.google.firebase.remoteconfig.remoteConfigSettings
import com.sparecode.app.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Values the team can change from Firebase Console → Remote Config without shipping a new
 * version. Parameter names match the property names; defaults below apply until set there.
 */
data class AppConfig(
    val homeHeadline: String = "Find a deal before it expires",
    /** Banner across the top of home. Empty hides it. */
    val announcement: String = "",
    /** Optional link opened when the banner is tapped. */
    val announcementUrl: String = "",
    /** Rotating examples in the home search box, comma separated. */
    val searchHints: List<String> = listOf("Swiggy", "Myntra", "flights", "movie tickets", "Amazon", "pizza"),
    val endingSoonHours: Long = 72,
    val reelsEnabled: Boolean = true,
    val introEnabled: Boolean = true,
    /** Versions below this must update before they can be used. */
    val minVersionCode: Long = 0,
    val updateMessage: String = "A new version of SpareCode is ready with fixes and improvements.",
)

val LocalAppConfig = staticCompositionLocalOf { AppConfig() }

object AppConfigRepository {
    private val defaults = AppConfig()
    private val _config = MutableStateFlow(defaults)
    val config: StateFlow<AppConfig> = _config.asStateFlow()

    private val remote: FirebaseRemoteConfig by lazy { Firebase.remoteConfig }
    private val started = AtomicBoolean(false)

    /** Loads cached values, fetches fresh ones, and keeps listening for changes published later. */
    fun start() {
        // Once per process; the Activity calls this on every onCreate (e.g. rotation).
        if (!started.compareAndSet(false, true)) return
        remote.setConfigSettingsAsync(remoteConfigSettings {
            // Debug builds refetch quickly so changes in the console show up while testing.
            minimumFetchIntervalInSeconds = if (BuildConfig.DEBUG) 60 else 3600
        })
        remote.setDefaultsAsync(
            mapOf(
                "homeHeadline" to defaults.homeHeadline,
                "announcement" to defaults.announcement,
                "announcementUrl" to defaults.announcementUrl,
                "searchHints" to defaults.searchHints.joinToString(","),
                "endingSoonHours" to defaults.endingSoonHours,
                "reelsEnabled" to defaults.reelsEnabled,
                "introEnabled" to defaults.introEnabled,
                "minVersionCode" to defaults.minVersionCode,
                "updateMessage" to defaults.updateMessage,
            ),
        ).addOnCompleteListener { publish() }
        remote.fetchAndActivate().addOnCompleteListener { publish() }
        remote.addOnConfigUpdateListener(object : ConfigUpdateListener {
            override fun onUpdate(update: ConfigUpdate) {
                remote.activate().addOnCompleteListener { publish() }
            }

            override fun onError(error: FirebaseRemoteConfigException) {
                Log.w("AppConfig", "Live config updates unavailable", error)
            }
        })
    }

    private fun publish() {
        _config.value = AppConfig(
            homeHeadline = remote.getString("homeHeadline").ifBlank { defaults.homeHeadline },
            announcement = remote.getString("announcement").trim(),
            announcementUrl = remote.getString("announcementUrl").trim(),
            searchHints = remote.getString("searchHints").split(',').map { it.trim() }.filter { it.isNotEmpty() }
                .ifEmpty { defaults.searchHints },
            endingSoonHours = remote.getLong("endingSoonHours").takeIf { it > 0 } ?: defaults.endingSoonHours,
            reelsEnabled = remote.getBoolean("reelsEnabled"),
            introEnabled = remote.getBoolean("introEnabled"),
            minVersionCode = remote.getLong("minVersionCode"),
            updateMessage = remote.getString("updateMessage").ifBlank { defaults.updateMessage },
        )
    }
}
