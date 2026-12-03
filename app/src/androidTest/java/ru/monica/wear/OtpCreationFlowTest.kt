package ru.monica.wear

import android.content.ContextWrapper
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import ru.monica.wear.storage.WearRepository
import ru.monica.wear.steam.SteamController
import ru.monica.wear.sync.WearLanSync
import ru.monica.wear.ui.WearApp
import java.io.File
import java.util.Locale

/** Exercises the real input Activity and result delivery, without touching the user's vault. */
class OtpCreationFlowTest {
    @get:Rule val rule=createComposeRule()
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val device get()=UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private lateinit var root: File
    private lateinit var repository: WearRepository
    private lateinit var sync: WearLanSync
    private lateinit var previousLocale: Locale

    @Before fun prepare() {
        previousLocale=Locale.getDefault(); Locale.setDefault(Locale.US)
        root=File(context.cacheDir,"otp-creation-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        val isolated=object: ContextWrapper(context) { override fun getNoBackupFilesDir()=root }
        repository=WearRepository(isolated); sync=WearLanSync(context,repository)
        runBlocking { repository.load() }
        val steam=SteamController(repository)
        rule.setContent {
            val state by repository.state.collectAsState()
            MaterialTheme { AppScaffold { state?.let { WearApp(it,repository,sync,steam,{true},{}) } } }
        }
    }
    @After fun finish() { sync.cancel(); root.deleteRecursively(); Locale.setDefault(previousLocale) }

    private fun verticalList(): SemanticsNodeInteraction =
        rule.onAllNodes(hasScrollAction())
            .filterToOne(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))

    private fun click(label: String) {
        verticalList().performScrollToNode(hasText(label) and hasClickAction())
        rule.onNode(hasText(label) and hasClickAction()).performClick()
    }
    private fun enter(label: String,value: String) {
        click(label)
        rule.waitForIdle()
        val field=device.wait(Until.findObject(By.clazz("android.widget.EditText")),10_000)
        if(field==null) {
            val hierarchy=java.io.ByteArrayOutputStream()
            device.dumpWindowHierarchy(hierarchy)
            fail("Input activity must expose an editable field for $label: ${hierarchy.toString(Charsets.UTF_8.name())}")
        }
        field.text=value
        rule.waitForIdle()
        val done=(hasText("Done") or hasText("完成")) and hasClickAction()
        verticalList().performScrollToNode(done)
        Locale.setDefault(Locale.US)
        rule.onNode(done).performClick()
        rule.waitForIdle()
        Locale.setDefault(Locale.US)
    }
    private fun saveAndVerify(issuer: String,account: String) {
        click("Save")
        rule.waitUntil(10_000) { repository.state.value!!.vault.authenticators.size==1 }
        repository.clearMemory()
        runBlocking { repository.load() }
        val entry=repository.state.value!!.vault.authenticators.single()
        assertEquals(issuer,entry.issuer); assertEquals(account,entry.account)
        assertEquals("JBSWY3DPEHPK3PXP",entry.secret)
    }
    @Test fun manualCreationRetainsFieldsAcrossRealInputActivitiesAndPersists() {
        click("Add code")
        enter("Issuer","Synthetic creation")
        enter("Account","watch@example.test")
        enter("Secret","JBSWY3DPEHPK3PXP")
        saveAndVerify("Synthetic creation","watch@example.test")
    }
    @Test fun uriCreationThroughRealInputActivityPersists() {
        click("Add code")
        enter("Import URI or secret","otpauth://totp/Example:watch%40example.test?secret=JBSWY3DPEHPK3PXP&issuer=Example")
        saveAndVerify("Example","watch@example.test")
    }
    @Test fun importingRawSecretKeepsTheNameAndAccountAlreadyEntered() {
        click("Add code")
        enter("Issuer","Synthetic creation")
        enter("Account","watch@example.test")
        enter("Import URI or secret","JBSWY3DPEHPK3PXP")
        saveAndVerify("Synthetic creation","watch@example.test")
    }
    @Test fun blankSecretShowsLocalValidationAndArbitrarySecretSavesLikeAndroid() {
        click("Add code")
        enter("Issuer","Synthetic creation")
        click("Save")
        rule.onNodeWithText("Enter the permanent secret",substring=true).assertExists()
        assertTrue(repository.state.value!!.vault.authenticators.isEmpty())
        click("OK")
        enter("Secret","hello-12345")
        click("Save")
        rule.waitUntil(10_000) { repository.state.value!!.vault.authenticators.size==1 }
        val entry=repository.state.value!!.vault.authenticators.single()
        assertEquals("Synthetic creation",entry.issuer)
        assertEquals("hello-12345",entry.secret)
        assertEquals(6,ru.monica.wear.crypto.OtpGenerator.code(entry,1_700_000_000L).length)
    }
}
