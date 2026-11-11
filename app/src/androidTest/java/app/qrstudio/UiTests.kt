package app.qrstudio

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UiTests {
    // Onboarding must be marked done BEFORE the activity starts, otherwise the NavHost keeps its onboarding start destination.
    private val prefs = object : org.junit.rules.ExternalResource() {
        override fun before() {
            val c = (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as QrStudioApp).container
            runBlocking { c.settings.setOnboardingDone() }
        }
    }
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val chain: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(prefs).around(compose)
    private val rule get() = compose

    private fun tab(label: String) = rule.onAllNodesWithText(label).filter(hasClickAction()).onLast().performClick()
    private fun waitFor(text: String, timeout: Long = 8000) = rule.waitUntil(timeout) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Test fun homeShowsMainActionsAndFiveTabs() {
        waitFor("Scan QR / barcode")
        rule.onNodeWithText("Create QR code").assertIsDisplayed()
        for (t in listOf("Home", "Create", "Scan", "My Codes", "Settings")) rule.onAllNodesWithText(t).onFirst().assertExists()
    }
    @Test fun createHubListsAllNineTypesAndBarcode() {
        waitFor("Home"); tab("Create"); waitFor("What should the code contain?")
        for (t in listOf("Website", "Text", "Wi-Fi", "Contact", "Phone", "Email", "Location", "Event", "Payment (UPI)")) rule.onNodeWithText(t).assertExists()
        rule.onNodeWithText("Barcode").performClick(); rule.onNodeWithText("Barcode generator").assertExists()
    }
    @Test fun websiteFormValidatesThenGeneratesVerifiedCode() {
        waitFor("Home"); tab("Create"); waitFor("Website"); rule.onNodeWithText("Website").performClick()
        rule.onNodeWithText("Continue to design").performScrollTo().performClick()
        rule.onNodeWithText("Enter a web address").assertExists()
        rule.onNodeWithText("Web address").performTextInput("javascript:alert(1)")
        rule.onNodeWithText("Continue to design").performClick(); rule.onNodeWithText("Only http and https links are supported").assertExists()
        rule.onNodeWithText("Web address").performTextClearance(); rule.onNodeWithText("Web address").performTextInput("example.com")
        rule.onNodeWithText("Continue to design").performClick()
        waitFor("Verified: decoding this image gives back exactly the content you entered.")
    }
    @Test fun wifiFormShowsWarningAndRejectsShortPassword() {
        waitFor("Home"); tab("Create"); waitFor("Wi-Fi"); rule.onNodeWithText("Wi-Fi").performClick()
        rule.onNodeWithText("Anyone who scans", substring = true).assertExists()
        rule.onNodeWithText("Network name (SSID)").performTextInput("Home"); rule.onNodeWithText("Password").performTextInput("short")
        rule.onNodeWithText("Continue to design").performScrollTo().performClick(); rule.onNodeWithText("WPA password must be 8–63 characters").assertExists()
    }
    @Test fun designStudioSaveThenAppearsInMyCodes() {
        waitFor("Home"); tab("Create"); waitFor("Text"); rule.onAllNodesWithText("Text").onFirst().performClick()
        rule.onNodeWithText("Text").performTextInput("QA saved code 12345"); rule.onNodeWithText("Continue to design").performScrollTo().performClick()
        waitFor("Verified"); rule.onNodeWithText("Name (for My Codes)").performTextInput("QA-Saved")
        rule.onNodeWithText("Save to My Codes").performScrollTo().performClick()
        waitFor("Saved to My Codes")
        rule.onNodeWithContentDescription("Back").performClick(); rule.waitForIdle(); rule.onNodeWithContentDescription("Back").performClick(); waitFor("What should the code contain?"); tab("My Codes"); waitFor("QA-Saved")
    }
    @Test fun barcodeGeneratorValidatesCheckDigits() {
        waitFor("Home"); tab("Create"); waitFor("Barcode"); rule.onNodeWithText("Barcode").performClick(); rule.onNodeWithText("Barcode generator").performClick()
        rule.onNodeWithText("EAN-13").performClick(); rule.onNodeWithText("Value").performTextInput("4006381333932")
        waitFor("Check digit is wrong: it should be 1")
        rule.onNodeWithText("Value").performTextClearance(); rule.onNodeWithText("Value").performTextInput("400638133393")
        waitFor("Verified: decoding the generated bars returns the same value.")
        rule.onNodeWithText("Check digit added: encoded value is 4006381333931").assertExists()
    }
    @Test fun settingsAndPrivacyReachable() {
        waitFor("Home"); tab("Settings"); waitFor("Keep scan history"); rule.onNodeWithText("Privacy policy").performScrollTo().performClick()
        waitFor("QR Studio does not collect, upload or share any data.")
    }
    @Test fun scanTabStartsRealCameraPipelineWhenPermitted() {
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
            InstrumentationRegistry.getInstrumentation().targetContext.packageName, android.Manifest.permission.CAMERA)
        waitFor("Home"); tab("Scan")
        waitFor("Point the camera at a QR code or barcode", 15000)
        rule.onAllNodesWithText("Camera could not start", substring = true).assertCountEquals(0)
        rule.onNodeWithContentDescription("Scan from image").assertExists()
        Thread.sleep(2500) // let the analyzer run on live frames
        rule.onAllNodesWithText("Camera could not start", substring = true).assertCountEquals(0)
    }
}
