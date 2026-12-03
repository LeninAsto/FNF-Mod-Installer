package com.leninasto.fnfmodinstaler

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@Composable
private fun SettingsSection(title: String, initiallyExpanded: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
        }
        AnimatedVisibility(expanded) { Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), content = content) }
    }
}

@Composable
fun OptionsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("fnf_prefs", Context.MODE_PRIVATE) }
    val destinations = remember { AppDestinations.entries.filter { !it.isStatic } }
    var showChanges by remember { mutableStateOf(false) }
    if (showChanges) ChangelogDialog { showChanges = false }
    LazyColumn(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
        item {
            SettingsSection(stringResource(R.string.update_settings)) {
                UpdateCard()
                var auto by remember { mutableStateOf(prefs.getBoolean("auto_updates", true)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.auto_updates_label), Modifier.weight(1f))
                    Switch(checked = auto, onCheckedChange = { auto = it; prefs.edit().putBoolean("auto_updates", it).apply() })
                }
                TextButton(onClick = { showChanges = true }) { Text(stringResource(R.string.changelog_label)) }
            }
        }
        item {
            SettingsSection(stringResource(R.string.manage_engines), initiallyExpanded = true) {
                destinations.forEach { dest ->
                    val installed = remember(dest) { isEngineInstalled(context, dest) }
                    var enabled by remember { mutableStateOf(defaultEngineEnabled(context, prefs, dest)) }
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(dest.labelRes))
                            if (installed) Text(stringResource(R.string.engine_detected), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                        }
                        Switch(checked = enabled, onCheckedChange = { enabled = it; prefs.edit().putBoolean("engine_enabled_${dest.name}", it).apply() })
                    }
                    var linked by remember { mutableStateOf(prefs.getString("folder_uri_${dest.name}", null) != null || prefs.getString("folder_uri_${dest.name}_ALT", null) != null) }
                    if (linked) TextButton(onClick = { unlinkEngineFolder(context, dest.name); unlinkEngineFolder(context, "${dest.name}_ALT"); linked = false }) { Text(stringResource(R.string.unlink_folder)) }
                }
            }
        }
        item {
            SettingsSection(stringResource(R.string.installation_guide_title)) {
                TextButton(onClick = { prefs.edit().putBoolean("onboarding_complete", false).apply(); (context as? android.app.Activity)?.finish() }) { Text(stringResource(R.string.setup_again)) }
            }
        }
    }
}
