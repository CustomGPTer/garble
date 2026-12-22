// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.security

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Seals small secrets with a key that never leaves this phone's security chip. */
interface DeviceSeal {
    fun seal(data: ByteArray): ByteArray
    fun open(sealed: ByteArray): ByteArray
    fun forget()
}

/** Writes a file so that it is either fully replaced or left as it was. */
internal fun atomicWrite(target: File, bytes: ByteArray) {
    target.parentFile?.mkdirs()
    val part = File(target.parentFile, "${target.name}-${UUID.randomUUID()}.partial")
    try {
        FileOutputStream(part).use { it.write(bytes); it.fd.sync() }
        Files.move(part.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally { part.delete() }
}

/**
 * Wrong-password limits, the same rules as Password Vault, DHT Crawler Pro and the Torus File Manager vault.
 *
 * Waits grow with each wrong password and are timed with the phone's monotonic clock, which the user
 * cannot change. A restart does not shorten a wait: after a new boot the wait starts again in full.
 * A damaged record, or a missing record while a vault exists, counts as the longest wait, so deleting
 * the record can never be used to reset the count.
 */
open class WrongTryGuard(private val file: File, private val elapsed: () -> Long, private val bootId: () -> Long) {
    class LockedOut(val remainingMs: Long) : IllegalStateException("Too many wrong passwords. Try again in ${describe(remainingMs)}.")
    class Erased : IllegalStateException("Too many wrong passwords. Everything in Garble has been erased, as set in Settings.")

    companion object {
        const val ERASE_AFTER = 10
        fun waitFor(failures: Int): Long = when {
            failures <= 3 -> 0L
            failures == 4 -> 30_000L
            failures == 5 -> 60_000L
            failures == 6 -> 5 * 60_000L
            failures == 7 -> 15 * 60_000L
            failures == 8 -> 30 * 60_000L
            failures == 9 -> 60 * 60_000L
            else -> 3 * 60 * 60_000L
        }
        fun describe(ms: Long): String {
            val s = ((ms + 999) / 1000).coerceAtLeast(1)
            return when {
                s < 60 -> if (s == 1L) "1 second" else "$s seconds"
                s < 3600 -> { val m = (s + 59) / 60; if (m == 1L) "1 minute" else "$m minutes" }
                else -> { val h = s / 3600; val m = (s % 3600 + 59) / 60; (if (h == 1L) "1 hour" else "$h hours") + if (m > 0) " $m minutes" else "" }
            }
        }
    }

    private data class State(val failures: Int, val waitMs: Long, val start: Long, val boot: Long, val erase: Boolean)

    private fun worst() = State(ERASE_AFTER - 1, waitFor(ERASE_AFTER), elapsed(), bootId(), false)

    private fun read(): State {
        if (!file.exists()) return worst().also { runCatching { write(it) } }
        return runCatching {
            val m = file.readLines(Charsets.UTF_8).filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
            require(m["v"] == "1")
            State(m.getValue("failures").toInt(), m.getValue("waitMs").toLong(), m.getValue("start").toLong(), m.getValue("boot").toLong(), m.getValue("erase").toBoolean())
        }.getOrElse { worst().also { w -> runCatching { write(w) } } }
    }

    private fun write(s: State) = atomicWrite(file, "v=1\nfailures=${s.failures}\nwaitMs=${s.waitMs}\nstart=${s.start}\nboot=${s.boot}\nerase=${s.erase}\n".toByteArray(Charsets.UTF_8))

    /** Called once when a new vault is made, so the record exists from the start. */
    @Synchronized open fun create() = write(State(0, 0, 0, -1, false))
    @Synchronized open fun delete() { file.delete() }
    @get:Synchronized open val failures: Int get() = read().failures
    @get:Synchronized open val eraseEnabled: Boolean get() = read().erase
    @Synchronized open fun setErase(on: Boolean) = write(read().copy(erase = on))

    @Synchronized open fun remaining(): Long {
        val s = read(); if (s.waitMs <= 0) return 0
        val now = elapsed(); val boot = bootId()
        if (boot != s.boot || now < s.start) { write(s.copy(start = now, boot = boot)); return s.waitMs }
        return (s.waitMs - (now - s.start)).coerceAtLeast(0)
    }
    @Synchronized open fun check() { val r = remaining(); if (r > 0) throw LockedOut(r) }

    /** Records a wrong password. Returns true when everything must now be erased. */
    @Synchronized open fun failed(): Boolean {
        val s = read(); val n = s.failures + 1
        write(State(n, waitFor(n), elapsed(), bootId(), s.erase))
        return s.erase && n >= ERASE_AFTER
    }
    @Synchronized open fun succeeded() { val s = read(); if (s.failures != 0 || s.waitMs != 0L) write(State(0, 0, 0, -1, s.erase)) }
}

/** No limits: used for the decoy vault, which is only ever tried alongside the real one. */
class NoGuard : WrongTryGuard(File("unused"), { 0L }, { 0L }) {
    override fun create() {}
    override fun delete() {}
    override val failures get() = 0
    override val eraseEnabled get() = false
    override fun setErase(on: Boolean) {}
    override fun remaining() = 0L
    override fun check() {}
    override fun failed() = false
    override fun succeeded() {}
}

/** Password wrapping of the vault key: Argon2id + AES-256-GCM, as Password Vault and DHT Crawler Pro. No Android code. */
object KeyWrap {
    const val HEADER = 28
    const val SIZE = HEADER + 12 + 48

    class NotEnoughMemory : IOException("Not enough free memory to check the password. Close other apps and try again.")

    private fun argon(password: CharArray, salt: ByteArray, p: Argon2.Params): ByteArray {
        val bb = Charsets.UTF_8.encode(CharBuffer.wrap(password))
        val pw = ByteArray(bb.remaining()).also { bb.get(it) }
        try { return Argon2.hash(pw, salt, p, 32) } catch (_: OutOfMemoryError) { throw NotEnoughMemory() } finally {
            pw.fill(0); if (bb.hasArray()) bb.array().fill(0)
        }
    }
    private fun aad(header: ByteArray) = ("garble-vault-v1:" + header.joinToString("") { "%02x".format(it) }).toByteArray(Charsets.UTF_8)

    fun wrap(k: ByteArray, password: CharArray, kdfChoices: List<Argon2.Params>, random: SecureRandom): ByteArray {
        val salt = ByteArray(16).also { random.nextBytes(it) }
        for (p in kdfChoices) {
            val w = try { argon(password, salt, p) } catch (_: NotEnoughMemory) { System.gc(); continue }
            try {
                val header = salt + ByteBuffer.allocate(12).putInt(p.memoryKb).putInt(p.iterations).putInt(p.parallelism).array()
                val iv = ByteArray(12).also { random.nextBytes(it) }
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(w, "AES"), GCMParameterSpec(128, iv)); c.updateAAD(aad(header))
                return header + iv + c.doFinal(k)
            } finally { w.fill(0) }
        }
        throw NotEnoughMemory()
    }

    /** Opens a password blob. Throws [NotEnoughMemory], or another exception for a wrong password. */
    fun unwrap(blob: ByteArray, password: CharArray): ByteArray {
        require(blob.size == SIZE) { "Key record is damaged" }
        val header = blob.copyOfRange(0, HEADER)
        val b = ByteBuffer.wrap(header, 16, 12)
        val p = Argon2.Params(b.int, b.int, b.int)
        require(p.memoryKb in 8192..1_048_576 && p.iterations in 1..10 && p.parallelism in 1..4) { "Unsupported key settings" }
        val w = argon(password, header.copyOfRange(0, 16), p)
        try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(w, "AES"), GCMParameterSpec(128, blob.copyOfRange(HEADER, HEADER + 12)))
            c.updateAAD(aad(header))
            val k = c.doFinal(blob.copyOfRange(HEADER + 12, blob.size)); require(k.size == 32); return k
        } finally { w.fill(0) }
    }
}

