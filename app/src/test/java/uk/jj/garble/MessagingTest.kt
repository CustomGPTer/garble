// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import uk.jj.garble.crypto.GarbleCodec
import uk.jj.garble.crypto.GarbleCodec.Opened
import uk.jj.garble.crypto.Payload
import uk.jj.garble.crypto.X25519
import uk.jj.garble.data.Chats
import uk.jj.garble.data.Contact
import uk.jj.garble.data.ContactBook
import uk.jj.garble.data.Decrypted
import uk.jj.garble.data.Messenger
import uk.jj.garble.data.RecordStore

/** Two phones talking through "any app": out of order, replays, tampering, wrong recipients. */
class MessagingTest {
    private lateinit var alice: Contact // Bob as saved on Alice's phone
    private lateinit var bob: Contact   // Alice as saved on Bob's phone

    @Before fun pair() {
        val a = X25519.generate(); val b = X25519.generate()
        alice = Contact("bob", "Bob", "🦊", 0, a.privateKey, a.publicKey, b.publicKey, 1, true)
        bob = Contact("alice", "Alice", "🦉", 1, b.privateKey, b.publicKey, a.publicKey, 1, true)
    }
    private fun send(text: String, fromAlice: Boolean = true): String {
        val (g, next) = GarbleCodec.seal(if (fromAlice) alice else bob, Payload(text, 1000))
        if (fromAlice) alice = next else bob = next
        return g
    }
    private fun read(g: String, byBob: Boolean = true): Opened {
        val (o, next) = GarbleCodec.open(g, listOf(if (byBob) bob else alice))
        if (next != null) { if (byBob) bob = next else alice = next }
        return o
    }
    private fun textOf(o: Opened) = (o as Opened.Message).payload.text

    @Test fun conversationBothWays() {
        assertEquals("hi Bob", textOf(read(send("hi Bob"))))
        assertEquals("hi Alice 👋", textOf(read(send("hi Alice 👋", fromAlice = false), byBob = false)))
        repeat(20) { assertEquals("m$it", textOf(read(send("m$it")))) }
    }

    @Test fun outOfOrderAndMissing() {
        val g = (0 until 6).map { send("msg $it") }
        assertEquals("msg 3", textOf(read(g[3])))
        assertEquals("msg 0", textOf(read(g[0])))
        assertEquals("msg 5", textOf(read(g[5])))
        assertEquals("msg 1", textOf(read(g[1])))
        // msg 2 and 4 never arrive: nothing breaks
        assertEquals("later", textOf(read(send("later"))))
    }

    @Test fun replayFailsBecauseKeyIsGone() {
        val g = send("once")
        assertEquals("once", textOf(read(g)))
        assertTrue(read(g) is Opened.AlreadyOpened)
    }

    @Test fun forwardSecrecyOldStateCantReadNew_andNewCantReadOld() {
        val g1 = send("first"); read(g1)
        val stolenLater = bob // state after reading g1
        val (o, _) = GarbleCodec.open(g1, listOf(stolenLater))
        assertTrue("a later copy of the keys can't open an earlier message", o is Opened.AlreadyOpened)
    }

    @Test fun senderRecognisesOwnMessage() {
        val g = send("mine")
        assertTrue(GarbleCodec.open(g, listOf(alice)).first is Opened.Mine)
    }

    @Test fun strangersAndTamperingRefused() {
        val g = send("secret")
        val e1 = X25519.generate(); val e2 = X25519.generate()
        val stranger = Contact("x", "X", "⭐", 2, e1.privateKey, e1.publicKey, e2.publicKey, 1, true)
        assertEquals(Opened.NotForYou, GarbleCodec.open(g, listOf(stranger)).first)
        val chars = g.toCharArray(); val i = g.length - 10; chars[i] = if (chars[i] == 'A') 'B' else 'A'
        val r = GarbleCodec.open(String(chars), listOf(bob))
        assertEquals(Opened.Damaged, r.first); assertNull(r.second)
        assertEquals("secret", textOf(read(g))) // the damaged copy didn't use up the key
    }

    @Test fun garbleFoundInsideOtherTextAndWrapped() {
        val g = send("wrapped")
        val messy = "Sarah: here you go\n" + g.chunked(30).joinToString("\n ") + "\nsent from my phone"
        assertEquals("wrapped", textOf(read(messy)))
    }

    @Test fun lengthIsHidden() {
        val short = send("ok"); val longer = send("See you at the station at seven, bring the tickets")
        assertEquals(short.length, longer.length)
        assertEquals(128, GarbleCodec.bucket(10)); assertEquals(256, GarbleCodec.bucket(129)); assertEquals(8192, GarbleCodec.bucket(5000))
        println("short garble length: ${short.length}")
    }

    @Test fun blockedContactIsIgnored() {
        val g = send("hello"); bob = bob.copy(blocked = true)
        assertTrue(GarbleCodec.open(g, listOf(bob)).first is Opened.FromBlocked)
    }

    @Test fun messengerKeepsHistoryAndReopensFromIt() {
        val mem = HashMap<String, ByteArray>()
        val store = object : RecordStore { override fun put(name: String, data: ByteArray) { mem[name] = data.clone() }; override fun get(name: String) = mem[name]?.clone() }
        ContactBook.open(store); Chats.open(store)
        ContactBook.add(bob)
        val g = send("from Alice")
        val first = Messenger.receive("look: $g") as Decrypted.Read
        assertTrue(first.firstTime); assertEquals("from Alice", first.message.text)
        val again = Messenger.receive(g) as Decrypted.Read
        assertTrue(!again.firstTime); assertEquals("from Alice", again.message.text)
        // Reply and recognise our own message
        val reply = Messenger.send("alice", "back to you")
        assertTrue(Messenger.receive(reply) is Decrypted.Sent)
        assertEquals(2, Chats.messages("alice").size)
        // Survives lock/unlock
        ContactBook.close(); Chats.close(); ContactBook.open(store); Chats.open(store)
        assertEquals(2, Chats.messages("alice").size)
        assertEquals(Decrypted.NoGarble, Messenger.receive("just text"))
        // Read-once messages aren't kept
        val (once, next) = GarbleCodec.seal(alice, Payload("burn", 1000, readOnce = true)); alice = next
        assertTrue(Messenger.receive(once) is Decrypted.Read)
        assertEquals(2, Chats.messages("alice").size)
        assertTrue(Messenger.receive(once) is Decrypted.Gone) // read-once: not kept, key gone
        ContactBook.close(); Chats.close()
    }
}
