package com.sparecode.app.ui.components

import android.view.LayoutInflater
import androidx.annotation.OptIn
import androidx.annotation.RawRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.sparecode.app.R

/**
 * Muted, centre-cropped video from res/raw, looping unless [loop] is false. Fades in on its first frame so whatever is
 * drawn behind it (a gradient) shows until then. Pauses with the screen and while [playing] is false.
 */
@OptIn(UnstableApi::class)
@Composable
fun LoopingVideo(
    @RawRes video: Int,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
    loop: Boolean = true,
    onFirstFrame: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var firstFrame by remember(video) { mutableStateOf(false) }
    val notifyFirstFrame by rememberUpdatedState(onFirstFrame)
    val alpha by animateFloatAsState(if (firstFrame) 1f else 0f, tween(600), label = "videoFade")

    val player = remember(video) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri("android.resource://${context.packageName}/$video"))
            repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            volume = 0f
            addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    firstFrame = true
                    notifyFirstFrame()
                }
            })
            prepare()
        }
    }

    var resumed by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle, player) {
        val observer = LifecycleEventObserver { _, _ -> resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            player.release()
        }
    }
    LaunchedEffect(playing, resumed) { player.playWhenReady = playing && resumed }

    AndroidView(
        factory = {
            // Inflated so the player uses a TextureView, which can fade and clip with Compose.
            (LayoutInflater.from(it).inflate(R.layout.video_texture_view, null) as PlayerView).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                this.player = player
            }
        },
        update = { it.player = player },
        modifier = modifier.alpha(alpha),
    )
}
