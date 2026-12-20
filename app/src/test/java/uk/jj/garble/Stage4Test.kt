// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import uk.jj.garble.crypto.FileCodec
import uk.jj.garble.crypto.GarbleCodec
import uk.jj.garble.crypto.GarbleCodec.Opened
import uk.jj.garble.crypto.Payload
import uk.jj.garble.crypto.Style
import uk.jj.garble.crypto.X25519
import uk.jj.garble.data.Backup
import uk.jj.garble.data.ChatMessage
import uk.jj.garble.data.Contact
import uk.jj.garble.data.Group
import uk.jj.garble.security.Argon2
import uk.jj.garble.security.NoGuard
import uk.jj.garble.security.Vault
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom

class Stage4Test {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var alice: Contact
    private lateinit var bob: Contact

    @Before fun pair() {
        val a = X25519.generate(); val b = X25519.generate()
        alice = Contact("bob", "Bob", "🦊", 0, a.privateKey, a.publicKey, b.publicKey, 1, true)
        bob = Contact("alice", "Alice", "🦉", 1, b.privateKey, b.publicKey, a.publicKey, 1, true)
    }

    @Test fun wordsStyleRoundTripInsideText() {
        val (g, next) = GarbleCodec.seal(alice, Payload("meet at the bridge", 5), Style.WORDS); alice = next
        assertFalse(g.contains("gx1"))
        assertTrue(g.split(Regex("\\s+")).size > 100)
        val (o, _) = GarbleCodec.open("Look at this list:\n$g\nok?", listOf(bob))
        assertEquals("meet at the bridge", (o as Opened.Message).payload.text)
    }

    @Test fun codeAndWordsGiveSameId() {
        val (raw, _) = GarbleCodec.sealRaw(alice, Payload("x", 1))
        val a = GarbleCodec.candidates(GarbleCodec.render(raw, Style.CODE)).first()
        val b = GarbleCodec.candidates(GarbleCodec.render(raw, Style.WORDS)).first()
        assertEquals(GarbleCodec.idOf(a), GarbleCodec.idOf(b))
    }

    @Test fun groupMessagesForEveryMember() {
        val g = Group.create("Family", "🏠", 2)
        val joinedByBob = Group.parseJoin(Group.joinCode(g))
        val joinedByCarol = Group.parseJoin(Group.joinCode(g))
        assertEquals(g.id, joinedByBob.id); assertEquals("Family", joinedByBob.name); assertEquals("🏠", joinedByBob.emoji)
        val garble = GarbleCodec.sealGroup(g, "Mum", Payload("Dinner at 6", 9))
        for (member in listOf(joinedByBob, joinedByCarol)) {
            val o = GarbleCodec.open(garble, emptyList(), listOf(member)).first as Opened.Message
            assertEquals("Dinner at 6", o.payload.text); assertEquals("Mum", o.senderName); assertEquals(g.memberId, o.senderId)
        }
        assertTrue(GarbleCodec.open(garble, emptyList(), listOf(g)).first is Opened.Mine)
        val other = Group.create("Work", "💼", 1)
        assertEquals(Opened.NotForYou, GarbleCodec.open(garble, emptyList(), listOf(other)).first)
        try { Group.parseJoin(Group.joinCode(g).dropLast(3) + "AAA"); fail() } catch (_: IllegalArgumentException) { }
    }

    private fun fileRoundTrip(size: Int): ByteArray {
        val data = ByteArray(size).also { SecureRandom().nextBytes(it) }
        val out = ByteArrayOutputStream()
        val (next, _) = FileCodec.seal(alice, FileCodec.Meta("photo.jpg", size.toLong(), "image/jpeg", 7), ByteArrayInputStream(data), out); alice = next
        return out.toByteArray().also { enc ->
            val back = ByteArrayOutputStream()
            val r = FileCodec.open(ByteArrayInputStream(enc), listOf(bob)) { _, meta -> assertEquals("photo.jpg", meta.name); back }
            assertTrue(r is FileCodec.Result.Opened)
            bob = (r as FileCodec.Result.Opened).next
            assertArrayEquals(data, back.toByteArray())
        }
    }

