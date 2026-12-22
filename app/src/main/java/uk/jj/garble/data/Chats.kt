// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import uk.jj.garble.crypto.FileCodec
import uk.jj.garble.crypto.GarbleCodec
import uk.jj.garble.crypto.Payload
import uk.jj.garble.crypto.Ratchet
import uk.jj.garble.crypto.Style
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/** One message in a chat. */
data class ChatMessage(
    val id: String,
    val outgoing: Boolean,
    val text: String,
    val at: Long,
    /** 0 = never. Set when the sender chose an expiry. */
    val expiresAt: Long = 0,
    val readOnce: Boolean = false,
    /** Set for outgoing messages, so the garble can be copied again. */
    val garble: String = "",
    val fileName: String = "",
    /** In groups: who wrote it. */
    val sender: String = "",
) {
    fun expired(now: Long = System.currentTimeMillis()) = expiresAt in 1..now
}

/**
 * Chat history, kept in the encrypted store (one record per contact) while unlocked, plus an index of
 * every message id seen, so opening the same garble twice shows it from history instead of failing.
 */
object Chats {
    private const val VERSION = 2
    private var store: RecordStore? = null
    private val cache = HashMap<String, MutableList<ChatMessage>>()
    private var seen = HashMap<String, String>() // message id -> contact id
    /** True if a saved record couldn't be read. It is then left exactly as it is, never written over. */
    @Volatile var unreadable = false; private set
    private val broken = HashSet<String>()
    private val _changes = MutableStateFlow(0)
    /** Bumps whenever any chat changes, so screens refresh. */
    val changes: StateFlow<Int> = _changes

    private val attachments = mutableMapOf<String, Decrypted.FileRead>()
    @Synchronized fun rememberFile(r: Decrypted.FileRead) {
        if (store != null && !r.message.readOnce) attachments[r.message.id] = r
    }
    @Synchronized fun pendingFile(id: String): Decrypted.FileRead? {
        val r = attachments[id] ?: return null
        if (r.message.expired() || !r.file.isFile) {
            attachments.remove(id)
            r.file.delete()
            return null
        }
        return r
    }
    @Synchronized fun releaseFile(id: String) { attachments.remove(id) }

    @Synchronized fun open(s: RecordStore) {
        attachments.clear()
        store = null
        cache.clear(); broken.clear(); unreadable = false
        seen = try { s.get("seen")?.let { decodeSeen(it) } ?: HashMap() } catch (e: Exception) { unreadable = true; throw e }
        store = s
        _changes.value++
    }
    @Synchronized fun close() { attachments.clear(); store = null; cache.clear(); seen.clear(); broken.clear(); _changes.value++ }

    private fun key(contactId: String) = "chat-$contactId"

    /** The chat's messages, or null if its record can't be read (it's then never saved over). */
    private fun load(contactId: String): MutableList<ChatMessage>? {
        cache[contactId]?.let { return it }
        if (contactId in broken) return null
        val s = store ?: return null
        val list = try { s.get(key(contactId))?.let { decode(it).toMutableList() } ?: mutableListOf() } catch (_: Exception) { broken += contactId; unreadable = true; return null }
        cache[contactId] = list
        return list
    }

    @Synchronized fun messages(contactId: String): List<ChatMessage> {
        val list = load(contactId) ?: return emptyList()
        // Drop anything past its expiry time.
        val now = System.currentTimeMillis()
        if (list.removeAll { it.expired(now) }) {
            _changes.value++
            // Preserve the filtered snapshot if storage is full. Reloading the stale
            // record on every recomposition would cause a refresh loop. The next save
            // persists this filtered snapshot, and reopening always filters again.
            runCatching { save(contactId, list) }
        }
        return list.toList()
    }

    @Synchronized fun last(contactId: String): ChatMessage? = messages(contactId).lastOrNull()

    @Synchronized fun add(contactId: String, m: ChatMessage, keep: Boolean) {
        val s = store ?: return
        seen[m.id] = contactId; s.put("seen", encodeSeen(seen))
        if (keep) {
            val list = load(contactId)
            if (list != null && list.none { it.id == m.id }) { list += m; save(contactId, list) }
        }
        _changes.value++
    }

