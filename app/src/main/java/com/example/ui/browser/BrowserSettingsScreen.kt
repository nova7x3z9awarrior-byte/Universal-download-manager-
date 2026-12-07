package com.example.ui.browser

import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppContainer
import com.example.data.preferences.AppSettings
import com.example.domain.model.BackButtonBehavior
import com.example.domain.model.ScriptBlockingMode
import com.example.domain.model.SearchEngine
import com.example.ui.settings.SettingsSectionHeader
import com.example.ui.settings.SettingsToggleRow
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.CharcoalElevated
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.OnAccent
import com.example.ui.theme.PrimaryBackground
import com.example.ui.theme.SecondaryBackground
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import kotlinx.coroutines.launch

@Composable
fun BrowserSettingsScreen(
    container: AppContainer,
    browserViewModel: BrowserViewModel,
    onBack: () -> Unit,
    onOpenAdBlockSettings: () -> Unit,
    onOpenWebsiteExceptions: () -> Unit
) {
    BackHandler { onBack() }

    val settings by container.preferencesRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var showSearchEnginePicker by remember { mutableStateOf(false) }
    var showHomepageDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PrimaryBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = TextPrimary)
            }
            Text("Browser Settings", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
        }
        HorizontalDivider(color = SubtleDivider)

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp)
                .testTag("browser_settings_list"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // GENERAL
            item {
                Spacer(Modifier.height(4.dp))
                SettingsSectionHeader("GENERAL")
                Surface(
                    color = SecondaryBackground,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showSearchEnginePicker = true }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Search Engine", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                                Text(settings.searchEngine.label, style = MaterialTheme.typography.bodySmall, color = AmberPrimary)
                            }
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = TextTertiary)
                        }
                        HorizontalDivider(color = SubtleDivider)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showHomepageDialog = true }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Homepage", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                                Text(settings.homepageUrl, style = MonoLabelStyle, color = TextSecondary)
                            }
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = TextTertiary)
                        }
                        HorizontalDivider(color = SubtleDivider)
                        SettingsToggleRow(
                            title = "Default Desktop Mode",
                            subtitle = "Request desktop site layout for new tabs.",
                            checked = settings.defaultDesktopMode,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(defaultDesktopMode = v) } }
                            }
                        )
                        HorizontalDivider(color = SubtleDivider)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Download Directory", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                                Text(settings.customDownloadDirLabel, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }
                        HorizontalDivider(color = SubtleDivider)
                        SettingsToggleRow(
                            title = "Restore Tabs on Startup",
                            checked = settings.restoreTabsOnStartup,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(restoreTabsOnStartup = v) } }
                            }
                        )
                        HorizontalDivider(color = SubtleDivider)
                        SettingsToggleRow(
                            title = "Remember Tabs on Exit",
                            subtitle = "Save open public tabs as lazy tabs when exiting UDM Browser.",
                            checked = settings.rememberTabsOnExit,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(rememberTabsOnExit = v) } }
                            }
                        )
                        HorizontalDivider(color = SubtleDivider)
                        Text("Back Button Behavior", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        BackButtonBehavior.entries.forEach { behavior ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        scope.launch {
                                            container.preferencesRepository.update { it.copy(backButtonBehavior = behavior) }
                                        }
                                    }
                                    .padding(vertical = 4.dp)
                                    .testTag("back_behavior_${behavior.name.lowercase()}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = settings.backButtonBehavior == behavior,
                                    onClick = null,
                                    colors = RadioButtonDefaults.colors(selectedColor = AmberPrimary)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(behavior.label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                    Text(behavior.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                }
                            }
                        }
                    }
                }
            }

            // AD BLOCKING
            item {
                SettingsSectionHeader("AD BLOCKING")
                Surface(
                    color = SecondaryBackground,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SettingsToggleRow(
                            title = "Enable Ad Blocking",
                            subtitle = "Local domain-level filtering for ads, trackers, and popups.",
                            checked = settings.adBlockEnabled,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(adBlockEnabled = v) } }
                            }
                        )
                        HorizontalDivider(color = SubtleDivider)
                        SettingsToggleRow(
                            title = "Advertising Filters",
                            checked = settings.blockAdDomains,
                            enabled = settings.adBlockEnabled,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(blockAdDomains = v) } }
                            }
                        )
                        SettingsToggleRow(
                            title = "Tracking Filters",
                            checked = settings.blockTrackingDomains,
                            enabled = settings.adBlockEnabled,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(blockTrackingDomains = v) } }
                            }
                        )
                        SettingsToggleRow(
                            title = "Popup Blocking",
                            checked = settings.blockPopupWindows,
                            enabled = settings.adBlockEnabled,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(blockPopupWindows = v) } }
                            }
                        )
                        SettingsToggleRow(
                            title = "POPUP ALERT! Prompt",
                            subtitle = "Ask before opening unsolicited popups or cross-domain redirects.",
                            checked = settings.popupAlertEnabled,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(popupAlertEnabled = v) } }
                            }
                        )
                        HorizontalDivider(color = SubtleDivider)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenAdBlockSettings)
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Filter-List Management & Advanced Ad Block", color = AmberPrimary, style = MaterialTheme.typography.bodyMedium)
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = AmberPrimary)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenWebsiteExceptions)
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Manage Website Exceptions", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = TextTertiary)
                        }
                    }
                }
            }

            // SCRIPT CONTROL
            item {
                SettingsSectionHeader("SCRIPT CONTROL")
                Surface(
                    color = SecondaryBackground,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SettingsToggleRow(
                            title = "Enable JavaScript (Master Switch)",
                            subtitle = "Turning JavaScript off improves security and speed, though some dynamic sites may stop working.",
                            checked = settings.javascriptEnabled,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(javascriptEnabled = v) } }
                            }
                        )
                        HorizontalDivider(color = SubtleDivider)
                        Text("Blocking Mode", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        ScriptBlockingMode.entries.forEach { mode ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        scope.launch {
                                            container.preferencesRepository.update { s ->
                                                when (mode) {
                                                    ScriptBlockingMode.NORMAL -> s.copy(
                                                        scriptBlockingMode = mode,
                                                        javascriptEnabled = true,
                                                        blockThirdPartyScripts = false,
                                                        blockTrackingScripts = true,
                                                        blockAdvertisingScripts = true
                                                    )
                                                    ScriptBlockingMode.STRICT -> s.copy(
                                                        scriptBlockingMode = mode,
                                                        blockThirdPartyScripts = true,
                                                        blockTrackingScripts = true,
                                                        blockAdvertisingScripts = true,
                                                        restrictThirdPartyResources = true
                                                    )
                                                    ScriptBlockingMode.CUSTOM -> s.copy(scriptBlockingMode = mode)
                                                }
                                            }
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = settings.scriptBlockingMode == mode,
                                    onClick = null,
                                    colors = RadioButtonDefaults.colors(selectedColor = AmberPrimary)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(mode.label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                    Text(mode.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                }
                            }
                        }
                        HorizontalDivider(color = SubtleDivider)
                        SettingsToggleRow(
                            title = "Block Third-Party Scripts",
                            subtitle = "Blocks external scripts loaded from domains other than the visited page.",
                            checked = settings.blockThirdPartyScripts,
                            onCheckedChange = { v ->
                                scope.launch {
                                    container.preferencesRepository.update {
                                        it.copy(scriptBlockingMode = ScriptBlockingMode.CUSTOM, blockThirdPartyScripts = v)
                                    }
                                }
                            }
                        )
                        SettingsToggleRow(
                            title = "Block Tracking Scripts",
                            checked = settings.blockTrackingScripts,
                            onCheckedChange = { v ->
                                scope.launch {
                                    container.preferencesRepository.update {
                                        it.copy(scriptBlockingMode = ScriptBlockingMode.CUSTOM, blockTrackingScripts = v)
                                    }
                                }
                            }
                        )
                        SettingsToggleRow(
                            title = "Block Advertising Scripts",
                            checked = settings.blockAdvertisingScripts,
                            onCheckedChange = { v ->
                                scope.launch {
                                    container.preferencesRepository.update {
                                        it.copy(scriptBlockingMode = ScriptBlockingMode.CUSTOM, blockAdvertisingScripts = v)
                                    }
                                }
                            }
                        )
                        SettingsToggleRow(
                            title = "Restrict Unnecessary 3rd-Party Resources",
                            checked = settings.restrictThirdPartyResources,
                            onCheckedChange = { v ->
                                scope.launch {
                                    container.preferencesRepository.update {
                                        it.copy(scriptBlockingMode = ScriptBlockingMode.CUSTOM, restrictThirdPartyResources = v)
                                    }
                                }
                            }
                        )
                    }
                }
            }

            // VIDEO DETECTION
            item {
                SettingsSectionHeader("VIDEO DETECTION")
                Surface(
                    color = SecondaryBackground,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SettingsToggleRow(
                            title = "Enable Media Detection",
                            subtitle = "Detects supported MP4, WebM, audio, and authorized stream manifests.",
                            checked = settings.videoDetectionEnabled,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(videoDetectionEnabled = v) } }
                            }
                        )
                        SettingsToggleRow(
                            title = "Show Download Indicator",
                            checked = settings.showDownloadIndicator,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(showDownloadIndicator = v) } }
                            }
                        )
                        SettingsToggleRow(
                            title = "Auto-Show Media Panel",
                            subtitle = "Automatically opens the media panel when downloadable media is found.",
                            checked = settings.autoShowMediaPanel,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(autoShowMediaPanel = v) } }
                            }
                        )
                        SettingsToggleRow(
                            title = "Ignore Small Media Resources",
                            subtitle = "Skip tiny clips and notification sounds under 150 KB.",
                            checked = settings.ignoreSmallMediaResources,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(ignoreSmallMediaResources = v) } }
                            }
                        )
                        SettingsToggleRow(
                            title = "Deduplicate Media",
                            checked = settings.deduplicateMedia,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(deduplicateMedia = v) } }
                            }
                        )
                        TextButton(
                            onClick = {
                                browserViewModel.mediaDetector.clearAllHistory()
                                Toast.makeText(context, "Detected media history cleared.", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Text("Clear Detected Media History", color = AmberPrimary)
                        }
                    }
                }
            }

            // PRIVACY
            item {
                SettingsSectionHeader("PRIVACY")
                Surface(
                    color = SecondaryBackground,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SettingsToggleRow(
                            title = "Default Private Browsing",
                            subtitle = "New tabs skip cookies, DOM storage, and local history.",
                            checked = settings.privateBrowsingDefault,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(privateBrowsingDefault = v) } }
                            }
                        )
                        SettingsToggleRow(
                            title = "Send Do Not Track Header",
                            checked = settings.sendDoNotTrack,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(sendDoNotTrack = v) } }
                            }
                        )
                        HorizontalDivider(color = SubtleDivider)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(onClick = {
                                browserViewModel.clearHistory()
                                Toast.makeText(context, "History cleared.", Toast.LENGTH_SHORT).show()
                            }) { Text("Clear History", color = ErrorRed) }

                            TextButton(onClick = {
                                browserViewModel.clearCookies()
                                Toast.makeText(context, "Cookies cleared.", Toast.LENGTH_SHORT).show()
                            }) { Text("Clear Cookies", color = ErrorRed) }

                            TextButton(onClick = {
                                browserViewModel.clearCacheAndSiteData()
                                Toast.makeText(context, "Cache & site data cleared.", Toast.LENGTH_SHORT).show()
                            }) { Text("Clear Cache", color = ErrorRed) }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showSearchEnginePicker) {
        AlertDialog(
            onDismissRequest = { showSearchEnginePicker = false },
            containerColor = CharcoalElevated,
            title = { Text("Search Engine", color = TextPrimary) },
            text = {
                Column {
                    SearchEngine.entries.forEach { engine ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch {
                                        container.preferencesRepository.update { it.copy(searchEngine = engine) }
                                    }
                                    showSearchEnginePicker = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.searchEngine == engine,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(selectedColor = AmberPrimary)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(engine.label, color = TextPrimary)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSearchEnginePicker = false }) { Text("Close", color = TextSecondary) }
            }
        )
    }

    if (showHomepageDialog) {
        var hp by remember(settings.homepageUrl) { mutableStateOf(settings.homepageUrl) }
        AlertDialog(
            onDismissRequest = { showHomepageDialog = false },
            containerColor = CharcoalElevated,
            title = { Text("Homepage URL", color = TextPrimary) },
            text = {
                OutlinedTextField(value = hp, onValueChange = { hp = it }, singleLine = true)
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (hp.startsWith("http://", true) || hp.startsWith("https://", true)) {
                            scope.launch { container.preferencesRepository.update { it.copy(homepageUrl = hp.trim()) } }
                            showHomepageDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = OnAccent)
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showHomepageDialog = false }) { Text("Cancel", color = TextSecondary) }
            }
        )
    }
}
