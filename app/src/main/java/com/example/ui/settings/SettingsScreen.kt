package com.example.ui.settings

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppContainer
import com.example.data.preferences.AppSettings
import com.example.domain.model.AccentColorOption
import com.example.domain.model.ThemeMode
import com.example.ui.components.EmbossedSurface
import com.example.ui.components.UdmBrandMark
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.EmbossedRaised
import com.example.ui.theme.OnAccent
import com.example.ui.theme.PrimaryBackground
import com.example.ui.theme.SecondaryBackground
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.accentColorValue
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

    var showProxyDialog by remember { mutableStateOf(false) }

    val safFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            scope.launch {
                container.preferencesRepository.update {
                    it.copy(
                        customDownloadTreeUri = treeUri.toString(),
                        customDownloadDirLabel = treeUri.lastPathSegment ?: "External Folder"
                    )
                }
            }
            Toast.makeText(context, "Custom export folder selected.", Toast.LENGTH_SHORT).show()
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(PrimaryBackground)
            .padding(horizontal = 18.dp)
            .testTag("settings_list"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(vertical = 8.dp)
            ) {
                UdmBrandMark(size = 30.dp)
                Column {
                    Text(
                        text = "UDM Settings",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary
                    )
                    Text(
                        text = "Universal Download Manager",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }
        }

        item {
            SettingsSectionHeader("APPEARANCE")
            EmbossedSurface(backgroundColor = SecondaryBackground, cornerRadius = 8.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Theme", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                val selected = settings.themeMode == mode
                                Surface(
                                    color = if (selected) AmberPrimary else PrimaryBackground,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            scope.launch {
                                                container.preferencesRepository.update { it.copy(themeMode = mode) }
                                            }
                                        }
                                        .testTag("settings_theme_${mode.name.lowercase()}")
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                            ),
                                            color = if (selected) OnAccent else TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = SubtleDivider)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Accent Color", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                            Text(
                                text = settings.accentColor.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = AmberPrimary
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AccentColorOption.entries.forEach { option ->
                                val selected = settings.accentColor == option
                                val swatchColor = accentColorValue(option)
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) AmberContainer else androidx.compose.ui.graphics.Color.Transparent)
                                        .clickable {
                                            scope.launch {
                                                container.preferencesRepository.update { it.copy(accentColor = option) }
                                            }
                                        }
                                        .testTag("settings_accent_${option.name.lowercase()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(swatchColor),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Outlined.Check,
                                                contentDescription = "${option.label} selected",
                                                tint = OnAccent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            SettingsSectionHeader("DOWNLOAD ENGINE")
            EmbossedSurface(backgroundColor = SecondaryBackground, cornerRadius = 8.dp) {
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
                            text = "Used when the server supports HTTP Range requests.",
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

                    // Speed limiter
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.Speed, null, tint = AmberPrimary, modifier = Modifier.size(18.dp))
                                Text("Speed Limit", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                            }
                            Text(
                                text = if (settings.speedLimitKbps <= 0) "Unlimited" else "${settings.speedLimitKbps} KB/s",
                                style = MaterialTheme.typography.labelLarge,
                                color = AmberPrimary
                            )
                        }
                        Slider(
                            value = settings.speedLimitKbps.toFloat().coerceIn(0f, 5120f),
                            onValueChange = { v ->
                                val stepped = ((v.roundToInt() / 128) * 128).coerceIn(0, 5120)
                                scope.launch {
                                    container.preferencesRepository.update { it.copy(speedLimitKbps = stepped) }
                                }
                            },
                            valueRange = 0f..5120f,
                            colors = SliderDefaults.colors(thumbColor = AmberPrimary, activeTrackColor = AmberPrimary)
                        )
                    }

                    HorizontalDivider(color = SubtleDivider)

                    SettingsToggleRow(
                        title = "Wi-Fi Only Downloads",
                        subtitle = "Pause or defer downloads on metered cellular connections.",
                        checked = settings.wifiOnlyDownloads,
                        onCheckedChange = { checked ->
                            scope.launch { container.preferencesRepository.update { it.copy(wifiOnlyDownloads = checked) } }
                        }
                    )

                    HorizontalDivider(color = SubtleDivider)

                    SettingsToggleRow(
                        title = "Auto-Retry on Network Restore",
                        subtitle = "Resume interrupted resumable downloads automatically.",
                        checked = settings.autoRetryOnNetworkRestore,
                        onCheckedChange = { checked ->
                            scope.launch { container.preferencesRepository.update { it.copy(autoRetryOnNetworkRestore = checked) } }
                        }
                    )

                    HorizontalDivider(color = SubtleDivider)

                    SettingsToggleRow(
                        title = "Convert TS streams to MP4 / AAC by default",
                        subtitle = "Remux downloaded MPEG-TS / HLS streams when compatible.",
                        checked = settings.convertTsToMp4AacDefault,
                        onCheckedChange = { checked ->
                            scope.launch { container.preferencesRepository.update { it.copy(convertTsToMp4AacDefault = checked) } }
                        }
                    )

                    HorizontalDivider(color = SubtleDivider)

                    SettingsToggleRow(
                        title = "Clipboard Link Detection",
                        subtitle = "Offer quick download/batch detection for copied HTTP/HTTPS URLs.",
                        checked = settings.clipboardDetectionEnabled,
                        onCheckedChange = { checked ->
                            scope.launch { container.preferencesRepository.update { it.copy(clipboardDetectionEnabled = checked) } }
                        }
                    )

                    HorizontalDivider(color = SubtleDivider)

                    SettingsToggleRow(
                        title = "Private Hidden Vault by Default",
                        subtitle = "Store downloads in private internal vault hidden from public gallery.",
                        checked = settings.hiddenFolderEnabled,
                        onCheckedChange = { checked ->
                            scope.launch { container.preferencesRepository.update { it.copy(hiddenFolderEnabled = checked) } }
                        }
                    )

                    HorizontalDivider(color = SubtleDivider)

                    SettingsToggleRow(
                        title = "Export Completed to System Downloads",
                        subtitle = "Make non-vault files visible in Android Downloads/UDM.",
                        checked = settings.exportToMediaStore,
                        onCheckedChange = { checked ->
                            scope.launch { container.preferencesRepository.update { it.copy(exportToMediaStore = checked) } }
                        }
                    )

                    HorizontalDivider(color = SubtleDivider)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { safFolderPicker.launch(null) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Folder, null, tint = AmberPrimary, modifier = Modifier.size(20.dp))
                            Column {
                                Text("Custom Storage / SD Card Export Folder", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                                Text(settings.customDownloadDirLabel, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = TextTertiary)
                    }

                    HorizontalDivider(color = SubtleDivider)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showProxyDialog = true }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.NetworkCheck, null, tint = AmberPrimary, modifier = Modifier.size(20.dp))
                            Column {
                                Text("HTTP / SOCKS Proxy", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                                Text(
                                    if (settings.proxyEnabled && settings.proxyHost.isNotBlank()) {
                                        "${settings.proxyType}: ${settings.proxyHost}:${settings.proxyPort}"
                                    } else "Direct connection",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = TextTertiary)
                    }
                }
            }
        }

        item {
            SettingsSectionHeader("BROWSER, AD BLOCKING & PRIVACY")
            EmbossedSurface(backgroundColor = SecondaryBackground, cornerRadius = 8.dp) {
                Column {
                    SettingsNavRow(
                        icon = Icons.Outlined.Language,
                        title = "Browser Settings",
                        subtitle = "Search engine, script control, media detection, popups, privacy",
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
            SettingsSectionHeader("DATA & ABOUT UDM")
            EmbossedSurface(backgroundColor = SecondaryBackground, cornerRadius = 8.dp) {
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
                            Text("Downloaded files remain safe on storage.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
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
                            Text("UDM — Universal Download Manager", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                            Text("v1.0 • Offline-first, private, zero accounts or telemetry.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showProxyDialog) {
        var enabled by remember(settings.proxyEnabled) { mutableStateOf(settings.proxyEnabled) }
        var host by remember(settings.proxyHost) { mutableStateOf(settings.proxyHost) }
        var port by remember(settings.proxyPort) { mutableStateOf(settings.proxyPort.toString()) }
        var type by remember(settings.proxyType) { mutableStateOf(settings.proxyType) }

        AlertDialog(
            onDismissRequest = { showProxyDialog = false },
            containerColor = EmbossedRaised,
            title = { Text("Proxy Configuration", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsToggleRow(
                        title = "Enable Proxy",
                        checked = enabled,
                        onCheckedChange = { enabled = it }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf("HTTP", "SOCKS").forEach { option ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { type = option }
                            ) {
                                RadioButton(
                                    selected = type == option,
                                    onClick = { type = option },
                                    colors = RadioButtonDefaults.colors(selectedColor = AmberPrimary)
                                )
                                Text(option, color = TextPrimary)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Proxy Host") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { s -> port = s.filter { it.isDigit() }.take(5) },
                        label = { Text("Proxy Port") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsedPort = port.toIntOrNull()?.coerceIn(1, 65535) ?: 8080
                        scope.launch {
                            container.preferencesRepository.update {
                                it.copy(
                                    proxyEnabled = enabled,
                                    proxyHost = host.trim(),
                                    proxyPort = parsedPort,
                                    proxyType = type
                                )
                            }
                        }
                        showProxyDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = OnAccent)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showProxyDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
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
                checkedThumbColor = OnAccent,
                checkedTrackColor = AmberPrimary,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = EmbossedRaised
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
