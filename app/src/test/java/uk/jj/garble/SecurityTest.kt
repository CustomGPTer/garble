// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import uk.jj.garble.security.Argon2
import uk.jj.garble.security.DeviceSeal
import uk.jj.garble.security.Hkdf
import uk.jj.garble.security.KeyWrap
import uk.jj.garble.security.PasswordStrength
import uk.jj.garble.security.Vault
import uk.jj.garble.security.WrongTryGuard
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Stand-in for the security chip: AES-GCM with a key held in memory. */
class FakeSeal : DeviceSeal {
    var key: ByteArray? = ByteArray(32).also { SecureRandom().nextBytes(it) }
    override fun seal(data: ByteArray): ByteArray {
        val k = key ?: ByteArray(32).also { SecureRandom().nextBytes(it); key = it }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(128, iv)); return iv + c.doFinal(data)
    }
    override fun open(sealed: ByteArray): ByteArray {
        val k = key ?: error("chip key gone")
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(128, sealed, 0, 12)); return c.doFinal(sealed, 12, sealed.size - 12)
    }
    override fun forget() { key = null }
}

class SecurityTest {
    @get:Rule val tmp = TemporaryFolder()
    private val light = listOf(Argon2.Params(8192, 1, 1))
    private var clock = 1_000_000L
    private var boot = 1L

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun fill(n: Int, v: Int) = ByteArray(n) { v.toByte() }
    private fun guard(dir: File) = WrongTryGuard(File(dir, "wrong-tries"), { clock }, { boot })
    private fun vault(dir: File, seal: DeviceSeal = FakeSeal()) = Vault(dir, seal, guard(dir), light)

    @Test fun argon2idMatchesRfc9106Vector() {
        val tag = Argon2.hash(fill(32, 1), fill(16, 2), Argon2.Params(32, 3, 4), 32, fill(8, 3), fill(12, 4))
        assertEquals("0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659", hex(tag))
    }

    @Test fun hkdfMatchesRfc5869Case1() {
        val ikm = fill(22, 0x0b)
        val salt = (0..12).map { it.toByte() }.toByteArray()
        val info = (0xf0..0xf9).map { it.toByte() }.toByteArray()
        assertEquals("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865", hex(Hkdf.derive(ikm, salt, info, 42)))
    }

    @Test fun keyWrapRoundTripAndTamperRefused() {
        val r = SecureRandom(); val k = ByteArray(32).also { r.nextBytes(it) }
        val blob = KeyWrap.wrap(k, "correct horse battery".toCharArray(), light, r)
        assertEquals(KeyWrap.SIZE, blob.size)
        assertArrayEquals(k, KeyWrap.unwrap(blob, "correct horse battery".toCharArray()))
        assertFails { KeyWrap.unwrap(blob, "correct horse batterY".toCharArray()) }
        for (i in listOf(0, 17, KeyWrap.HEADER, KeyWrap.HEADER + 20, blob.size - 1)) {
            val bad = blob.clone(); bad[i] = (bad[i].toInt() xor 1).toByte()
            assertFails { KeyWrap.unwrap(bad, "correct horse battery".toCharArray()) }
        }
        val weak = blob.clone(); weak[16] = 0; weak[17] = 0; weak[18] = 0; weak[19] = 1
        assertFails { KeyWrap.unwrap(weak, "correct horse battery".toCharArray()) }
    }

    @Test fun vaultCreateLockUnlock() {
        val dir = tmp.newFolder()
        val v = vault(dir)
        assertFalse(v.isSetUp)
        v.create("a long passphrase".toCharArray())
        assertTrue(v.isSetUp); assertTrue(v.isOpen)
        val k1 = v.key()
        v.lock(); assertFalse(v.isOpen)
        assertFails { v.key() }
        v.unlock("a long passphrase".toCharArray()) {}
        assertArrayEquals(k1, v.key())
    }

    @Test fun passwordIsNotStoredInTheClear() {
        val dir = tmp.newFolder()
        vault(dir).create("findable-secret-phrase".toCharArray())
        dir.walk().filter { it.isFile }.forEach { f -> assertFalse(String(f.readBytes(), Charsets.ISO_8859_1).contains("findable-secret-phrase")) }
    }