    @Test fun filesOfManySizes() { for (n in listOf(0, 1, FileCodec.CHUNK - 1, FileCodec.CHUNK, FileCodec.CHUNK + 1, 2 * FileCodec.CHUNK + 12345)) fileRoundTrip(n) }

    @Test fun fileTamperingAndCuttingRefused() {
        val data = ByteArray(FileCodec.CHUNK * 2 + 500).also { SecureRandom().nextBytes(it) }
        val out = ByteArrayOutputStream()
        val (next, _) = FileCodec.seal(alice, FileCodec.Meta("doc.pdf", data.size.toLong(), "application/pdf", 7), ByteArrayInputStream(data), out); alice = next
        val enc = out.toByteArray()
        fun tryOpen(b: ByteArray) = FileCodec.open(ByteArrayInputStream(b), listOf(bob)) { _, _ -> ByteArrayOutputStream() }
        val flipped = enc.clone(); flipped[enc.size / 2] = (flipped[enc.size / 2].toInt() xor 1).toByte()
        assertEquals(FileCodec.Result.Damaged, tryOpen(flipped))
        // Cut off the last chunk exactly at a chunk boundary
        val firstTwo = enc.size - (4 + 500 + 16)
        assertEquals(FileCodec.Result.Damaged, tryOpen(enc.copyOfRange(0, firstTwo)))
        // The intact file still opens (failed attempts didn't use up the key)
        assertTrue(tryOpen(enc) is FileCodec.Result.Opened)
        // Sender recognises own file
        assertTrue(FileCodec.open(ByteArrayInputStream(enc), listOf(alice)) { _, _ -> null } is FileCodec.Result.Mine)
    }

    @Test fun backupRoundTripAndSkipAhead() {
        Backup.kdf = Argon2.Params(8192, 1, 1)
        repeat(3) { val (g, n) = GarbleCodec.seal(alice, Payload("m$it", 1)); alice = n; bob = GarbleCodec.open(g, listOf(bob)).second!! }
        val chats = mapOf("bob" to listOf(ChatMessage("id1", true, "hello", 1)))
        val file = Backup.write(Backup.Contents("Jon", listOf(alice), listOf(Group.create("G", "⭐", 0)), chats), "backup pass".toCharArray())
        try { Backup.read(file, "wrong pass".toCharArray()); fail() } catch (_: Backup.WrongPassword) { }
        val back = Backup.read(file, "backup pass".toCharArray())
        assertEquals("Jon", back.myName); assertEquals(1, back.contacts.size); assertEquals("hello", back.chats["bob"]!!.first().text)
        // The original phone sends one more message after the backup was made…
        val (lost, n2) = GarbleCodec.seal(alice, Payload("sent after backup", 1)); alice = n2
        bob = GarbleCodec.open(lost, listOf(bob)).second!!
        // …then the restored copy sends: thanks to the skip it doesn't reuse that message number.
        var restored = Backup.skipAhead(back.contacts.first())
        val (fromRestored, n3) = GarbleCodec.seal(restored, Payload("from restored phone", 1)); restored = n3
        val o = GarbleCodec.open(fromRestored, listOf(bob)).first
        assertEquals("from restored phone", (o as Opened.Message).payload.text)
        try { Backup.read("nope".toByteArray(), "x".toCharArray()); fail() } catch (_: Backup.NotABackup) { }
    }

    @Test fun decoyVaultRules() {
        val dir = tmp.newFolder()
        val decoy = Vault(dir, FakeSeal(), NoGuard(), listOf(Argon2.Params(8192, 1, 1)), minPassword = 4)
        decoy.create("4471".toCharArray()); decoy.lock()
        assertTrue(decoy.wouldOpen("4471".toCharArray()))
        assertFalse(decoy.wouldOpen("1234".toCharArray()))
        repeat(20) { try { decoy.unlock("0000".toCharArray()) {} } catch (_: Vault.WrongPassword) { } }
        decoy.unlock("4471".toCharArray()) {} // never locked out
        assertTrue(decoy.isOpen)
        assertTrue(decoy.matchesPassword("4471".toCharArray()))
    }
}
