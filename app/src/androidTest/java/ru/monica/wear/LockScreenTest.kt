package ru.monica.wear

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.platform.app.InstrumentationRegistry
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import org.junit.*
import org.junit.Assert.*
import ru.monica.wear.ui.LockScreen
import ru.monica.wear.ui.UnlockPhase
import java.io.File
import java.util.Locale

/** Captures the production composable with synthetic lock states, without changing FLAG_SECURE. */
class LockScreenTest {
    @get:Rule val rule=createComposeRule()
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var previousLocale: Locale
    @Before fun prepare() { previousLocale=Locale.getDefault(); Locale.setDefault(Locale.SIMPLIFIED_CHINESE) }
    @After fun finish() { Locale.setDefault(previousLocale) }
    private fun localizedScreen(content: @Composable () -> Unit) {
        val config = Configuration(context.resources.configuration).apply { setLocale(Locale.getDefault()) }
        val localized = context.createConfigurationContext(config)
        rule.setContent {
            CompositionLocalProvider(LocalContext provides localized, LocalConfiguration provides config) {
                MaterialTheme { AppScaffold { content() } }
            }
        }
    }
    private fun mount(secure: Boolean=true,busy: Boolean=false,error: Boolean=false) {
        rule.setContent { MaterialTheme { AppScaffold { LockScreen(secure,if(busy)UnlockPhase.Verifying else if(error)UnlockPhase.ReadFailed else UnlockPhase.Idle,{}, {}) } } }
    }
    private fun capture(name: String) {
        rule.waitForIdle()
        val folder=File(context.getExternalFilesDir(null),"verification").apply { mkdirs() }
        val size=if(context.resources.configuration.fontScale>1.1f)"large" else "normal"
        File(folder,"lock-$name-$size.png").outputStream().use {
            rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)
        }
    }
    private fun assertTextFitsCircle(tag: String) {
        val node=rule.onNodeWithTag(tag,useUnmergedTree=true)
        node.assertIsDisplayed()
        val layouts=mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout=layouts.single()
        assertFalse("Lock text must not truncate",layout.hasVisualOverflow)
        val bounds=node.fetchSemanticsNode().boundsInRoot
        val viewport=rule.onRoot().fetchSemanticsNode().boundsInRoot
        val center=viewport.center; val radius=minOf(viewport.width,viewport.height)/2
        for(line in 0 until layout.lineCount) {
            for(x in listOf(bounds.left+layout.getLineLeft(line),bounds.left+layout.getLineRight(line))) {
                for(y in listOf(bounds.top+layout.getLineTop(line),bounds.top+layout.getLineBottom(line))) {
                    assertTrue("$tag must fit the circular screen",(x-center.x)*(x-center.x)+(y-center.y)*(y-center.y)<=radius*radius)
                }
            }
        }
    }
    @Test fun lockedEntryAndPrimaryActionFitTheRoundScreen() {
        mount()
        assertTextFitsCircle("lock-brand"); assertTextFitsCircle("lock-status")
        if(context.resources.configuration.fontScale>1.1f) rule.onNodeWithTag("lock-action").performScrollTo()
        assertTextFitsCircle("lock-action-label")
        assertTextFitsCircle("lock-method")
        rule.onNodeWithTag("lock-action").assertIsEnabled().assertHeightIsAtLeast(androidx.compose.ui.unit.Dp(64f))
        capture("entry")
    }
    @Test fun verifyingDisablesRepeatRequestsAndShowsTheBusyState() {
        var calls=0
        rule.setContent { MaterialTheme { AppScaffold { LockScreen(true,UnlockPhase.Verifying,{calls++},{calls++}) } } }
        rule.onNodeWithTag("lock-status").assertTextEquals("验证中…")
        rule.onNodeWithTag("lock-action").performScrollTo().assertIsNotEnabled().performClick()
        rule.runOnIdle { assertEquals(0,calls) }
        assertTextFitsCircle("lock-method")
        capture("verifying")
    }
    @Test fun setupHasOneWorkingActionAndUpdatesWhenDeviceBecomesSecure() {
        var secure by mutableStateOf(false)
        var unlocks=0; var setups=0
        localizedScreen { LockScreen(secure,UnlockPhase.Idle,{unlocks++},{setups++}) }
        capture("setup")
        rule.onNodeWithTag("lock-guidance").assertTextEquals("设置 PIN 或图案")
        if (context.resources.configuration.fontScale > 1.1f) rule.onRoot().performTouchInput { swipeUp() }
        assertTextFitsCircle("lock-guidance")
        rule.onNodeWithTag("lock-action").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(1,setups); assertEquals(0,unlocks); secure=true }
        rule.onNodeWithTag("lock-status").assertTextEquals("应用已锁定")
        rule.onNodeWithTag("lock-guidance").assertDoesNotExist()
        rule.onNodeWithTag("lock-action").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(1,unlocks); assertEquals(1,setups) }
    }
    @Test fun readErrorExplainsFilePreservationAndAllowsRetry() {
        var retries=0
        rule.setContent { MaterialTheme { AppScaffold { LockScreen(true,UnlockPhase.ReadFailed,{retries++},{}) } } }
        capture("error")
        rule.onNodeWithTag("lock-guidance").performScrollTo().assertTextContains("原始文件已保留",substring=true)
        capture("error-guidance")
        rule.onNodeWithTag("lock-action").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(1,retries) }
    }
    @Test fun cancellationReturnsToTheLockedAction() {
        var phase by mutableStateOf(UnlockPhase.Idle)
        rule.setContent { MaterialTheme { AppScaffold { LockScreen(true,phase,{phase=UnlockPhase.Verifying},{}) } } }
        rule.onNodeWithTag("lock-action").performScrollTo().performClick()
        rule.onNodeWithTag("lock-action").assertIsNotEnabled()
        rule.runOnIdle { phase=UnlockPhase.Cancelled }
        rule.onNodeWithTag("lock-status").assertTextEquals("应用已锁定")
        rule.onNodeWithTag("lock-action").assertIsEnabled()
        rule.onNodeWithTag("lock-guidance").assertDoesNotExist()
        rule.onNodeWithTag("lock-method",useUnmergedTree=true).assertTextEquals("验证已取消")
        rule.onNodeWithTag("lock-action").performScrollTo()
        assertTextFitsCircle("lock-method")
        capture("cancelled")
    }
    @Test fun openingOnlyShowsDataLoadingAfterCredentialAcceptance() {
        rule.setContent { MaterialTheme { AppScaffold { LockScreen(true,UnlockPhase.Opening,{}, {}) } } }
        rule.onNodeWithTag("lock-status").assertTextEquals("正在打开…")
        rule.onNodeWithTag("lock-action").performScrollTo().assertIsNotEnabled()
        assertTextFitsCircle("lock-method")
        capture("opening")
    }
    @Test fun verificationFailureIsDifferentFromADataReadFailure() {
        localizedScreen { LockScreen(true,UnlockPhase.VerificationFailed,{}, {}) }
        rule.onNodeWithTag("lock-status").assertTextEquals("验证未完成")
        rule.onNodeWithTag("lock-method",useUnmergedTree=true).assertTextEquals("系统锁异常")
        rule.onNodeWithTag("lock-guidance").assertDoesNotExist()
        rule.onNodeWithTag("lock-action").performScrollTo().assertIsEnabled()
        assertTextFitsCircle("lock-method")
        capture("verification-failed")
    }
    @Test fun englishSetupAndVerificationFailureFitTheRoundScreen() {
        Locale.setDefault(Locale.ENGLISH)
        var secure by mutableStateOf(false)
        localizedScreen { LockScreen(secure, if (secure) UnlockPhase.VerificationFailed else UnlockPhase.Idle, {}, {}) }
        if (context.resources.configuration.fontScale > 1.1f) rule.onRoot().performTouchInput { swipeUp() }
        rule.onNodeWithTag("lock-guidance").assertTextEquals("Set a PIN or pattern")
        assertTextFitsCircle("lock-guidance")
        rule.runOnIdle { secure = true }
        rule.onNodeWithTag("lock-action").performScrollTo()
        rule.onNodeWithTag("lock-method", useUnmergedTree = true).assertTextEquals("Lock unavailable")
        assertTextFitsCircle("lock-method")
    }
    @Test fun englishEntryStaysReadable() {
        Locale.setDefault(Locale.ENGLISH)
        mount()
        assertTextFitsCircle("lock-brand"); assertTextFitsCircle("lock-status")
        rule.onNodeWithTag("lock-action").performScrollTo()
        assertTextFitsCircle("lock-action-label"); capture("english")
    }
}
