package com.leninasto.fnfmodinstaler

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ModViewScreen(folderUri: String, rootUri: String, isPolymod: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var modMetadata by remember { mutableStateOf<ModMetadata?>(null) }
    var currentUri by remember { mutableStateOf(folderUri) }
    var showEditDialog by remember { mutableStateOf(false) }
    var toggleProgress by remember { mutableStateOf(ProgressState()) }

    fun refresh(newUri: String = currentUri) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val rootDir = DocumentFile.fromTreeUri(context, Uri.parse(rootUri)) ?: return@withContext null
                val dirs = listOfNotNull(rootDir.findFile("mods"), rootDir.findFile("mods_disabled"), rootDir)
                val dir = dirs.asSequence().flatMap { it.listFiles().asSequence() }
                    .firstOrNull { it.isDirectory && it.uri.toString() == newUri }
                dir?.let { loadModMetadata(context, it, isPolymod, rootDir) }
            }
            modMetadata = result
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            val dir = modMetadata?.dir
            if (dir != null) {
                scope.launch(Dispatchers.IO) {
                    saveModIcon(context, dir, isPolymod, it)
                    withContext(Dispatchers.Main) {
                        refresh()
                    }
                }
            }
        }
    }

    LaunchedEffect(currentUri) { refresh() }

    Scaffold(
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(stringResource(R.string.mod_details)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    IconButton(onClick = { if (!openLinkedFolder(context, currentUri)) showFolderOpenErrorToast(context) }) {
                        Icon(Icons.Default.FolderOpen, contentDescription = stringResource(R.string.open_folder))
                    }
                    IconButton(onClick = { showEditDialog = true }) {
                        Icon(Icons.Default.Edit, contentDescription = null)
                    }
                }
            )
        }
    ) { padding ->
        modMetadata?.let { mod ->
            if (showEditDialog) {
                EditMetadataDialog(mod, isPolymod, onDismiss = { showEditDialog = false }, onSave = { refresh() })
            }

            if (toggleProgress.isRunning) {
                AlertDialog(
                    onDismissRequest = {},
                    title = { Text(if (mod.isEnabled) stringResource(R.string.disabling_mod) else stringResource(R.string.enabling_mod), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                    text = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            CircularProgressIndicator(progress = { toggleProgress.percentage })
                            Spacer(Modifier.height(8.dp))
                            Text("${(toggleProgress.percentage * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                            Text(toggleProgress.currentFile, style = MaterialTheme.typography.labelSmall, maxLines = 1, textAlign = TextAlign.Center)
                            Text(stringResource(R.string.time_remaining, toggleProgress.timeRemaining), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                        }
                    },
                    confirmButton = {}
                )
            }

            Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                  Box(
                    modifier = Modifier.size(128.dp).clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                  ) {
                    if (mod.icon != null) {
                        Image(
                            bitmap = mod.icon.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier
                                .size(104.dp)
                                .clip(RoundedCornerShape(16.dp)),
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        Icon(Icons.Default.Image, null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.outline)
                    }

                    SmallFloatingActionButton(
                        onClick = { safelyLaunchPicker(context) { imagePicker.launch("image/*") } },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .size(36.dp),
                        shape = CircleShape
                    ) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = stringResource(R.string.change_icon), modifier = Modifier.size(20.dp))
                    }
                  }
                  Spacer(Modifier.width(16.dp))
                  Text(mod.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }

                Column(modifier = Modifier.padding(16.dp)) {
                    Surface(
                        tonalElevation = 2.dp,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (mod.isEnabled) stringResource(R.string.mod_enabled) else stringResource(R.string.mod_disabled),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (isPolymod) {
                                        if (mod.isEnabled) stringResource(R.string.mod_visible) else stringResource(R.string.mod_moved_disabled)
                                    } else {
                                        if (mod.isEnabled) stringResource(R.string.mod_list_active) else stringResource(R.string.mod_list_inactive)
                                    },
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Switch(
                                checked = mod.isEnabled,
                                onCheckedChange = {
                                    scope.launch {
                                        val rootDir = DocumentFile.fromTreeUri(context, Uri.parse(rootUri))
                                        if (rootDir != null) {
                                            val success = toggleModStatusWithProgress(context, mod.dir, rootDir, isPolymod) {
                                                toggleProgress = it
                                            }
                                            if (success) {
                                                toggleProgress = ProgressState()
                                                Toast.makeText(context, R.string.mod_status_updated, Toast.LENGTH_SHORT).show()
                                                if (isPolymod) {
                                                    onBack()
                                                } else {
                                                    refresh()
                                                }
                                            } else {
                                                toggleProgress = ProgressState()
                                                Toast.makeText(context, R.string.operation_failed, Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                }
                            )
                        }
                    }

                    if (isPolymod) {
                        InfoRow(Icons.Default.Person, stringResource(R.string.author_label), mod.author)
                        InfoRow(Icons.Default.Numbers, stringResource(R.string.version_label), mod.version)
                        InfoRow(Icons.Default.Code, stringResource(R.string.api_version_label), mod.apiVersion)
                        InfoRow(Icons.Default.Description, stringResource(R.string.license_label), mod.license)
                    } else {
                        InfoRow(Icons.Default.Person, stringResource(R.string.author_label), mod.author)
                        InfoRow(Icons.Default.Numbers, stringResource(R.string.version_label), mod.version)
                        if (mod.formatVersion >= 2) {
                            InfoRow(Icons.Default.Code, "ID", mod.modId)
                            InfoRow(Icons.Default.Description, stringResource(R.string.mod_format_label), mod.formatVersion.toString())
                        }
                        InfoRow(Icons.Default.Link, stringResource(R.string.discord_rpc_label), mod.discordRPC)
                        InfoRow(Icons.Default.Refresh, stringResource(R.string.restart_label), if (mod.restart) stringResource(R.string.yes_label) else stringResource(R.string.no_label))
                        InfoRow(Icons.Default.Public, stringResource(R.string.global_label), if (mod.runsGlobally) stringResource(R.string.yes_label) else stringResource(R.string.no_label))
                    }

                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(R.string.description), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(mod.description, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
fun InfoRow(icon: ImageVector, label: String, value: String) {
    if (value.isNotEmpty()) {
        Row(modifier = Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text("$label: ", fontWeight = FontWeight.Bold)
            Text(value)
        }
    }
}
