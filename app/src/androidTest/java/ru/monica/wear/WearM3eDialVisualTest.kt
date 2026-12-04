package ru.monica.wear

import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import androidx.wear.compose.material3.AppScaffold
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import ru.monica.wear.model.*
import ru.monica.wear.storage.WearRepository
import ru.monica.wear.steam.SteamController
import ru.monica.wear.steam.importer.SteamMaFileParser
import ru.monica.wear.sync.AndroidVaultProjection
import ru.monica.wear.sync.WearLanSync
import ru.monica.wear.ui.*
import java.io.File
import java.util.Locale

/**
 * Verifies the Material 3 Expressive rotating scalloped dial, satellite icon/countdown badges,
 * list cards, and lock screen inside true circular Wear OS watch viewports (192dp & 216dp).
 */
class WearM3eDialVisualTest {
    @get:Rule val rule = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var root: File
    private lateinit var repository: WearRepository
    private lateinit var previousLocale: Locale

    private val githubEntry = AuthenticatorEntry(
        id = "github-1",
        issuer = "GitHub",
        account = "dev@monica.app",
        secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ",
        favorite = true,
    )
    private val googleEntry = AuthenticatorEntry(
        id = "google-2",
        issuer = "Google",
        account = "watch@gmail.com",
        secret = "MFRGGZDFMZTWQ2LKNNWG23TPOBYXE43U",
    )

    @Before fun prepare() {
        previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)
        root = File(context.cacheDir, "m3e-dial-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        repository = WearRepository(object : ContextWrapper(context) { override fun getNoBackupFilesDir() = root })
        runBlocking {
            repository.load()
            repository.update {
                it.copy(vault = WearVault(authenticators = listOf(githubEntry, googleEntry)))
            }
        }
    }

    @After fun finish() {
        rule.mainClock.autoAdvance = true
        Locale.setDefault(previousLocale)
        root.deleteRecursively()
    }

    @Composable
    private fun RoundWatchFrame(diameter: Dp = 192.dp, tag: String = "watch-frame", content: @Composable () -> Unit) {
        Box(
            modifier = Modifier
                .requiredSize(diameter)
                .testTag(tag)
                .clip(CircleShape)
                .background(Color.Black)
                .border(1.5.dp, Color(0xFF3E3A4A), CircleShape),
        ) {
            MonicaWearTheme {
                AppScaffold {
                    content()
                }
            }
        }
    }

    private fun assertCircleShapeInsideWatch(nodeTag: String, watchTag: String = "watch-frame") {
        val watchBounds = rule.onNodeWithTag(watchTag).fetchSemanticsNode().boundsInRoot
        val nodeBounds = rule.onNodeWithTag(nodeTag, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val wcx = watchBounds.center.x
        val wcy = watchBounds.center.y
        val wr = minOf(watchBounds.width, watchBounds.height) / 2f + 2f
        val ncx = nodeBounds.center.x
        val ncy = nodeBounds.center.y
        val nr = maxOf(nodeBounds.width, nodeBounds.height) / 2f
        val dist = kotlin.math.hypot((ncx - wcx).toDouble(), (ncy - wcy).toDouble()).toFloat()
        assertTrue(
            "$nodeTag circle (dist=$dist + nr=$nr) must stay inside watch viewport (r=$wr)",
            dist + nr <= wr,
        )
    }

    @Test fun rotatingDialAndSatelliteBadgesFitSmall192dpRoundWatch() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            Box(Modifier.fillMaxSize().background(Color(0xFF0E0D12)), contentAlignment = Alignment.Center) {
                RoundWatchFrame(192.dp) {
                    val scope = rememberCoroutineScope()
                    val actions = remember { UiActions(scope) { true } }
                    CompositionLocalProvider(LocalActions provides actions) {
                        OtpDetail(githubEntry, WearState(), repository, {}, {})
                    }
                }
            }
        }
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()

        assertCircleShapeInsideWatch("code-dial")
        assertCircleShapeInsideWatch("code-icon-badge")
        assertCircleShapeInsideWatch("code-countdown")

        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithTag("code-digits").assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue(layouts.isNotEmpty())
        assertFalse("Digits must not visually overflow inside dial", layouts.single().hasVisualOverflow)

