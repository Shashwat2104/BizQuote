package com.example.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AgeRestrictedTreatment
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

/**
 * AdMob for free-plan users only. Premium, credits-only and unknown/loading
 * entitlement states never request or show ads.
 *
 * Frequency policy (Google policy): no interstitial on app load/exit, at most one
 * interstitial after every two user actions, logical breaks only, never
 * back-to-back. On top of that: no full-screen ad in the first 60 seconds and
 * at least 90 seconds between full-screen ads (interstitial + app open).
 *
 * Crash-safety contract: AdMob/UMP/WebView initialization failures must never
 * crash BizQuote or block navigation/exports.
 */
object AdsManager {
  private const val TAG = "AdsManager"
  private const val FULL_SCREEN_COOLDOWN_MS = 90_000L
  private const val FIRST_FULL_SCREEN_DELAY_MS = 60_000L
  private const val APP_OPEN_MIN_BACKGROUND_MS = 30_000L
  private const val APP_OPEN_EXPIRY_MS = 4L * 60 * 60 * 1000

  private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

  val bannerAdUnitId: String get() = AdsConfig.bannerAdUnitId
  private val interstitialAdUnitId: String get() = AdsConfig.interstitialAdUnitId
  private val appOpenAdUnitId: String get() = AdsConfig.appOpenAdUnitId
  private val rewardedAdUnitId: String get() = AdsConfig.rewardedAdUnitId

  var eligible by mutableStateOf(false)
    private set
  var canRequestAds by mutableStateOf(false)
    private set
  var privacyOptionsRequired by mutableStateOf(false)
    private set

  private var appStartMillis = 0L
  private var consentStarted = false
  private var initialized = false
  private var initializing = false
  private var consentInformation: ConsentInformation? = null

  private var actionsSinceFullScreen = 0
  private var lastFullScreenMillis = 0L
  private var showingFullScreen = false
  private var backgroundedAtMillis = 0L
  private var suppressNextForeground = false

  private var interstitialAd: InterstitialAd? = null
  private var interstitialLoading = false
  private var appOpenAd: AppOpenAd? = null
  private var appOpenLoadedAtMillis = 0L
  private var appOpenLoading = false
  private var rewardedAd: RewardedAd? = null
  private var rewardedLoading = false

  private fun runOnMain(block: () -> Unit) {
    if (Looper.myLooper() == Looper.getMainLooper()) {
      runSafely("main_callback", block)
    } else {
      runCatching {
        mainHandler.post { runSafely("main_callback", block) }
      }.onFailure { err ->
        Log.w(TAG, "Failed to post callback to main thread: ${err.message}")
      }
    }
  }

  private inline fun runSafely(label: String, block: () -> Unit) {
    try {
      block()
    } catch (t: Throwable) {
      Log.w(TAG, "Suppressed ads error during $label: ${t.javaClass.simpleName}: ${t.message}")
    }
  }

  private fun isActivityUsable(activity: Activity?): Boolean {
    return activity != null && !activity.isFinishing && !activity.isDestroyed
  }

  fun onAppStart() {
    if (appStartMillis == 0L) appStartMillis = System.currentTimeMillis()
  }

  /** Called when the entitlement is known. [isFreePlan] false covers paid and unknown. */
  fun setEligible(activity: Activity?, isFreePlan: Boolean) {
    eligible = isFreePlan
    if (!isFreePlan) {
      interstitialAd = null
      appOpenAd = null
      rewardedAd = null
      return
    }
    if (isActivityUsable(activity)) {
      startConsentAndInit(activity!!)
    }
  }

