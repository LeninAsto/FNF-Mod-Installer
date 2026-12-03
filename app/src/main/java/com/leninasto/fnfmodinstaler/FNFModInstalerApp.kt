package com.leninasto.fnfmodinstaler

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FilePresent
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.filled.Build
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FNFModInstalerApp(incomingZip: Uri?, onDismissZip: () -> Unit, installState: MainActivity) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("fnf_prefs", Context.MODE_PRIVATE) }
    val folderUris = remember { mutableStateMapOf<String, String?>() }
    var pendingFolderKey by rememberSaveable { mutableStateOf<String?>(null) }

    var manualInstallationUri by remember { mutableStateOf<Uri?>(null) }
    var isManualFolder by remember { mutableStateOf(false) }

    var enabledDestinations by remember {
        mutableStateOf(
            AppDestinations.entries.filter {
                defaultEngineEnabled(context, prefs, it)
            }
        )
    }

    var currentDestination by remember {
        mutableStateOf(if (enabledDestinations.contains(AppDestinations.ORIGINAL)) AppDestinations.ORIGINAL else enabledDestinations.firstOrNull() ?: AppDestinations.INFO)
    }
    var compactNavigation by remember { mutableStateOf(false) }
    val navigationScroll = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y < -2f) compactNavigation = true
                else if (consumed.y > 2f) compactNavigation = false
                return Offset.Zero
            }
        }
    }
    var lastEngine by remember { mutableStateOf(currentDestination.takeUnless { it.isStatic } ?: AppDestinations.ORIGINAL) }
    var showGuide by remember { mutableStateOf(false) }
    var showEngineSettings by remember(currentDestination) { mutableStateOf(false) }
    if (showGuide) {
        AlertDialog(
            onDismissRequest = { showGuide = false },
            title = { Text(stringResource(R.string.installation_guide_title)) },
            text = {
                Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.guide_quick_steps))
                    Text(stringResource(R.string.folder_location_hint))
                    if (currentDestination == AppDestinations.PLUS_ENGINE || currentDestination == AppDestinations.PSLICE_ENGINE) {
                        Text(stringResource(R.string.storage_choice_hint))
                        Text(stringResource(R.string.external_storage, currentDestination.externalDirName ?: ""))
                        val packageName = findInstalledEnginePackage(context, currentDestination) ?: currentDestination.packageCandidates.first()
                        Text("/Android/data/$packageName/files/mods\n/${currentDestination.externalDirName}/mods", style = MaterialTheme.typography.labelMedium)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showGuide = false }) { Text(stringResource(R.string.close)) } }
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                syncInstalledEngines(context, prefs)
                val updated = AppDestinations.entries.filter {
                    defaultEngineEnabled(context, prefs, it)
                }
                enabledDestinations = updated
                AppDestinations.entries.forEach { dest ->
                    folderUris[dest.name] = prefs.getString("folder_uri_${dest.name}", null)
                    folderUris["${dest.name}_ALT"] = prefs.getString("folder_uri_${dest.name}_ALT", null)
                }
                if (!updated.contains(currentDestination)) {
                    currentDestination = updated.firstOrNull() ?: AppDestinations.INFO
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        syncInstalledEngines(context, prefs)
        AppDestinations.entries.forEach { dest ->
            folderUris[dest.name] = prefs.getString("folder_uri_${dest.name}", null)
            if (dest == AppDestinations.PSLICE_ENGINE || dest == AppDestinations.PLUS_ENGINE) {
                folderUris["${dest.name}_ALT"] = prefs.getString("folder_uri_${dest.name}_ALT", null)
                folderUris["${dest.name}_ACTIVE_IS_ALT"] = prefs.getString("${dest.name}_ACTIVE_IS_ALT", "false")
            }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val key = pendingFolderKey
        pendingFolderKey = null
        if (uri != null && key != null) {
            if (bindEngineFolder(context, key, uri)) folderUris[key] = uri.toString()
            else android.widget.Toast.makeText(context, R.string.folder_permission_error, android.widget.Toast.LENGTH_LONG).show()
        }
    }
    fun pickFolder(key: String) {
        pendingFolderKey = key
        safelyLaunchPicker(context) { folderPicker.launch(null) }
    }

    @Composable
    fun getIconTint(dest: AppDestinations): Color {
        return if (dest == AppDestinations.ORIGINAL) LocalContentColor.current else Color.Unspecified
    }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val activeUri = incomingZip ?: manualInstallationUri
    val activeIsFolder = if (incomingZip != null) false else isManualFolder
    val onDismissActive = {
        if (incomingZip != null) onDismissZip()
        manualInstallationUri = null
    }
    val installationResult = InstallationState.result
    if (activeUri == null && installationResult != null && installationResult != R.string.install_notification_cancelled) {
        AlertDialog(onDismissRequest = { InstallationState.result = null },
            title = { Text(stringResource(if (installationResult == R.string.install_notification_success) R.string.install_ready else R.string.install_error)) },
            text = { Text(stringResource(installationResult)) },
            confirmButton = { TextButton(onClick = { InstallationState.result = null }) { Text(stringResource(R.string.close)) } })
    }

    activeUri?.let { uri ->
        if (currentDestination.isStatic) {
            AlertDialog(onDismissRequest = onDismissActive,
                title = { Text(stringResource(R.string.choose_install_engine)) },
                text = { Column { enabledDestinations.filterNot { it.isStatic }.forEach { dest ->
                    TextButton(onClick = { currentDestination = dest }) { Text(stringResource(dest.labelRes)) }
                } } },
                confirmButton = { TextButton(onClick = onDismissActive) { Text(stringResource(R.string.cancel)) } })
        } else ModInstallationDialog(
            sourceUri = uri,
            isFolder = activeIsFolder,
            targetEngineName = stringResource(currentDestination.labelRes),
            targetFolderUri = folderUris[activeEngineFolderKey(currentDestination, folderUris)],
            targetEngine = currentDestination,
            onSetupFolder = { pickFolder(activeEngineFolderKey(currentDestination, folderUris)) },
            onDismiss = onDismissActive,
            installState = installState
        )
    }

    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val accent = when (currentDestination) {
        AppDestinations.ORIGINAL -> if (dark) Color(0xFFFFB0C5) else Color(0xFFAD245B)
        AppDestinations.PLUS_ENGINE -> if (dark) Color(0xFFB7C5FF) else Color(0xFF455CB5)
        AppDestinations.PSYCH_ENGINE -> if (dark) Color(0xFFD7B8FF) else Color(0xFF7750AA)
        AppDestinations.NOVAFLARE_ENGINE -> if (dark) Color(0xFFFFBA9C) else Color(0xFFAF4D27)
        AppDestinations.PSLICE_ENGINE -> if (dark) Color(0xFF9DDBCD) else Color(0xFF276C60)
        AppDestinations.EXPLORE -> if (dark) Color(0xFFB5CEFF) else Color(0xFF375DA9)
        AppDestinations.INFO -> MaterialTheme.colorScheme.primary
    }
    val scheme = MaterialTheme.colorScheme.copy(primary = accent)
    val navigationScale by animateFloatAsState(if (compactNavigation) 0.86f else 1f, label = "navigationScale")
    MaterialTheme(colorScheme = scheme) {
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.nestedScroll(navigationScroll).nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(stringResource(currentDestination.labelRes), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                            if (installState.progressState.isRunning) {
                                LinearProgressIndicator(progress = { installState.progressState.percentage }, modifier = Modifier.fillMaxWidth())
                                TextButton(onClick = { installState.installationJob?.cancel() }) { Text(stringResource(R.string.cancel)) }
                            }
                        }
                    },
                    actions = {
                        if (!currentDestination.isStatic) IconButton(onClick = { showEngineSettings = true }) {
                            Icon(Icons.Default.Build, contentDescription = stringResource(R.string.engine_parameters))
                        }
                        IconButton(onClick = { showGuide = true }) {
                            Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = stringResource(R.string.installation_guide_title))
                        }
                        IconButton(enabled = !installState.progressState.isRunning, onClick = { context.startActivity(Intent(context, OptionsActivity::class.java)) }) {
                            Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings))
                        }
                    },
                    scrollBehavior = scrollBehavior
                )
            },
            floatingActionButton = {
                if (!currentDestination.isStatic && !installState.progressState.isRunning) {
                    var fabExpanded by remember { mutableStateOf(false) }
                    val manualZipPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                        uri?.let { manualInstallationUri = it; isManualFolder = false }
                    }
                    val manualFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                        uri?.let { manualInstallationUri = it; isManualFolder = true }
                    }

                    FloatingActionButtonMenu(
                        expanded = fabExpanded,
                        button = {
                            ToggleFloatingActionButton(
                                checked = fabExpanded,
                                onCheckedChange = { fabExpanded = it }
                            ) {
                                Icon(Icons.Default.Add, stringResource(R.string.add_mod))
                            }
                        }
                    ) {
                        FloatingActionButtonMenuItem(
                            onClick = {
                                safelyLaunchPicker(context) { manualFolderPicker.launch(null) }
                                fabExpanded = false
                            },
                            icon = { Icon(Icons.Default.Folder, null) },
                            text = { Text(stringResource(R.string.select_folder)) }
                        )
                        FloatingActionButtonMenuItem(
                            onClick = {
                                safelyLaunchPicker(context) { manualZipPicker.launch("application/zip") }
                                fabExpanded = false
                            },
                            icon = { Icon(Icons.Default.FilePresent, null) },
                            text = { Text(stringResource(R.string.select_zip)) }
                        )
                    }
                }
            }
        ) { padding ->
            androidx.compose.foundation.layout.Box(modifier = Modifier.padding(padding).fillMaxSize()) {
                run {
                    when (currentDestination) {
                        AppDestinations.INFO -> InfoScreen()
                        AppDestinations.EXPLORE -> ExploreScreen(lastEngine)
                        AppDestinations.PSLICE_ENGINE, AppDestinations.PLUS_ENGINE -> DualStorageEngineScreen(
                            engine = currentDestination,
                            folderUris = folderUris,
                            refreshToken = installState.installationRevision,
                            settingsOpen = showEngineSettings, onCloseSettings = { showEngineSettings = false },
                            onBindPrimary = {
                                folderUris["${currentDestination.name}_PICKING_ALT"] = "false"
                                pickFolder(currentDestination.name)
                            },
                            onBindAlt = {
                                folderUris["${currentDestination.name}_PICKING_ALT"] = "true"
                                pickFolder("${currentDestination.name}_ALT")
                            },
                            onTogglePath = { isAlt ->
                                val strValue = isAlt.toString()
                                prefs.edit { putString("${currentDestination.name}_ACTIVE_IS_ALT", strValue) }
                                folderUris["${currentDestination.name}_ACTIVE_IS_ALT"] = strValue
                            }
                        )
                        else -> EngineScreen(
                            engine = currentDestination,
                            folderUri = folderUris[currentDestination.name],
                            refreshToken = installState.installationRevision,
                            settingsOpen = showEngineSettings, onCloseSettings = { showEngineSettings = false },
                            onBind = { pickFolder(currentDestination.name) }
                        )
                    }
                }
            }
        }
        androidx.compose.foundation.layout.Box(Modifier.align(Alignment.BottomCenter)) {
      androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.graphicsLayer { scaleX = navigationScale; scaleY = navigationScale; transformOrigin = TransformOrigin(0.5f, 1f) },
            shape = RoundedCornerShape(50), tonalElevation = 5.dp, shadowElevation = 5.dp
        ) {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            val tabs = enabledDestinations.filter { it != AppDestinations.EXPLORE }.toMutableList().apply {
                if (AppDestinations.EXPLORE in enabledDestinations) add(size / 2, AppDestinations.EXPLORE)
            }
            tabs.forEach { dest ->
                IconButton(
                    modifier = Modifier.size(56.dp).semantics { selected = dest == currentDestination },
                    colors = IconButtonDefaults.iconButtonColors(containerColor = if (dest == currentDestination) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent),
                    onClick = { compactNavigation = false; if (!dest.isStatic) lastEngine = dest; currentDestination = dest }
                ) {
                        if (dest.iconRes != null) {
                            Icon(painter = painterResource(id = dest.iconRes), contentDescription = stringResource(dest.labelRes), modifier = Modifier.size(24.dp), tint = getIconTint(dest))
                        } else if (dest.materialIcon != null) {
                            Icon(imageVector = dest.materialIcon, contentDescription = stringResource(dest.labelRes), modifier = Modifier.size(24.dp))
                        }
                }
            } }
        }
      }
        }
    }
    }
}
