package com.example.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.download.DownloadEngine
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.UdmBgMain
import com.example.ui.theme.UdmSurfaceElevated
import com.example.ui.theme.UdmSurfaceRaised
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

private val PLAYABLE_VIDEO_EXTENSIONS = setOf(
    "mp4", "m4v", "webm", "mkv", "mov", "avi", "flv", "ts", "m3u8", "mpd", "3gp"
)
private val PLAYABLE_AUDIO_EXTENSIONS = setOf(
    "mp3", "m4a", "aac", "ogg", "oga", "wav", "flac", "opus"
)

fun isPlayableMediaFile(fileName: String, mimeType: String?): Boolean {
    val mime = mimeType?.lowercase().orEmpty()
    if (mime.startsWith("video/") || mime.startsWith("audio/")) return true
    if (mime.contains("mpegurl") || mime.contains("dash+xml")) return true
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return ext in PLAYABLE_VIDEO_EXTENSIONS || ext in PLAYABLE_AUDIO_EXTENSIONS
}

fun isAudioOnlyMedia(fileName: String, mimeType: String?): Boolean {
    val mime = mimeType?.lowercase().orEmpty()
    if (mime.startsWith("audio/")) return true
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return ext in PLAYABLE_AUDIO_EXTENSIONS
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun inferMedia3MimeType(url: String, declaredMime: String?): String? {
    val cleanUrl = url.substringBefore('?').substringBefore('#').lowercase()
    val mime = declaredMime?.lowercase().orEmpty()
    return when {
        cleanUrl.endsWith(".m3u8") || mime.contains("mpegurl") -> MimeTypes.APPLICATION_M3U8
        cleanUrl.endsWith(".mpd") || mime.contains("dash+xml") -> MimeTypes.APPLICATION_MPD
        cleanUrl.endsWith(".webm") || mime == "video/webm" -> MimeTypes.VIDEO_WEBM
        cleanUrl.endsWith(".mp4") || cleanUrl.endsWith(".m4v") || mime == "video/mp4" -> MimeTypes.VIDEO_MP4
        cleanUrl.endsWith(".mp3") || mime == "audio/mpeg" -> MimeTypes.AUDIO_MPEG
        cleanUrl.endsWith(".m4a") || cleanUrl.endsWith(".aac") || mime == "audio/aac" || mime == "audio/mp4" -> MimeTypes.AUDIO_MP4
        cleanUrl.endsWith(".ogg") || cleanUrl.endsWith(".oga") || mime == "audio/ogg" -> MimeTypes.AUDIO_OGG
        cleanUrl.endsWith(".mkv") -> MimeTypes.VIDEO_MATROSKA
        else -> null
    }
}

private fun buildPlaybackHeaders(
    mediaUrl: String,
    customHeadersJson: String?,
    refererUrl: String?,
    defaultUserAgent: String
): Map<String, String> {
    val headers = linkedMapOf<String, String>()
    if (!customHeadersJson.isNullOrBlank()) {
        DownloadEngine.parseCustomHeaders(customHeadersJson).forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) headers[k] = v
        }
    }
    if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) } && defaultUserAgent.isNotBlank()) {
        headers["User-Agent"] = defaultUserAgent
    }
    val ref = refererUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
    if (headers.keys.none { it.equals("Referer", ignoreCase = true) } && ref != null) {
        headers["Referer"] = ref
    }
    if (headers.keys.none { it.equals("Cookie", ignoreCase = true) } &&
        mediaUrl.startsWith("http", ignoreCase = true)
    ) {
        runCatching { CookieManager.getInstance().getCookie(mediaUrl) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { headers["Cookie"] = it }
    }
    return headers
}

