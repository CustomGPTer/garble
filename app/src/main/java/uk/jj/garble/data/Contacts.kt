// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.SecureRandom

/** A paired contact. Keys are only ever held inside the encrypted store and in memory while unlocked. */
data class Contact(
    val id: String,
    val name: String,
    val emoji: String,
    val colour: Int,
    val myPrivate: ByteArray,
    val myPublic: ByteArray,
    val theirPublic: ByteArray,
    val pairedAt: Long,
    val verified: Boolean,
    val blocked: Boolean = false,
    /** Message key state (see [uk.jj.garble.crypto.Ratchet]), made on first use. */
    val state: ByteArray = ByteArray(0),
    /** Keep an encrypted history of this chat on the phone. */
    val keepHistory: Boolean = true,
) {
    override fun equals(other: Any?) = other is Contact && other.id == id && other.name == name && other.emoji == emoji && other.colour == colour &&
        other.pairedAt == pairedAt && other.verified == verified && other.blocked == blocked && other.keepHistory == keepHistory && other.theirPublic.contentEquals(theirPublic) && other.state.contentEquals(state)
    override fun hashCode() = id.hashCode()

    companion object {
        val EMOJIS = listOf("🦊", "🐺", "🦉", "🐙", "🦋", "🐝", "🐢", "🦁", "🐯", "🐼", "🐧", "🦄", "🌙", "⭐", "🔥", "🌊", "🌿", "🍀", "⚡", "🎧", "🎯", "🚀", "💎", "🛡️")
        const val COLOURS = 8
        fun newId(random: SecureRandom = SecureRandom()) = ByteArray(12).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }
    }
}

/** Compact binary form of the contact list (the encrypted store does the protecting). */
object ContactCodec {
    private const val VERSION = 2
    fun encode(list: List<Contact>): ByteArray {
        val bo = ByteArrayOutputStream()
        DataOutputStream(bo).use { o ->
            o.writeInt(VERSION); o.writeInt(list.size)
            for (c in list) {
                o.writeUTF(c.id); o.writeUTF(c.name); o.writeUTF(c.emoji); o.writeInt(c.colour)
                bytes(o, c.myPrivate); bytes(o, c.myPublic); bytes(o, c.theirPublic)
                o.writeLong(c.pairedAt); o.writeBoolean(c.verified); o.writeBoolean(c.blocked); bytes(o, c.state)
                o.writeBoolean(c.keepHistory)
            }
        }
        return bo.toByteArray()
    }
    fun decode(data: ByteArray): List<Contact> {
        DataInputStream(ByteArrayInputStream(data)).use { i ->
            val v = i.readInt(); require(v in 1..VERSION) { "Unknown contact list version" }
            val n = i.readInt(); require(n in 0..10_000)
            return List(n) {
                val c = Contact(i.readUTF(), i.readUTF(), i.readUTF(), i.readInt(), bytes(i), bytes(i), bytes(i), i.readLong(), i.readBoolean(), i.readBoolean(), bytes(i))
                if (v >= 2) c.copy(keepHistory = i.readBoolean()) else c
            }
        }
    }
    private fun bytes(o: DataOutputStream, b: ByteArray) { o.writeInt(b.size); o.write(b) }
    private fun bytes(i: DataInputStream): ByteArray { val n = i.readInt(); require(n in 0..1_000_000); return ByteArray(n).also { i.readFully(it) } }
}

/** Where the contact list is kept: the encrypted store in the app, a map in tests. */
interface RecordStore {
    fun put(name: String, data: ByteArray)
    fun get(name: String): ByteArray?
    /** The on-device store overrides this with crash-recoverable encrypted record writes. */
    fun commit(records: Map<String, ByteArray>) { records.forEach { (name, data) -> put(name, data) } }
}

/**
 * The contact list while Garble is unlocked. Loaded when the vault opens and dropped from memory
 * (keys wiped) the moment it locks.
 */
object ContactBook {
    private const val RECORD = "contacts"
    private val _contacts = MutableStateFlow<List<Contact>>(emptyList())
    val contacts: StateFlow<List<Contact>> = _contacts
    private var store: RecordStore? = null

    /** True if the saved contact list couldn't be read. It is then left as it is: nothing is saved over it. */
    @Volatile var unreadable = false; private set

    @Synchronized fun open(s: RecordStore) {
        unreadable = false
        _contacts.value = try { s.get(RECORD)?.let { ContactCodec.decode(it) } ?: emptyList() } catch (e: Exception) { unreadable = true; throw e }
        store = s
    }

    /** Restoring a backup over a list that couldn't be read: start from empty so the backup can be saved. */
    @Synchronized fun recover(s: RecordStore) { if (unreadable || store == null) { store = s; unreadable = false; _contacts.value = emptyList() } }

    @Synchronized fun close() {
        _contacts.value.forEach { it.myPrivate.fill(0); it.state.fill(0) }
        _contacts.value = emptyList(); store = null
    }

    private fun save(list: List<Contact>) {
        val s = store ?: throw IllegalStateException(if (unreadable) "Garble couldn't read its saved contacts, so nothing was changed." else "Garble is locked.")
        s.put(RECORD, ContactCodec.encode(list))
        _contacts.value = list
    }

    /** Keep the same lock order as contact deletion: contacts, then chat history. */
    @Synchronized internal fun receive(previous: Contact, next: Contact, m: ChatMessage, keep: Boolean) {
        val s = checkNotNull(store)
        check(get(previous.id) === previous) { "Contact changed. Try again." }
        val list = _contacts.value.map { if (it === previous) next else it }
        Chats.commitReceipt(previous.id, m, keep, s, RECORD to ContactCodec.encode(list))
        _contacts.value = list
    }

    @Synchronized fun add(c: Contact) = save(_contacts.value.filterNot { it.id == c.id } + c)
    @Synchronized fun update(c: Contact) = save(_contacts.value.map { if (it.id == c.id) c else it })
    @Synchronized fun delete(id: String) {
        val gone = _contacts.value.firstOrNull { it.id == id }
        save(_contacts.value.filterNot { it.id == id })
        Chats.forget(id)
        gone?.myPrivate?.fill(0)
    }
    fun get(id: String) = _contacts.value.firstOrNull { it.id == id }
    /** True if this public key already belongs to a contact (the same code scanned twice). */
    fun knows(theirPublic: ByteArray) = _contacts.value.any { it.theirPublic.contentEquals(theirPublic) }
}