        // Verify the center scalloped dial visibly rotates over time while digits stay centered.
        val dialHashes = mutableSetOf<Int>()
        repeat(10) {
            rule.mainClock.advanceTimeBy(450)
            val bmp = rule.onNodeWithTag("code-dial").captureToImage().asAndroidBitmap()
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            dialHashes += px.contentHashCode()
        }
        assertTrue("Center scalloped dial must rotate across animation frames (unique=${dialHashes.size})", dialHashes.size >= 5)
    }

    @Test fun scrollableListTopHeaderStaysCompletelyInsideRoundWatchAfterScrollingBackToTop() {
        val manyEntries = (1..10).map { i ->
            AuthenticatorEntry(
                id = "code-$i",
                issuer = "Service %02d".format(i),
                account = "user$i@example.test",
                secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ",
            )
        }
        val state = WearState(vault = WearVault(authenticators = manyEntries))
        rule.setContent {
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                RoundWatchFrame(192.dp) {
                    val scope = rememberCoroutineScope()
                    val actions = remember { UiActions(scope) { true } }
                    CompositionLocalProvider(LocalActions provides actions) {
                        OtpList(state, {}, {}, {})
                    }
                }
            }
        }
        rule.waitForIdle()
        // Scroll down into the middle of the list, then scroll all the way back to the very top.
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Service 06"))
        rule.waitForIdle()
        rule.onNode(hasScrollAction()).performScrollToIndex(0)
        rule.waitForIdle()
        repeat(4) {
            rule.onNodeWithTag("watch-frame").performTouchInput {
                swipeDown(startY = height * 0.2f, endY = height * 0.9f)
            }
            rule.waitForIdle()
        }
        val watchBounds = rule.onNodeWithTag("watch-frame").fetchSemanticsNode().boundsInRoot
        val headerBounds = rule.onNodeWithText("Codes").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val center = watchBounds.center
        val radius = minOf(watchBounds.width, watchBounds.height) / 2f + 2f
        // Top header must sit cleanly below TimeText and inside the physical circle.
        assertTrue(
            "Top header (${headerBounds.top - watchBounds.top}px from top) must have circular buffer clearance",
            headerBounds.top >= watchBounds.top + watchBounds.height * 0.16f,
        )
        for (x in listOf(headerBounds.left, headerBounds.right)) {
            for (y in listOf(headerBounds.top, headerBounds.bottom)) {
                val dist = kotlin.math.hypot((x - center.x).toDouble(), (y - center.y).toDouble()).toFloat()
                assertTrue("Header corner ($x,$y) dist=$dist must stay inside circle r=$radius", dist <= radius)
            }
        }
        // Now scroll all the way to the very bottom and confirm the final item clears the narrow bottom arc.
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Monica") and hasClickAction())
        rule.waitForIdle()
        repeat(3) {
            rule.onNodeWithTag("watch-frame").performTouchInput {
                swipeUp(startY = height * 0.85f, endY = height * 0.2f)
            }
            rule.waitForIdle()
        }
        val lastBounds = rule.onNode(hasText("Monica") and hasClickAction()).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Bottom item (${watchBounds.bottom - lastBounds.bottom}px from bottom) must clear the narrow bottom arc",
            lastBounds.bottom <= watchBounds.bottom - watchBounds.height * 0.20f,
        )
    }

    @Test fun renderShowcaseSheetForVisualInspection() {
        val holdMs = InstrumentationRegistry.getArguments().getString("holdMs")?.toLongOrNull() ?: 0L
        if (holdMs == 0L) rule.mainClock.autoAdvance = false
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        val steamAccount = AndroidVaultProjection.account(
            SteamMaFileParser().parse("""{"account_name":"MonicaWatch","shared_secret":"MTIzNDU2Nzg5MDEyMzQ1Njc4OTA="}""", allowMissingSteamId = true),
            1L,
        )
        val watchSize = 192.dp
        rule.setContent {
            val scope = rememberCoroutineScope()
            val actions = remember { UiActions(scope) { true } }
            val state by repository.state.collectAsState()
            val sync = remember { WearLanSync(context, repository) }
            val steam = remember { SteamController(repository) }
            CompositionLocalProvider(LocalActions provides actions) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF101014))
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        // 1. TOTP Rotating M3E Dial (normal)
                        RoundWatchFrame(watchSize, "shot-totp") {
                            WearPage("GitHub", compactHeader = true, initialAnchorItemIndex = 0) {
                                item {
                                    CodeHero(
                                        code = "213881",
                                        account = "dev@monica.app",
                                        remaining = 20,
                                        period = 30,
                                        issuer = "GitHub",
                                        type = OtpType.TOTP,
                                    )
                                }
                            }
                        }
                        // 2. Urgent <= 5s Rotating M3E Dial
                        RoundWatchFrame(watchSize, "shot-urgent") {
                            WearPage("Google", compactHeader = true, initialAnchorItemIndex = 0) {
                                item {
                                    CodeHero(
                                        code = "849201",
                                        account = "watch@gmail.com",
                                        remaining = 4,
                                        period = 30,
                                        issuer = "Google",
                                        type = OtpType.TOTP,
                                    )
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        // 3. Steam Guard Rotating M3E Dial
                        RoundWatchFrame(watchSize, "shot-steam") {
                            SteamDetail(steamAccount, WearState(), repository, steam, {}, {})
                        }
                        // 4. Codes List with M3E Cards
                        RoundWatchFrame(watchSize, "shot-list") {
                            state?.let { OtpList(it, {}, {}, {}) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        // 5. Lock Screen with Rotating M3E Lock Emblem & Pill
                        RoundWatchFrame(watchSize, "shot-lock") {
                            LockScreen(deviceSecure = true, phase = UnlockPhase.Idle, onUnlock = {}, onSetUpLock = {})
                        }
                        // 6. HOTP Dial (no countdown badge)
                        RoundWatchFrame(watchSize, "shot-hotp") {
                            WearPage("Bank", compactHeader = true, initialAnchorItemIndex = 0) {
                                item {
                                    CodeHero(
                                        code = "740918",
                                        account = "vault@bank.test",
                                        remaining = null,
                                        period = 30,
                                        issuer = "Bank",
                                        type = OtpType.HOTP,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (holdMs == 0L) {
            rule.mainClock.advanceTimeByFrame()
            rule.onNodeWithTag("shot-totp").assertIsDisplayed()
            for (tag in listOf("shot-urgent", "shot-steam", "shot-list", "shot-lock", "shot-hotp")) {
                rule.onNodeWithTag(tag).assertExists()
            }
        } else {
            rule.waitForIdle()
            rule.onNodeWithTag("shot-totp").assertIsDisplayed()
        }
        if (holdMs > 0L) Thread.sleep(holdMs)
    }

    @Test fun verifyRedesignedM3eScreensAndCaptureScreenshots() {
        val saveShots = InstrumentationRegistry.getArguments().getString("captureShots") == "true"
        val outDir = File(context.cacheDir, "m3e-shots").apply { if (saveShots) { deleteRecursively(); mkdirs() } }
        fun snap(name: String, tag: String = "watch-frame") {
            if (!saveShots) return
            val bmp = rule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
            File(outDir, "$name.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        val steamAccount = AndroidVaultProjection.account(
            SteamMaFileParser().parse("""{"account_name":"MonicaWatch","shared_secret":"MTIzNDU2Nzg5MDEyMzQ1Njc4OTA="}""", allowMissingSteamId = true),
            1L,
        )
        runBlocking {
            repository.update {
                it.copy(vault = WearVault(authenticators = listOf(githubEntry, googleEntry), steamAccounts = listOf(steamAccount)))
            }
        }
        var screen by mutableStateOf("menu")
        rule.setContent {
            val scope = rememberCoroutineScope()
            val actions = remember { UiActions(scope) { true } }
            val state by repository.state.collectAsState()
            val sync = remember { WearLanSync(context, repository) }
            val steam = remember { SteamController(repository) }
            val activeState = state ?: WearState()
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                RoundWatchFrame(227.dp) {
                    CompositionLocalProvider(LocalActions provides actions) {
                        when (screen) {
                            "menu" -> WearApp(activeState, repository, sync, steam, { true }) {}
                            "empty" -> OtpList(WearState(), {}, {}, {})
                            "settings" -> SettingsScreen(activeState, repository) {}
                            "sync" -> SyncScreen(activeState, sync, repository)
                            "steam" -> SteamAccounts(activeState, {}, {}, {}, {})
                            "steam-detail" -> SteamDetail(steamAccount, activeState, repository, steam, {}, {})
                            "detail" -> OtpDetail(githubEntry, activeState, repository, {}, {})
                            "editor" -> OtpEditor(githubEntry, repository) {}
                            "input" -> WatchInputScreen("Name or account", "GitHub", false, {}, {})
                        }
                    }
                }
            }
        }
        fun settle() {
            rule.waitForIdle()
        }

        // 1. OtpHub opens on Page 1 (dedicated Dial with vertical code switch); swipe right -> Page 0 Codes list
        settle()
        rule.onNodeWithTag("code-dial").assertIsDisplayed()
        rule.onNodeWithTag("watch-frame").performTouchInput { swipeRight(startX = width * 0.25f, endX = width * 0.85f) }
        settle()
        rule.onNodeWithText("Codes").assertExists()
        snap("01-codes-list")

        // 2. Open Monica Menu from Codes list (verify M3E ButtonGroup quick-launch bar)
        rule.onAllNodes(hasScrollAction()).filterToOne(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToNode(hasText("Monica") and hasClickAction())
        rule.onNode(hasText("Monica") and hasClickAction()).performClick()
        settle()
        rule.onNodeWithContentDescription("Quick open codes").assertIsDisplayed()
        rule.onNodeWithContentDescription("Quick open Steam").assertIsDisplayed()
        rule.onNodeWithContentDescription("Quick lock").assertIsDisplayed()
        snap("02-monica-menu")

        // 3. Settings screen (verify official Wear M3E SwitchButtons + WearInfoCard)
        screen = "settings"
        settle()
        rule.onNodeWithText("Settings").assertExists()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Block screenshots"))
        settle()
        rule.onNodeWithText("Block screenshots").assertIsDisplayed()
        snap("03-settings")

        // 4. Sync screen (verify M3E Sync hero + shaped actions)
        screen = "sync"
        settle()
        rule.onNodeWithText("WiFi sync").assertExists()
        snap("04-sync")

        // 5. Empty Codes list (verify double-shape M3E EmptyMessage illustration)
        screen = "empty"
        settle()
        rule.onNodeWithText("No codes").assertIsDisplayed()
        snap("05-empty-codes")

        // 6. Steam Accounts list (verify Clover4Leaf tertiary header + shaped badges)
        screen = "steam"
        settle()
        rule.onNodeWithText("Steam").assertExists()
        rule.onNodeWithText("MonicaWatch").assertIsDisplayed()
        snap("06-steam-list")

        // 7. OtpDetail Page 0: Dedicated dial-only screen (no action buttons on dial page!)
        screen = "detail"
        settle()
        rule.onNodeWithTag("code-dial").assertIsDisplayed()
        rule.onNodeWithTag("code-digits").assertIsDisplayed()
        rule.onNodeWithText("Hide").assertDoesNotExist()
        snap("07-otp-detail-top")

        // 8. Swipe left to OtpDetail Page 1: Tools & Actions menu with M3E ButtonGroup
        rule.onNodeWithTag("watch-frame").performTouchInput { swipeLeft(startX = width * 0.85f, endX = width * 0.15f) }
        settle()
        rule.onNodeWithContentDescription("Quick copy").assertIsDisplayed()
        rule.onNodeWithContentDescription("Toggle visibility").assertIsDisplayed()
        rule.onNodeWithContentDescription("Toggle favorite").assertIsDisplayed()
        snap("08-otp-detail-actions")

        // Swipe right back to Page 0 dial
        rule.onNodeWithTag("watch-frame").performTouchInput { swipeRight(startX = width * 0.25f, endX = width * 0.85f) }
        settle()
        rule.onNodeWithTag("code-dial").assertIsDisplayed()

        // 9. SteamDetail Page 0: Dedicated Steam Guard dial-only screen
        screen = "steam-detail"
        settle()
        rule.onNodeWithTag("code-dial").assertIsDisplayed()
        rule.onNodeWithText("Confirmations").assertDoesNotExist()
        snap("09-steam-dial-only")

        // 10. OtpEditor form screen with M3E WearFormField cards
        screen = "editor"
        settle()
        rule.onNodeWithText("Edit code").assertExists()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Issuer"))
        settle()
        rule.onNodeWithText("Issuer").assertIsDisplayed()
        snap("10-otp-editor-form")

        // 11. WatchInputScreen with M3E rounded OutlinedTextField + ButtonGroup
        screen = "input"
        settle()
        rule.onNodeWithText("Done").assertIsDisplayed()
        snap("11-watch-input-m3e")
    }
}
