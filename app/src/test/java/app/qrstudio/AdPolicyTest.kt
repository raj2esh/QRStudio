package app.qrstudio

import app.qrstudio.domain.AdPolicy
import org.junit.Assert.*
import org.junit.Test

class AdPolicyTest {
    @Test fun noAdsOnSensitiveScreens() {
        for (r in listOf("scan", "design", "form/{type}", "barcode", "code/{id}", "create", "onboarding", null)) assertFalse("$r", AdPolicy.bannerAllowed(r))
        for (r in listOf("home", "codes", "settings")) assertTrue(AdPolicy.bannerAllowed(r))
    }
    @Test fun interstitialsAreRareAndNeverMidTask() {
        assertFalse(AdPolicy.interstitialDue(0, false)); assertFalse(AdPolicy.interstitialDue(4, false)); assertTrue(AdPolicy.interstitialDue(5, false))
        assertFalse(AdPolicy.interstitialDue(5, true)); assertTrue(AdPolicy.interstitialDue(10, false))
    }
}