  private fun startConsentAndInit(activity: Activity) {
    val appContext = activity.applicationContext ?: activity
    if (consentStarted) {
      if (canRequestAds) initAds(appContext)
      return
    }
    consentStarted = true
    runSafely("consent_setup") {
      val params = ConsentRequestParameters.Builder().build()
      val info = UserMessagingPlatform.getConsentInformation(activity)
      consentInformation = info
      info.requestConsentInfoUpdate(
        activity,
        params,
        {
          runOnMain {
            privacyOptionsRequired =
              info.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
            if (!isActivityUsable(activity)) {
              canRequestAds = runCatching { info.canRequestAds() }.getOrDefault(false)
              if (canRequestAds && eligible) initAds(appContext)
              return@runOnMain
            }
            runSafely("load_consent_form") {
              UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                runOnMain {
                  if (formError != null) Log.w(TAG, "Consent form error: ${formError.message}")
                  canRequestAds = runCatching { info.canRequestAds() }.getOrDefault(false)
                  privacyOptionsRequired =
                    info.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                  if (canRequestAds && eligible) initAds(appContext)
                }
              }
            }
          }
        },
        { requestError ->
          runOnMain {
            Log.w(TAG, "Consent info update failed: ${requestError.message}")
            canRequestAds = runCatching { info.canRequestAds() }.getOrDefault(false)
            if (canRequestAds && eligible) initAds(appContext)
          }
        },
      )
      // A previous session may already have consent; do not wait for the update.
      canRequestAds = runCatching { info.canRequestAds() }.getOrDefault(false)
      if (canRequestAds) initAds(appContext)
    }
  }

  private fun initAds(appContext: Context) {
    val safeAppContext = appContext.applicationContext ?: appContext
    if (initialized) {
      preloadAll(safeAppContext)
      return
    }
    if (initializing) return
    initializing = true
    runSafely("mobile_ads_init") {
      // Target audience includes 16-17: teen treatment + T-rated ads at most.
      // The app is not child-directed.
      runSafely("set_request_configuration") {
        MobileAds.setRequestConfiguration(
          RequestConfiguration.Builder()
            .setAgeRestrictedTreatment(AgeRestrictedTreatment.TEEN)
            .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_T)
            .build(),
        )
      }
      MobileAds.initialize(safeAppContext) {
        runOnMain {
          initializing = false
          initialized = true
          if (eligible) preloadAll(safeAppContext)
        }
      }
    }
    if (!initialized && !initializing) {
      canRequestAds = false
    }
  }

  fun showPrivacyOptions(activity: Activity) {
    if (!isActivityUsable(activity)) return
    runSafely("privacy_options") {
      UserMessagingPlatform.showPrivacyOptionsForm(activity) { formError ->
        runOnMain {
          if (formError != null) Log.w(TAG, "Privacy options form error: ${formError.message}")
          consentInformation?.let { info ->
            canRequestAds = runCatching { info.canRequestAds() }.getOrDefault(false)
            privacyOptionsRequired =
              info.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
          }
        }
      }
    }
  }

  fun recordUserAction() {
    if (eligible) actionsSinceFullScreen++
  }

  private fun canShowFullScreen(requireActions: Boolean): Boolean {
    if (!eligible || !initialized || !canRequestAds || showingFullScreen) return false
    val now = System.currentTimeMillis()
    if (appStartMillis != 0L && now - appStartMillis < FIRST_FULL_SCREEN_DELAY_MS) return false
    if (lastFullScreenMillis != 0L && now - lastFullScreenMillis < FULL_SCREEN_COOLDOWN_MS) return false
    if (requireActions && actionsSinceFullScreen < 2) return false
    return true
  }

  private fun markFullScreenShown() {
    showingFullScreen = true
    lastFullScreenMillis = System.currentTimeMillis()
    actionsSinceFullScreen = 0
  }

  private fun preloadAll(context: Context) {
    val appContext = context.applicationContext ?: context
    loadInterstitial(appContext)
    loadAppOpen(appContext)
    loadRewarded(appContext)
  }

  private fun loadInterstitial(context: Context) {
    if (!eligible || !initialized || interstitialAd != null || interstitialLoading) return
    val appContext = context.applicationContext ?: context
    interstitialLoading = true
    try {
      InterstitialAd.load(
        appContext,
        interstitialAdUnitId,
        AdRequest.Builder().build(),
        object : InterstitialAdLoadCallback() {
          override fun onAdLoaded(ad: InterstitialAd) {
            runOnMain {
              interstitialLoading = false
              if (eligible) interstitialAd = ad
            }
          }

          override fun onAdFailedToLoad(error: LoadAdError) {
            runOnMain {
              interstitialLoading = false
              Log.w(TAG, "Interstitial failed to load: ${error.message}")
            }
          }
        },
      )
    } catch (t: Throwable) {
      interstitialLoading = false
      Log.w(TAG, "Interstitial load threw: ${t.javaClass.simpleName}: ${t.message}")
    }
  }

  /**
   * Shows an interstitial at a logical break if every cap allows it, then runs
   * [onDone]. When no ad is shown, [onDone] runs immediately so navigation is
   * never blocked waiting for an ad.
   */
  fun maybeShowInterstitial(activity: Activity, onDone: () -> Unit) {
    val ad = interstitialAd
    if (ad == null || !isActivityUsable(activity) || !canShowFullScreen(requireActions = true)) {
      if (eligible && initialized) loadInterstitial(activity.applicationContext ?: activity)
      onDone()
      return
    }
    val appContext = activity.applicationContext ?: activity
    interstitialAd = null
    markFullScreenShown()
    var finished = false
    fun finish() {
      if (finished) return
      finished = true
      showingFullScreen = false
      loadInterstitial(appContext)
      onDone()
    }
    try {
      ad.fullScreenContentCallback = object : FullScreenContentCallback() {
        override fun onAdDismissedFullScreenContent() = runOnMain { finish() }
        override fun onAdFailedToShowFullScreenContent(error: AdError) = runOnMain {
          Log.w(TAG, "Interstitial failed to show: ${error.message}")
          finish()
        }
      }
      ad.show(activity)
    } catch (t: Throwable) {
      Log.w(TAG, "Interstitial show threw: ${t.javaClass.simpleName}: ${t.message}")
      finish()
    }
  }

  private fun loadAppOpen(context: Context) {
    if (!eligible || !initialized || appOpenLoading) return
    if (appOpenAd != null && System.currentTimeMillis() - appOpenLoadedAtMillis < APP_OPEN_EXPIRY_MS) return
    val appContext = context.applicationContext ?: context
    appOpenAd = null
    appOpenLoading = true
    try {
      AppOpenAd.load(
        appContext,
        appOpenAdUnitId,
        AdRequest.Builder().build(),
        object : AppOpenAd.AppOpenAdLoadCallback() {
          override fun onAdLoaded(ad: AppOpenAd) {
            runOnMain {
              appOpenLoading = false
              if (eligible) {
                appOpenAd = ad
                appOpenLoadedAtMillis = System.currentTimeMillis()
              }
            }
          }

          override fun onAdFailedToLoad(error: LoadAdError) {
            runOnMain {
              appOpenLoading = false
              Log.w(TAG, "App open failed to load: ${error.message}")
            }
          }
        },
      )
    } catch (t: Throwable) {
      appOpenLoading = false
      Log.w(TAG, "App open load threw: ${t.javaClass.simpleName}: ${t.message}")
    }
  }

  /** Call before launching WhatsApp/PDF viewer/checkout so returning shows no app-open ad. */
  fun noteExternalIntent() {
    suppressNextForeground = true
  }

  fun onAppBackground() {
    // A full-screen ad backgrounds the activity; that is not the user leaving.
    if (!showingFullScreen) backgroundedAtMillis = System.currentTimeMillis()
  }

  fun onAppForeground(activity: Activity) {
    val backgroundedAt = backgroundedAtMillis
    backgroundedAtMillis = 0L
    if (suppressNextForeground) {
      suppressNextForeground = false
      return
    }
    if (backgroundedAt == 0L) return // Cold start: never an app-open ad before login/workspace.
    if (System.currentTimeMillis() - backgroundedAt < APP_OPEN_MIN_BACKGROUND_MS) return
    if (!isActivityUsable(activity)) return
    val appContext = activity.applicationContext ?: activity
    val ad = appOpenAd
    val expired = System.currentTimeMillis() - appOpenLoadedAtMillis >= APP_OPEN_EXPIRY_MS
    if (ad == null || expired || !canShowFullScreen(requireActions = false)) {
      if (eligible && initialized) loadAppOpen(appContext)
      return
    }
    appOpenAd = null
    markFullScreenShown()
    try {
      ad.fullScreenContentCallback = object : FullScreenContentCallback() {
        override fun onAdDismissedFullScreenContent() = runOnMain {
          showingFullScreen = false
          loadAppOpen(appContext)
        }

        override fun onAdFailedToShowFullScreenContent(error: AdError) = runOnMain {
          Log.w(TAG, "App open failed to show: ${error.message}")
          showingFullScreen = false
          loadAppOpen(appContext)
        }
      }
      ad.show(activity)
    } catch (t: Throwable) {
      Log.w(TAG, "App open show threw: ${t.javaClass.simpleName}: ${t.message}")
      showingFullScreen = false
      loadAppOpen(appContext)
    }
  }

  private fun loadRewarded(context: Context, onLoaded: (() -> Unit)? = null, onFailed: (() -> Unit)? = null) {
    if (!eligible || !initialized || rewardedLoading) {
      onFailed?.invoke()
      return
    }
    if (rewardedAd != null) {
      onLoaded?.invoke()
      return
    }
    val appContext = context.applicationContext ?: context
    rewardedLoading = true
    try {
      RewardedAd.load(
        appContext,
        rewardedAdUnitId,
        AdRequest.Builder().build(),
        object : RewardedAdLoadCallback() {
          override fun onAdLoaded(ad: RewardedAd) {
            runOnMain {
              rewardedLoading = false
              if (eligible) {
                rewardedAd = ad
                onLoaded?.invoke()
              } else {
                onFailed?.invoke()
              }
            }
          }

          override fun onAdFailedToLoad(error: LoadAdError) {
            runOnMain {
              rewardedLoading = false
              Log.w(TAG, "Rewarded failed to load: ${error.message}")
              onFailed?.invoke()
            }
          }
        },
      )
    } catch (t: Throwable) {
      rewardedLoading = false
      Log.w(TAG, "Rewarded load threw: ${t.javaClass.simpleName}: ${t.message}")
      onFailed?.invoke()
    }
  }

  /**
   * Rewarded download gate. [onReward] runs only after the reward is earned.
   * If no ad can be loaded/shown, [onUnavailable] runs so the caller can let
   * the download proceed instead of blocking the user forever.
   */
  fun showRewarded(
    activity: Activity,
    onReward: () -> Unit,
    onUnavailable: () -> Unit,
    onDismissWithoutReward: () -> Unit,
  ) {
    if (!eligible || !initialized || !canRequestAds || showingFullScreen || !isActivityUsable(activity)) {
      onUnavailable()
      return
    }
    val appContext = activity.applicationContext ?: activity
    loadRewarded(
      appContext,
      onLoaded = {
        val ad = rewardedAd
        if (ad == null || !isActivityUsable(activity)) {
          onUnavailable()
          return@loadRewarded
        }
        rewardedAd = null
        var earned = false
        var finished = false
        markFullScreenShown()
        try {
          ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() = runOnMain {
              if (finished) return@runOnMain
              finished = true
              showingFullScreen = false
              loadRewarded(appContext)
              if (earned) onReward() else onDismissWithoutReward()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) = runOnMain {
              Log.w(TAG, "Rewarded failed to show: ${error.message}")
              if (finished) return@runOnMain
              finished = true
              showingFullScreen = false
              loadRewarded(appContext)
              onUnavailable()
            }
          }
          ad.show(activity) { earned = true }
        } catch (t: Throwable) {
          Log.w(TAG, "Rewarded show threw: ${t.javaClass.simpleName}: ${t.message}")
          if (!finished) {
            finished = true
            showingFullScreen = false
            loadRewarded(appContext)
            onUnavailable()
          }
        }
      },
      onFailed = onUnavailable,
    )
  }

  @VisibleForTesting
  internal fun resetForTest() {
    eligible = false
    canRequestAds = false
    privacyOptionsRequired = false
    appStartMillis = 0L
    consentStarted = false
    initialized = false
    initializing = false
    consentInformation = null
    actionsSinceFullScreen = 0
    lastFullScreenMillis = 0L
    showingFullScreen = false
    backgroundedAtMillis = 0L
    suppressNextForeground = false
    interstitialAd = null
    interstitialLoading = false
    appOpenAd = null
    appOpenLoadedAtMillis = 0L
    appOpenLoading = false
    rewardedAd = null
    rewardedLoading = false
  }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}
