// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.security

import android.app.Activity
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import androidx.annotation.RequiresApi
import java.io.File
import java.nio.file.Files
import java.security.KeyStore
import java.security.MessageDigest
import uk.jj.garble.R
import uk.jj.garble.Str
import uk.jj.garble.data.RecordStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import uk.jj.garble.ui.shown
import uk.jj.garble.ui.waitProblem

/**
 * Seal held in the phone's security chip (StrongBox where the phone has one). The key is only usable
 * while the phone is unlocked, and it never leaves the chip.
 */
class AndroidSeal(private val alias: String) : DeviceSeal {
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(create: Boolean): SecretKey {
        (store().getKey(alias, null) as? SecretKey)?.let { return it }
        check(create) { "The security chip's key for Garble is not available." }
        fun spec(strongBox: Boolean, unlockedOnly: Boolean) = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256)
            .setRandomizedEncryptionRequired(true).setIsStrongBoxBacked(strongBox).setUnlockedDeviceRequired(unlockedOnly).build()
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        // Best first: StrongBox + unlocked-only. Some phones refuse one of these, so fall back step by step.
        for ((sb, unlocked) in listOf(true to true, false to true, false to false)) {
            try { generator.init(spec(sb, unlocked)); return generator.generateKey() }
            catch (_: StrongBoxUnavailableException) { }
            catch (e: Exception) { if (!sb && !unlocked) throw e }
        }
        error("Unable to create the security chip key")
    }

    override fun seal(data: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(true)) }
        val iv = c.iv; require(iv.size == 12); return iv + c.doFinal(data)
    }
    override fun open(sealed: ByteArray): ByteArray {
        require(sealed.size > 28) { "Sealed key is damaged" }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, sealed.copyOfRange(0, 12))) }
        return c.doFinal(sealed.copyOfRange(12, sealed.size))
    }
    override fun forget() { try { store().deleteEntry(alias) } catch (_: Exception) { } }
}

/**
 * Encrypted storage for everything Garble keeps (contacts, keys, history). Each record is AES-256-GCM
 * under a key derived from the vault key, with the record's name bound in, and stored under a hashed
 * file name so not even the names show. Records can only be read while the vault is open.
 */
class SecureStore(private val dir: File, private val vault: Vault) : uk.jj.garble.data.RecordStore {
    private val random = SecureRandom()
    private fun fileFor(name: String): File {
        val h = MessageDigest.getInstance("SHA-256").digest(("garble-store:" + name).toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir, "$h.rec")
    }
    private fun recordKey(): ByteArray { val k = vault.key(); try { return Hkdf.derive(k, ByteArray(0), "garble/store".toByteArray(), 32) } finally { k.fill(0) } }

    private val batch = RecordBatch(dir)
    @Synchronized override fun put(name: String, data: ByteArray) {
        batch.recover()
        writeRecord(name, data)
    }
    @Synchronized override fun commit(records: Map<String, ByteArray>) {
        batch.commit(records.keys.map(::fileFor)) {
            records.forEach { (name, data) -> writeRecord(name, data) }
        }
    }
    private fun writeRecord(name: String, data: ByteArray) {
        val k = recordKey()
        try {
            val iv = ByteArray(12).also { random.nextBytes(it) }
            val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(128, iv)); c.updateAAD(name.toByteArray())
            atomicWrite(fileFor(name), iv + c.doFinal(data))
        } finally { k.fill(0) }
    }
    @Synchronized override fun get(name: String): ByteArray? {
        batch.recover()
        val f = fileFor(name); if (!f.isFile) return null
        val b = f.readBytes(); require(b.size >= 28) { "Record is damaged" }
        val k = recordKey()
        try {
            val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(128, b, 0, 12)); c.updateAAD(name.toByteArray())
            return c.doFinal(b, 12, b.size - 12)
        } finally { k.fill(0) }
    }
    fun delete(name: String) { fileFor(name).delete() }
    @Synchronized fun wipe(): Boolean = dir.listFiles()?.map { it.deleteRecursively() }?.all { it } ?: !dir.exists()
}

/**
 * Android's own file picker ("choose a file", "save as") covers Garble, which would otherwise count as
 * leaving it and lock it, losing the chosen file. While Garble's own picker is open it stays unlocked,
 * for at most [MAX_MS]. Turning the screen off still locks it straight away.
 */
