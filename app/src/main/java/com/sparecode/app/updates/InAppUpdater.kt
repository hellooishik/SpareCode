package com.sparecode.app.updates

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface UpdateState {
    data object None : UpdateState
    /** A background (flexible) update is downloading; [progress] is 0..1. */
    data class Downloading(val progress: Float) : UpdateState
    /** Downloaded and waiting for the user to restart the app. */
    data object ReadyToInstall : UpdateState
    /** This version is below the minimum and Play can't update it in-app (e.g. not installed from Play). */
    data object Required : UpdateState
    /** A newer test build has been published. */
    data class TesterAvailable(val version: String, val notes: String) : UpdateState
    /** Android needs the user to allow SpareCode to install updates first. */
    data object AllowInstalls : UpdateState
    /** A test update couldn't download; the user can try again. */
    data class TesterFailed(val message: String) : UpdateState
}

/**
 * Google Play in-app updates. Optional updates download in the background and ask for a restart;
 * required ones (below Remote Config's minVersionCode) use Play's full-screen flow.
 * Only works for installs that came from Google Play.
 */
class InAppUpdater(private val activity: ComponentActivity) {
    private val manager = AppUpdateManagerFactory.create(activity)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.None)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var required = false

    private val launcher = activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK && required) {
            // Required update dismissed: keep the app blocked until they update.
            _state.value = UpdateState.Required
        }
    }

    private val listener = InstallStateUpdatedListener { install ->
        _state.value = when (install.installStatus()) {
            InstallStatus.DOWNLOADING -> {
                val total = install.totalBytesToDownload()
                UpdateState.Downloading(if (total > 0) install.bytesDownloaded().toFloat() / total else 0f)
            }
            InstallStatus.DOWNLOADED -> UpdateState.ReadyToInstall
            InstallStatus.FAILED, InstallStatus.CANCELED -> if (required) UpdateState.Required else UpdateState.None
            else -> _state.value
        }
    }

    init {
        manager.registerListener(listener)
    }

    /** Call on resume and whenever the required minimum version changes. */
    fun check(isRequired: Boolean) {
        required = isRequired
        manager.appUpdateInfo
            .addOnSuccessListener { info -> handle(info) }
            .addOnFailureListener { if (required) _state.value = UpdateState.Required }
    }

    private fun handle(info: AppUpdateInfo) {
        when {
            info.installStatus() == InstallStatus.DOWNLOADED -> _state.value = UpdateState.ReadyToInstall
            info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS ->
                start(info, AppUpdateType.IMMEDIATE)
            info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE -> when {
                required && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) -> start(info, AppUpdateType.IMMEDIATE)
                required -> _state.value = UpdateState.Required
                !offeredFlexible && info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> {
                    offeredFlexible = true
                    start(info, AppUpdateType.FLEXIBLE)
                }
            }
            required -> _state.value = UpdateState.Required
            else -> if (_state.value == UpdateState.Required) _state.value = UpdateState.None
        }
    }

    private fun start(info: AppUpdateInfo, type: Int) {
        manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.newBuilder(type).build())
    }

    /** Restarts the app into the downloaded version. */
    fun completeUpdate() {
        manager.completeUpdate()
    }

    /** Fallback when Play can't update in-app: open the store listing. */
    fun openStore() {
        val pkg = activity.packageName
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")))
        } catch (_: ActivityNotFoundException) {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")))
        }
    }

    fun release() {
        manager.unregisterListener(listener)
    }

    private companion object {
        // Ask about optional updates at most once per launch (not per Activity), so users aren't nagged.
        var offeredFlexible = false
    }
}
