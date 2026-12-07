package com.example

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.preferences.AppSettings
import com.example.download.EnqueueDownloadRequest
import com.example.ui.components.EmbossedSurface
import com.example.ui.components.QuickDownloadPanelContent
import com.example.ui.components.QuickDownloadUiState
import com.example.ui.theme.ScrimOverlayColor
import com.example.ui.theme.SecondaryBackground
import com.example.ui.theme.UdmTheme
import com.example.util.UrlValidationResult
import com.example.util.UrlValidator
import kotlinx.coroutines.launch

class QuickDownloadActivity : ComponentActivity() {

    private var sharedUrl by mutableStateOf<String?>(null)
    private var uiState by mutableStateOf<QuickDownloadUiState>(QuickDownloadUiState.Loading)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        val container = (application as UniversalDownloaderApp).container

        setContent {
            val settings by container.preferencesRepository.settings.collectAsStateWithLifecycle(
                initialValue = AppSettings()
            )
            UdmTheme(
                themeMode = settings.themeMode,
                accentColor = settings.accentColor
            ) {
                val scope = rememberCoroutineScope()

                BackHandler { finish() }

                LaunchedEffect(sharedUrl) {
                    val target = sharedUrl
                    if (target == null) {
                        uiState = QuickDownloadUiState.Error(
                            message = "No valid HTTP or HTTPS URL found in the shared text.",
                            url = ""
                        )
                        return@LaunchedEffect
                    }
                    uiState = QuickDownloadUiState.Loading
                    runCatching {
                        container.platformRegistry.resolve(target)
                    }.onSuccess { info ->
                        uiState = QuickDownloadUiState.Ready(info)
                    }.onFailure { err ->
                        uiState = QuickDownloadUiState.Error(
                            message = err.message ?: "Could not inspect shared link.",
                            url = target
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ScrimOverlayColor)
                        .padding(12.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    EmbossedSurface(
                        backgroundColor = SecondaryBackground,
                        cornerRadius = 12.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        QuickDownloadPanelContent(
                            state = uiState,
                            onDismiss = { finish() },
                            onStartDownload = { info, format, subtitle ->
                                scope.launch {
                                    val fileName = UrlValidator.deriveFileName(
                                        url = format.downloadUrl,
                                        mimeType = format.mimeType,
                                        preferredTitle = info.title
                                    )
                                    container.downloadEngine.enqueue(
                                        EnqueueDownloadRequest(
                                            sourceUrl = info.sourceUrl,
                                            resolvedUrl = format.downloadUrl,
                                            title = info.title,
                                            fileName = fileName,
                                            mimeType = format.mimeType,
                                            platform = info.platform,
                                            thumbnailUrl = info.thumbnailUrl,
                                            totalBytes = format.estimatedSizeBytes ?: -1L,
                                            supportsRange = info.supportsRange,
                                            resolution = format.resolution,
                                            durationMs = info.durationMs.takeIf { it > 0 },
                                            audioTrackUrl = format.requiresMergeWithAudioUrl,
                                            subtitleUrl = subtitle?.url,
                                            subtitleLanguage = subtitle?.languageCode
                                        )
                                    )
                                    Toast.makeText(
                                        this@QuickDownloadActivity,
                                        "UDM download started: $fileName",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    finish()
                                }
                            },
                            onOpenInBrowser = { url ->
                                startActivity(
                                    Intent(this@QuickDownloadActivity, MainActivity::class.java).apply {
                                        putExtra(MainActivity.EXTRA_OPEN_TAB, "browser")
                                        putExtra(MainActivity.EXTRA_BROWSER_URL, url)
                                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                    }
                                )
                                finish()
                            },
                            onRetry = {
                                val current = sharedUrl
                                sharedUrl = null
                                sharedUrl = current
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val raw = intent.getStringExtra(Intent.EXTRA_TEXT)
            val extracted = UrlValidator.extractFirstUrl(raw)
            sharedUrl = when (val res = extracted?.let { UrlValidator.validateHttpUrl(it) }) {
                is UrlValidationResult.Valid -> res.normalizedUrl
                else -> null
            }
        } else {
            sharedUrl = null
        }
    }
}
