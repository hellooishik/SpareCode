package com.sparecode.app.updates

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

/** Overlays the app with update progress, a restart prompt, or a blocking "update required" dialog. */
@Composable
fun UpdatePrompts(
    state: UpdateState,
    message: String,
    onRestart: () -> Unit,
    onOpenStore: () -> Unit,
    onInstallTester: () -> Unit = {},
    onAllowInstalls: () -> Unit = {},
    onDismiss: () -> Unit = {},
) {
    // Ask for notifications first so we can say "updated, tap to open" after Android restarts the app.
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onInstallTester() }
    val installTester = {
        if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else onInstallTester()
    }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = state is UpdateState.Downloading || state == UpdateState.ReadyToInstall ||
                state is UpdateState.TesterAvailable || state == UpdateState.AllowInstalls || state is UpdateState.TesterFailed,
            enter = slideInVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy)) { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                shadowElevation = 12.dp,
                modifier = Modifier.navigationBarsPadding().padding(16.dp).fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    if (state is UpdateState.TesterAvailable) {
                        PromptRow(
                            "SpareCode ${state.version} is here",
                            state.notes.ifBlank { "Tap Update to get the newest test version" },
                            "Update", installTester, onDismiss,
                        )
                    } else if (state == UpdateState.AllowInstalls) {
                        PromptRow(
                            "One-time permission",
                            "Allow SpareCode to install updates, then come back and tap Update again",
                            "Allow", onAllowInstalls, onDismiss,
                        )
                    } else if (state is UpdateState.TesterFailed) {
                        PromptRow("Update paused", state.message, "Retry", installTester, onDismiss)
                    } else if (state is UpdateState.Downloading) {
                        val progress by animateFloatAsState(state.progress, label = "updateProgress")
                        Text("Downloading update…", color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "SpareCode will close for a moment to install it. We'll notify you when it's ready to open.",
                            color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Update ready", color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Restart to get the latest SpareCode",
                                    color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.8f),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Button(onClick = onRestart) { Text("Restart") }
                        }
                    }
                }
            }
        }
    }

    if (state == UpdateState.Required) {
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = { Text("Update required") },
            text = { Text(message) },
            confirmButton = { Button(onClick = onOpenStore) { Text("Update now") } },
        )
    }
}

@Composable
private fun PromptRow(title: String, body: String, action: String, onAction: () -> Unit, onDismiss: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.titleSmall)
            Text(
                body, color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.8f),
                style = MaterialTheme.typography.bodySmall, maxLines = 3,
            )
        }
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = onDismiss) { Text("Later", color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.7f)) }
        Button(onClick = onAction) { Text(action) }
    }
}
