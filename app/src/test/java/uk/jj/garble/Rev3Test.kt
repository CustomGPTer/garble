// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble

import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import uk.jj.garble.crypto.*
import uk.jj.garble.data.*
import uk.jj.garble.security.*
import java.io.*

class Rev3Test {
    @get:Rule val temp = TemporaryFolder()
    private val disk = hashMapOf<String, ByteArray>()
    private var fail = ""
    private val store = object : RecordStore {
        override fun put(name: String, data: ByteArray) {
            if (name == fail) throw IOException("No space")
            disk[name] = data.clone()
        }
        override fun get(name: String) = disk[name]?.clone()
    }
    private fun reopen() { close(); ContactBook.open(store); GroupBook.open(store); Chats.open(store) }
    @After fun close() { ContactBook.close(); GroupBook.close(); Chats.close() }
    private fun pair(): Contact {
        reopen()
        val me = X25519.generate()
        val other = X25519.generate()
        ContactBook.add(Contact("a", "A", "A", 0, me.privateKey, me.publicKey, other.publicKey, 1, true))
        return Contact("b", "B", "B", 1, other.privateKey, other.publicKey, me.publicKey, 1, true)
    }

    // Use independent legacy vaults to reproduce combinations that new setup rejects.
    private fun legacy(dir: File, pass: String, seal: DeviceSeal = FakeSeal()): Vault {
        val guard = WrongTryGuard(File(dir, "attempts"), { 1L }, { 1L })
        return Vault(dir, seal, guard, listOf(Argon2.Params(8192, 1, 1)), 4).also {
            it.create(pass.toCharArray())
            it.lock()
        }
    }

    @Test fun oldWipeAndMasterOverlapDoesNotEraseUnlockOrCountAnAttempt() {
        val real = legacy(temp.newFolder(), "shared-password")
        val other = legacy(temp.newFolder(), "different")
        var opened = false
        real.addListener { opened = true }
        assertThrows(CredentialUnavailable::class.java) {
            unlockRoute("shared-password".toCharArray(), real, other) { true }
        }
        assertFalse(opened)
        assertFalse(real.isOpen)
        assertEquals(0, real.guard().failures)
        assertTrue(real.isSetUp)
    }

    @Test fun legacyDecoyWinsEveryOverlapWithoutOpeningRealVault() {
        val other = legacy(temp.newFolder(), "shared-password")
        for (pass in listOf("shared-password", "different")) {
            val real = legacy(temp.newFolder(), pass)
            for (wipe in listOf(true, false)) {
                assertEquals(Credential.DECOY, unlockRoute("shared-password".toCharArray(), real, other) { wipe })
                assertEquals(0, real.guard().failures)
                assertFalse(real.isOpen)
            }
        }
    }

    @Test fun distinctActionsAndOrdinaryUnlockStillWork() {
        val real = legacy(temp.newFolder(), "main-password")
        val other = legacy(temp.newFolder(), "decoy-password")
        fun route(pass: String) = unlockRoute(pass.toCharArray(), real, other) { it.contentEquals("wipe-password".toCharArray()) }
        assertEquals(Credential.WIPE, route("wipe-password"))
        assertEquals(Credential.DECOY, route("decoy-password"))
        assertEquals(Credential.MASTER, route("main-password"))
        assertEquals(Credential.MASTER, route("wrong-password"))
        assertFalse(real.isOpen)
        assertEquals(0, real.guard().failures)
        assertThrows(Vault.WrongPassword::class.java) { real.unlock("wrong-password".toCharArray()) {} }
        assertEquals(1, real.guard().failures)
        real.unlock("main-password".toCharArray()) {}
        assertTrue(real.isOpen)
    }

    @Test fun absentSpecialPinsDoNotDoubleCheckMaster() {
        var checks = 0
        val chip = FakeSeal()
        val counting = object : DeviceSeal by chip {
            override fun open(sealed: ByteArray): ByteArray { checks++; return chip.open(sealed) }
        }
        val real = legacy(temp.newFolder(), "main-password", counting)
        val other = Vault(temp.newFolder(), FakeSeal(), NoGuard())
        val pw = "main-password".toCharArray()
        assertEquals(Credential.MASTER, unlockRoute(pw, real, other) { false })
        assertEquals(0, checks)
        real.unlock(pw) {}
        assertEquals(1, checks)
    }

