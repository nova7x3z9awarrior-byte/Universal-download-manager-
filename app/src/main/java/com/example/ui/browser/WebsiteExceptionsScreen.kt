package com.example.ui.browser

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.entity.WebsiteExceptionEntity
import com.example.ui.settings.SettingsToggleRow
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.CharcoalElevated
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun WebsiteExceptionsScreen(
    browserViewModel: BrowserViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val exceptions by browserViewModel.websiteExceptions.collectAsStateWithLifecycle()
    val settings by browserViewModel.settings.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = TextPrimary)
                }
                Text("Website Exceptions", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            }
            IconButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Outlined.Add, "Add website exception", tint = AmberPrimary)
            }
        }
        HorizontalDivider(color = SubtleDivider)

        if (exceptions.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("No custom website rules", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(
                        text = "Tap + to configure per-domain ad blocking or JavaScript rules.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(exceptions, key = { it.domain }) { ex ->
                    Surface(
                        color = GraphiteSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, HairlineBorder)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(ex.domain, style = MaterialTheme.typography.titleMedium, color = AmberPrimary)
                                IconButton(onClick = { browserViewModel.removeWebsiteException(ex.domain) }) {
                                    Icon(Icons.Outlined.DeleteOutline, "Restore defaults", tint = ErrorRed)
                                }
                            }
                            Text(
                                text = "Core security protections (HTTPS/Safe Browsing/Scheme checks) remain enforced.",
                                style = MonoLabelStyle,
                                color = TextSecondary
                            )
                            HorizontalDivider(color = SubtleDivider)
                            SettingsToggleRow(
                                title = "Disable Ad Blocking",
                                checked = ex.disableAdBlocking,
                                onCheckedChange = { v ->
                                    browserViewModel.saveWebsiteException(ex.copy(disableAdBlocking = v, updatedAt = System.currentTimeMillis()))
                                }
                            )
                            SettingsToggleRow(
                                title = "Allow Ads",
                                checked = ex.allowAds,
                                onCheckedChange = { v ->
                                    browserViewModel.saveWebsiteException(ex.copy(allowAds = v, updatedAt = System.currentTimeMillis()))
                                }
                            )
                            SettingsToggleRow(
                                title = "Allow JavaScript",
                                checked = ex.javascriptOverride ?: settings.javascriptEnabled,
                                onCheckedChange = { v ->
                                    browserViewModel.saveWebsiteException(ex.copy(javascriptOverride = v, updatedAt = System.currentTimeMillis()))
                                }
                            )
                            SettingsToggleRow(
                                title = "Allow Third-Party Scripts",
                                checked = ex.allowThirdPartyScripts ?: !settings.blockThirdPartyScripts,
                                onCheckedChange = { v ->
                                    browserViewModel.saveWebsiteException(ex.copy(allowThirdPartyScripts = v, updatedAt = System.currentTimeMillis()))
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var domainInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = CharcoalElevated,
            title = { Text("Add Domain Exception", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = domainInput,
                    onValueChange = { domainInput = it },
                    singleLine = true,
                    label = { Text("Domain (e.g. example.com)") }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = domainInput.trim().lowercase()
                            .removePrefix("https://")
                            .removePrefix("http://")
                            .removePrefix("www.")
                            .substringBefore('/')
                        if (clean.contains('.')) {
                            browserViewModel.saveWebsiteException(WebsiteExceptionEntity(domain = clean))
                            showAddDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = AmoledBlack)
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel", color = TextSecondary) }
            }
        )
    }
}
