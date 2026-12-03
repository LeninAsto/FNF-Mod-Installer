package com.leninasto.fnfmodinstaler

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

class AdsManager(private val activity: MainActivity) {
    private val enabled = BuildConfig.DEBUG || BuildConfig.ADMOB_CONFIGURED
    private val consent = UserMessagingPlatform.getConsentInformation(activity)
    var ready by mutableStateOf(false)
        private set
    var privacyOptionsRequired by mutableStateOf(false)
        private set
    private var initialized = false
    val bannerId = if (BuildConfig.DEBUG) "ca-app-pub-3940256099942544/9214589741" else BuildConfig.ADMOB_BANNER_ID

    init {
        if (enabled) {
            consent.requestConsentInfoUpdate(activity, ConsentRequestParameters.Builder().build(), {
                updatePrivacyOptions()
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
                    updatePrivacyOptions()
                    initializeIfAllowed()
                }
            }, { initializeIfAllowed() })
        }
    }

    private fun updatePrivacyOptions() {
        privacyOptionsRequired = consent.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
    }

    private fun initializeIfAllowed() {
        if (!consent.canRequestAds()) { ready = false; return }
        if (!initialized) {
            initialized = true
            MobileAds.initialize(activity) { activity.runOnUiThread { ready = consent.canRequestAds() } }
        } else ready = true
    }

    fun showPrivacyOptions() {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) {
            updatePrivacyOptions()
            initializeIfAllowed()
        }
    }
}

@Composable
fun DonationBanner(ads: AdsManager) {
    if (!ads.ready) return
    val context = LocalContext.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth.value.toInt()
        if (width > 0) {
            val adView = remember(width, ads.bannerId) {
                AdView(context).apply {
                    adUnitId = ads.bannerId
                    setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, width))
                    loadAd(AdRequest.Builder().build())
                }
            }
            DisposableEffect(adView) { onDispose { adView.destroy() } }
            AndroidView(factory = { adView }, modifier = Modifier.fillMaxWidth())
        }
    }
}