    @Test fun unreadableDecoyPreventsMasterAndWipeFallback() {
        val real = legacy(temp.newFolder(), "main-password")
        val dir = temp.newFolder()
        val chip = FakeSeal()
        val other = legacy(dir, "other", chip)
        fun blocked() {
            for (wipe in listOf(false, true)) {
                assertThrows(CredentialUnavailable::class.java) {
                    unlockRoute("main-password".toCharArray(), real, other) { wipe }
                }
            }
            assertEquals(0, real.guard().failures)
            assertFalse(real.isOpen)
        }
        chip.forget()
        blocked()
        File(dir, "vault.key").writeText("truncated")
        blocked()
        assertTrue(File(dir, "vault.key").delete())
        blocked() // residual check file means enrolment was interrupted or damaged
    }

    @Test fun unavailableMasterOrWipeRecordCannotAuthoriseEraseOrOverwrite() {
        val chip = FakeSeal()
        val real = legacy(temp.newFolder(), "main-password", chip)
        val other = legacy(temp.newFolder(), "other")
        val pw = "new-password".toCharArray()
        assertThrows(CredentialUnavailable::class.java) { unlockRoute(pw, real, other) { throw IOException() } }
        assertThrows(IllegalStateException::class.java) { requireDistinct(Credential.MASTER, pw, real, other) { throw IOException() } }
        chip.forget()
        assertThrows(CredentialUnavailable::class.java) { unlockRoute(pw, real, other) { true } }
        assertThrows(IllegalStateException::class.java) { requireDistinct(Credential.WIPE, pw, real, other) { false } }
        assertEquals(Credential.DECOY, unlockRoute("other".toCharArray(), real, other) { true })
        assertFalse(real.isOpen)
    }

    @Test fun unreadableDecoyLeavesCurrentMasterIntactOnChange() {
        val chip = FakeSeal()
        val other = legacy(temp.newFolder(), "decoy", chip)
        lateinit var real: Vault
        real = Vault(temp.newFolder(), FakeSeal(), NoGuard(), listOf(Argon2.Params(8192, 1, 1))) {
            requireDistinct(Credential.MASTER, it, real, other) { false }
        }
        real.create("current-password".toCharArray())
        chip.forget()
        assertThrows(IllegalStateException::class.java) {
            real.changePassword("current-password".toCharArray(), "new-password".toCharArray()) {}
        }
        assertTrue(real.matchesPassword("current-password".toCharArray()))
    }

