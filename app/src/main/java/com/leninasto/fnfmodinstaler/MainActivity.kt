package com.leninasto.fnfmodinstaler

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.leninasto.fnfmodinstaler.ui.theme.FNFModInstalerTheme

class MainActivity : ComponentActivity() {

    lateinit var donations: DonationBilling
    lateinit var ads: AdsManager

    private var incomingZipUri by mutableStateOf<Uri?>(null)
    var progressState: ProgressState
        get() = InstallationState.progress
        set(value) { InstallationState.progress = value }
    var installationRevision: Int
        get() = InstallationState.revision
        set(value) { InstallationState.revision = value }
    var installationJob: kotlinx.coroutines.Job?
        get() = InstallationState.job
        set(value) { InstallationState.job = value }
    val modListCache = object : LinkedHashMap<String, Pair<Int, List<ModMetadata>>>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Int, List<ModMetadata>>>?) = size > 3
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        donations = DonationBilling(this)
        ads = AdsManager(this)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            FNFModInstalerTheme {
                AppEntry(
                    incomingZip = incomingZipUri,
                    onDismissZip = { incomingZipUri = null },
                    installState = this
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        donations.refreshPurchases()
    }

    override fun onDestroy() {
        donations.close()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW || intent?.action == Intent.ACTION_SEND) {
            val candidate = if (intent.action == Intent.ACTION_SEND) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            } else {
                intent.data
            }
            incomingZipUri = candidate?.takeIf { it.scheme == "content" }
        }
    }
}
