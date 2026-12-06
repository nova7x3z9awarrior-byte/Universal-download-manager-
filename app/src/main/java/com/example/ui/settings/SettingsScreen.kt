package com.example.ui.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppContainer
import com.example.data.preferences.AppSettings
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.CharcoalElevated
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    container: AppContainer,
    onOpenBrowserSettings: () -> Unit,
    onOpenAdBlockSettings: () -> Unit,
    onOpenWebsiteExceptions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings by container.preferencesRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(AmoledBlack)
            .padding(horizontal = 20.dp)
            .testTag("settings_list"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }

        item {
            SettingsSectionHeader("DOWNLOAD ENGINE")
            Surface(
                color = GraphiteSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, HairlineBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Max Concurrent Downloads", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                            Text("${settings.maxConcurrentDownloads}", style = MaterialTheme.typography.labelLarge, color = AmberPrimary)
                        }
                        Slider(
                            value = settings.maxConcurrentDownloads.toFloat(),
                            onValueChange = { v ->
                                scope.launch {
                                    container.preferencesRepository.update {
                                        it.copy(maxConcurrentDownloads = v.roundToInt().coerceIn(1, 5))
                                    }
                                }
                            },
                            valueRange = 1f..5f,
                            steps = 3,
                            colors = SliderDefaults.colors(thumbColor = AmberPrimary, activeTrackColor = AmberPrimary)
                        )
                    }

                    HorizontalDivider(color = SubtleDivider)

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Parallel Segments per File", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                            Text("${settings.parallelSegments}", style = MaterialTheme.typography.labelLarge, color = AmberPrimary)
                        }
                        Text(
                            text = "Used only when the server supports HTTP Range requests.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Slider(
                            value = settings.parallelSegments.toFloat(),
                            onValueChange = { v ->
                                scope.launch {
                                    container.preferencesRepository.update {
                                        it.copy(parallelSegments = v.roundToInt().coerceIn(1, 4))
                                    }
                                }
                            },
                            valueRange = 1f..4f,
                            steps = 2,
                            colors = SliderDefaults.colors(thumbColor = AmberPrimary, activeTrackColor = AmberPrimary)
                        )
                    }

                    HorizontalDivider(color = SubtleDivider)

                    SettingsToggleRow(
                        title = "Wi-Fi Only Downloads",
                        subtitle = "Pause or defer downloads when on metered cellular networks.",
                        checked = settings.wifiOnlyDownloads,
                        onCheckedChange = { checked ->
                            scope.launch {
                                container.preferencesRepository.update { it.copy(wifiOnlyDownloads = checked) }
                            }
                        }
                    )

                    HorizontalDivider(color = SubtleDivider)

                    SettingsToggleRow(
                        title = "Auto-Retry on Network Restore",
                        subtitle = "Resume interrupted resumable downloads automatically.",
                        checked = settings.autoRetryOnNetworkRestore,
                        onCheckedChange = { checked ->
                            scope.launch {
                                container.preferencesRepository.update { it.copy(autoRetryOnNetworkRestore = checked) }
                            }
                        }
                    )

                    HorizontalDivider(color = SubtleDivider)

                    SettingsToggleRow(
                        title = "Export Completed to System Downloads",
                        subtitle = "Make finished files visible in the Android Files / Downloads app.",
                        checked = settings.exportToMediaStore,
                        onCheckedChange = { checked ->
                            scope.launch {
                                container.preferencesRepository.update { it.copy(exportToMediaStore = checked) }
                            }
                        }
                    )
                }
            }
        }

        item {
            SettingsSectionHeader("BROWSER, AD BLOCKING & PRIVACY")
            Surface(
                color = GraphiteSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, HairlineBorder)
            ) {
                Column {
                    SettingsNavRow(
                        icon = Icons.Outlined.Language,
                        title = "Browser Settings",
                        subtitle = "Search engine, script control, video detection, privacy",
                        onClick = onOpenBrowserSettings,
                        testTag = "settings_browser_nav"
                    )
                    HorizontalDivider(color = SubtleDivider)
                    SettingsNavRow(
                        icon = Icons.Outlined.Shield,
                        title = "Ad Blocking & Filter Lists",
                        subtitle = if (settings.adBlockEnabled) "Enabled • v${settings.filterListVersion}" else "Disabled",
                        onClick = onOpenAdBlockSettings,
                        testTag = "settings_adblock_nav"
                    )
                    HorizontalDivider(color = SubtleDivider)
                    SettingsNavRow(
                        icon = Icons.Outlined.Security,
                        title = "Website Exceptions",
                        subtitle = "Per-domain ad block, JavaScript, and third-party script overrides",
                        onClick = onOpenWebsiteExceptions,
                        testTag = "settings_exceptions_nav"
                    )
                }
            }
        }

        item {
            SettingsSectionHeader("DATA & STORAGE")
            Surface(
                color = GraphiteSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, HairlineBorder)
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                scope.launch {
                                    container.database.downloadHistoryDao().clearAll()
                                    Toast.makeText(context, "Download history cleared.", Toast.LENGTH_SHORT).show()
                                }
                            }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Outlined.DeleteSweep, null, tint = TextSecondary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Clear Download History", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                            Text("Completed files remain safe on storage.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                    }
                    HorizontalDivider(color = SubtleDivider)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Outlined.Code, null, tint = AmberPrimary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Offline-First & Private", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                            Text("No account, no analytics, and no remote telemetry.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = TextTertiary,
        modifier = Modifier.padding(top = 6.dp, bottom = 6.dp, start = 4.dp)
    )
}

@Composable
fun SettingsToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) TextPrimary else TextTertiary)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = AmoledBlack,
                checkedTrackColor = AmberPrimary,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = CharcoalElevated
            )
        )
    }
}

@Composable
private fun SettingsNavRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, null, tint = AmberPrimary, modifier = Modifier.size(22.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = TextTertiary)
    }
}