/** HKDF-SHA256 (RFC 5869). */
object Hkdf {
    fun derive(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        require(length in 1..255 * 32)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(if (salt.isEmpty()) ByteArray(32) else salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        try {
            mac.init(SecretKeySpec(prk, "HmacSHA256"))
            val out = ByteArray(length); var t = ByteArray(0); var pos = 0; var i = 1
            while (pos < length) {
                mac.update(t); mac.update(info); mac.update(i.toByte()); t = mac.doFinal()
                val n = minOf(t.size, length - pos); System.arraycopy(t, 0, out, pos, n); pos += n; i++
            }
            return out
        } finally { prk.fill(0) }
    }
}

/**
 * Garble's vault: the one key (the "vault key") that every contact, key and message on this phone is
 * encrypted with.
 *
 * - The vault key is a random 256-bit key, made on this phone.
 * - It is wrapped with a key derived from the master password by Argon2id (64 MB, 3 passes), then sealed
 *   by a key in the phone's security chip that only works while the phone is unlocked. Copying the
 *   files to another device, or reading them while the phone is locked, gets nothing.
 * - Wrong passwords are limited by [WrongTryGuard]; optionally everything is erased after 10.
 * - While locked, the vault key is not in memory.
 *
 * File layout of vault.key: "GARBKEY1", then the sealed password blob ([KeyWrap]).
 * vault.check holds AES-GCM("garble-vault-check") under a key derived from the vault key, so a key
 * released by fingerprint or PIN can be confirmed before it is used.
 */
class Vault(
    private val dir: File,
    private val seal: DeviceSeal,
    private val guard: WrongTryGuard,
    private val kdfChoices: List<Argon2.Params> = DEFAULT_KDF,
    private val minPassword: Int = MIN_PASSWORD,
    private val checkReserved: (CharArray) -> Unit = {},
) {
    class Locked : IllegalStateException("Garble is locked.")
    class KeyLost(cause: Throwable?) : IllegalStateException("This phone can no longer read the key that protects Garble.", cause)
    class WrongPassword(val waitMs: Long) : IllegalArgumentException(
        if (waitMs > 0) "Incorrect password. Too many wrong passwords: try again in ${WrongTryGuard.describe(waitMs)}." else "Incorrect password.")

    companion object {
        const val MIN_PASSWORD = 8
        /** Argon2id: 64 MB and 3 passes, or 32 MB and 4 passes on a phone short of memory. */
        val DEFAULT_KDF = listOf(Argon2.Params(65536, 3, 1), Argon2.Params(32768, 4, 1))
        private val MAGIC = "GARBKEY1".toByteArray(Charsets.US_ASCII)
        private val CHECK = "garble-vault-check".toByteArray(Charsets.UTF_8)
    }

    private val random = SecureRandom()
    @Volatile private var dek: ByteArray? = null
    private val listeners = mutableListOf<(Boolean) -> Unit>()

    private val keyFile get() = File(dir, "vault.key")
    private val checkFile get() = File(dir, "vault.check")

    // An inaccessible record or a surviving check file means we cannot assume a fresh vault.
    val isSetUp: Boolean get() = !Files.notExists(keyFile.toPath()) || !Files.notExists(checkFile.toPath())
    val isOpen: Boolean get() = dek != null
    fun guard() = guard

    fun addListener(l: (Boolean) -> Unit) { synchronized(listeners) { listeners += l } }
    fun removeListener(l: (Boolean) -> Unit) { synchronized(listeners) { listeners -= l } }
    private fun notifyOpen(open: Boolean) { synchronized(listeners) { listeners.toList() }.forEach { it(open) } }

    private fun readBlob(): ByteArray {
        val b = runCatching { keyFile.readBytes() }.getOrElse { throw KeyLost(it) }
        if (b.size < MAGIC.size + 29 || !b.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) throw KeyLost(null)
        return try { seal.open(b.copyOfRange(MAGIC.size, b.size)) } catch (e: Exception) { throw KeyLost(e) }
    }
    private fun writeBlob(blob: ByteArray) = atomicWrite(keyFile, MAGIC + seal.seal(blob))

    private fun checkKey(k: ByteArray) = Hkdf.derive(k, ByteArray(0), "garble/check".toByteArray(), 32)
    private fun writeCheck(k: ByteArray) {
        val ck = checkKey(k)
        try {
            val iv = ByteArray(12).also { random.nextBytes(it) }
            val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(ck, "AES"), GCMParameterSpec(128, iv))
            atomicWrite(checkFile, iv + c.doFinal(CHECK))
        } finally { ck.fill(0) }
    }
    private fun confirms(k: ByteArray): Boolean {
        val b = runCatching { checkFile.readBytes() }.getOrNull() ?: return false
        if (b.size < 12 + 16) return false
        val ck = checkKey(k)
        return try {
            val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, SecretKeySpec(ck, "AES"), GCMParameterSpec(128, b, 0, 12))
            c.doFinal(b, 12, b.size - 12).contentEquals(CHECK)
        } catch (_: Exception) { false } finally { ck.fill(0) }
    }

    /** Makes a new vault protected by [password]. Anything left from an earlier vault is removed first. */
    fun create(password: CharArray) {
        try {
            require(password.size >= minPassword) { "Use at least $minPassword characters." }
            checkReserved(password)
            eraseFiles()
            val k = ByteArray(32).also { random.nextBytes(it) }
            val blob = KeyWrap.wrap(k, password, kdfChoices, random)
            guard.create()
            writeBlob(blob); writeCheck(k)
            synchronized(this) { dek?.fill(0); dek = k }
            notifyOpen(true)
        } finally { password.fill('\u0000') }
    }

    /** Checks a password against the stored key, applying the wrong-password limits. Returns the key. */
    private fun checkPassword(password: CharArray, onErase: () -> Unit): ByteArray {
        try {
            guard.check()
            val blob = readBlob()
            val k = try { KeyWrap.unwrap(blob, password) } catch (_: AEADBadTagException) {
                if (guard.failed()) { onErase(); throw WrongTryGuard.Erased() }
                throw WrongPassword(guard.remaining())
            }
            guard.succeeded(); return k
        } finally { password.fill('\u0000') }
    }

    /** Unlocks with the master password. [onErase] runs if the erase-after-10 setting is on and this was the tenth wrong try. */
    fun unlock(password: CharArray, onErase: () -> Unit) {
        if (password.size < minPassword) { password.fill('\u0000'); guard.check(); throw WrongPassword(0) }
        val k = checkPassword(password, onErase)
        synchronized(this) { dek?.fill(0); dek = k }
        notifyOpen(true)
    }

    /** Unlocks with a key released by fingerprint or phone PIN. */
    fun unlockWith(k: ByteArray) {
        try {
            guard.check()
            require(k.size == 32 && confirms(k)) { "That key doesn't open this vault." }
            synchronized(this) { dek?.fill(0); dek = k.clone() }
            guard.succeeded()
        } finally { k.fill(0) }
        notifyOpen(true)
    }

    /** A copy of the vault key while open, for wrapping with fingerprint or PIN and for the encrypted store. */
    fun key(): ByteArray = dek?.clone() ?: throw Locked()

    /** Changes the master password after checking the current one. */
    fun changePassword(old: CharArray, newPassword: CharArray, onErase: () -> Unit) {
        try {
            require(newPassword.size >= MIN_PASSWORD) { "Use at least $MIN_PASSWORD characters." }
            val k = checkPassword(old, onErase)
            try { checkReserved(newPassword); writeBlob(KeyWrap.wrap(k, newPassword, kdfChoices, random)) } finally { k.fill(0) }
        } finally { old.fill('\u0000'); newPassword.fill('\u0000') }
    }

    /** Confirms the master password without unlocking (used before erasing). */
    fun verify(password: CharArray, onErase: () -> Unit) { checkPassword(password, onErase).fill(0) }

    /** True if [password] is this vault's password. Only while unlocked, and it isn't counted as a try. */
    fun matchesPassword(password: CharArray): Boolean {
        try { if (!isOpen) return false; KeyWrap.unwrap(readBlob(), password).fill(0); return true } catch (_: Exception) { return false } finally { password.fill('\u0000') }
    }

    /** Compare only for credential routing and enrolment. An unreadable record is never a mismatch.
     * readBlob verifies the outer device seal before a password mismatch can be considered. */
    internal fun wouldOpen(password: CharArray, optional: Boolean = true): Boolean {
        try {
            if (optional && !isSetUp) return false
            val blob = readBlob()
            val key = try { KeyWrap.unwrap(blob, password) } catch (_: AEADBadTagException) { return false }
            key.fill(0)
            return true
        } finally { password.fill('\u0000') }
    }

    /** Forgets the vault key from memory. */
    fun lock() {
        val was: Boolean
        synchronized(this) { was = dek != null; dek?.fill(0); dek = null }
        if (was) notifyOpen(false)
    }

    private fun eraseFiles() { keyFile.delete(); checkFile.delete(); guard.delete() }

    /** Removes the vault, its keys and the wrong-try record. The caller removes the rest of the app's data. */
    fun erase() {
        lock(); eraseFiles(); seal.forget()
    }
}


