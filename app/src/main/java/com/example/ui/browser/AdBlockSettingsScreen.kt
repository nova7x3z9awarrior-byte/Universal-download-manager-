package com.example.ui.browser

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppContainer
import com.example.data.preferences.AppSettings
import com.example.ui.settings.SettingsSectionHeader
import com.example.ui.settings.SettingsToggleRow
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.UdmBgMain
import com.example.ui.theme.UdmSurfaceElevated
import com.example.ui.theme.UdmSurfaceRaised
import com.example.ui.theme.WarningOrange
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun AdBlockSettingsScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val settings by container.preferencesRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val blockedLogs by container.adBlockEngine.blockedLogs.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var isUpdating by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(UdmBgMain)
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
            Text("Ad Blocking & Filters", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
        }
        HorizontalDivider(color = SubtleDivider)

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Spacer(Modifier.height(4.dp))
                SettingsSectionHeader("PROTECTION")
                Surface(
                    color = UdmSurfaceRaised,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, HairlineBorder)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SettingsToggleRow(
                            title = "Enable Ad Blocking",
                            subtitle = "Local domain filtering that automatically protects video streams & player scripts.",
                            checked = settings.adBlockEnabled,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(adBlockEnabled = v) } }
                            }
                        )
                        HorizontalDivider(color = SubtleDivider)
                        SettingsToggleRow(
                            title = "Block Advertising Domains",
                            checked = settings.blockAdDomains,
                            enabled = settings.adBlockEnabled,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(blockAdDomains = v) } }
                            }
                        )
                        SettingsToggleRow(
                            title = "Block Tracking Domains",
                            checked = settings.blockTrackingDomains,
                            enabled = settings.adBlockEnabled,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(blockTrackingDomains = v) } }
                            }
                        )
                        SettingsToggleRow(
                            title = "Block Analytics",
                            checked = settings.blockAnalyticsDomains,
                            enabled = settings.adBlockEnabled,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(blockAnalyticsDomains = v) } }
                            }
                        )
                        SettingsToggleRow(
                            title = "Block Popup Windows",
                            checked = settings.blockPopupWindows,
                            enabled = settings.adBlockEnabled,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(blockPopupWindows = v) } }
                            }
                        )
                        SettingsToggleRow(
                            title = "Block Known Malicious Ad Domains",
                            checked = settings.blockMaliciousAdDomains,
                            enabled = settings.adBlockEnabled,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(blockMaliciousAdDomains = v) } }
                            }
                        )
                    }
                }
            }

            item {
                SettingsSectionHeader("FILTER LISTS")
                Surface(
                    color = UdmSurfaceRaised,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, HairlineBorder)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SettingsToggleRow(
                            title = "Enable Filter Lists",
                            subtitle = "${container.adBlockEngine.getCurrentRuleCount()} local rules • v${settings.filterListVersion}",
                            checked = settings.filterListsEnabled,
                            enabled = settings.adBlockEnabled,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(filterListsEnabled = v) } }
                            }
                        )
                        SettingsToggleRow(
                            title = "Auto-Update Filter Lists",
                            checked = settings.autoUpdateFilterLists,
                            onCheckedChange = { v ->
                                scope.launch { container.preferencesRepository.update { it.copy(autoUpdateFilterLists = v) } }
                            }
                        )
                        if (settings.filterListLastUpdated > 0L) {
                            Text(
                                text = "Last refreshed: ${DateFormat.getDateTimeInstance().format(Date(settings.filterListLastUpdated))}",
                                style = MonoLabelStyle,
                                color = TextSecondary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    isUpdating = true
                                    scope.launch {
                                        val res = container.adBlockEngine.refreshFilterLists()
                                        isUpdating = false
                                        res.onSuccess { ver ->
                                            Toast.makeText(context, "Filter lists validated (v$ver).", Toast.LENGTH_SHORT).show()
                                        }.onFailure { err ->
                                            Toast.makeText(context, err.message ?: "Filter update failed; using LKG.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                enabled = !isUpdating,
                                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = TextPrimary),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Refresh, null)
                                Spacer(Modifier.width(6.dp))
                                Text(if (isUpdating) "Updating..." else "Update Filter Lists")
                            }

                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        container.adBlockEngine.resetToBuiltIn()
                                        Toast.makeText(context, "Filter settings reset.", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                border = BorderStroke(1.dp, HairlineBorder)
                            ) {
                                Text("Reset", color = TextPrimary)
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsSectionHeader("BLOCKED REQUEST DIAGNOSTICS (${blockedLogs.size})")
                    if (blockedLogs.isNotEmpty()) {
                        TextButton(onClick = { container.adBlockEngine.clearBlockedLogs() }) {
                            Icon(Icons.Outlined.DeleteOutline, "Clear logs", tint = ErrorRed)
                            Spacer(Modifier.width(4.dp))
                            Text("Clear", color = ErrorRed)
                        }
                    }
                }
            }

            if (blockedLogs.isEmpty()) {
                item {
                    Surface(
                        color = UdmSurfaceRaised,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No blocked requests logged yet. Query parameters are automatically redacted in diagnostics.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                items(blockedLogs.take(25), key = { it.id }) { entry ->
                    Surface(
                        color = UdmSurfaceElevated,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${entry.reason.name} • ${entry.category.name}",
                                    style = MonoLabelStyle,
                                    color = if (entry.duringMediaPlayback) WarningOrange else ElectricBlue
                                )
                                if (entry.duringMediaPlayback) {
                                    Text("During Media", style = MonoLabelStyle, color = WarningOrange)
                                }
                            }
                            Text(
                                text = entry.sanitizedUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
