// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import uk.jj.garble.security.Garble
import uk.jj.garble.security.Prefs
import uk.jj.garble.ui.lock.LockScreen
import uk.jj.garble.ui.main.MainScreen
import uk.jj.garble.ui.main.Tab
import uk.jj.garble.ui.onboarding.CreatePassword
import uk.jj.garble.ui.onboarding.QuickUnlockOffer
import uk.jj.garble.ui.onboarding.Welcome
import uk.jj.garble.ui.opening.OpeningCanvas
import uk.jj.garble.ui.theme.AuroraBackground
import uk.jj.garble.ui.theme.GarbleTheme
import java.io.File
import uk.jj.garble.crypto.Pairing
import uk.jj.garble.crypto.X25519
import uk.jj.garble.data.Contact
import uk.jj.garble.data.ContactBook
import uk.jj.garble.data.RecordStore
import uk.jj.garble.ui.main.Overlay
import uk.jj.garble.ui.pair.PairScreen
import uk.jj.garble.crypto.GarbleCodec
import uk.jj.garble.crypto.Payload
import uk.jj.garble.data.Chats
import uk.jj.garble.data.Messenger
import uk.jj.garble.security.Argon2
import uk.jj.garble.security.Vault
import uk.jj.garble.security.WrongTryGuard
import uk.jj.garble.ui.sheet.SheetContent
import uk.jj.garble.data.Group
import uk.jj.garble.data.GroupBook
import uk.jj.garble.ui.groups.NewGroup
import uk.jj.garble.ui.groups.GroupInfo
import uk.jj.garble.ui.chat.OptionsPanel
import uk.jj.garble.ui.chat.SendOptions
import uk.jj.garble.ui.chat.DecryptedCard
import uk.jj.garble.data.Decrypted
import uk.jj.garble.data.Peer
import uk.jj.garble.ui.theme.AuroraBackground as Aurora

