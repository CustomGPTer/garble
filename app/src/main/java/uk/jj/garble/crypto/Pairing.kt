// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.crypto

import uk.jj.garble.security.Hkdf
import java.security.MessageDigest
import java.util.Base64

/**
 * In-person pairing.
 *
 * Each phone shows a QR code holding a fresh X25519 public key made just for this pairing (so no two
 * contacts can be linked by key) and an optional display name. Both phones scan each other. Each then
 * works out the same shared secret, and both show the same six-word safety code, made from the two
 * public keys. If someone swapped a QR code, the words differ, so the two people know at once.
 *
 * QR text: "GARBLE1." + base64url(version 1 | public key 32 | name length | name UTF-8 | check 4).
 */
object Pairing {
    const val PREFIX = "GARBLE1."
    const val MAX_NAME_BYTES = 40
    private const val VERSION: Byte = 1

    class BadCode(msg: String) : IllegalArgumentException(msg)
    data class Code(val publicKey: ByteArray, val name: String)

    private fun sha(vararg parts: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").run { parts.forEach { update(it) }; digest() }

    fun trimName(name: String): String {
        var n = name.trim().replace(Regex("[\\p{Cntrl}]"), "")
        while (n.toByteArray(Charsets.UTF_8).size > MAX_NAME_BYTES) n = n.dropLast(1)
        return n
    }

    fun encode(publicKey: ByteArray, name: String): String {
        require(publicKey.size == 32)
        val nb = trimName(name).toByteArray(Charsets.UTF_8)
        val body = byteArrayOf(VERSION) + publicKey + byteArrayOf(nb.size.toByte()) + nb
        val check = sha("garble-qr".toByteArray(), body).copyOfRange(0, 4)
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(body + check)
    }

    fun decode(text: String): Code {
        val t = text.trim()
        if (!t.startsWith(PREFIX)) throw BadCode("That isn't a Garble pairing code.")
        val raw = try { Base64.getUrlDecoder().decode(t.substring(PREFIX.length)) } catch (_: IllegalArgumentException) { throw BadCode("That code didn't scan properly. Try again.") }
        if (raw.size < 1 + 32 + 1 + 4) throw BadCode("That code didn't scan properly. Try again.")
        val body = raw.copyOfRange(0, raw.size - 4)
        if (!MessageDigest.isEqual(sha("garble-qr".toByteArray(), body).copyOfRange(0, 4), raw.copyOfRange(raw.size - 4, raw.size))) throw BadCode("That code didn't scan properly. Try again.")
        if (body[0] != VERSION) throw BadCode("That code is from a newer version of Garble. Update Garble on this phone.")
        val pub = body.copyOfRange(1, 33)
        val len = body[33].toInt() and 0xff
        if (len > MAX_NAME_BYTES || body.size != 34 + len) throw BadCode("That code didn't scan properly. Try again.")
        val name = String(body, 34, len, Charsets.UTF_8)
        return Code(pub, name)
    }

    private fun ordered(a: ByteArray, b: ByteArray): Pair<ByteArray, ByteArray> {
        for (i in a.indices) { val x = a[i].toInt() and 0xff; val y = b[i].toInt() and 0xff; if (x != y) return if (x < y) a to b else b to a }
        return a to b
    }

    val words: List<String> by lazy {
        Pairing::class.java.getResourceAsStream("/garble/words.txt")!!.bufferedReader().readLines().map { it.trim() }.filter { it.isNotEmpty() }.also { require(it.size == 2048) }
    }

    /** Six words (66 bits) both phones show. Same on both sides because the keys are put in a fixed order. */
    fun safetyWords(myPublic: ByteArray, theirPublic: ByteArray): List<String> {
        val (lo, hi) = ordered(myPublic, theirPublic)
        val h = sha("garble-safety-v1".toByteArray(), lo, hi)
        var bits = java.math.BigInteger(1, h.copyOfRange(0, 9)) // 72 bits, use the top 66
        bits = bits.shiftRight(6)
        return (5 downTo 0).map { i -> words[bits.shiftRight(i * 11).toInt() and 0x7ff] }
    }

    /** The contact's root key: HKDF over the X25519 shared secret, bound to both public keys. */
    fun rootKey(myPrivate: ByteArray, myPublic: ByteArray, theirPublic: ByteArray): ByteArray {
        require(!MessageDigest.isEqual(myPublic, theirPublic)) { "That's this phone's own code." }
        val shared = X25519.agree(myPrivate, theirPublic)
        try {
            val (lo, hi) = ordered(myPublic, theirPublic)
            return Hkdf.derive(shared, lo + hi, "garble-root-v1".toByteArray(), 32)
        } finally { shared.fill(0) }
    }
}