object PickerHold {
    const val MAX_MS = 3 * 60_000L
    @Volatile private var until = 0L
    fun start() { until = SystemClock.elapsedRealtime() + MAX_MS }
    fun end() { until = 0L }
    /** Milliseconds left on the hold, 0 if none. */
    fun remaining(): Long = (until - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
}

/**
 * Optional quick unlock with fingerprint, face or the phone's own PIN/pattern, as in Password Vault.
 * The vault key is wrapped by a security-chip key that only works straight after one of those checks,
 * and that key is cancelled automatically if a new fingerprint or face is added to the phone.
 * Android 11 or later (Android 10 cannot tie a PIN check to a key).
 */
object QuickUnlock {
    private const val ALIAS = "garble-quick-unlock-v1"
    /** Given to onResult when the prompt was closed. A code, never shown. */
    const val CANCELLED = "Cancelled"
    private const val AUTH = BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    @Volatile private var active: CancellationSignal? = null
    /** True while the fingerprint or PIN prompt is on screen, so leaving for the phone's PIN screen doesn't lock Garble mid-way. */
    @Volatile var prompting = false; private set

    private fun saved(c: Context) = File(c.noBackupFilesDir, "quick-unlock")
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun available(c: Context): Boolean = Build.VERSION.SDK_INT >= 30 && try {
        c.getSystemService(BiometricManager::class.java).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS
    } catch (_: Exception) { false }

    fun enrolled(c: Context) = saved(c).isFile
    fun forget(c: Context) { saved(c).delete(); try { store().deleteEntry(ALIAS) } catch (_: Exception) { } }
    fun cancel() { val s = active; active = null; prompting = false; s?.cancel() }

    @RequiresApi(30)
    fun enroll(activity: Activity, vault: Vault, onResult: (String?) -> Unit) {
        try {
            require(available(activity)) { Str.t(R.string.set_up_a_screen_lock_first) }
            forget(activity)
            val key = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256)
                    .setUserAuthenticationRequired(true).setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
                    .setInvalidatedByBiometricEnrollment(true).build())
            }.generateKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
            prompt(activity, Str.t(R.string.turn_on_quick_unlock), cipher) { c, error ->
                if (c == null) { forget(activity); onResult(error ?: CANCELLED); return@prompt }
                try {
                    val clear = vault.key()
                    try { atomicWrite(saved(activity), c.iv + c.doFinal(clear)) } finally { clear.fill(0) }
                    onResult(null)
                } catch (e: Exception) { forget(activity); onResult(e.message?.let { shown(it) } ?: Str.t(R.string.unable_to_turn_on_quick_unlock)) }
            }
        } catch (e: Exception) { onResult(e.message ?: Str.t(R.string.quick_unlock_setup_failed)) }
    }

    @RequiresApi(30)
    fun unlock(activity: Activity, vault: Vault, onResult: (String?) -> Unit) {
        val cipher = try {
            require(enrolled(activity) && available(activity))
            val bytes = saved(activity).readBytes(); require(bytes.size > 28)
            val key = store().getKey(ALIAS, null) as SecretKey
            Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes.copyOfRange(0, 12))) } to bytes
        } catch (_: Exception) {
            forget(activity)
            onResult(Str.t(R.string.quick_unlock_is_no_longer_available))
            return
        }
        prompt(activity, Str.t(R.string.unlock_garble), cipher.first) { c, error ->
            if (c == null) { onResult(error); return@prompt }
            try { vault.unlockWith(c.doFinal(cipher.second.copyOfRange(12, cipher.second.size))); onResult(null) }
            catch (e: WrongTryGuard.LockedOut) { onResult(waitProblem(e.remainingMs)) }
            catch (_: Exception) { onResult(Str.t(R.string.unable_to_unlock_use_your_password)) }
        }
    }

    @RequiresApi(30)
    private fun prompt(activity: Activity, title: String, cipher: Cipher, result: (Cipher?, String?) -> Unit) {
        cancel(); val signal = CancellationSignal(); active = signal; prompting = true
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) { if (active !== signal) return; active = null; prompting = false; result(r.cryptoObject?.cipher, null) }
            override fun onAuthenticationError(code: Int, message: CharSequence) {
                if (active !== signal) return; active = null; prompting = false
                val quiet = code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED || code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                result(null, if (quiet) null else message.toString())
            }
        }
        BiometricPrompt.Builder(activity).setTitle(title).setSubtitle(Str.t(R.string.fingerprint_face_or_phone_pin))
            .setAllowedAuthenticators(AUTH).setConfirmationRequired(false)
            .build().authenticate(BiometricPrompt.CryptoObject(cipher), signal, activity.mainExecutor, callback)
    }
}

