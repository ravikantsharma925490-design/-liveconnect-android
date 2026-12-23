package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ads.AdMobConfig
import com.example.chat.MessageTranslationService
import com.example.config.ApiConfig
import com.example.social.FriendsHelpers
import com.example.ui.legal.LegalConfig
import com.example.ui.legal.LegalDocumentData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlatformFeaturesUnitTest {

    @Test
    fun `normalizePhoneDigits strips trunk zeros and formats E164`() {
        assertEquals("+919876543210", FriendsHelpers.normalizePhoneDigits("09876543210", "+91"))
        assertEquals("+14155550199", FriendsHelpers.normalizePhoneDigits("(415) 555-0199", "+1"))
        assertEquals("+447911123456", FriendsHelpers.normalizePhoneDigits("0044 7911 123456", "+91"))
        assertEquals("+919876543210", FriendsHelpers.normalizePhoneDigits("919876543210", "+91"))
        assertEquals("+12125550100", FriendsHelpers.normalizePhoneDigits("+1-212-555-0100", "+91"))
        assertEquals("", FriendsHelpers.normalizePhoneDigits("000123", "+1"))
    }

    @Test
    fun `ApiConfig and AdMobConfig resolve BuildConfig defaults cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val url = ApiConfig.baseUrl(context)
        assertTrue("Expected remote URL, got $url", url.startsWith("https://"))
        assertFalse(url.contains("localhost"))
        assertEquals(AdMobConfig.TEST_INTERSTITIAL_AD_UNIT_ID, AdMobConfig.activeInterstitialUnitId())
    }

    @Test
    fun `MessageTranslationService persists per-chat auto-translate prefs`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val svc = MessageTranslationService(context) { null }
        val defaultPrefs = svc.getChatPrefs("chat_unknown")
        assertFalse(defaultPrefs.autoTranslate)
        assertEquals(null, defaultPrefs.customLangCode)

        svc.setChatPrefs("chat_123", autoTranslate = true, customLangCode = "ES")
        val saved = svc.getChatPrefs("chat_123")
        assertTrue(saved.autoTranslate)
        assertEquals("es", saved.customLangCode)
    }

    @Test
    fun `Legal compliance documents contain all required sections and external links`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(21, LegalDocumentData.TERMS_SECTIONS.size)
        assertEquals((1..21).toList(), LegalDocumentData.TERMS_SECTIONS.map { it.number })
        assertEquals(18, LegalDocumentData.PRIVACY_SECTIONS.size)
        assertEquals((1..18).toList(), LegalDocumentData.PRIVACY_SECTIONS.map { it.number })
        assertTrue(LegalConfig.termsUrl(context).endsWith("/terms"))
        assertTrue(LegalConfig.privacyUrl(context).endsWith("/privacy"))
    }
}