    /** Stage the history, receipt and contact transition as a single store operation.
     * Nothing becomes visible in memory until the entire write has succeeded. */
    @Synchronized internal fun commitReceipt(
        contactId: String, m: ChatMessage, keep: Boolean,
        expected: RecordStore? = store, contact: Pair<String, ByteArray>? = null
    ) {
        val s = checkNotNull(store)
        check(expected === s)
        val updated = if (keep) {
            val history = checkNotNull(load(contactId)) { "Unreadable history" }
            if (history.any { it.id == m.id }) history else (history + m).toMutableList()
        } else null
        val index = HashMap(seen).apply { put(m.id, contactId) }
        val records = linkedMapOf<String, ByteArray>()
        if (updated != null) records[key(contactId)] = encode(updated)
        records["seen"] = encodeSeen(index)
        if (contact != null) records[contact.first] = contact.second
        s.commit(records)
        if (updated != null) cache[contactId] = updated
        seen = index
        _changes.value++
    }

    @Synchronized fun remove(contactId: String, id: String) {
        attachments.remove(id)?.file?.delete()
        val list = load(contactId) ?: return
        if (list.removeAll { it.id == id }) save(contactId, list)
        _changes.value++
    }

    @Synchronized fun clear(contactId: String) {
        attachments.values.filter { it.peer.threadId == contactId }.forEach { attachments.remove(it.message.id); it.file.delete() }
        broken -= contactId; cache[contactId] = mutableListOf(); save(contactId, mutableListOf())
        _changes.value++
    }

    @Synchronized fun forget(contactId: String) {
        clear(contactId); seen.entries.removeAll { it.value == contactId }; store?.put("seen", encodeSeen(seen))
    }

    @Synchronized fun wasSeen(id: String) = seen.containsKey(id)
    /** Every chat, for backups. */
    @Synchronized fun allChats(): Map<String, List<ChatMessage>> = seen.values.toSet().associateWith { messages(it) }.filterValues { it.isNotEmpty() }
    /** Restores chats from a backup (adds to what's here). */
    /** Restoring a backup over history that couldn't be read: unreadable records are replaced by the backup's. */
    @Synchronized fun recover(s: RecordStore) { if (store == null) { store = s; seen = HashMap() }; cache.clear(); unreadable = false }

    @Synchronized fun restore(chats: Map<String, List<ChatMessage>>, replaceUnreadable: Boolean = false) {
        val s = store ?: return
        for ((cid, incoming) in chats) {
            incoming.forEach { seen[it.id] = cid }
            val list = load(cid) ?: if (replaceUnreadable) mutableListOf<ChatMessage>().also { broken -= cid; cache[cid] = it } else continue
            val have = list.mapTo(HashSet()) { it.id }
            val add = incoming.filter { it.id !in have }
            if (add.isNotEmpty()) { list += add; list.sortBy { it.at }; save(cid, list) }
        }
        s.put("seen", encodeSeen(seen))
        _changes.value++
    }
    @Synchronized fun find(id: String): Pair<String, ChatMessage?>? { val cid = seen[id] ?: return null; return cid to messages(cid).firstOrNull { it.id == id } }

    private fun save(contactId: String, list: List<ChatMessage>) { store?.put(key(contactId), encode(list)) }