@OptIn(UnstableApi::class)
@Composable
fun UdmMediaPlayerDialog(
    title: String,
    mediaUrl: String,
    mimeType: String? = null,
    audioTrackUrl: String? = null,
    customHeadersJson: String? = null,
    refererUrl: String? = null,
    isStreamMode: Boolean = true,
    onDownload: (() -> Unit)? = null,
    onExternalOpen: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    var isFullscreenLandscape by rememberSaveable { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var retryNonce by remember { mutableIntStateOf(0) }
    val audioOnly = remember(title, mimeType) { isAudioOnlyMedia(title, mimeType) }

    val defaultUserAgent = remember(context) {
        runCatching { WebSettings.getDefaultUserAgent(context) }.getOrDefault("Mozilla/5.0 (Linux; Android)")
    }

    val okHttpClient = remember {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    val exoPlayer = remember(mediaUrl, audioTrackUrl, customHeadersJson, refererUrl, retryNonce) {
        val headers = buildPlaybackHeaders(
            mediaUrl = mediaUrl,
            customHeadersJson = customHeadersJson,
            refererUrl = refererUrl,
            defaultUserAgent = defaultUserAgent
        )
        val httpFactory = OkHttpDataSource.Factory(okHttpClient)
            .setDefaultRequestProperties(headers)
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val videoItemBuilder = MediaItem.Builder().setUri(mediaUrl)
        inferMedia3MimeType(mediaUrl, mimeType)?.let { videoItemBuilder.setMimeType(it) }
        val videoItem = videoItemBuilder.build()

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .apply {
                repeatMode = if (!isStreamMode && !audioOnly) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                if (!audioTrackUrl.isNullOrBlank() && audioTrackUrl != mediaUrl) {
                    val audioItemBuilder = MediaItem.Builder().setUri(audioTrackUrl)
                    inferMedia3MimeType(audioTrackUrl, null)?.let { audioItemBuilder.setMimeType(it) }
                    val videoSource = mediaSourceFactory.createMediaSource(videoItem)
                    val audioSource = mediaSourceFactory.createMediaSource(audioItemBuilder.build())
                    setMediaSource(MergingMediaSource(videoSource, audioSource))
                } else {
                    setMediaItem(videoItem)
                }
                playWhenReady = true
                prepare()
            }
    }

    DisposableEffect(exoPlayer) {
        isBuffering = true
        playbackError = null
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    playbackError = null
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playbackError = error.localizedMessage
                    ?.takeIf { it.isNotBlank() }
                    ?: "Playback error (${error.errorCodeName})"
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Apply & reliably restore orientation + system bars without interrupting ExoPlayer
    LaunchedEffect(isFullscreenLandscape, activity) {
        activity?.requestedOrientation = if (isFullscreenLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    DisposableEffect(activity) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { win ->
                val controller = WindowCompat.getInsetsController(win, win.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    val handleClose: () -> Unit = {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        isFullscreenLandscape = false
        onDismiss()
    }

    Dialog(
        onDismissRequest = handleClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(dialogWindow, isFullscreenLandscape) {
            dialogWindow?.let { win ->
                val controller = WindowCompat.getInsetsController(win, win.decorView)
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (isFullscreenLandscape) {
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }

        BackHandler {
            if (isFullscreenLandscape) {
                isFullscreenLandscape = false
            } else {
                handleClose()
            }
        }

        if (isFullscreenLandscape) {
            // Edge-to-edge 90° Landscape Fullscreen Player
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .testTag("media_player_fullscreen")
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            useController = true
                            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                            player = exoPlayer
                        }
                    },
                    update = { view ->
                        if (view.player !== exoPlayer) {
                            view.player = exoPlayer
                        }
                    }
                )

                // Overlay Top Bar for Fullscreen Exit & Title
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { isFullscreenLandscape = false },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("media_player_rotate_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FullscreenExit,
                            contentDescription = "Exit landscape fullscreen",
                            tint = ElectricBlue
                        )
                    }
                    IconButton(
                        onClick = handleClose,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("media_player_close_button")
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close player", tint = TextPrimary)
                    }
                }

                if (isBuffering && playbackError == null) {
                    CircularProgressIndicator(
                        color = ElectricBlue,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                playbackError?.let { err ->
                    PlayerErrorOverlay(
                        message = err,
                        onRetry = { retryNonce++ },
                        onExternalOpen = onExternalOpen,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        } else {
            // Inline AMOLED Modal Player Card
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.78f))
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = UdmSurfaceRaised,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier
                        .fillMaxWidth(0.96f)
                        .widthIn(max = 560.dp)
                        .testTag("media_player_dialog")
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Top bar: Title + Rotate 90° + External Open + Close
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(UdmBgMain)
                                .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(if (isStreamMode) "Stream" else "Preview")
                                        if (!audioTrackUrl.isNullOrBlank()) append(" • Merged Audio")
                                    },
                                    style = MonoLabelStyle,
                                    color = ElectricBlue
                                )
                            }
                            if (!audioOnly) {
                                IconButton(
                                    onClick = { isFullscreenLandscape = true },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("media_player_rotate_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ScreenRotation,
                                        contentDescription = "Rotate 90° Landscape Fullscreen",
                                        tint = ElectricBlue
                                    )
                                }
                            }
                            if (onExternalOpen != null) {
                                IconButton(
                                    onClick = onExternalOpen,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("media_player_external_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                        contentDescription = "Open externally",
                                        tint = TextSecondary
                                    )
                                }
                            }
                            IconButton(
                                onClick = handleClose,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("media_player_close_button")
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Close player", tint = TextPrimary)
                            }
                        }

                        HorizontalDivider(color = HairlineBorder)

                        // Video / Audio Viewport
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (audioOnly) Modifier.height(180.dp) else Modifier.aspectRatio(16f / 9f)
                                )
                                .background(Color.Black),
                            contentAlignment = Alignment.Center
                        ) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    PlayerView(ctx).apply {
                                        layoutParams = ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                        useController = true
                                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                                        player = exoPlayer
                                    }
                                },
                                update = { view ->
                                    if (view.player !== exoPlayer) {
                                        view.player = exoPlayer
                                    }
                                }
                            )

                            if (audioOnly && playbackError == null) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(bottom = 36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.MusicNote,
                                        contentDescription = null,
                                        tint = ElectricBlue,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            if (isBuffering && playbackError == null) {
                                CircularProgressIndicator(color = ElectricBlue)
                            }

                            playbackError?.let { err ->
                                PlayerErrorOverlay(
                                    message = err,
                                    onRetry = { retryNonce++ },
                                    onExternalOpen = onExternalOpen,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        HorizontalDivider(color = HairlineBorder)

                        // Bottom action footer
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(UdmBgMain)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!audioOnly) {
                                OutlinedButton(
                                    onClick = { isFullscreenLandscape = true },
                                    border = BorderStroke(1.dp, HairlineBorder),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(Icons.Outlined.Fullscreen, null, tint = ElectricBlue, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Landscape 90°", color = TextPrimary, style = MaterialTheme.typography.labelMedium)
                                }
                            } else {
                                Spacer(Modifier.width(1.dp))
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (onDownload != null) {
                                    Button(
                                        onClick = {
                                            handleClose()
                                            onDownload()
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ElectricBlue,
                                            contentColor = Color.White
                                        ),
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                    ) {
                                        Icon(Icons.Outlined.Download, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Download", fontWeight = FontWeight.Bold)
                                    }
                                }
                                OutlinedButton(
                                    onClick = handleClose,
                                    border = BorderStroke(1.dp, HairlineBorder),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text("Close", color = TextPrimary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerErrorOverlay(
    message: String,
    onRetry: () -> Unit,
    onExternalOpen: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Surface(
        color = UdmSurfaceElevated.copy(alpha = 0.94f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = modifier.widthIn(max = 360.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Outlined.ErrorOutline, null, tint = ErrorRed, modifier = Modifier.size(28.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onRetry,
                    border = BorderStroke(1.dp, ElectricBlue),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Outlined.Refresh, null, tint = ElectricBlue, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Retry", color = ElectricBlue)
                }
                if (onExternalOpen != null) {
                    Button(
                        onClick = onExternalOpen,
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Open Externally")
                    }
                }
            }
        }
    }
}
