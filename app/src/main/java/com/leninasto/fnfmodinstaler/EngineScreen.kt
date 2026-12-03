package com.leninasto.fnfmodinstaler

import android.content.Context
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EngineScreen(engine: AppDestinations, folderUri: String?, onBind: () -> Unit, refreshToken: Int = 0, settingsOpen: Boolean = false, onCloseSettings: () -> Unit = {}, isAlt: Boolean? = null, onTogglePath: (Boolean) -> Unit = {}) {
    val context = LocalContext.current
    val cache = (context as? MainActivity)?.modListCache
    val cacheKey = "${engine.name}:$folderUri"
    val cached = remember(cacheKey) { cache?.get(cacheKey)?.takeIf { it.first == refreshToken }?.second }
    var installedMods by remember(cacheKey) { mutableStateOf(cached ?: emptyList()) }
    var isLoading by remember(cacheKey) { mutableStateOf(folderUri != null && cached == null) }
    var isRefreshing by remember { mutableStateOf(false) }
    val engineInstalled = remember(engine) { isEngineInstalled(context, engine) }
    val scope = rememberCoroutineScope()
    var search by remember(engine) { mutableStateOf("") }
    var searchOpen by remember(engine) { mutableStateOf(false) }
    var refreshJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var showCleanup by remember(folderUri) { mutableStateOf(false) }

    fun refreshMods() {
        if (folderUri != null) {
            isRefreshing = true
            refreshJob?.cancel()
            refreshJob = scope.launch {
                try {
                    val result = kotlinx.coroutines.withContext(Dispatchers.IO) {
                        val root = DocumentFile.fromTreeUri(context, folderUri.toUri())
                        if (root != null && root.canRead()) {
                            val isPolymod = engine == AppDestinations.ORIGINAL
                            val modsDir = root.findFile("mods") ?: root

                            val activeMods = modsDir.listFiles().filter { it.isDirectory && it.name != "mods_disabled" && it.name?.startsWith(".fnf-install-") != true }.map { dir ->
                                loadModMetadata(context, dir, isPolymod, root)
                            }

                            val disabledMods = if (isPolymod) {
                                val disabledDir = root.findFile("mods_disabled")
                                disabledDir?.listFiles()?.filter { it.isDirectory }?.map { dir ->
                                    loadModMetadata(context, dir, isPolymod, root)
                                } ?: emptyList()
                            } else {
                                emptyList()
                            }

                            (activeMods + disabledMods).sortedBy { it.title }
                        } else {
                            emptyList()
                        }
                    }
                    installedMods = result
                    cache?.put(cacheKey, refreshToken to result)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                isRefreshing = false
                isLoading = false
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        var initialResume = true
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (initialResume) initialResume = false else refreshMods()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(folderUri, refreshToken) {
        val entry = cache?.get(cacheKey)
        if (entry == null || entry.first != refreshToken) refreshMods()
    }

    if (showCleanup && folderUri != null) {
        FolderCleanupDialog(folderUri, onDismiss = { showCleanup = false }, onChanged = { refreshMods() })
    }

    if (settingsOpen) {
        AlertDialog(
            onDismissRequest = onCloseSettings,
            title = { Text(stringResource(R.string.engine_parameters)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isAlt != null) {
                      Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                       Column(Modifier.padding(12.dp)) {
                        Text(stringResource(R.string.storage_choice_hint), style = MaterialTheme.typography.bodySmall)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = !isAlt, onClick = { onTogglePath(false) })
                            Text(stringResource(R.string.scoped_storage))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = isAlt, onClick = { onTogglePath(true) })
                            Text(stringResource(R.string.external_storage, engine.externalDirName ?: ""))
                        }
                       }
                      }
                    }
                    val linked = folderUri != null && isUriPermissionValid(context, folderUri)
                    EngineSettingCard(Icons.Default.Link, stringResource(if (linked) R.string.linked_correctly else R.string.folder_not_linked),
                        stringResource(if (linked) R.string.change else R.string.link_folder), onBind)
                    if (folderUri != null) {
                        EngineSettingCard(Icons.Default.FolderOpen, stringResource(R.string.open_folder), null) { if (!openLinkedFolder(context, folderUri)) showFolderOpenErrorToast(context) }
                        EngineSettingCard(Icons.Default.CleaningServices, stringResource(R.string.cleanup_folders), null) { onCloseSettings(); showCleanup = true }
                        EngineSettingCard(Icons.Default.Refresh, stringResource(R.string.cleanup_refresh), null) { if (!isRefreshing) { refreshMods(); onCloseSettings() } }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onCloseSettings) { Text(stringResource(R.string.close)) } }
        )
    }

    Box {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            if (folderUri == null || !isUriPermissionValid(context, folderUri)) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("⚠️ " + stringResource(R.string.folder_not_linked), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.link_folder_msg, stringResource(engine.labelRes)))
                            EngineActionsRow(
                                engine = engine,
                                folderUri = folderUri,
                                onBind = onBind,
                                engineInstalled = engineInstalled,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.installed_mods), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (engineInstalled) TextButton(onClick = { if (!openEngineGame(context, engine)) showEngineNotInstalledToast(context) }) { Text(stringResource(R.string.open_game)) }
                    IconButton(onClick = { searchOpen = !searchOpen; if (!searchOpen) search = "" }) {
                        Icon(if (searchOpen) Icons.Default.Close else Icons.Default.Search, contentDescription = stringResource(R.string.search_mods))
                    }
                }
                if (searchOpen) OutlinedTextField(value = search, onValueChange = { search = it }, singleLine = true,
                    label = { Text(stringResource(R.string.search_mods)) }, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))

                if (isLoading) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else if (installedMods.isEmpty()) {
                    Text(stringResource(R.string.no_mods_found), modifier = Modifier.padding(top = 8.dp))
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                        items(installedMods.filter { it.title.contains(search, true) || it.author.contains(search, true) }, key = { it.dir.uri.toString() }) { mod ->
                            ModCard(mod, isPolymod = engine == AppDestinations.ORIGINAL, rootEngineUri = folderUri, onRefresh = { refreshMods() })
                        }
                        item { Spacer(Modifier.height(112.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun EngineSettingCard(icon: ImageVector, title: String, subtitle: String?, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Column { Text(title, style = MaterialTheme.typography.titleSmall); if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun EngineActionsRow(
    engine: AppDestinations,
    folderUri: String?,
    onBind: () -> Unit,
    engineInstalled: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
    ) {
        if (engineInstalled) {
            Button(
                onClick = {
                    if (!openEngineGame(context, engine)) {
                        showEngineNotInstalledToast(context)
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.SportsEsports, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.open_game))
            }
        }

        OutlinedButton(
            onClick = {
                if (!openLinkedFolder(context, folderUri)) {
                    onBind()
                    if (folderUri != null) showFolderOpenErrorToast(context)
                }
            },
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Default.FolderOpen, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(if (folderUri == null) R.string.link_folder else R.string.open_folder))
        }
    }
}

@Composable
fun DualStorageEngineScreen(
    engine: AppDestinations,
    folderUris: Map<String, String?>,
    onBindPrimary: () -> Unit,
    onBindAlt: () -> Unit,
    onTogglePath: (Boolean) -> Unit,
    refreshToken: Int = 0,
    settingsOpen: Boolean = false,
    onCloseSettings: () -> Unit = {}
) {
    val activeIsAltKey = "${engine.name}_ACTIVE_IS_ALT"
    val altUriKey = "${engine.name}_ALT"

    val isAlt = folderUris[activeIsAltKey] == "true"
    val activeUri = if (isAlt) folderUris[altUriKey] else folderUris[engine.name]
    EngineScreen(engine = engine, folderUri = activeUri,
        onBind = { if (isAlt) onBindAlt() else onBindPrimary() }, refreshToken = refreshToken,
        settingsOpen = settingsOpen, onCloseSettings = onCloseSettings, isAlt = isAlt, onTogglePath = onTogglePath)
}