/** Plain (non-secret) preferences: look and behaviour only. Nothing here reveals contacts or messages. */
class Prefs(c: Context) {
    private val p = c.getSharedPreferences("garble_settings", Context.MODE_PRIVATE)
    enum class Theme { DARK, AMOLED, LIGHT }
    var theme: Theme
        get() = runCatching { Theme.valueOf(p.getString("theme", "DARK")!!) }.getOrDefault(Theme.DARK)
        set(v) { p.edit().putString("theme", v.name).apply() }
    var allowScreenshots: Boolean
        get() = p.getBoolean("screenshots", false)
        set(v) { p.edit().putBoolean("screenshots", v).apply() }
    /** 0 = lock as soon as Garble is left. */
    var autoLockMs: Long
        get() = p.getLong("autolock", 0L).coerceIn(0L, 15 * 60_000L)
        set(v) { p.edit().putLong("autolock", v).apply() }
    var openingAnimation: Boolean
        get() = p.getBoolean("opening", true)
        set(v) { p.edit().putBoolean("opening", v).apply() }
    /** How new garble looks by default. */
    var style: uk.jj.garble.crypto.Style
        get() = runCatching { uk.jj.garble.crypto.Style.valueOf(p.getString("style", "CODE")!!) }.getOrDefault(uk.jj.garble.crypto.Style.CODE)
        set(v) { p.edit().putString("style", v.name).apply() }
    fun clear() { p.edit().clear().commit() }
}

/** The name shown to people when they scan your pairing code. Kept in the encrypted store. */
object MyName {
    fun get(): String = runCatching { Garble.store.get("my-name")?.toString(Charsets.UTF_8) }.getOrNull() ?: ""
    fun set(name: String) { Garble.store.put("my-name", uk.jj.garble.crypto.Pairing.trimName(name).toByteArray(Charsets.UTF_8)) }
}

/**
 * Duress PINs. A decoy PIN typed at the lock screen opens a separate, empty-looking Garble (its own
 * vault). A wipe PIN erases everything. Both are optional and set only from inside the real Garble.
 */
object Duress {
    private fun wipeFile(c: Context) = File(c.noBackupFilesDir, "vault/duress")
    private val params = Argon2.Params(16384, 2, 1)
    private fun hash(pin: CharArray, salt: ByteArray): ByteArray { val b = String(pin).toByteArray(); try { return Argon2.hash(b, salt, params, 32) } finally { b.fill(0) } }
    fun wipeSet(c: Context) = !Files.notExists(wipeFile(c).toPath())
    fun setWipe(c: Context, pin: CharArray) {
        try {
            check(Garble.real.isOpen && !Garble.decoyActive && !wipeSet(c)) { "Could not set the PIN. Check your settings." }
            Garble.checkCredential(c, Credential.WIPE, pin)
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            atomicWrite(wipeFile(c), salt + hash(pin, salt))
        } finally { pin.fill('\u0000') }
    }
    fun clearWipe(c: Context) { wipeFile(c).delete() }
    fun matchesWipe(c: Context, pin: CharArray): Boolean {
        if (!wipeSet(c)) return false
        val b = wipeFile(c).readBytes()
        check(b.size == 48)
        return MessageDigest.isEqual(hash(pin, b.copyOfRange(0, 16)), b.copyOfRange(16, 48))
    }
}

/** The app's single set of security objects. */
object Garble {
    lateinit var real: Vault; private set
    lateinit var decoy: Vault; private set
    private lateinit var realStore: SecureStore
    private lateinit var decoyStore: SecureStore
    lateinit var prefs: Prefs; private set
    /** True while the decoy Garble (opened with the decoy PIN) is the one in use. */
    @Volatile var decoyActive = false; private set
    private var ready = false
    private val uiListeners = mutableListOf<(Boolean) -> Unit>()
    private var cache: File? = null
    private val wiper = android.os.Handler(android.os.Looper.getMainLooper())
    /** Decrypted files are removed a minute after Garble locks (time to finish opening one in another app). */
    private fun scheduleWipe(open: Boolean) {
        wiper.removeCallbacksAndMessages(null)
        if (!open) wiper.postDelayed({ if (!real.isOpen && !decoy.isOpen) runCatching { cache?.let { File(it, "in").deleteRecursively() } } }, 60_000)
    }

    val vault: Vault get() = if (decoyActive) decoy else real
    val store: SecureStore get() = if (decoyActive) decoyStore else realStore

    enum class Outcome { REAL, DECOY, WIPED }

