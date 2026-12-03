package ru.monica.wear

import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import androidx.wear.compose.material3.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import ru.monica.wear.model.*
import ru.monica.wear.storage.WearRepository
import ru.monica.wear.sync.WearLanSync
import ru.monica.wear.steam.SteamController
import ru.monica.wear.steam.data.SteamAccount
import ru.monica.wear.ui.*
import java.io.File

class WearFlowTest {
    @get:Rule val rule=createComposeRule()
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var repository: WearRepository
    private lateinit var sync: WearLanSync
    private lateinit var root: File
    private lateinit var previousLocale: java.util.Locale
    @Before fun prepare() {
        previousLocale=java.util.Locale.getDefault(); java.util.Locale.setDefault(java.util.Locale.ENGLISH)
        root=File(context.cacheDir,"ui-test-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        val isolated=object: ContextWrapper(context) { override fun getNoBackupFilesDir(): File=root }
        repository=WearRepository(isolated); sync=WearLanSync(context,repository)
        runBlocking {
            repository.load()
            repository.update { it.copy(vault=WearVault(authenticators=listOf(AuthenticatorEntry("synthetic","Example","watch@example.test","GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")))) }
        }
        val steam=SteamController(repository)
        rule.setContent { val state by repository.state.collectAsState(); MaterialTheme { AppScaffold { state?.let { WearApp(it,repository,sync,steam,{ true },{ repository.clearMemory() }) } } } }
    }
    @After fun finish() { java.util.Locale.setDefault(previousLocale); sync.cancel(); root.deleteRecursively() }
    private fun capture(name: String) {
        rule.waitForIdle()
        val folder=File(context.getExternalFilesDir(null),"verification").apply { mkdirs() }
        File(folder,"$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it) }
    }
    private fun scrollTo(label: String): SemanticsNodeInteraction {
        repeat(30) {
            val target = rule.onNodeWithText(label)
            val bounds = runCatching { target.assertIsDisplayed().fetchSemanticsNode().boundsInRoot }.getOrNull()
            val viewport = rule.onRoot().fetchSemanticsNode().boundsInRoot
            if(bounds != null && bounds.center.y in viewport.height * 0.22f..viewport.height * 0.78f) return target
            val down = bounds != null && bounds.center.y < viewport.height * 0.22f
            rule.onRoot().performTouchInput {
                if (down) swipeDown(startY = centerY - height * 0.18f, endY = centerY + height * 0.18f)
                else swipeUp(startY = centerY + height * 0.18f, endY = centerY - height * 0.18f)
            }
            rule.waitForIdle()
        }
        return rule.onNodeWithText(label)
    }
    private fun swipeToTools() {
        rule.onRoot().performTouchInput { swipeLeft(startX = width * 0.85f, endX = width * 0.15f) }
        rule.waitForIdle()
    }
    private fun swipeToLeftPage() {
        rule.onRoot().performTouchInput { swipeRight(startX = width * 0.25f, endX = width * 0.85f) }
        rule.waitForIdle()
    }
    @Test fun circularHomeDetailAndSwipeBack() {
        // With codes present, app opens directly on Page 1 (dedicated full-screen dial).
        rule.onNodeWithText("watch@example.test").assertExists()
        rule.onNodeWithContentDescription("Toggle visibility").assertDoesNotExist()
        capture("code-detail")

        // Swipe right-page (finger left) -> Page 2 Tools menu (3-button ButtonGroup, no redundant big cards).
        swipeToTools()
        rule.onNodeWithContentDescription("Quick copy").assertIsDisplayed()
        rule.onNodeWithContentDescription("Toggle visibility").assertIsDisplayed()
        rule.onNodeWithContentDescription("Toggle favorite").assertIsDisplayed()
        rule.onNodeWithText("Hide").assertDoesNotExist()
        rule.onNodeWithText("Copy current code").assertDoesNotExist()
        rule.onNodeWithText("Favorite").assertDoesNotExist()

        // Toggling favorite updates state immediately & persists.
        val entry = repository.state.value!!.vault.authenticators.single()
        Assert.assertFalse(repository.state.value!!.isFavorite(entry))
        rule.onNodeWithContentDescription("Toggle favorite").performClick()
        rule.waitUntil(5_000) { repository.state.value!!.isFavorite(entry) }
        rule.onNodeWithContentDescription("Toggle favorite").performClick()
        rule.waitUntil(5_000) { !repository.state.value!!.isFavorite(entry) }

        // Toggle visibility via quick ButtonGroup -> swipe back to Dial -> masked digits.
        rule.onNodeWithContentDescription("Toggle visibility").performClick()
        rule.waitForIdle()
        swipeToLeftPage()
        rule.onNodeWithText("••••••").assertExists()

        // Swipe left-page (finger right) from Dial -> Page 0 Codes list.
        swipeToLeftPage()
        rule.onNodeWithText("Codes").assertExists(); capture("codes")

        // Tapping the code in Codes list returns to its Dial.
        scrollTo("Example").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("watch@example.test").assertExists()
    }
    @Test fun verticalSwipeSwitchesBetweenCodesOnDial() {
        runBlocking {
            repository.update {
                it.copy(
                    vault = WearVault(
                        authenticators = listOf(
                            AuthenticatorEntry("a", "Alpha", "alpha@example.test", "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"),
                            AuthenticatorEntry("b", "Beta", "beta@example.test", "JBSWY3DPEHPK3PXP"),
                        )
                    )
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("alpha@example.test").assertIsDisplayed()
        rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f) }
        rule.waitForIdle()
        rule.onNodeWithText("beta@example.test").assertIsDisplayed()
        rule.onRoot().performTouchInput { swipeDown(startY = height * 0.2f, endY = height * 0.8f) }
        rule.waitForIdle()
        rule.onNodeWithText("alpha@example.test").assertIsDisplayed()
    }
    @Test fun confirmationOverlayPreservesEditingDraft() {
        swipeToLeftPage()
        scrollTo("Add code").performClick()
        capture("editor-start")
        scrollTo("TOTP").performClick()
        rule.onNodeWithText("HOTP").assertExists()
        scrollTo("Save").performClick()
        rule.onNodeWithText("Enter an issuer or account before saving.").assertExists()
        scrollTo("OK").performClick()
        rule.onRoot().performTouchInput { swipeDown() }
        rule.onRoot().performTouchInput { swipeDown() }
        rule.onRoot().performTouchInput { swipeDown() }
        scrollTo("HOTP").assertExists(); capture("editor-draft")
    }
    @Test fun secretQrRequiresConfirmationAndCanBeHidden() {
        swipeToTools()
        scrollTo("Transfer secret QR").performClick()
        rule.onNodeWithText("Show permanent secret?").assertExists()
        scrollTo("Confirm").performClick()
        val qr=rule.onNodeWithContentDescription("Authenticator secret QR")
        qr.assertExists()
        repeat(10) {
            val rootBounds=rule.onRoot().fetchSemanticsNode().boundsInRoot
            if(qr.fetchSemanticsNode().boundsInRoot.center.y>rootBounds.height*0.53f) {
                rule.onRoot().performTouchInput { swipeUp(startY=centerY+30,endY=centerY-30) }
                rule.waitForIdle()
            }
        }
        val bounds=qr.fetchSemanticsNode().boundsInRoot
        val rootBounds=rule.onRoot().fetchSemanticsNode().boundsInRoot
        val radius=minOf(rootBounds.width,rootBounds.height)/2
        for(x in listOf(bounds.left,bounds.right)) for(y in listOf(bounds.top,bounds.bottom)) {
            val dx=x-rootBounds.center.x; val dy=y-rootBounds.center.y
            Assert.assertTrue("QR corners must fit inside the circular screen",dx*dx+dy*dy<=radius*radius)
        }
        val rendered=rule.onRoot().captureToImage().asAndroidBitmap()
        val pixels=IntArray(rendered.width*rendered.height)
        rendered.getPixels(pixels,0,rendered.width,0,0,rendered.width,rendered.height)
        val decoded=com.google.zxing.MultiFormatReader().decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(com.google.zxing.RGBLuminanceSource(rendered.width,rendered.height,pixels))))
        Assert.assertTrue("Rendered QR must scan as a valid OTP URI",decoded.text.startsWith("otpauth://totp/"))
        capture("otp-secret-qr")
        scrollTo("Hide & return").performClick()
        rule.onNodeWithText("watch@example.test").assertExists()
        rule.onNodeWithContentDescription("Authenticator secret QR").assertDoesNotExist()
    }
    @Test fun verticalSwipeSwitchesFromOtpToSteamAndShowsSteamTools() {
        val steamAccount = SteamAccount(
            id = 42L,
            steamId = "76561198000000042",
            accountName = "steam_pilot",
            displayName = "SteamMain",
            deviceId = "android:test-42",
            sharedSecret = "MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=",
            identitySecret = "id_sec",
            revocationCode = "R12345",
            tokenGid = null,
            accessToken = "tok",
            refreshToken = "ref",
            steamLoginSecure = null,
            rawSteamGuardJson = "{}",
            selected = false,
            sortOrder = 0,
            createdAt = 1L,
            updatedAt = 1L,
        )
        runBlocking {
            repository.update {
                it.copy(
                    vault = WearVault(
                        authenticators = listOf(
                            AuthenticatorEntry("a", "Alpha", "alpha@example.test", "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"),
                        ),
                        steamAccounts = listOf(steamAccount),
                    )
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("alpha@example.test").assertIsDisplayed()
        // Swipe up vertically on Page 1 to switch seamlessly from OTP to Steam Guard dial.
        rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f) }
        rule.waitForIdle()
        rule.onNodeWithText("steam_pilot").assertIsDisplayed()
        // Swipe left to Page 2 -> renders SteamToolsPage for the active Steam dial.
        swipeToTools()
        scrollTo("Confirmations").assertExists()
        scrollTo("Account info & recovery code").assertExists()
        // Swipe right back to dial, then right again to Page 0 Codes list -> Steam appears in list too.
        swipeToLeftPage()
        swipeToLeftPage()
        scrollTo("SteamMain").assertExists()
    }
    @Test fun tapDialCopiesWithNonBlockingToast() {
        rule.onNodeWithTag("code-dial").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("wear-toast").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("wear-toast").assertIsDisplayed()
        // Must NOT show the old full-screen blocking OK dialog.
        rule.onNodeWithText("OK").assertDoesNotExist()
    }
    @Test fun settingsSwitchTogglesScreenshotProtectionWithoutBlocking() {
        Assert.assertTrue(repository.state.value!!.allowScreenshots)
        swipeToLeftPage()
        scrollTo("Monica").performClick()
        scrollTo("Settings").performClick()
        scrollTo("Block screenshots").performClick()
        rule.waitUntil(5_000) { !repository.state.value!!.allowScreenshots }
        Assert.assertFalse(repository.state.value!!.allowScreenshots)
        scrollTo("Block screenshots").performClick()
        rule.waitUntil(5_000) { repository.state.value!!.allowScreenshots }
        Assert.assertTrue(repository.state.value!!.allowScreenshots)
        Assert.assertEquals(0, repository.state.value!!.autoLockSeconds)
        scrollTo("Auto-lock delay").performClick()
        rule.waitUntil(5_000) { repository.state.value!!.autoLockSeconds == 30 }
        Assert.assertEquals(30, repository.state.value!!.autoLockSeconds)
    }
    @Test fun emptyOtpListOffersDirectWifiSync() {
        runBlocking {
            repository.update { it.copy(vault = WearVault()) }
        }
        rule.waitForIdle()
        scrollTo("WiFi sync").performClick()
        scrollTo("Pair new phone").assertExists()
        scrollTo("Connect with link").assertExists()
    }
    @Test fun pairedPhoneShowsExplicitManualSyncControls() {
        runBlocking {
            repository.update {
                it.copy(
                    vault = WearVault(),
                    phones = listOf(TrustedPhone("phone-v2309a", "V2309A", "pair-1", WearState.randomKey(), "192.168.1.5")),
                )
            }
        }
        rule.waitForIdle()
        scrollTo("WiFi sync").performClick()
        scrollTo("Receive now · V2309A").assertExists()
        scrollTo("Receive via IP · V2309A").assertExists()
        scrollTo("Pair new phone").assertExists()
        scrollTo("Connect with link").assertExists()
    }
    @Test fun steamQrGenerationCanBeCancelledImmediately() {
        swipeToLeftPage()
        scrollTo("Monica").performClick()
        scrollTo("Steam").performClick()
        scrollTo("Steam sign in / add").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Checking encrypted recovery storage…").fetchSemanticsNodes().isEmpty()
        }
        scrollTo("Sign in with QR").performClick()
        rule.onNodeWithText("Add or transfer authenticator?").assertExists()
        scrollTo("Confirm").performClick()
        // Whether network is still loading or already failed fast, user must never be trapped
        // and must be able to cancel back to the Steam sign-in form immediately.
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("Cancel & back").fetchSemanticsNodes().isNotEmpty() ||
                rule.onAllNodesWithText("Sign in with QR").fetchSemanticsNodes().isNotEmpty()
        }
        if (rule.onAllNodesWithText("Cancel & back").fetchSemanticsNodes().isNotEmpty()) {
            scrollTo("Cancel & back").performClick()
        }
        scrollTo("Sign in with QR").assertExists()
    }
    @Test fun otpListTopQuickActionsOpenMenuImmediately() {
        swipeToLeftPage()
        rule.onNodeWithContentDescription("Quick search").assertExists()
        rule.onNodeWithContentDescription("Quick add code").assertExists()
        rule.onNodeWithContentDescription("Open Monica menu").performClick()
        scrollTo("WiFi sync").assertExists()
    }
    @Test fun steamFavoritePinsAccountToTopAndShowsInFavoritesFilter() {
        val steamAccount = SteamAccount(
            id = 77L,
            steamId = "76561198000000077",
            accountName = "steam_fav",
            displayName = "SteamFav",
            deviceId = "android:test-77",
            sharedSecret = "MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=",
            identitySecret = "id_sec",
            revocationCode = "R77777",
            tokenGid = null,
            accessToken = "tok",
            refreshToken = "ref",
            steamLoginSecure = null,
            rawSteamGuardJson = "{}",
            selected = false,
            sortOrder = 0,
            createdAt = 1L,
            updatedAt = 1L,
        )
        runBlocking {
            repository.update {
                it.copy(
                    vault = WearVault(
                        authenticators = listOf(
                            AuthenticatorEntry("a", "Alpha", "alpha@example.test", "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"),
                        ),
                        steamAccounts = listOf(steamAccount),
                    )
                )
            }
        }
        rule.waitForIdle()
        // Swipe up to Steam Guard dial, then left to SteamToolsPage and toggle Favorite.
        rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f) }
        rule.waitForIdle()
        rule.onNodeWithText("steam_fav").assertIsDisplayed()
        swipeToTools()
        rule.onNodeWithContentDescription("Toggle Steam favorite").performClick()
        rule.waitUntil(5_000) { repository.state.value!!.isSteamFavorite(steamAccount) }
        // Return to Page 1 dial -> SteamFav is now pinned at index 0 (swiping down stays on SteamFav).
        swipeToLeftPage()
        rule.onNodeWithTag("code-title").assertIsDisplayed().assertTextEquals("SteamFav")
        rule.onRoot().performTouchInput { swipeDown(startY = height * 0.2f, endY = height * 0.8f) }
        rule.waitForIdle()
        rule.onNodeWithTag("code-title").assertIsDisplayed().assertTextEquals("SteamFav")
        // Return to Page 0 Codes list and turn on Favorites filter: SteamFav must appear, Alpha hidden.
        swipeToLeftPage()
        scrollTo("All codes").performClick()
        rule.waitForIdle()
        repeat(6) {
            if (rule.onAllNodesWithText("SteamFav").fetchSemanticsNodes().isNotEmpty()) return@repeat
            rule.onRoot().performTouchInput { swipeDown(startY = centerY - height * 0.25f, endY = centerY + height * 0.25f) }
            rule.waitForIdle()
        }
        rule.onNodeWithText("SteamFav").assertExists()
        rule.onNodeWithText("Alpha").assertDoesNotExist()
    }
    @Test fun remembersLastViewedDialAcrossLockAndReopen() {
        runBlocking {
            repository.update {
                it.copy(
                    vault = WearVault(
                        authenticators = listOf(
                            AuthenticatorEntry("a", "Alpha", "alpha@example.test", "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"),
                            AuthenticatorEntry("b", "Beta", "beta@example.test", "JBSWY3DPEHPK3PXP"),
                        )
                    )
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("alpha@example.test").assertIsDisplayed()
        // Swipe up to Beta and wait for lastViewedKey to persist to encrypted storage.
        rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f) }
        rule.waitUntil(5_000) { repository.state.value?.lastViewedKey == "otp:b" }
        // Simulate full app lock (clearMemory unmounts WearApp) and reopen (reload from encrypted disk).
        runBlocking {
            repository.clearMemory()
        }
        rule.waitForIdle()
        runBlocking {
            repository.load()
        }
        rule.waitForIdle()
        // Reopening must land directly on Beta without swiping!
        rule.onNodeWithText("beta@example.test").assertIsDisplayed()
    }
    @Test fun steamAccountInfoUsesCompactTapToCopyRowsAndCollapsibleMoreIds() {
        val steamAccount = SteamAccount(
            id = 88L,
            steamId = "76561199814303104",
            accountName = "joyinsana",
            displayName = "SteamCompact",
            deviceId = "android:89dd11cd-d2bb-4056-a5ae-b89b361bdf05",
            sharedSecret = "MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=",
            identitySecret = "id_sec",
            revocationCode = "R88888",
            tokenGid = null,
            accessToken = "tok",
            refreshToken = "ref",
            steamLoginSecure = null,
            rawSteamGuardJson = "{}",
            selected = false,
            sortOrder = 0,
            createdAt = 1L,
            updatedAt = 1L,
        )
        runBlocking {
            repository.update { it.copy(vault = WearVault(steamAccounts = listOf(steamAccount))) }
        }
        rule.waitForIdle()
        swipeToTools()
        scrollTo("Account info & recovery code").performClick()
        rule.waitForIdle()
        // Must NOT have redundant separate "Copy Account" / "Copy SteamID" cards.
        rule.onNodeWithText("Copy Account").assertDoesNotExist()
        rule.onNodeWithText("Copy SteamID").assertDoesNotExist()
        // Core tap-to-copy fields are immediately present.
        scrollTo("Account").assertExists()
        scrollTo("Friend code").assertExists()
        scrollTo("SteamID").assertExists()
        // Technical IDs are collapsed by default until "More IDs" is tapped.
        rule.onNodeWithText("SteamID3").assertDoesNotExist()
        scrollTo("More IDs").performClick()
        rule.waitForIdle()
        scrollTo("SteamID3").assertExists()
        scrollTo("SteamID2").assertExists()
        scrollTo("Device ID").assertExists()
        // Tapping a row directly copies with non-blocking toast.
        scrollTo("SteamID3").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("wear-toast").fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun settingsCustomizesDialShapeAndCountdownVibration() {
        Assert.assertEquals(DialShapePreset.Sunny, repository.state.value!!.dialShape)
        Assert.assertTrue(repository.state.value!!.countdownVibration)
        swipeToLeftPage()
        scrollTo("Monica").performClick()
        scrollTo("Settings").performClick()
        // Toggle 5s expiry vibration off and back on.
        scrollTo("5s expiry vibration").performClick()
        rule.waitUntil(5_000) { !repository.state.value!!.countdownVibration }
        scrollTo("5s expiry vibration").performClick()
        rule.waitUntil(5_000) { repository.state.value!!.countdownVibration }
        // Open Dial shape picker, verify live preview, pick Soft burst, and verify persistence.
        scrollTo("Dial shape").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("dial-shape-preview").assertExists()
        scrollTo("Soft burst").performClick()
        rule.waitUntil(5_000) { repository.state.value!!.dialShape == DialShapePreset.SoftBurst }
        Assert.assertEquals(DialShapePreset.SoftBurst, repository.state.value!!.dialShape)
    }
    @Test fun otpEditorAndSteamToolsKeepSecondaryControlsCollapsedByDefault() {
        val steamAccount = SteamAccount(
            id = 99L,
            steamId = "76561198000000099",
            accountName = "steam_tidy",
            displayName = "SteamTidy",
            deviceId = "android:test-99",
            sharedSecret = "MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=",
            identitySecret = "id_sec",
            revocationCode = "R99999",
            tokenGid = null,
            accessToken = "tok",
            refreshToken = "ref",
            steamLoginSecure = null,
            rawSteamGuardJson = "{}",
            selected = false,
            sortOrder = 0,
            createdAt = 1L,
            updatedAt = 1L,
        )
        runBlocking {
            repository.update {
                it.copy(
                    vault = WearVault(
                        authenticators = listOf(AuthenticatorEntry("a", "Alpha", "alpha@example.test", "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")),
                        steamAccounts = listOf(steamAccount),
                    ),
                    lastViewedKey = "steam:99",
                )
            }
        }
        rule.waitForIdle()
        // Swipe up to SteamTidy if needed, then left to SteamToolsPage.
        if (rule.onAllNodesWithText("steam_tidy").fetchSemanticsNodes().isEmpty()) {
            rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f) }
            rule.waitForIdle()
        }
        swipeToTools()
        // Secondary online & management controls are collapsed by default.
        rule.onNodeWithText("Inventory").assertDoesNotExist()
        rule.onNodeWithText("Rename").assertDoesNotExist()
        scrollTo("Inventory, market & devices").performClick()
        rule.waitForIdle()
        scrollTo("Inventory").assertExists()
        scrollTo("Account & safety").performClick()
        rule.waitForIdle()
        scrollTo("Rename").assertExists()
        // Return to Page 0 Codes list and open Add code -> Advanced parameters collapsed by default.
        swipeToLeftPage()
        swipeToLeftPage()
        scrollTo("Add code").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Algorithm").assertDoesNotExist()
        scrollTo("Advanced parameters").performClick()
        rule.waitForIdle()
        scrollTo("Algorithm").assertExists()
    }
}