/** One policy for enrolment, re-enrolment and password changes. */
internal enum class Credential { MASTER, DECOY, WIPE }
internal class CredentialUnavailable : IllegalStateException("Unable to unlock. Try again later.")

/** Older versions could give two actions the same credential. A decoy must never reveal the
 * real vault. A wipe requires a confirmed mismatch against every vault, even on upgrades.
 * Ordinary passwords go through the normal attempt limits exactly once. */
internal fun unlockRoute(
    candidate: CharArray, master: Vault, decoy: Vault, wipe: (CharArray) -> Boolean
): Credential {
    return try {
        when {
            decoy.wouldOpen(candidate.copyOf()) -> Credential.DECOY
            !wipe(candidate) -> Credential.MASTER
            master.wouldOpen(candidate.copyOf(), optional = false) -> throw CredentialUnavailable()
            else -> Credential.WIPE
        }
    } catch (_: Exception) { throw CredentialUnavailable() }
}

internal fun requireDistinct(
    target: Credential, candidate: CharArray, master: Vault, decoy: Vault, wipe: (CharArray) -> Boolean
) {
    val taken = try {
        (target != Credential.WIPE && wipe(candidate)) ||
            (target != Credential.DECOY && decoy.wouldOpen(candidate.copyOf())) ||
            (target != Credential.MASTER && master.wouldOpen(candidate.copyOf(), optional = false))
    } catch (_: Exception) {
        throw IllegalStateException("Could not check the existing credentials. Nothing was changed.")
    }
    require(!taken) { "Choose a different password or PIN. That one is already in use." }
}

