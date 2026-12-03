package com.leninasto.fnfmodinstaler

import android.net.Uri
import android.widget.Toast
import android.Manifest
import android.os.Build
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Checkbox
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException

@Composable
fun ModInstallationDialog(
    sourceUri: Uri,
    isFolder: Boolean,
    targetEngineName: String,
    targetFolderUri: String?,
    targetEngine: AppDestinations,
    onSetupFolder: () -> Unit,
    onDismiss: () -> Unit,
    installState: MainActivity
) {
    val context = LocalContext.current
    var complete by remember(sourceUri, targetEngine) { mutableStateOf(false) }
    var inspecting by remember(sourceUri, targetEngine) { mutableStateOf(true) }
    var compatibility by remember(sourceUri, targetEngine) { mutableStateOf(ModCompatibility.UNKNOWN) }
    var inspectError by remember(sourceUri, targetEngine) { mutableStateOf(false) }
    var acceptedUnknown by remember(sourceUri, targetEngine) { mutableStateOf(false) }
    var installationError by remember { mutableStateOf<Int?>(null) }
    var startedHere by remember { mutableStateOf(false) }
    var pendingStart by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pendingStart?.invoke()
        pendingStart = null
    }
    LaunchedEffect(InstallationState.result, startedHere) {
        val result = InstallationState.result
        if (startedHere && result != null) {
            startedHere = false
            if (result == R.string.install_notification_success) complete = true
            else if (result != R.string.install_notification_cancelled) installationError = result
        }
    }
    LaunchedEffect(sourceUri, targetEngine) {
        if (targetEngine != AppDestinations.ORIGINAL) {
            compatibility = ModCompatibility.MATCH
            inspecting = false
            return@LaunchedEffect
        }
        inspecting = true
        inspectError = false
        try { compatibility = inspectModCompatibility(context, sourceUri, isFolder, targetEngine)
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (_: Exception) { inspectError = true
        } finally { inspecting = false }
    }

    AlertDialog(
        onDismissRequest = { if (!installState.progressState.isRunning) onDismiss() },
        title = { Text(if (complete) stringResource(R.string.install_ready) else stringResource(R.string.install_mod_title), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (complete) {
                    Icon(Icons.Default.CheckCircle, null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.mod_ready_msg, targetEngineName), textAlign = TextAlign.Center)
                } else if (installState.progressState.isRunning) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        CircularProgressIndicator(progress = { installState.progressState.percentage })
                        Spacer(Modifier.height(8.dp))
                        Text("${(installState.progressState.percentage * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        Text(installState.progressState.currentFile, style = MaterialTheme.typography.labelSmall, maxLines = 1, textAlign = TextAlign.Center)
                        Text(stringResource(R.string.time_remaining, installState.progressState.timeRemaining), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                        Text(installState.progressState.processedUnits, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                    }
                } else {
                    Text(stringResource(R.string.engine_label, targetEngineName), textAlign = TextAlign.Center)
                    Text(stringResource(R.string.install_copy_hint), style = MaterialTheme.typography.bodySmall)
                    if (inspecting) {
                        CircularProgressIndicator()
                        Text(stringResource(R.string.inspecting_mod))
                    } else if (inspectError) Text(stringResource(R.string.mod_inspection_error), color = MaterialTheme.colorScheme.error)
                    else if (targetEngine == AppDestinations.ORIGINAL) {
                        Text(stringResource(compatibilityMessage(compatibility)), color = if (compatibility == ModCompatibility.MATCH) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                        if (compatibility == ModCompatibility.UNKNOWN) Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = acceptedUnknown, onCheckedChange = { acceptedUnknown = it })
                            Text(stringResource(R.string.accept_unknown_compatibility), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    installationError?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                    if (targetFolderUri == null || !isUriPermissionValid(context, targetFolderUri)) {
                        Text(stringResource(R.string.error_folder_not_linked), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                        Button(onClick = onSetupFolder, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.link_now)) }
                    } else {
                        Button(enabled = !inspecting && !inspectError && (compatibility == ModCompatibility.MATCH || (compatibility == ModCompatibility.UNKNOWN && acceptedUnknown)), onClick = {
                            installationError = null
                            val start = {
                                startedHere = true
                                if (!InstallationService.start(context, sourceUri, targetFolderUri.toUri(), isFolder)) installationError = R.string.install_error_detail
                            }
                            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                                pendingStart = start
                                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else start()
                        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.confirm)) }
                    }
                }
            }
        },
        confirmButton = {
            if (complete) Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.finish)) }
            else if (!installState.progressState.isRunning) TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            else TextButton(onClick = { installState.installationJob?.cancel() }) { Text(stringResource(R.string.cancel)) }
        },
        dismissButton = {
            if (installState.progressState.isRunning) TextButton(onClick = onDismiss) { Text(stringResource(R.string.continue_in_app)) }
        }
    )
}
