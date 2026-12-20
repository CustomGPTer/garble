// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import uk.jj.garble.crypto.FileCodec
import uk.jj.garble.crypto.GarbleCodec
import uk.jj.garble.crypto.Payload
import uk.jj.garble.crypto.X25519
import uk.jj.garble.data.ChatMessage
import uk.jj.garble.data.Chats
import uk.jj.garble.data.Contact
import uk.jj.garble.data.ContactBook
import uk.jj.garble.data.Decrypted
import uk.jj.garble.data.Group
import uk.jj.garble.data.GroupBook
import uk.jj.garble.data.Messenger
import uk.jj.garble.data.RecordStore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom

/** Checks for the fixes in 1.0.1. */
class Rev1Test {
    private val mem = HashMap<String, ByteArray>()
    private val store = object : RecordStore {
        override fun put(name: String, data: ByteArray) { mem[name] = data.clone() }
        override fun get(name: String) = mem[name]?.clone()
    }
    private lateinit var alice: Contact
    private lateinit var bob: Contact

    @Before fun setUp() {
        val a = X25519.generate(); val b = X25519.generate()
        alice = Contact("bob", "Bob", "🦊", 0, a.privateKey, a.publicKey, b.publicKey, 1, true)
        bob = Contact("alice", "Alice", "🦉", 1, b.privateKey, b.publicKey, a.publicKey, 1, true)
    }
    @After fun tearDown() { ContactBook.close(); GroupBook.close(); Chats.close() }

    /** Some apps don't report a file's size (0 or -1 reaches the sender). The file must still open. */
    @Test fun fileWithUnknownSizeOpens() {
        for (reported in listOf(0L, 5L, 99_999_999L)) {
            val data = ByteArray(FileCodec.CHUNK + 777).also { SecureRandom().nextBytes(it) }
            val out = ByteArrayOutputStream()
            val (next, _) = FileCodec.seal(alice, FileCodec.Meta("clip.mp4", reported, "video/mp4", 7), ByteArrayInputStream(data), out); alice = next
            val back = ByteArrayOutputStream()
            val r = FileCodec.open(ByteArrayInputStream(out.toByteArray()), listOf(bob)) { _, _ -> back }
            assertTrue("reported $reported", r is FileCodec.Result.Opened)
            r as FileCodec.Result.Opened; bob = r.next
            assertEquals(data.size.toLong(), r.meta.size)
            assertArrayEquals(data, back.toByteArray())
        }
    }

    @Test fun groupMessagesHaveTheSameLengthLimit() {
        GroupBook.open(store); Chats.open(store)
        val g = Group.create("Team", "⭐", 0); GroupBook.add(g)
        try { Messenger.send(g.threadId, "x".repeat(GarbleCodec.MAX_TEXT + 1)); fail() } catch (_: IllegalArgumentException) { }
        val ok = Messenger.send(g.threadId, "x".repeat(GarbleCodec.MAX_TEXT))
        assertTrue(GarbleCodec.contains(ok))
    }

    @Test fun messageExpiredBeforeOpeningIsNotShown() {
        ContactBook.open(store); Chats.open(store); ContactBook.add(bob)
        val sentAt = System.currentTimeMillis() - 120_000
        val (late, n1) = GarbleCodec.seal(alice, Payload("gone already", sentAt, expiresInSec = 60)); alice = n1
        val r = Messenger.receive(late)
        assertTrue(r is Decrypted.Expired)
        assertTrue(Chats.messages("alice").isEmpty())
        // The key was used up as normal, so the next message still opens.
        val (fresh, n2) = GarbleCodec.seal(alice, Payload("still here", System.currentTimeMillis(), expiresInSec = 60)); alice = n2
        val r2 = Messenger.receive(fresh)
        assertEquals("still here", (r2 as Decrypted.Read).message.text)
        assertFalse(Messenger.receive(late) is Decrypted.Read)
    }

    @Test fun restoreAddsInOneGoWithoutDuplicates() {
        Chats.open(store)
        Chats.add("c1", ChatMessage("a", true, "one", 10), true)
        val writes = HashMap<String, Int>()
        val counting = object : RecordStore {
            override fun put(name: String, data: ByteArray) { writes[name] = (writes[name] ?: 0) + 1; store.put(name, data) }
            override fun get(name: String) = store.get(name)
        }
        Chats.close(); Chats.open(counting)
        Chats.restore(mapOf("c1" to (1..300).map { ChatMessage("m$it", false, "msg $it", 10L + it) } + ChatMessage("a", true, "one", 10)))
        assertEquals(301, Chats.messages("c1").size)
        assertEquals("one", Chats.messages("c1").first().text)
        assertEquals(1, writes["seen"]); assertEquals(1, writes.filterKeys { it.startsWith("chat-") }.values.sum())
    }

    @Test fun unreadableContactListIsNeverSavedOver() {
        mem["contacts"] = byteArrayOf(0, 0, 0, 9, 1, 2, 3)
        val before = mem["contacts"]!!.clone()
        try { ContactBook.open(store); fail() } catch (_: Exception) { }
        assertTrue(ContactBook.unreadable)
        try { ContactBook.add(bob); fail() } catch (e: IllegalStateException) { assertTrue(e.message!!.contains("couldn't read")) }
        assertArrayEquals(before, mem["contacts"])
        // Restoring a backup is the way back.
        ContactBook.recover(store); ContactBook.add(bob)
        assertFalse(ContactBook.unreadable); assertEquals(1, ContactBook.contacts.value.size)
    }

    @Test fun unreadableChatIsLeftAlone() {
        Chats.open(store)
        Chats.add("c1", ChatMessage("a", true, "one", 10), true)
        val key = mem.keys.first { it.startsWith("chat-") }
        mem[key] = byteArrayOf(9, 9, 9)
        Chats.close(); Chats.open(store)
        assertTrue(Chats.messages("c1").isEmpty())
        assertTrue(Chats.unreadable)
        Chats.add("c1", ChatMessage("b", false, "two", 11), true)
        assertArrayEquals(byteArrayOf(9, 9, 9), mem[key])
        // A backup restore may replace it.
        Chats.recover(store); Chats.restore(mapOf("c1" to listOf(ChatMessage("a", true, "one", 10))), replaceUnreadable = true)
        assertEquals(1, Chats.messages("c1").size)
    }
}
