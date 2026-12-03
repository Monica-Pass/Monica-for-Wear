package ru.monica.wear

import android.app.Activity
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.wear.compose.material3.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import ru.monica.wear.model.*
import ru.monica.wear.storage.*
import ru.monica.wear.steam.SteamController
import ru.monica.wear.steam.service.*
import ru.monica.wear.sync.WearLanSync
import ru.monica.wear.ui.*
import java.io.File

class WearImportRecoveryFlowTest {
    @get:Rule val rule=createComposeRule()
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var root: File
    private lateinit var repository: WearRepository
    private lateinit var store: SteamRecoveryStore
    private lateinit var previousLocale: java.util.Locale
    private var sync: WearLanSync?=null
    private val replies=ArrayDeque<String>()
    private val registry=object: ActivityResultRegistry() {
        override fun <I,O> onLaunch(requestCode: Int,contract: ActivityResultContract<I,O>,input: I,options: ActivityOptionsCompat?) {
            dispatchResult(requestCode,Activity.RESULT_OK,Intent().putExtra("value",replies.removeFirst()))
        }
    }
    @Before fun prepare() {
        previousLocale=java.util.Locale.getDefault(); java.util.Locale.setDefault(java.util.Locale.ENGLISH)
        root=File(context.cacheDir,"import-ui-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        val isolated=object: ContextWrapper(context) { override fun getNoBackupFilesDir()=root }
        repository=WearRepository(isolated); store=SteamRecoveryStore(isolated)
        runBlocking { repository.load() }
    }
    @After fun finish() { java.util.Locale.setDefault(previousLocale); sync?.cancel(); root.deleteRecursively() }
    private fun mountApp() {
        val lan=WearLanSync(context,repository); sync=lan; val steam=SteamController(repository)
        rule.setContent {
            val state by repository.state.collectAsState()
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides object: ActivityResultRegistryOwner { override val activityResultRegistry=registry }) {
                MaterialTheme { AppScaffold { state?.let { WearApp(it,repository,lan,steam,{true},{}) } } }
            }
        }
    }
    private fun scroll(label: String): SemanticsNodeInteraction {
        repeat(60) { attempt ->
            val target=rule.onNode(hasText(label) and hasClickAction())
            val bounds=runCatching { target.assertIsDisplayed().fetchSemanticsNode().boundsInRoot }.getOrNull()
            val viewport=rule.onRoot().fetchSemanticsNode().boundsInRoot
            // Partly visible items at a circular edge can disappear as a fling settles.
            // Centre the touch target instead of treating any visible pixel as tappable.
            if(bounds!=null && bounds.center.y in viewport.height*0.22f..viewport.height*0.78f) return target
            val down=if(bounds!=null) bounds.center.y<viewport.height*0.22f else attempt>=30
            rule.onRoot().performTouchInput {
                if(down) swipeDown(startY=centerY-height*0.18f,endY=centerY+height*0.18f)
                else swipeUp(startY=centerY+height*0.18f,endY=centerY-height*0.18f)
            }
            rule.waitForIdle()
        }
        capture("failed-scroll")
        return rule.onNode(hasText(label) and hasClickAction())
    }
    private fun capture(name: String) {
        val folder=File(context.getExternalFilesDir(null),"verification").apply { mkdirs() }
        File(folder,"$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it) }
    }
    @Test fun offlineImportPreviewsAndSavesOnlyAfterConfirmation() {
        mountApp(); scroll("Monica").performClick(); scroll("Steam").performClick()
        scroll("Import files / offline secret").performClick()
        capture("steam-import")
        replies.addLast("MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=")
        scroll("Add offline secret").performClick(); rule.waitForIdle()
        scroll("Parse & preview").performClick()
        scroll("Review & import").performClick()
        rule.runOnIdle { assertTrue(repository.state.value!!.vault.steamAccounts.isEmpty()) }
        scroll("Confirm").performClick()
        rule.waitUntil(10_000) { repository.state.value!!.vault.steamAccounts.size==1 }
        val account=repository.state.value!!.vault.steamAccounts.single()
        assertFalse(account.hasRealSteamId); assertEquals("MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=",account.sharedSecret)
        assertTrue(replies.isEmpty())
        scroll("OK").performClick()
        // The success overlay can close before the swipe-navigation pop animation ends.
        // Scrolling the outgoing importer at that point can re-enter its import action.
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Import Steam").fetchSemanticsNodes().isEmpty() }
        scroll("Steam").performClick()
        // SteamDetail opens on Page 0 (dedicated Guard dial); swipe left to Steam tools.
        rule.onRoot().performTouchInput { swipeLeft(startX = width * 0.85f, endX = width * 0.15f) }
        rule.waitForIdle()
        replies.addLast("76561198000000000")
        scroll("Complete SteamID").performClick()
        scroll("Confirm").performClick()
        rule.waitUntil(10_000) { repository.state.value!!.vault.steamAccounts.single().hasRealSteamId }
        val completed=repository.state.value!!.vault.steamAccounts.single()
        assertEquals(account.id,completed.id); assertEquals(account.sharedSecret,completed.sharedSecret)
        assertFalse(completed.rawSteamGuardJson.contains("monica_missing_steamid"))
    }
    @Test fun manageMovesReviewedSelectionAndPreservesOtherCodes() {
        runBlocking { repository.update { it.copy(vault=it.vault.copy(authenticators=listOf(
            AuthenticatorEntry("a","Example","a@example.test","JBSWY3DPEHPK3PXP"),
            AuthenticatorEntry("b","Other","b@example.test","JBSWY3DPEHPK3PXP")))) } }
        mountApp()
        // With codes present, OtpHub opens on Page 1 (Dial); swipe right to Page 0 (Codes list).
        rule.onRoot().performTouchInput { swipeRight(startX = width * 0.25f, endX = width * 0.85f) }
        rule.waitForIdle()
        scroll("Monica").performClick(); scroll("Manage codes").performClick()
        scroll("☐ Example").performClick(); capture("otp-manage")
        replies.addLast("Watch")
        scroll("Destination folder").performClick(); rule.waitForIdle()
        scroll("Move selected").performClick()
        rule.onNodeWithText("Move these codes?").assertExists()
        scroll("Confirm").performClick()
        rule.waitUntil(10_000) { repository.state.value!!.vault.authenticators.first().folder=="Watch" }
        assertEquals("",repository.state.value!!.vault.authenticators.last().folder)
        assertEquals(mapOf("a" to "Watch"),repository.state.value!!.folderOverrides)
    }
    @Test fun completedRecoveryCanBeSavedFromRoundScreen() {
        val epoch=store.begin()
        store.save(epoch,SteamEnrollmentRecovery(steamId="76561198000000000",userName="Synthetic recovery",kind=SteamEnrollmentKind.Activation,
            stage=SteamEnrollmentStage.Ready,deviceId="android:synthetic",accessToken="synthetic-access",
            guardJson="""{"shared_secret":"MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=","steamid":"76561198000000000","account_name":"synthetic"}"""))
        lateinit var actions: UiActions
        rule.setContent { val scope=rememberCoroutineScope(); actions=remember { UiActions(scope) { true } }
            CompositionLocalProvider(LocalActions provides actions) { MaterialTheme { AppScaffold { SteamRecoveryScreen(repository,store) {} } } }
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Checking encrypted recovery storage…").fetchSemanticsNodes().isEmpty() }
        scroll("Synthetic recovery").performClick(); capture("steam-recovery")
        scroll("Save account").performClick()
        rule.runOnIdle { assertTrue(actions.pending!!.detail.contains("76561198000000000")); actions.accept() }
        rule.waitUntil(10_000) { repository.state.value!!.vault.steamAccounts.size==1 }
        rule.waitUntil(10_000) { store.read().entries.isEmpty() }
    }
}
