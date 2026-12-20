// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import uk.jj.garble.crypto.Pairing
import uk.jj.garble.crypto.X25519
import uk.jj.garble.crypto.XChaCha
import uk.jj.garble.data.Contact
import uk.jj.garble.data.ContactBook
import uk.jj.garble.data.ContactCodec
import uk.jj.garble.data.RecordStore

class CryptoTest {
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun unhex(s: String) = s.replace(" ", "").replace(":", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test fun x25519Rfc7748ScalarMult() {
        val out = X25519.scalarMult(unhex("a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac4"), unhex("e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4c"))
        assertEquals("c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552", hex(out))
        val out2 = X25519.scalarMult(unhex("4b66e9d4d1b4673c5ad22691957d6af5c11b6421e0ea01d42ca4169e7918ba0d"), unhex("e5210f12786811d3f4b7959d0538ae2c31dbe7106fc03c3efc4cd549c715a493"))
        assertEquals("95cbde9476e8907d7aade45cb4b873f88b595a68799fa152e6f8f7647aac7957", hex(out2))
    }

    @Test fun x25519Rfc7748AliceBob() {
        val a = unhex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a")
        val b = unhex("5dab087e624a8a4b79e17f8b83800ee66f3bb1292618b6fd1c2f8b27ff88e0eb")
        assertEquals("8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a", hex(X25519.publicKey(a)))
        assertEquals("de9edb7d7b7dc1b4d35b61c2ece435373f8343c85b78674dadfc7e146f882b4f", hex(X25519.publicKey(b)))
        val shared = "4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742"
        assertEquals(shared, hex(X25519.agree(a, X25519.publicKey(b))))
        assertEquals(shared, hex(X25519.agree(b, X25519.publicKey(a))))
    }

    @Test fun x25519RejectsLowOrderPoint() {
        try { X25519.agree(X25519.generate().privateKey, ByteArray(32)); fail() } catch (_: IllegalArgumentException) { }
    }

    @Test fun hchacha20DraftVector() {
        val key = ByteArray(32) { it.toByte() }
        val input = unhex("000000090000004a0000000031415927")
        assertEquals("82413b4227b27bfed30e42508a877d73a0f9e4d58a74a853c12ec41326d3ecdc", hex(XChaCha.hchacha20(key, input)))
    }

    @Test fun xchachaPoly1305DraftVector() {
        val pt = "Ladies and Gentlemen of the class of '99: If I could offer you only one tip for the future, sunscreen would be it.".toByteArray()
        val aad = unhex("50515253c0c1c2c3c4c5c6c7")
        val key = ByteArray(32) { (0x80 + it).toByte() }
        val iv = ByteArray(24) { (0x40 + it).toByte() }
        val sealed = XChaCha.seal(key, iv, pt, aad)
        val ct = "bd6d179d3e83d43b9576579493c0e939572a1700252bfaccbed2902c21396cbb731c7f1b0b4aa6440bf3a82f4eda7e39ae64c6708c54c216cb96b72e1213b4522f8c9ba40db5d945b11b69b982c1bb9e3f3fac2bc369488f76b2383565d3fff921f9664c97637da9768812f615c68b13b52e"
        assertEquals(ct + "c0875924c1c7987947deafd8780acf49", hex(sealed))
        assertArrayEquals(pt, XChaCha.open(key, iv, sealed, aad))
        val bad = sealed.clone(); bad[5] = (bad[5].toInt() xor 1).toByte()
        try { XChaCha.open(key, iv, bad, aad); fail() } catch (_: XChaCha.AuthFailed) { }
        try { XChaCha.open(key, iv, sealed, ByteArray(0)); fail() } catch (_: XChaCha.AuthFailed) { }
    }

    /** Two phones pair: both get the same root key and the same six words; a swapped QR changes the words. */
    @Test fun twoPhonePairing() {
        val alice = X25519.generate(); val bob = X25519.generate(); val mallory = X25519.generate()
        val aliceQr = Pairing.encode(alice.publicKey, "Alice")
        val bobQr = Pairing.encode(bob.publicKey, "Bob 🦊")
        val seenByBob = Pairing.decode(aliceQr); val seenByAlice = Pairing.decode(bobQr)
        assertEquals("Alice", seenByBob.name); assertEquals("Bob 🦊", seenByAlice.name)
        assertArrayEquals(Pairing.rootKey(alice.privateKey, alice.publicKey, seenByAlice.publicKey), Pairing.rootKey(bob.privateKey, bob.publicKey, seenByBob.publicKey))
        val wordsA = Pairing.safetyWords(alice.publicKey, seenByAlice.publicKey)
        val wordsB = Pairing.safetyWords(bob.publicKey, seenByBob.publicKey)
        assertEquals(6, wordsA.size); assertEquals(wordsA, wordsB)
        // Mallory shows her code to Alice instead of Bob's: Alice's words no longer match Bob's.
        assertNotEquals(wordsB, Pairing.safetyWords(alice.publicKey, mallory.publicKey))
        // Own code refused
        try { Pairing.rootKey(alice.privateKey, alice.publicKey, alice.publicKey); fail() } catch (_: IllegalArgumentException) { }
    }

    @Test fun qrCodesRejectJunkAndDamage() {
        val qr = Pairing.encode(X25519.generate().publicKey, "Sam")
        for (bad in listOf("hello", "https://example.com", "GARBLE1.", "GARBLE1.!!!!", qr.dropLast(2) + "AA", qr.replaceRange(12, 13, if (qr[12] == 'A') "B" else "A"))) {
            try { Pairing.decode(bad); fail("accepted $bad") } catch (_: Pairing.BadCode) { }
        }
        val long = Pairing.decode(Pairing.encode(X25519.generate().publicKey, "A".repeat(100)))
        assertTrue(long.name.toByteArray().size <= Pairing.MAX_NAME_BYTES)
    }

    @Test fun contactBookRoundTripAndWipe() {
        val mem = HashMap<String, ByteArray>()
        val store = object : RecordStore { override fun put(name: String, data: ByteArray) { mem[name] = data.clone() }; override fun get(name: String) = mem[name]?.clone() }
        val kp = X25519.generate(); val their = X25519.generate()
        val c = Contact(Contact.newId(), "Dana", "🦉", 3, kp.privateKey.clone(), kp.publicKey, their.publicKey, 123L, true)
        ContactBook.open(store); ContactBook.add(c)
        assertEquals(listOf(c), ContactCodec.decode(mem["contacts"]!!))
        val held = ContactBook.contacts.value.first()
        ContactBook.close()
        assertTrue(ContactBook.contacts.value.isEmpty())
        assertTrue(held.myPrivate.all { it.toInt() == 0 }) // wiped from memory on lock
        ContactBook.open(store)
        assertArrayEquals(kp.privateKey, ContactBook.get(c.id)!!.myPrivate)
        ContactBook.update(c.copy(name = "Dana W")); assertEquals("Dana W", ContactBook.get(c.id)!!.name)
        assertTrue(ContactBook.knows(their.publicKey))
        ContactBook.delete(c.id); assertTrue(ContactBook.contacts.value.isEmpty())
        ContactBook.close()
    }
}
