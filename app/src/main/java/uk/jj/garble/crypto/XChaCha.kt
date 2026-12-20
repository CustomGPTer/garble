// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.crypto

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * XChaCha20-Poly1305 (draft-irtf-cfrg-xchacha): a 24-byte random nonce, so nonces never need tracking.
 * HChaCha20 derives a subkey from the key and the first 16 nonce bytes; the phone's own audited
 * ChaCha20-Poly1305 (BoringSSL/Conscrypt) then does the encryption with the last 8 nonce bytes.
 */
object XChaCha {
    const val NONCE = 24
    const val TAG = 16

    class AuthFailed : Exception("This message has been changed or isn't for this key.")

    private fun rotl(x: Int, n: Int) = (x shl n) or (x ushr (32 - n))
    private fun le(b: ByteArray, o: Int) = (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8) or ((b[o + 2].toInt() and 0xff) shl 16) or ((b[o + 3].toInt() and 0xff) shl 24)

    /** HChaCha20: 32-byte key + 16-byte input -> 32-byte subkey. */
    fun hchacha20(key: ByteArray, input: ByteArray): ByteArray {
        require(key.size == 32 && input.size == 16)
        val s = IntArray(16)
        s[0] = 0x61707865; s[1] = 0x3320646e; s[2] = 0x79622d32; s[3] = 0x6b206574
        for (i in 0 until 8) s[4 + i] = le(key, i * 4)
        for (i in 0 until 4) s[12 + i] = le(input, i * 4)
        fun qr(a: Int, b: Int, c: Int, d: Int) {
            s[a] += s[b]; s[d] = rotl(s[d] xor s[a], 16)
            s[c] += s[d]; s[b] = rotl(s[b] xor s[c], 12)
            s[a] += s[b]; s[d] = rotl(s[d] xor s[a], 8)
            s[c] += s[d]; s[b] = rotl(s[b] xor s[c], 7)
        }
        repeat(10) {
            qr(0, 4, 8, 12); qr(1, 5, 9, 13); qr(2, 6, 10, 14); qr(3, 7, 11, 15)
            qr(0, 5, 10, 15); qr(1, 6, 11, 12); qr(2, 7, 8, 13); qr(3, 4, 9, 14)
        }
        val out = ByteArray(32)
        val idx = intArrayOf(0, 1, 2, 3, 12, 13, 14, 15)
        for ((k, i) in idx.withIndex()) { val v = s[i]; for (j in 0 until 4) out[k * 4 + j] = (v ushr (8 * j)).toByte() }
        s.fill(0)
        return out
    }

    private fun cipher(): Cipher = try { Cipher.getInstance("ChaCha20/Poly1305/NoPadding") } catch (_: Exception) { Cipher.getInstance("ChaCha20-Poly1305") }

    private fun run(mode: Int, key: ByteArray, nonce: ByteArray, aad: ByteArray, data: ByteArray): ByteArray {
        require(key.size == 32 && nonce.size == NONCE)
        val sub = hchacha20(key, nonce.copyOfRange(0, 16))
        val iv = ByteArray(12); System.arraycopy(nonce, 16, iv, 4, 8)
        try {
            val c = cipher()
            c.init(mode, SecretKeySpec(sub, "ChaCha20"), IvParameterSpec(iv))
            if (aad.isNotEmpty()) c.updateAAD(aad)
            return c.doFinal(data)
        } finally { sub.fill(0) }
    }

    /** Returns ciphertext + 16-byte tag. */
    fun seal(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray = run(Cipher.ENCRYPT_MODE, key, nonce, aad, plaintext)

    fun open(key: ByteArray, nonce: ByteArray, sealed: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray {
        if (sealed.size < TAG) throw AuthFailed()
        return try { run(Cipher.DECRYPT_MODE, key, nonce, aad, sealed) } catch (e: javax.crypto.AEADBadTagException) { throw AuthFailed() } catch (e: javax.crypto.BadPaddingException) { throw AuthFailed() }
    }

    fun nonce(random: SecureRandom = SecureRandom()) = ByteArray(NONCE).also { random.nextBytes(it) }
}
