// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.data

import uk.jj.garble.crypto.Ratchet
import uk.jj.garble.crypto.XChaCha
import uk.jj.garble.security.Argon2
import uk.jj.garble.security.KeyWrap
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.security.SecureRandom

/**
 * Encrypted backup of contacts, keys, groups and chats, protected by its own password
 * (Argon2id 64 MB, 3 passes + XChaCha20-Poly1305). Restoring onto a new phone means nobody has to pair
 * again.
 *
 * After a restore, each contact's sending keys are moved forward [SEND_SKIP] steps, so messages sent
 * from the restored copy never reuse a message number that was already used before the backup was
 * made. The other phone simply notes the gap.
 *
 * File: "GARBLEBK" | version 1 | salt 16 | memory, passes, lanes (12) | nonce 24 | sealed data
 */
object Backup {
    const val EXTENSION = ".garblebackup"
    const val SEND_SKIP = 500
    private val MAGIC = "GARBLEBK".toByteArray()
    private val random = SecureRandom()
    var kdf = Argon2.Params(65536, 3, 1)

    class WrongPassword : IllegalArgumentException("That password doesn't open this backup.")
    class NotABackup : IllegalArgumentException("That isn't a Garble backup file.")

    data class Contents(val myName: String, val contacts: List<Contact>, val groups: List<Group>, val chats: Map<String, List<ChatMessage>>)

    private fun key(password: CharArray, salt: ByteArray, p: Argon2.Params): ByteArray {
        val bb = Charsets.UTF_8.encode(CharBuffer.wrap(password)); val pw = ByteArray(bb.remaining()).also { bb.get(it) }
        try { return Argon2.hash(pw, salt, p, 32) } catch (_: OutOfMemoryError) { throw KeyWrap.NotEnoughMemory() } finally { pw.fill(0); if (bb.hasArray()) bb.array().fill(0) }
    }

    fun write(c: Contents, password: CharArray): ByteArray {
        val bo = ByteArrayOutputStream()
        DataOutputStream(bo).use { o ->
            o.writeInt(1); o.writeUTF(c.myName)
            ContactCodec.encode(c.contacts).let { o.writeInt(it.size); o.write(it) }
            GroupCodec.encode(c.groups).let { o.writeInt(it.size); o.write(it) }
            o.writeInt(c.chats.size)
            for ((k, v) in c.chats) { o.writeUTF(k); Chats.encode(v).let { o.writeInt(it.size); o.write(it) } }
        }
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val header = MAGIC + byteArrayOf(1) + salt + ByteBuffer.allocate(12).putInt(kdf.memoryKb).putInt(kdf.iterations).putInt(kdf.parallelism).array()
        val nonce = XChaCha.nonce(random)
        val k = key(password, salt, kdf)
        try { return header + nonce + XChaCha.seal(k, nonce, bo.toByteArray(), header) } finally { k.fill(0); password.fill('\u0000') }
    }

    fun read(file: ByteArray, password: CharArray): Contents {
        try {
            val h = MAGIC.size + 1 + 16 + 12
            if (file.size < h + 24 + 16 || !file.copyOfRange(0, MAGIC.size).contentEquals(MAGIC) || file[MAGIC.size].toInt() != 1) throw NotABackup()
            val header = file.copyOfRange(0, h)
            val b = ByteBuffer.wrap(header, MAGIC.size + 17, 12); val p = Argon2.Params(b.int, b.int, b.int)
            require(p.memoryKb in 8192..1_048_576 && p.iterations in 1..10) { "Unsupported backup settings" }
            val k = key(password, header.copyOfRange(MAGIC.size + 1, MAGIC.size + 17), p)
            val data = try { XChaCha.open(k, file.copyOfRange(h, h + 24), file.copyOfRange(h + 24, file.size), header) } catch (_: XChaCha.AuthFailed) { throw WrongPassword() } finally { k.fill(0) }
            DataInputStream(ByteArrayInputStream(data)).use { i ->
                require(i.readInt() == 1)
                val name = i.readUTF()
                fun blob() = ByteArray(i.readInt()).also { i.readFully(it) }
                val contacts = ContactCodec.decode(blob()); val groups = GroupCodec.decode(blob())
                val chats = HashMap<String, List<ChatMessage>>().apply { repeat(i.readInt()) { put(i.readUTF(), Chats.decode(blob())) } }
                return Contents(name, contacts, groups, chats)
            }
        } finally { password.fill('\u0000') }
    }

    /** Moves a restored contact's sending keys forward so no message number is ever used twice. */
    fun skipAhead(c: Contact): Contact {
        if (c.state.isEmpty()) return c
        val r = Ratchet.decode(c.state)
        repeat(SEND_SKIP) { r.nextSend().second.fill(0) }
        return c.copy(state = r.encode())
    }
}