    fun encode(list: List<ChatMessage>): ByteArray {
        val bo = ByteArrayOutputStream()
        DataOutputStream(bo).use { o ->
            o.writeInt(VERSION); o.writeInt(list.size)
            for (m in list) {
                o.writeUTF(m.id); o.writeBoolean(m.outgoing); val t = m.text.toByteArray(); o.writeInt(t.size); o.write(t)
                o.writeLong(m.at); o.writeLong(m.expiresAt); o.writeBoolean(m.readOnce)
                val g = m.garble.toByteArray(); o.writeInt(g.size); o.write(g); o.writeUTF(m.fileName); o.writeUTF(m.sender)
            }
        }
        return bo.toByteArray()
    }
    fun decode(b: ByteArray): List<ChatMessage> = DataInputStream(ByteArrayInputStream(b)).use { i ->
        val v = i.readInt(); require(v in 1..VERSION)
        List(i.readInt()) {
            val id = i.readUTF(); val out = i.readBoolean(); val t = ByteArray(i.readInt()).also { i.readFully(it) }
            val at = i.readLong(); val exp = i.readLong(); val once = i.readBoolean(); val g = ByteArray(i.readInt()).also { i.readFully(it) }
            ChatMessage(id, out, String(t), at, exp, once, String(g), i.readUTF(), if (v >= 2) i.readUTF() else "")
        }
    }
    private fun encodeSeen(m: Map<String, String>): ByteArray {
        val bo = ByteArrayOutputStream()
        DataOutputStream(bo).use { o -> o.writeInt(m.size); for ((k, v) in m) { o.writeUTF(k); o.writeUTF(v) } }
        return bo.toByteArray()
    }
    private fun decodeSeen(b: ByteArray): HashMap<String, String> = DataInputStream(ByteArrayInputStream(b)).use { i -> HashMap<String, String>().apply { repeat(i.readInt()) { put(i.readUTF(), i.readUTF()) } } }
}

/** What the screens get back when opening garble. */
sealed class Decrypted {
    data class Read(val peer: Peer, val message: ChatMessage, val firstTime: Boolean) : Decrypted()
    data class FileRead(val peer: Peer, val message: ChatMessage, val file: File, val mime: String) : Decrypted()
    data class Sent(val peer: Peer, val message: ChatMessage?) : Decrypted()
    data class Blocked(val peer: Peer) : Decrypted()
    data class Gone(val peer: Peer) : Decrypted()
    /** Its disappearing timer had already run out when it was opened. */
    data class Expired(val peer: Peer) : Decrypted()
    data object NotForYou : Decrypted()
    data object Damaged : Decrypted()
    data object NoGarble : Decrypted()
    /** The input can be retried after freeing storage or recovering damaged history. */
    data object StorageError : Decrypted()
}

/** Sending and receiving, tying the codecs, contacts, groups and history together. */
object Messenger {
    /** The name sent with group messages. Set by the app. */
    var myName: () -> String = { "" }
    private fun expiry(at: Long, sec: Int) = if (sec > 0) at + sec * 1000L else 0L

    /** Encrypts [text] for a contact or group. A contact's keys are saved before the garble is returned. */
    @Synchronized fun send(threadId: String, text: String, expiresInSec: Int = 0, readOnce: Boolean = false, style: Style = Style.CODE): String {
        require(text.length <= GarbleCodec.MAX_TEXT) { "Messages can be up to ${"%,d".format(GarbleCodec.MAX_TEXT)} characters." }
        val now = System.currentTimeMillis()
        val p = Payload(text, now, expiresInSec, readOnce)
        GroupBook.byThread(threadId)?.let { g ->
            val raw = GarbleCodec.sealGroupRaw(g, myName(), p)
            val garble = GarbleCodec.render(raw, style)
            Chats.add(threadId, ChatMessage(GarbleCodec.idOf(raw), true, text, now, expiry(now, expiresInSec), readOnce, garble), g.keepHistory && !readOnce)
            return garble
        }
        val c = ContactBook.get(threadId) ?: throw IllegalStateException("Contact not found")
        val (raw, next) = GarbleCodec.sealRaw(c, p)
        ContactBook.update(next)
        val garble = GarbleCodec.render(raw, style)
        Chats.add(c.id, ChatMessage(GarbleCodec.idOf(raw), true, text, now, expiry(now, expiresInSec), readOnce, garble), c.keepHistory && !readOnce)
        return garble
    }