    @Test fun wrongPasswordsWaitThenEraseIfChosen() {
        val dir = tmp.newFolder()
        val v = vault(dir)
        v.create("a long passphrase".toCharArray()); v.lock()
        repeat(3) { assertWrong(v) }
        assertEquals(0L, v.guard().remaining())
        assertWrong(v) // 4th: 30 s wait
        assertEquals(30_000L, v.guard().remaining())
        try { v.unlock("a long passphrase".toCharArray()) {}; fail() } catch (_: WrongTryGuard.LockedOut) { }
        clock += 30_000L
        v.unlock("a long passphrase".toCharArray()) {}
        assertEquals(0, v.guard().failures)

        // Erase after 10, when switched on
        v.lock(); v.guard().setErase(true)
        var erased = false
        for (i in 1..10) {
            clock += 4 * 60 * 60_000L
            try { v.unlock("wrong password $i".toCharArray()) { erased = true }; fail() }
            catch (e: WrongTryGuard.Erased) { assertEquals(10, i) }
            catch (_: Vault.WrongPassword) { }
        }
        assertTrue(erased)
    }

    @Test fun rebootDoesNotShortenAWait() {
        val dir = tmp.newFolder()
        val v = vault(dir); v.create("a long passphrase".toCharArray()); v.lock()
        repeat(5) { assertWrong(v); clock += 31_000L } // 5th leaves a 60 s wait
        clock -= 31_000L
        clock += 50_000L
        assertEquals(10_000L, v.guard().remaining())
        boot++; clock = 5_000L // phone restarted, clock reset
        assertEquals(60_000L, v.guard().remaining())
    }

    @Test fun deletingTheWrongTryRecordGivesTheLongestWait() {
        val dir = tmp.newFolder()
        val v = vault(dir); v.create("a long passphrase".toCharArray()); v.lock()
        File(dir, "wrong-tries").delete()
        assertEquals(WrongTryGuard.waitFor(WrongTryGuard.ERASE_AFTER), v.guard().remaining())
        File(dir, "wrong-tries").writeText("garbage")
        assertTrue(v.guard().remaining() > 60 * 60_000L)
    }

    @Test fun chipKeyLossMeansKeyLost() {
        val dir = tmp.newFolder(); val seal = FakeSeal()
        val v = vault(dir, seal); v.create("a long passphrase".toCharArray()); v.lock()
        seal.key = ByteArray(32) // a different chip key, e.g. copied to another phone
        try { v.unlock("a long passphrase".toCharArray()) {}; fail() } catch (_: Vault.KeyLost) { }
    }

    @Test fun quickUnlockKeyIsConfirmed() {
        val dir = tmp.newFolder()
        val v = vault(dir); v.create("a long passphrase".toCharArray())
        val k = v.key(); v.lock()
        assertFails { v.unlockWith(ByteArray(32)) }
        assertFalse(v.isOpen)
        v.unlockWith(k.clone()); assertTrue(v.isOpen)
    }

    @Test fun changePassword() {
        val dir = tmp.newFolder()
        val v = vault(dir); v.create("a long passphrase".toCharArray())
        val k = v.key()
        v.changePassword("a long passphrase".toCharArray(), "another good one".toCharArray()) {}
        v.lock()
        assertWrong(v, "a long passphrase")
        v.unlock("another good one".toCharArray()) {}
        assertArrayEquals(k, v.key())
    }

    @Test fun strengthLabels() {
        assertEquals(0, PasswordStrength.check("password1").score)
        assertEquals(0, PasswordStrength.check("12345678").score)
        assertTrue(PasswordStrength.check("Tr4in-at-7-by-the-river!").score >= 3)
        assertEquals("Too short", PasswordStrength.check("abc").label)
    }

    private fun assertWrong(v: Vault, pw: String = "not the password") { try { v.unlock(pw.toCharArray()) {}; fail("should be refused") } catch (_: Vault.WrongPassword) { } }
    private fun assertFails(block: () -> Unit) { try { block(); fail("should fail") } catch (_: AssertionError) { throw AssertionError("should fail") } catch (_: Throwable) { } }
}