/** A light grey "other app" behind the sheet. */
fun Modifier.androidxBg() = this.background(androidx.compose.ui.graphics.Color(0xFFDDE3EA))

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xxhdpi", application = android.app.Application::class)
class ShotsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val out = File(System.getProperty("shots.dir") ?: "build/shots").apply { mkdirs() }

    private fun shot(name: String, theme: Prefs.Theme = Prefs.Theme.DARK, content: @Composable () -> Unit) {
        Garble.init(ApplicationProvider.getApplicationContext())
        rule.setContent { GarbleTheme(theme) { content() } }
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bmp)) }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        last = bmp
    }
    private var last: Bitmap? = null

    private fun opening(t: Float) = shot("01_opening_${t.toInt()}") { AuroraBackground { OpeningCanvas(time = { t }, modifier = Modifier.fillMaxSize()) } }
    @Test fun opening0300() = opening(300f)
    @Test fun opening0750() = opening(750f)
    @Test fun opening1050() = opening(1050f)
    @Test fun opening1600() = opening(1600f)
    @Test fun opening1900() = opening(1900f)
    @Test fun welcome() = shot("02_welcome") { AuroraBackground { Welcome(null) {} } }
    @Test fun create() = shot("03_create") { AuroraBackground { CreatePassword {} } }
    @Test fun quick() = shot("04_quick") { AuroraBackground { QuickUnlockOffer {} } }
    @Test fun lock() = shot("05_lock") { LockScreen(onErased = {}, autoPrompt = false) }
    @Test fun chats() = shot("06_chats") { MainScreen(Tab.CHATS, {}, {}, {}, {}) }
    @Test fun encrypt() = shot("07_encrypt") { MainScreen(Tab.ENCRYPT, {}, {}, {}, {}) }
    @Test fun decrypt() = shot("08_decrypt") { MainScreen(Tab.DECRYPT, {}, {}, {}, {}) }
    @Test fun contacts() = shot("09_contacts") { MainScreen(Tab.CONTACTS, {}, {}, {}, {}) }
    @Test fun settings() = shot("10_settings") { MainScreen(Tab.SETTINGS, {}, {}, {}, {}) }
    @Test fun lightEncrypt() = shot("11_light_encrypt", Prefs.Theme.LIGHT) { MainScreen(Tab.ENCRYPT, {}, {}, {}, {}) }
    @Test fun lightLock() = shot("12_light_lock", Prefs.Theme.LIGHT) { LockScreen(onErased = {}, autoPrompt = false) }
    private fun people(): List<Contact> {
        val mem = HashMap<String, ByteArray>()
        ContactBook.open(object : RecordStore { override fun put(name: String, data: ByteArray) { mem[name] = data }; override fun get(name: String) = mem[name] })
        val names = listOf("Sarah Whitfield" to "🦊", "Dad" to "🦉", "Lee" to "⚡", "Priya" to "🌙")
        return names.mapIndexed { i, (n, e) ->
            val k = X25519.generate(); val t = X25519.generate()
            Contact(Contact.newId(), n, e, i * 2 + 1, k.privateKey, k.publicKey, t.publicKey, 1766000000000L + i * 86_400_000L, true, blocked = i == 3).also { ContactBook.add(it) }
        }
    }
    /** The QR on screen must scan back to a valid pairing code. */
    @Test fun pairCodes() {
        shot("14_pair_codes") { PairScreen(onClose = {}, onPaired = {}) }
        val bmp = last!!
        val px = IntArray(bmp.width * bmp.height); bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val src = com.google.zxing.RGBLuminanceSource(bmp.width, bmp.height, px)
        val text = com.google.zxing.qrcode.QRCodeReader().decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(src)), mapOf(com.google.zxing.DecodeHintType.TRY_HARDER to true)).text
        org.junit.Assert.assertEquals(32, Pairing.decode(text).publicKey.size)
    }
    @Test fun pairCheck() = shot("15_pair_check") { PairScreen(onClose = {}, onPaired = {}, demoTheirs = Pairing.Code(X25519.generate().publicKey, "Sarah"), startStep = 1) }
    @Test fun pairMismatch() = shot("16_pair_mismatch") { PairScreen(onClose = {}, onPaired = {}, demoTheirs = Pairing.Code(X25519.generate().publicKey, "Sarah"), startStep = 2) }
    @Test fun pairLook() = shot("17_pair_look") { PairScreen(onClose = {}, onPaired = {}, demoTheirs = Pairing.Code(X25519.generate().publicKey, "Sarah Whitfield"), startStep = 3) }
    @Test fun contactsList() { people(); shot("18_contacts") { MainScreen(Tab.CONTACTS, {}, {}, {}, {}) } }
    @Test fun chatsList() { people(); shot("19_chats_list") { MainScreen(Tab.CHATS, {}, {}, {}, {}) } }
    @Test fun contactDetail() { val c = people().first(); shot("20_contact_detail") { MainScreen(Tab.CONTACTS, {}, {}, {}, {}, startOverlay = Overlay.Person(c.id)) } }
    @Test fun encryptWithContacts() { people(); shot("21_encrypt_contacts") { MainScreen(Tab.ENCRYPT, {}, {}, {}, {}) } }
    @Test fun lightPairCheck() = shot("22_light_pair_check", Prefs.Theme.LIGHT) { PairScreen(onClose = {}, onPaired = {}, demoTheirs = Pairing.Code(X25519.generate().publicKey, "Sarah"), startStep = 1) }
    /** Opens a real vault (simulated chip) with Sarah paired, and a short conversation. Returns Sarah's phone's view, for making incoming garble. */
    private fun conversation(): Pair<Contact, Contact> {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dir = File(ctx.noBackupFilesDir, "vault-test").apply { deleteRecursively(); mkdirs() }
        val v = Vault(dir, FakeSeal(), WrongTryGuard(File(dir, "wt"), { 1L }, { 1L }), listOf(Argon2.Params(8192, 1, 1)))
        Garble.useForTests(ctx, v)
        v.create("test passphrase".toCharArray())
        val me = X25519.generate(); val her = X25519.generate()
        val sarah = Contact("sarah", "Sarah Whitfield", "🦊", 1, me.privateKey, me.publicKey, her.publicKey, System.currentTimeMillis() - 86_400_000L, true)
        var herView = Contact("me", "Jon", "🦉", 2, her.privateKey, her.publicKey, me.publicKey, 1, true)
        ContactBook.add(sarah)
        ContactBook.add(Contact("dad", "Dad", "🦉", 3, X25519.generate().privateKey, X25519.generate().publicKey, X25519.generate().publicKey, 1, true))
        fun incoming(t: String) { val (g, n) = GarbleCodec.seal(herView, Payload(t, System.currentTimeMillis())); herView = n; Messenger.receive(g) }
        incoming("Are we still on for Friday?")
        Messenger.send("sarah", "Yes! 7pm at the usual place")
        incoming("Perfect. I'll book the table 👍")
        Messenger.send("sarah", "Bring the tickets, I left mine at work")
        incoming("Got them. See you there")
        return ContactBook.get("sarah")!! to herView
    }
    @Test fun chat() { conversation(); shot("23_chat") { MainScreen(Tab.CHATS, {}, {}, {}, {}, startOverlay = Overlay.Chat("sarah")) } }
    @Test fun chatsWithLast() { conversation(); shot("24_chats_last") { MainScreen(Tab.CHATS, {}, {}, {}, {}) } }
    @Test fun encryptTab() { conversation(); shot("25_encrypt_tab") { MainScreen(Tab.ENCRYPT, {}, {}, {}, {}) } }
    @Test fun sheetEncrypt() { conversation(); shot("26_sheet_encrypt") { androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().androidxBg()) { SheetContent("Running 10 mins late, order me a drink", true, {}, {}, {}, {}) } } }
    @Test fun sheetDecrypt() {
        val (_, her) = conversation()
        val (g, _) = GarbleCodec.seal(her, Payload("The door code is 4471. Delete this after.", System.currentTimeMillis()))
        shot("27_sheet_decrypt") { androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().androidxBg()) { SheetContent("Sarah: $g", false, {}, {}, {}, {}) } }
    }
    @Test fun decryptTabNotForYou() { conversation(); shot("28_decrypt_tab") { MainScreen(Tab.DECRYPT, {}, {}, {}, {}) } }
    private fun family(): Group {
        conversation()
        val g = Group.create("Family", "🏠", 5); GroupBook.add(g)
        val bob = Group.parseJoin(Group.joinCode(g))
        Messenger.receive(uk.jj.garble.crypto.GarbleCodec.sealGroup(bob, "Dad", Payload("Who's picking up Gran on Sunday?", System.currentTimeMillis())))
        Messenger.send(g.threadId, "I can, I'll be there by 11")
        Messenger.receive(uk.jj.garble.crypto.GarbleCodec.sealGroup(Group.parseJoin(Group.joinCode(g)), "Priya", Payload("Thanks! I'll bring dessert 🍰", System.currentTimeMillis())))
        return g
    }
    @Test fun groupChat() { val g = family(); shot("29_group_chat") { MainScreen(Tab.CHATS, {}, {}, {}, {}, startOverlay = Overlay.Chat(g.threadId)) } }
    @Test fun groupCode() { val g = family(); shot("30_group_info") { GroupInfo(g.id) {} } }
    @Test fun contactsWithGroups() { family(); Messenger.createPractice(Garble.store); shot("31_contacts_groups") { MainScreen(Tab.CONTACTS, {}, {}, {}, {}) } }
    @Test fun chatsAll() { family(); shot("32_chats_all") { MainScreen(Tab.CHATS, {}, {}, {}, {}) } }
    @Test fun optionsPanel() { conversation(); shot("33_options") { Aurora { androidx.compose.foundation.layout.Box(Modifier.padding(20.dp)) { OptionsPanel(SendOptions(3600, true, uk.jj.garble.crypto.Style.WORDS)) {} } } } }
    @Config(qualifiers = "w400dp-h2600dp-xxhdpi")
    @Test fun settingsFull() { conversation(); shot("34_settings_more") { MainScreen(Tab.SETTINGS, {}, {}, {}, {}) } }
    @Test fun chatOptionsOpen() { conversation(); shot("38_chat_tray") { MainScreen(Tab.CHATS, {}, {}, {}, {}, startOverlay = Overlay.Chat("sarah")) } }
    @Test fun practiceChat() { conversation(); val c = Messenger.createPractice(Garble.store); shot("35_practice") { MainScreen(Tab.CHATS, {}, {}, {}, {}, startOverlay = Overlay.Chat(c.id)) } }
    @Test fun fileCard() {
        conversation()
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val f = File(ctx.cacheDir, "pic.png"); val bmp = Bitmap.createBitmap(900, 600, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(bmp).apply { drawColor(android.graphics.Color.rgb(30, 120, 160)); drawCircle(450f, 300f, 200f, android.graphics.Paint().apply { color = android.graphics.Color.rgb(255, 200, 80) }) }
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val r = Decrypted.FileRead(Peer.of(ContactBook.get("sarah")!!), uk.jj.garble.data.ChatMessage("x", false, "", System.currentTimeMillis(), fileName = "sunset.png"), f, "image/png")
        shot("36_file_card") { Aurora { androidx.compose.foundation.layout.Box(Modifier.padding(20.dp)) { DecryptedCard(r, onSave = {}) } } }
    }
    @Test fun wordsResult() { conversation(); shot("37_words_garble") { MainScreen(Tab.CHATS, {}, {}, {}, {}, startOverlay = Overlay.Chat("sarah")) } }
    @Test fun expiredCard() { conversation(); val peer = uk.jj.garble.data.Peer.find("sarah")!!; shot("39_expired") { Aurora { androidx.compose.foundation.layout.Box(Modifier.padding(20.dp)) { DecryptedCard(uk.jj.garble.data.Decrypted.Expired(peer)) } } } }
    @Test fun amoledSettings() = shot("13_amoled_settings", Prefs.Theme.AMOLED) { MainScreen(Tab.SETTINGS, {}, {}, {}, {}) }
}