/** Recover a partially written batch. Only encrypted files with hashed names are staged. */
internal class RecordBatch(private val dir: File) {
    private val undo = File(dir, ".undo")
    private val active = File(undo, ".active")
    private val record = Regex("[0-9a-f]{64}[.]rec")
    fun recover() {
        if (!undo.exists()) return
        if (active.exists()) {
            for (f in checkNotNull(undo.listFiles())) {
                if (f.name.matches(record)) {
                    Files.move(f.toPath(), File(dir, f.name).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } else if (f.name.endsWith(".absent") && f.name.removeSuffix(".absent").matches(record)) {
                    Files.deleteIfExists(File(dir, f.name.removeSuffix(".absent")).toPath())
                }
            }
            check(active.delete())
        }
        check(undo.deleteRecursively())
    }
    fun commit(files: List<File>, write: () -> Unit) {
        recover()
        check(undo.mkdir())
        try {
            files.forEach { f ->
                require(f.parentFile == dir && f.name.matches(record))
                if (f.exists()) {
                    // atomicWrite always replaces the file, so a link preserves its old contents.
                    val backup = File(undo, f.name)
                    try { Files.createLink(backup.toPath(), f.toPath()) }
                    catch (_: Exception) { f.copyTo(backup) }
                } else check(File(undo, f.name + ".absent").createNewFile())
            }
            check(active.createNewFile())
            write()
            check(active.delete())
        } catch (failure: Throwable) {
            runCatching { recover() }.onFailure { failure.addSuppressed(it) }
            throw failure
        }
        runCatching { undo.deleteRecursively() }
    }
}