    @Test fun reservationsBothWays() {
        lateinit var main: Vault
        lateinit var other: Vault
        var wipe = ""
        fun checkFor(role: Credential, pass: CharArray) = requireDistinct(role, pass, main, other) { it.contentEquals(wipe.toCharArray()) }
        val params = listOf(Argon2.Params(8192, 1, 1))
        main = Vault(temp.newFolder(), FakeSeal(), NoGuard(), params, 8) { checkFor(Credential.MASTER, it) }
        other = Vault(temp.newFolder(), FakeSeal(), NoGuard(), params, 4) { checkFor(Credential.DECOY, it) }
        fun reserved(fn: () -> Unit) { assertThrows(IllegalArgumentException::class.java) { fn() } }
        val old = "Master-temporary-1"
        val d = "Other-temporary-2"
        val w = "Third-temporary-3"
        main.create(old.toCharArray())
        reserved { other.create(old.toCharArray()) }
        reserved { checkFor(Credential.WIPE, old.toCharArray()) }
        other.create(d.toCharArray())
        reserved { checkFor(Credential.WIPE, d.toCharArray()) }
        wipe = w
        reserved { main.changePassword(old.toCharArray(), d.toCharArray()) {} }
        reserved { main.changePassword(old.toCharArray(), w.toCharArray()) {} }
        reserved { other.changePassword(d.toCharArray(), w.toCharArray()) {} }
        reserved { other.changePassword(d.toCharArray(), old.toCharArray()) {} }
        assertTrue(main.matchesPassword(old.toCharArray()))
        assertTrue(other.matchesPassword(d.toCharArray()))
        other.erase()
        reserved { other.create(w.toCharArray()) }
        assertFalse(other.isSetUp)
        assertTrue(main.matchesPassword(old.toCharArray()))
        main.changePassword(old.toCharArray(), "Different-master-4".toCharArray()) {}
    }
    @Test fun interruptedBatchRollsBackNewAndOldRecords() {
        val dir = temp.newFolder()
        val old = File(dir, "a".repeat(64) + ".rec")
        val fresh = File(dir, "b".repeat(64) + ".rec")
        old.writeText("first")
        assertThrows(IOException::class.java) {
            RecordBatch(dir).commit(listOf(old, fresh)) {
                atomicWrite(old, "replacement".toByteArray())
                atomicWrite(fresh, "fresh".toByteArray())
                throw IOException("No space")
            }
        }
        assertEquals("first", old.readText())
        assertFalse(fresh.exists())
        val undo = File(dir, ".undo").apply { mkdirs() }
        old.copyTo(File(undo, old.name))
        File(undo,".active").createNewFile()
        atomicWrite(old,"interrupted".toByteArray())
        RecordBatch(dir).recover()
        assertEquals("first", old.readText())
        RecordBatch(dir).commit(listOf(old)) { atomicWrite(old, "success".toByteArray()) }
        assertEquals("success", old.readText())
    }
    @Test fun failedReceiptCanBeRetriedAfterUnlock() {
        val msg = GarbleCodec.seal(pair(), Payload("hello", 1)).first
        fail = "seen"
        assertEquals(Decrypted.StorageError, Messenger.receive(msg))
        fail = ""
        reopen()
        assertEquals("hello", (Messenger.receive(msg) as Decrypted.Read).message.text)
        assertEquals(1, Chats.messages("a").size)
    }
    @Test fun unreadableHistoryLeavesMessageUnconsumed() {
        val msg = GarbleCodec.seal(pair(), Payload("hello", 1)).first
        disk["chat-a"] = byteArrayOf(1)
        assertEquals(Decrypted.StorageError, Messenger.receive(msg))
        assertArrayEquals(byteArrayOf(1), disk["chat-a"])
        disk.remove("chat-a")
        reopen()
        assertTrue((Messenger.receive(msg) as Decrypted.Read).firstTime)
    }
    @Test fun longRestorePersists() {
        reopen()
        Chats.restore(mapOf("a" to (1..5001).map { ChatMessage("m$it", false, "message", it.toLong()) }))
        reopen()
        assertEquals(5001, Chats.messages("a").size)
        assertEquals("m1", Chats.allChats().getValue("a").first().id)
    }
    @Test fun lastExpiryInvalidatesObservers() {
        reopen()
        val m = ChatMessage("a", false, "data", 1, 2)
        assertTrue(m.expired(2))
        Chats.add("a", m, true)
        val before = Chats.changes.value
        assertTrue(Chats.messages("a").isEmpty())
        assertTrue(Chats.changes.value > before)
        assertTrue(Chats.allChats().isEmpty())
    }
    @Test fun restoredPracticeRetainsHistoryAndCanReply() {
        reopen()
        val original = Messenger.createPractice(store)
        Messenger.send(original.id, "before")
        disk.remove("practice-partner-" + original.id)
        reopen()
        assertTrue(Messenger.ensurePractice(store, original.id))
        assertFalse(Messenger.ensurePractice(store, original.id))
        assertTrue(Messenger.receive(Messenger.practiceReply(store, original.id)) is Decrypted.Read)
        assertEquals("before", Chats.messages(original.id).first().text)
    }
    @Test fun sameNameFilesAndRetry() {
        var sender = pair()
        val dir = temp.newFolder()
        fun photo(data: String, once: Boolean = false): ByteArray {
            val out = ByteArrayOutputStream()
            sender = FileCodec.seal(sender, FileCodec.Meta("photo.jpg", 0, "image/jpeg", 1, readOnce = once), data.byteInputStream(), out).first
            return out.toByteArray()
        }
        val a = photo("hello")
        val b = photo("there")
        assertFalse(FileCodec.looksLikeContainer(byteArrayOf(2, 0, 1).inputStream()))
        assertFalse(FileCodec.looksLikeContainer(a.copyOf(a.size - 1).inputStream()))
        assertTrue(FileCodec.looksLikeContainer(a.inputStream()))
        val first = Messenger.receiveFile(a.inputStream(), dir) as Decrypted.FileRead
        val second = Messenger.receiveFile(b.inputStream(), dir) as Decrypted.FileRead
        assertNotEquals(first.file, second.file)
        assertEquals("hello", first.file.readText())
        assertEquals("there", second.file.readText())
        assertEquals(first, Messenger.receiveFile(a.inputStream(), dir))
        Chats.releaseFile(first.message.id)
        assertTrue(Messenger.receiveFile(a.inputStream(), dir) is Decrypted.Gone)
        val once = photo("read once", true)
        assertTrue(Messenger.receiveFile(once.inputStream(), dir) is Decrypted.FileRead)
        assertTrue(Messenger.receiveFile(once.inputStream(), dir) is Decrypted.Gone)
    }
    @Test fun outputClosesEvenOnIncompleteFile() {
        val from = pair()
        val out = ByteArrayOutputStream()
        FileCodec.seal(from, FileCodec.Meta("doc", 2, "text/plain", 1), "hi".byteInputStream(), out)
        for (bytes in listOf(out.toByteArray(), out.toByteArray().copyOf(out.size() - 1))) {
            var closed = false
            FileCodec.open(bytes.inputStream(), ContactBook.contacts.value) { _, _ -> object : ByteArrayOutputStream() {
                override fun close() { closed = true; super.close() }
            } }
            assertTrue(closed)
        }
    }
}
