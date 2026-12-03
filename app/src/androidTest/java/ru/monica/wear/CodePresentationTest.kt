package ru.monica.wear

import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.wear.compose.material3.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import ru.monica.wear.model.*
import ru.monica.wear.storage.WearRepository
import ru.monica.wear.steam.SteamController
import ru.monica.wear.steam.importer.SteamMaFileParser
import ru.monica.wear.sync.AndroidVaultProjection
import ru.monica.wear.ui.*
import java.io.File

class CodePresentationTest {
    @get:Rule val rule=createComposeRule()
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var root: File
    private lateinit var repository: WearRepository
    private lateinit var previousLocale: java.util.Locale
    private val example=AuthenticatorEntry("synthetic","Example","watch@example.test","GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")
    @Before fun prepare() {
        previousLocale=java.util.Locale.getDefault(); java.util.Locale.setDefault(java.util.Locale.ENGLISH)
        root=File(context.cacheDir,"code-visual-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        repository=WearRepository(object: ContextWrapper(context) { override fun getNoBackupFilesDir()=root })
        runBlocking { repository.load() }
    }
    @After fun finish() { java.util.Locale.setDefault(previousLocale); rule.mainClock.autoAdvance=true; root.deleteRecursively() }
    private fun mount(entry: AuthenticatorEntry=example, hidden: Boolean=false) {
        rule.setContent {
            val scope=rememberCoroutineScope()
            val actions=remember { UiActions(scope,{true}) }
            CompositionLocalProvider(LocalActions provides actions) {
                MaterialTheme { AppScaffold {
                    OtpDetail(entry,WearState(hiddenCodes=hidden),repository,{}, {})
                } }
            }
        }
    }
    private fun capture(name: String) {
        rule.waitForIdle()
        val scale=context.resources.configuration.fontScale
        val folder=File(context.getExternalFilesDir(null),"verification").apply { mkdirs() }
        File(folder,"$name-${if(scale>1.1f)"large" else "normal"}.png").outputStream().use {
            rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)
        }
    }
    private fun assertDigitsFit() {
        val layouts=mutableListOf<TextLayoutResult>()
        rule.onNodeWithTag("code-digits").assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue(layouts.isNotEmpty())
        layouts.forEach { assertFalse("Full code must fit without clipping",it.hasVisualOverflow) }
        val bounds=rule.onNodeWithTag("code-digits").fetchSemanticsNode().boundsInRoot
        val viewport=rule.onRoot().fetchSemanticsNode().boundsInRoot
        val center=viewport.center; val radius=minOf(viewport.width,viewport.height)/2
        // Test the rendered glyph bounds, which may be narrower than the full-width Text node.
        val layout=layouts.single()
        // ScalingLazyColumn transforms the whole hero near the circular edge. LayoutResult
        // contains unscaled local coordinates; use its actual rendered scale in root space.
        val scale=bounds.width/layout.size.width
        val left=bounds.left+layout.getLineLeft(0)*scale; val right=bounds.left+layout.getLineRight(0)*scale
        for(x in listOf(left,right)) for(y in listOf(bounds.top,bounds.bottom)) {
            assertTrue("Code must fit the physical circular display",(x-center.x)*(x-center.x)+(y-center.y)*(y-center.y)<=radius*radius)
        }
    }
    @Test fun currentCodeAndMorphTimerFitRoundDisplay() {
        mount(); assertDigitsFit()
        rule.onNodeWithTag("code-title").assertIsDisplayed().assertTextEquals("Example")
        rule.onNodeWithTag("code-next").assertIsDisplayed().assertTextContains("Next ", substring = true)
        rule.onNodeWithTag("code-countdown").assertIsDisplayed()
        capture("code-hero")
    }
    @Test fun expressiveMotionUsesSeveralDistinctNativeShapes() {
        rule.mainClock.autoAdvance=false
        mount()
        val folder=File(context.getExternalFilesDir(null),"verification/motion").apply { mkdirs() }
        val hashes=mutableSetOf<Int>()
        repeat(32) { frame ->
            rule.mainClock.advanceTimeBy(160)
            Thread.sleep(160) // Google's shape cadence also uses a real coroutine delay.
            val bitmap=rule.onRoot().captureToImage().asAndroidBitmap()
            File(folder,"frame-%02d.png".format(frame)).outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG,100,it)
            }
            val region=rule.onNodeWithTag("code-countdown").captureToImage().asAndroidBitmap()
            val pixels=IntArray(region.width*region.height)
            region.getPixels(pixels,0,region.width,0,0,region.width,region.height)
            hashes+=pixels.contentHashCode()
        }
        assertTrue("The native Expressive indicator must change its rendered shape",hashes.size>8)
    }
    @Test fun tenDigitCodeFitsAtUserFontScale() {
        mount(example.copy(digits=10)); assertDigitsFit(); capture("code-ten-digit")
    }
    @Test fun eightDigitCodeFitsAtUserFontScale() {
        mount(example.copy(digits=8)); assertDigitsFit(); capture("code-eight-digit")
    }
    @Test fun invalidParametersHaveNoCountdownOrPlaceholderDigits() {
        mount(example.copy(period=0))
        rule.onNodeWithTag("code-digits").assertTextEquals("—")
        rule.onNodeWithTag("code-countdown").assertDoesNotExist()
    }
    @Test fun countdownMorphStaysSynchronizedWithRemainingTime() {
        fun hashNode(tag: String): Int {
            val bmp = rule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
            val pixels = IntArray(bmp.width * bmp.height)
            bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            return pixels.contentHashCode()
        }
        rule.mainClock.autoAdvance = false
        var remaining by mutableIntStateOf(20)
        rule.setContent {
            MaterialTheme {
                MorphCountdown(remaining = remaining, period = 30, animate = true)
            }
        }
        // Finish the 1-second interpolation slice for remaining = 20 (20/30 -> 19/30).
        rule.mainClock.advanceTimeBy(1_200)
        rule.waitForIdle()
        val settledAt20 = hashNode("code-countdown")
        // Holding remaining fixed must NOT keep morphing independently like an indeterminate spinner.
        rule.mainClock.advanceTimeBy(2_500)
        rule.waitForIdle()
        assertEquals(
            "Countdown shape must stay locked when the countdown does not tick",
            settledAt20,
            hashNode("code-countdown"),
        )
        // Advancing the countdown to another landmark second must morph to a distinct shape.
        rule.runOnIdle { remaining = 10 }
        rule.mainClock.advanceTimeBy(1_200)
        rule.waitForIdle()
        val settledAt10 = hashNode("code-countdown")
        assertNotEquals(
            "Countdown shape must morph in sync when remaining time changes",
            settledAt20,
            settledAt10,
        )
    }
    @Test fun countdownAnnouncesRemainingTimeAndResetsAtTheBoundary() {
        var remaining by mutableIntStateOf(30)
        rule.setContent { MaterialTheme { MorphCountdown(remaining,30) } }
        rule.onNodeWithTag("code-countdown").assertContentDescriptionEquals("Updates in 30s")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,ProgressBarRangeInfo(1f,0f..1f)))
        rule.runOnIdle { remaining=1 }
        rule.onNodeWithTag("code-countdown").assertContentDescriptionEquals("Updates in 1s")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,ProgressBarRangeInfo(1f/30,0f..1f)))
        rule.runOnIdle { remaining=30 }
        rule.onNodeWithTag("code-countdown").assertContentDescriptionEquals("Updates in 30s")
    }
    @Test fun hiddenCodeDoesNotExposeDigitsInTextSemantics() {
        mount(hidden=true)
        rule.onNodeWithTag("code-digits").assertTextEquals("••••••")
        rule.onAllNodesWithText("Next",substring=true).assertCountEquals(0)
        capture("code-hidden")
        // Tapping the dial while hidden reveals the digits and Next code immediately.
        rule.onNodeWithTag("code-dial").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("code-next").assertIsDisplayed()
        assertDigitsFit()
    }
    @Test fun hotpHasNoTimeIndicator() {
        mount(example.copy(type=OtpType.HOTP))
        assertDigitsFit(); rule.onNodeWithTag("code-countdown").assertDoesNotExist()
        rule.onAllNodesWithText("Next",substring=true).assertCountEquals(0)
        capture("code-hotp")
    }
    @Test fun steamGuardUsesTheSameReadableHero() {
        val account=AndroidVaultProjection.account(SteamMaFileParser().parse("""{"account_name":"Watch demo","shared_secret":"MTIzNDU2Nzg5MDEyMzQ1Njc4OTA="}""",allowMissingSteamId=true),1L)
        rule.setContent {
            val scope=rememberCoroutineScope()
            val actions=remember { UiActions(scope,{true}) }
            CompositionLocalProvider(LocalActions provides actions) { MaterialTheme { AppScaffold {
                SteamDetail(account,WearState(),repository,SteamController(repository),{}, {})
            } } }
        }
        capture("steam-hero")
        assertDigitsFit(); rule.onNodeWithTag("code-countdown").assertIsDisplayed()
    }
}
