// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import uk.jj.garble.crypto.Pairing
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * A group: everyone who scanned the group's QR code shares one key. Each member has a random member
 * id so the app can tell who wrote what (and recognise its own messages).
 */
data class Group(
    val id: String,
    val name: String,
    val emoji: String,
    val colour: Int,
    val secret: ByteArray,
    val memberId: String,
    val createdAt: Long,
    val keepHistory: Boolean = true,
    /** Member ids seen in messages and the names they sent. */
    val members: Map<String, String> = emptyMap(),
) {
    override fun equals(other: Any?) = other is Group && other.id == id && other.name == name && other.emoji == emoji && other.colour == colour && other.keepHistory == keepHistory && other.members == members
    override fun hashCode() = id.hashCode()
    val threadId get() = "g-$id"

    companion object {
        const val QR_PREFIX = "GARBLEG1."
        fun create(name: String, emoji: String, colour: Int, random: SecureRandom = SecureRandom()): Group {
            val secret = ByteArray(32).also { random.nextBytes(it) }
            return Group(idFor(secret), name, emoji, colour, secret, ByteArray(8).also { random.nextBytes(it) }.hex(), System.currentTimeMillis())
        }
        /** The group id comes from the key, so every member's phone agrees on it. */
        fun idFor(secret: ByteArray) = MessageDigest.getInstance("SHA-256").digest("garble-group-id".toByteArray() + secret).copyOfRange(0, 12).hex()
        fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

        /** The join code: version | key 32 | name length | name | check 4. Anyone who scans it can read the group, so show it in person only. */
        fun joinCode(g: Group): String {
            val nb = Pairing.trimName(g.name).toByteArray()
            val body = byteArrayOf(1) + g.secret + byteArrayOf(nb.size.toByte()) + nb + byteArrayOf(g.emoji.toByteArray().size.toByte()) + g.emoji.toByteArray() + byteArrayOf(g.colour.toByte())
            val check = MessageDigest.getInstance("SHA-256").digest(body).copyOfRange(0, 4)
            return QR_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(body + check)
        }
        fun parseJoin(text: String, random: SecureRandom = SecureRandom()): Group {
            val t = text.trim(); require(t.startsWith(QR_PREFIX)) { "That isn't a Garble group code." }
            val raw = runCatching { Base64.getUrlDecoder().decode(t.substring(QR_PREFIX.length)) }.getOrNull() ?: throw IllegalArgumentException("That code didn't scan properly. Try again.")
            require(raw.size > 40) { "That code didn't scan properly. Try again." }
            val body = raw.copyOfRange(0, raw.size - 4)
            require(MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(body).copyOfRange(0, 4), raw.copyOfRange(raw.size - 4, raw.size))) { "That code didn't scan properly. Try again." }
            require(body[0].toInt() == 1) { "That group code is from a newer Garble. Update Garble." }
            val secret = body.copyOfRange(1, 33); var i = 33
            val nl = body[i++].toInt() and 0xff; val name = String(body, i, nl); i += nl
            val el = body[i++].toInt() and 0xff; val emoji = String(body, i, el); i += el
            val colour = body[i].toInt()
            return Group(idFor(secret), name, emoji, colour, secret, ByteArray(8).also { random.nextBytes(it) }.hex(), System.currentTimeMillis())
        }
    }
}

object GroupCodec {
    fun encode(list: List<Group>): ByteArray {
        val bo = ByteArrayOutputStream()
        DataOutputStream(bo).use { o ->
            o.writeInt(1); o.writeInt(list.size)
            for (g in list) {
                o.writeUTF(g.id); o.writeUTF(g.name); o.writeUTF(g.emoji); o.writeInt(g.colour); o.writeInt(g.secret.size); o.write(g.secret)
                o.writeUTF(g.memberId); o.writeLong(g.createdAt); o.writeBoolean(g.keepHistory)
                o.writeInt(g.members.size); g.members.forEach { (k, v) -> o.writeUTF(k); o.writeUTF(v) }
            }
        }
        return bo.toByteArray()
    }
    fun decode(b: ByteArray): List<Group> = DataInputStream(ByteArrayInputStream(b)).use { i ->
        require(i.readInt() == 1)
        List(i.readInt()) {
            val id = i.readUTF(); val name = i.readUTF(); val emoji = i.readUTF(); val colour = i.readInt()
            val secret = ByteArray(i.readInt()).also { i.readFully(it) }
            val mid = i.readUTF(); val at = i.readLong(); val keep = i.readBoolean()
            val members = HashMap<String, String>().apply { repeat(i.readInt()) { put(i.readUTF(), i.readUTF()) } }
            Group(id, name, emoji, colour, secret, mid, at, keep, members)
        }
    }
}

/** Groups while unlocked, like [ContactBook]. */
object GroupBook {
    private const val RECORD = "groups"
    private val _groups = MutableStateFlow<List<Group>>(emptyList())
    val groups: StateFlow<List<Group>> = _groups
    private var store: RecordStore? = null

    /** True if the saved group list couldn't be read. It is then left as it is: nothing is saved over it. */
    @Volatile var unreadable = false; private set
    @Synchronized fun open(s: RecordStore) {
        unreadable = false
        _groups.value = try { s.get(RECORD)?.let { GroupCodec.decode(it) } ?: emptyList() } catch (e: Exception) { unreadable = true; throw e }
        store = s
    }
    @Synchronized fun recover(s: RecordStore) { if (unreadable || store == null) { store = s; unreadable = false; _groups.value = emptyList() } }
    @Synchronized fun close() { _groups.value.forEach { it.secret.fill(0) }; _groups.value = emptyList(); store = null }
    private fun save(list: List<Group>) { (store ?: throw IllegalStateException(if (unreadable) "Garble couldn't read its saved groups, so nothing was changed." else "Garble is locked.")).put(RECORD, GroupCodec.encode(list)); _groups.value = list }
    @Synchronized fun add(g: Group) = save(_groups.value.filterNot { it.id == g.id } + g)
    @Synchronized fun update(g: Group) = save(_groups.value.map { if (it.id == g.id) g else it })
    @Synchronized fun delete(id: String) { save(_groups.value.filterNot { it.id == id }); Chats.forget("g-$id") }
    fun get(id: String) = _groups.value.firstOrNull { it.id == id }
    fun byThread(threadId: String) = if (threadId.startsWith("g-")) get(threadId.removePrefix("g-")) else null
}

/** Anything you can message: a contact or a group. */
data class Peer(val threadId: String, val name: String, val emoji: String, val colour: Int, val isGroup: Boolean, val verified: Boolean, val keepHistory: Boolean, val practice: Boolean = false) {
    companion object {
        fun of(c: Contact) = Peer(c.id, c.name, c.emoji, c.colour, false, c.verified, c.keepHistory, c.id.startsWith(PRACTICE))
        fun of(g: Group) = Peer(g.threadId, g.name, g.emoji, g.colour, true, false, g.keepHistory)
        fun find(threadId: String): Peer? = GroupBook.byThread(threadId)?.let { of(it) } ?: ContactBook.get(threadId)?.let { of(it) }
        fun all(): List<Peer> = ContactBook.contacts.value.map { of(it) } + GroupBook.groups.value.map { of(it) }
        const val PRACTICE = "practice-"
    }
}
