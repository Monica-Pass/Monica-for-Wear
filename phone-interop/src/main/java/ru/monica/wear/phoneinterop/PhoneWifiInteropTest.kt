@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")
package ru.monica.wear.phoneinterop

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import takagi.ru.monica.data.*
import takagi.ru.monica.lansync.*
import takagi.ru.monica.security.SecurityManager
import takagi.ru.monica.security.SessionManager
import takagi.ru.monica.steam.data.SteamDatabase
import takagi.ru.monica.steam.data.SteamAccountRepository
import takagi.ru.monica.steam.importer.SteamMaFileParser
import java.io.File

/** Runs inside the installed Android app. Only isolated in-memory DBs and named test prefs. */
class PhoneWifiInteropTest {
    @Test fun serveActualAndroidCoordinator() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir,"wear-wifi-interop").apply { mkdirs() }
        val command = File(root,"command"); command.delete()
        val db = Room.inMemoryDatabaseBuilder(context,PasswordDatabase::class.java).build()
        val steam = Room.inMemoryDatabaseBuilder(context,SteamDatabase::class.java).build()
        val security = SecurityManager(context)
        val prefsName = "wear-wifi-interop"
        context.deleteSharedPreferences(prefsName)
        val store = DeviceSyncPreferenceStore(context,security,prefsName)
        val args=InstrumentationRegistry.getArguments()
        store.save(DeviceSyncPreferences(deviceId=args.getString("phoneDeviceId") ?: "z-phone-wifi"))
        val preparationDelay=args.getString("preparationDelayMs")?.toLong() ?: 2500L
        val provider = DevicePasswordSyncProvider(context,security,store,db,File(root,"replica"),steam)
        val constructor = DeviceSyncCoordinator::class.java.getDeclaredConstructor(android.content.Context::class.java)
        constructor.isAccessible = true
        val coordinator = constructor.newInstance(context)
        fun inject(name: String,value: Any) { coordinator.javaClass.getDeclaredField(name).apply { isAccessible=true }.set(coordinator,value) }
        inject("store\$delegate",lazy { store }); inject("dataProvider",lazy { provider })
        val states = mutableListOf<String>()
        val observer = launch { coordinator.state.collect { state ->
            val diagnostic = "${state.phase}|${state.error.orEmpty()}|${state.failureStage}|${state.peers.map { it.status }}"
            if (states.lastOrNull()!=diagnostic) { states+=diagnostic; File(root,"phases").writeText(states.joinToString("\n")) }
        } }
        val secret="GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
        try {
            SessionManager.markUnlocked(); coordinator.setAppVisible(true)
            val folder=db.categoryDao().insert(Category(name="WiFi interop"))
            suspend fun otp(title: String,type: String="TOTP",digits: Int=6,algorithm: String="SHA1",period: Int=30,counter: Int=0): Long {
                val raw=JSONObject().put("secret",secret).put("issuer",title).put("accountName","wifi@example.test")
                    .put("otpType",type).put("digits",digits).put("algorithm",algorithm).put("period",period).put("counter",counter)
                    .put("link","https://example.test/otp").put("associatedApp","org.example.wifi")
                return db.secureItemDao().insertItem(SecureItem(itemType=ItemType.TOTP,title=title,itemData=security.encryptData(raw.toString()),
                    notes="Synthetic WiFi notes",categoryId=folder,isFavorite=true))
            }
            val first=otp("WiFi RFC6238"); otp("WiFi SHA256","TOTP",8,"SHA256",60); otp("WiFi HOTP","HOTP",counter=7)
            db.passwordEntryDao().insertPasswordEntry(PasswordEntry(title="WiFi Login OTP",username="wifi-login",website="https://example.test",
                password=security.encryptData("MUST-NOT-REACH-WATCH"),authenticatorKey=security.encryptData("JBSWY3DPEHPK3PXP")))
            val repository=SteamAccountRepository(steam.steamAccountDao(),security)
            val raw=JSONObject().put("steamid","76561198000000000").put("account_name","wifi_full")
                .put("shared_secret","MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=").put("identity_secret","MTIzNDU2Nzg5MDEyMzQ1Njc4OTA=")
                .put("device_id","android:wifi-fixture").put("revocation_code","R00000").put("token_gid","123456")
                .put("access_token","synthetic-access").put("refresh_token","synthetic-refresh").put("future_field","preserved")
            val steamId=repository.upsertFromMaFile(SteamMaFileParser().parse(raw.toString()))
            repository.moveToCategory(steamId,folder)
            File(root,"status").writeText("ready")
            var last=""
            withTimeout(600_000) { while(true) {
                val next=command.takeIf { it.exists() }?.readText()?.trim().orEmpty()
                if(next.isBlank() || next==last) { delay(100); continue }
                last=next
                when {
                    next.startsWith("monica-lan:") -> { coordinator.pair(next); File(root,"status").writeText("pair-requested") }
                    next=="update" -> {
                        val item=requireNotNull(db.secureItemDao().getItemById(first))
                        db.secureItemDao().updateItem(item.copy(notes="Updated over WiFi",updatedAt=java.util.Date()))
                        delay(preparationDelay); coordinator.syncNow(); File(root,"status").writeText("updated")
                    }
                    next=="delete" -> { db.secureItemDao().softDelete(first); delay(preparationDelay); coordinator.syncNow(); File(root,"status").writeText("deleted") }
                    next.startsWith("sync") -> { delay(preparationDelay); coordinator.syncNow(); File(root,"status").writeText(next) }
                    next=="stop" -> break
                }
                // Cancellation during the watch review intentionally closes the TCP
                // connection. A later syncNow clears that transient sender error.
            } }
            assertEquals(1,store.load().peers.size)
            assertTrue(store.load().peers.single().lastSyncedAt>0)
            assertNull("Final Android sync must finish successfully",coordinator.state.value.error)
            File(root,"result").writeText("PASS: Android production coordinator; isolated Room/Steam, encrypted preferences and native TCP")
        } finally {
            coordinator.setAppVisible(false)
            coordinator.javaClass.getDeclaredField("scope").apply { isAccessible=true }.get(coordinator).let { (it as CoroutineScope).cancel() }
            observer.cancel(); delay(500); provider.pause(); db.close(); steam.close()
            context.deleteSharedPreferences(prefsName); File(root,"replica").deleteRecursively()
            command.delete()
            SessionManager.markLocked()
        }
    }
}