    /** Opens any text containing garble. A new contact message's key is used up and deleted (forward secrecy). */
    @Synchronized fun receive(text: String): Decrypted {
        if (!GarbleCodec.contains(text)) return Decrypted.NoGarble
        val (opened, next) = GarbleCodec.open(text, ContactBook.contacts.value, GroupBook.groups.value) { Chats.wasSeen(it) }
        return when (opened) {
            is GarbleCodec.Opened.Message -> {
                val p = opened.payload; val now = System.currentTimeMillis()
                val exp = expiry(p.sentAt, p.expiresInSec)
                val peer = opened.contact?.let { Peer.of(it) } ?: Peer.of(opened.group!!)
                val g = opened.group
                if (g != null && opened.senderId != null && g.members[opened.senderId] != opened.senderName) {
                    try { GroupBook.update(g.copy(members = g.members + (opened.senderId to (opened.senderName ?: "")))) }
                    catch (_: Exception) { return Decrypted.StorageError }
                }
                val first = !Chats.wasSeen(opened.id)
                val m = Chats.find(opened.id)?.second ?: ChatMessage(opened.id, false, p.text, p.sentAt, exp, p.readOnce, sender = opened.senderName.orEmpty())
                if (first) {
                    val keep = peer.keepHistory && !p.readOnce && !m.expired(now)
                    try {
                        if (next != null) ContactBook.receive(checkNotNull(opened.contact), next, m, keep)
                        else Chats.commitReceipt(peer.threadId, m, keep)
                    } catch (_: Exception) { return Decrypted.StorageError }
                }
                when {
                    m.expired() -> Decrypted.Expired(peer)
                    !first && p.readOnce -> Decrypted.Gone(peer)
                    else -> Decrypted.Read(peer, m, first)
                }
            }
            is GarbleCodec.Opened.Mine -> { val peer = opened.contact?.let { Peer.of(it) } ?: Peer.of(opened.group!!); Decrypted.Sent(peer, Chats.find(opened.id)?.second) }
            is GarbleCodec.Opened.FromBlocked -> Decrypted.Blocked(Peer.of(opened.contact))
            is GarbleCodec.Opened.AlreadyOpened -> Chats.find(opened.id)?.second?.let { Decrypted.Read(Peer.of(opened.contact), it, false) } ?: Decrypted.Gone(Peer.of(opened.contact))
            GarbleCodec.Opened.NotForYou -> Decrypted.NotForYou
            GarbleCodec.Opened.Damaged -> Decrypted.Damaged
        }
    }

    /** Encrypts a file for a contact into [out]. Returns the message id. */
    @Synchronized fun sendFile(contactId: String, name: String, size: Long, mime: String, input: InputStream, out: OutputStream, expiresInSec: Int = 0, readOnce: Boolean = false): String {
        val c = ContactBook.get(contactId) ?: throw IllegalStateException("Contact not found")
        val now = System.currentTimeMillis()
        val (next, id) = FileCodec.seal(c, FileCodec.Meta(name, size, mime, now, expiresInSec, readOnce), input, out)
        ContactBook.update(next)
        Chats.add(c.id, ChatMessage(id, true, "", now, expiry(now, expiresInSec), readOnce, fileName = name), c.keepHistory && !readOnce)
        return id
    }

    /** Opens a .garble file into [dir] (a private folder). The decrypted copy is the caller's to save or delete. */
    @Synchronized fun receiveFile(input: InputStream, dir: File): Decrypted {
        dir.mkdirs()
        var target: File? = null
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val incoming = java.security.DigestInputStream(input, digest)
        var keepFile = false
        var writeError = false
        try {
            val r = FileCodec.open(incoming, ContactBook.contacts.value) { _, meta ->
                val safe = meta.name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
                    .take(80).trim('.',' ').ifBlank { "file" }
                try {
                    val session = java.nio.file.Files.createTempDirectory(dir.toPath(), "delivery-").toFile()
                    val f = File(session, safe).also { target = it }
                    object : java.io.FileOutputStream(f) {
                        override fun write(b: ByteArray) {
                            try { super.write(b) } catch (e: java.io.IOException) { writeError = true; throw e }
                        }
                    }
                } catch (e: Exception) { writeError = true; throw e }
            }
            return when (r) {
                is FileCodec.Result.Opened -> {
                    val peer = Peer.of(r.contact)
                    val m = ChatMessage(r.id, false, "", r.meta.sentAt, expiry(r.meta.sentAt, r.meta.expiresInSec), r.meta.readOnce, fileName = r.meta.name)
                    try { ContactBook.receive(r.contact, r.next, m, r.contact.keepHistory && !r.meta.readOnce && !m.expired()) }
                    catch (_: Exception) { return Decrypted.StorageError }
                    if (m.expired()) return Decrypted.Expired(peer)
                    val ready = Decrypted.FileRead(peer, m, checkNotNull(target), r.meta.mime)
                    Chats.rememberFile(ready)
                    keepFile = true
                    ready
                }
                is FileCodec.Result.Mine -> Decrypted.Sent(Peer.of(r.contact), null)
                is FileCodec.Result.Blocked -> Decrypted.Blocked(Peer.of(r.contact))
                is FileCodec.Result.AlreadyOpened -> {
                    // Retry only the exact same attachment during this unlocked session.
                    val buffer = ByteArray(32768)
                    var remaining = FileCodec.MAX_BYTES + 2_000_000L
                    while (true) {
                        val count = incoming.read(buffer)
                        if (count < 0) break
                        remaining -= count
                        if (count == 0 || remaining < 0) return Decrypted.Damaged
                    }
                    val id = digest.digest().take(12).joinToString("") { "%02x".format(it) }
                    Chats.pendingFile(id)?.takeIf { it.peer.threadId == r.contact.id } ?: Decrypted.Gone(Peer.of(r.contact))
                }
                FileCodec.Result.NotForYou -> Decrypted.NotForYou
                FileCodec.Result.Damaged -> if (writeError) Decrypted.StorageError else Decrypted.Damaged
            }
        } finally {
            if (!keepFile) target?.let { it.delete(); it.parentFile?.delete() }
        }
    }