    private fun books(open: Boolean, s: RecordStore) {
        if (open) { runCatching { uk.jj.garble.data.ContactBook.open(s) }; runCatching { uk.jj.garble.data.GroupBook.open(s) }; runCatching { uk.jj.garble.data.Chats.open(s) } }
        else { uk.jj.garble.data.ContactBook.close(); uk.jj.garble.data.GroupBook.close(); uk.jj.garble.data.Chats.close() }
    }
    private fun wire() {
        real.addListener { open -> if (!decoyActive) { books(open, realStore); notifyUi(open) } }
        decoy.addListener { open -> if (decoyActive) { books(open, decoyStore); if (!open) decoyActive = false; notifyUi(open) } }
    }
    private fun notifyUi(open: Boolean) { scheduleWipe(open); synchronized(uiListeners) { uiListeners.toList() }.forEach { it(open) } }
    /** Told whenever Garble (real or decoy) opens or locks. */
    fun addListener(l: (Boolean) -> Unit) { synchronized(uiListeners) { uiListeners += l } }
    fun removeListener(l: (Boolean) -> Unit) { synchronized(uiListeners) { uiListeners -= l } }

    @Synchronized fun init(c: Context) {
        if (ready) return
        val app = c.applicationContext
        val dir = File(app.noBackupFilesDir, "vault").apply { mkdirs() }
        val guard = WrongTryGuard(File(dir, "wrong-tries"), { SystemClock.elapsedRealtime() }, {
            runCatching { Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1).toLong() }.getOrDefault(-1L)
        })
        real = Vault(dir, AndroidSeal("garble-vault-seal-v1"), guard, checkReserved = { checkCredential(app, Credential.MASTER, it) })
        realStore = SecureStore(File(app.noBackupFilesDir, "store").apply { mkdirs() }, real)
        decoy = Vault(File(app.noBackupFilesDir, "decoy").apply { mkdirs() }, AndroidSeal("garble-decoy-seal-v1"), NoGuard(), listOf(Argon2.Params(16384, 2, 1)), minPassword = 4, checkReserved = { checkCredential(app, Credential.DECOY, it) })
        decoyStore = SecureStore(File(app.noBackupFilesDir, "decoy-store").apply { mkdirs() }, decoy)
        prefs = Prefs(app)
        wire()
        uk.jj.garble.data.Messenger.myName = { MyName.get() }
        cache = File(app.cacheDir, "garble")
        runCatching { File(cache, "in").deleteRecursively() }
        runCatching { File(cache, "out").listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.deleteRecursively() } }
        ready = true
    }

    /** Both password entry screens use the same checks before any irreversible action. */
    @Synchronized fun unlockAny(c: Context, password: CharArray, onErase: () -> Unit): Outcome {
        try {
            if (decoyActive || real.isOpen) throw CredentialUnavailable()
            return when (unlockRoute(password, real, decoy) { Duress.matchesWipe(c, it) }) {
                Credential.DECOY -> {
                    decoyActive = true
                    try {
                        decoy.unlock(password.copyOf()) {}
                        Outcome.DECOY
                    } catch (_: Exception) {
                        decoy.lock()
                        decoyActive = false
                        throw CredentialUnavailable()
                    }
                }
                Credential.WIPE -> { eraseEverything(c); Outcome.WIPED }
                Credential.MASTER -> { real.unlock(password.copyOf(), onErase); Outcome.REAL }
            }
        } finally { password.fill('\u0000') }
    }

    /** True if any duress PIN is set (the lock screen then accepts shorter entries). */
    fun duressSet(c: Context) = decoy.isSetUp || Duress.wipeSet(c)

    internal fun checkCredential(c: Context, role: Credential, pin: CharArray) {
        requireDistinct(role, pin, real, decoy) { Duress.matchesWipe(c, it) }
    }

    @Synchronized fun resetDecoy() {
        check(!decoyActive && real.isOpen) { "Unlock Garble first." }
        check(decoyStore.wipe()) { "Could not remove the old decoy data. Try again." }
        decoy.erase()
        check(!decoy.isSetUp) { "Could not remove the old decoy. Try again." }
    }

    fun lock() { decoy.lock(); real.lock() }

    /** Tests only: run with a vault whose chip key is simulated. */
    @androidx.annotation.VisibleForTesting
    fun useForTests(c: Context, v: Vault) {
        init(c); real = v; realStore = SecureStore(File(c.noBackupFilesDir, "store-test").apply { mkdirs() }, v)
        v.addListener { open -> books(open, realStore); notifyUi(open) }
    }

    /** Erases the Garble in use. From the real Garble (or the wipe PIN) that means everything, the decoy included. */
    fun eraseEverything(c: Context) {
        if (decoyActive) { decoyStore.wipe(); decoy.erase(); return }
        books(false, realStore)
        QuickUnlock.forget(c)
        realStore.wipe(); real.erase()
        decoyStore.wipe(); decoy.erase()
        Duress.clearWipe(c)
        runCatching { File(c.cacheDir, "garble").deleteRecursively() }
        prefs.clear()
    }
}
