package com.example

import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ads.AdsManager
import com.example.ads.BannerAd
import com.example.data.Quotation
import com.example.data.mergeHeadAndOlderPages
import com.google.firebase.Timestamp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdsStartupCrashRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        AdsManager.resetForTest()
    }

    @Test
    fun `AdsManager setEligible true never crashes when Play Services or UMP is unavailable`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        val activity = controller.get()
        try {
            AdsManager.onAppStart()
            AdsManager.setEligible(activity, isFreePlan = true)
            assertTrue(AdsManager.eligible)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `AdsManager setEligible ignores finishing activity and never crashes`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        val activity = controller.get()
        activity.finish()
        try {
            AdsManager.setEligible(activity, isFreePlan = true)
            assertTrue(AdsManager.eligible)
            assertFalse(AdsManager.canRequestAds)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `AdsManager full-screen callbacks always unblock navigation and export on unavailable ads`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        val activity = controller.get()
        try {
            AdsManager.onAppStart()
            AdsManager.setEligible(activity, isFreePlan = true)
            var interstitialDone = false
            var rewardedFallback = false

            AdsManager.maybeShowInterstitial(activity) { interstitialDone = true }
            AdsManager.onAppBackground()
            AdsManager.onAppForeground(activity)
            AdsManager.showRewarded(
                activity = activity,
                onReward = {},
                onUnavailable = { rewardedFallback = true },
                onDismissWithoutReward = {}
            )
            AdsManager.showPrivacyOptions(activity)

            assertTrue(interstitialDone)
            assertTrue(rewardedFallback)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `BannerAd composes safely without crashing when ads are ineligible or unavailable`() {
        composeRule.setContent {
            BannerAd()
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `mergeHeadAndOlderPages drops blank ids and deduplicates when olderPages is empty`() {
        val head = listOf(
            Quotation(id = "", quoteNumber = "QT-BLANK", createdAt = Timestamp(10, 0)),
            Quotation(id = "q1", quoteNumber = "QT-1-OLD", createdAt = Timestamp(100, 0)),
            Quotation(id = "q1", quoteNumber = "QT-1-NEW", createdAt = Timestamp(200, 0)),
            Quotation(id = "q2", quoteNumber = "QT-2", createdAt = Timestamp(150, 0))
        )
        val merged = mergeHeadAndOlderPages(
            liveHead = head,
            olderPages = emptyList(),
            idSelector = { it.id },
            sortComparator = compareByDescending { it.createdAt ?: Timestamp(0, 0) }
        )
        assertEquals(listOf("q1", "q2"), merged.map { it.id })
        assertEquals("QT-1-NEW", merged.first().quoteNumber)
    }
}