    // ---- Practice contact: a pretend partner on this phone, for learning the flow ----
    private const val PARTNER = "practice-partner"
    private val replies = listOf(
        "Hi! I'm your practice partner. You just opened your first garble 🎉",
        "Nice one. Try encrypting a reply in WhatsApp next: type, select, tap Garble.",
        "Everything you send is locked to one person. Only their phone can open it.",
        "Got it! When you're ready, pair a real contact in person and compare the six words.",
    )

    /** Backups made before per-chat partners contain only this phone's half of a practice
     * conversation. Keep its id, history and customisations, and pair fresh local partners. */
    @Synchronized fun ensurePractice(store: RecordStore, id: String): Boolean {
        val mine = checkNotNull(ContactBook.get(id))
        require(id.startsWith(Peer.PRACTICE))
        val key = "$PARTNER-$id"
        fun partner(k: String) = store.get(k)?.let { ContactCodec.decode(it).firstOrNull() }
            ?.takeIf { it.myPublic.contentEquals(mine.theirPublic) && it.theirPublic.contentEquals(mine.myPublic) }
        if (partner(key) != null) return false
        val legacy = partner(PARTNER)
        if (legacy != null) {
            store.put(key, ContactCodec.encode(listOf(legacy)))
            return false
        }
        createPractice(store, mine)
        return true
    }

    @Synchronized fun createPractice(store: RecordStore, previous: Contact? = null): Contact {
        val me = uk.jj.garble.crypto.X25519.generate(); val them = uk.jj.garble.crypto.X25519.generate()
        val id = previous?.id ?: (Peer.PRACTICE + Contact.newId())
        val mine = previous?.copy(myPrivate = me.privateKey, myPublic = me.publicKey, theirPublic = them.publicKey, state = byteArrayOf()) ?: Contact(id, "Practice partner", "🤖", 4, me.privateKey, me.publicKey, them.publicKey, System.currentTimeMillis(), false)
        val partner = Contact("partner", "You", "🙂", 0, them.privateKey, them.publicKey, me.publicKey, System.currentTimeMillis(), false)
        store.put("$PARTNER-$id", ContactCodec.encode(listOf(partner)))
        ContactBook.add(mine)
        return mine
    }

    /** The practice partner's reply to what you sent, as garble for you to open. */
    @Synchronized fun practiceReply(store: RecordStore, id: String = ContactBook.contacts.value.first { it.id.startsWith(Peer.PRACTICE) }.id): String {
        ensurePractice(store, id)
        val partner = store.get("$PARTNER-$id")?.let { ContactCodec.decode(it).first() } ?: throw IllegalStateException("No practice partner")
        val n = Ratchet.of(partner).sendN
        val (g, next) = GarbleCodec.seal(partner, Payload(replies[n % replies.size], System.currentTimeMillis()))
        store.put("$PARTNER-$id", ContactCodec.encode(listOf(next)))
        return g
    }
}
