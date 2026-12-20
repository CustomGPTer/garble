// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.crypto

import uk.jj.garble.data.Contact
import uk.jj.garble.data.Group
import uk.jj.garble.security.Hkdf
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Per-contact message keys with forward secrecy.
 *
 * Each direction has its own chain key. Every message uses the next key in the chain, and the chain
 * then moves on through a one-way function, so a key taken from this phone later can't open older
 * messages. Garble can travel by any route, so messages may arrive out of order or not at all:
 * keys for skipped messages are kept (up to [MAX_SKIPPED]) until those messages turn up.
 *
 * Header keys hide which message number this is and, with trial decryption, which contact it's from.
 */
class Ratchet(
    var sendChain: ByteArray, var sendN: Int,
    var recvChain: ByteArray, var recvN: Int,
    val headerSend: ByteArray, val headerRecv: ByteArray,
    val skipped: LinkedHashMap<Int, ByteArray> = LinkedHashMap(),
) {
    companion object {
        const val MAX_SKIPPED = 2000
        const val MAX_GAP = 2000
        private const val VERSION = 1

        /** Fresh state from the pairing keys. Both phones derive mirror-image chains. */
        fun start(c: Contact): Ratchet {
            val root = Pairing.rootKey(c.myPrivate, c.myPublic, c.theirPublic)
            try {
                fun k(label: String, pub: ByteArray) = Hkdf.derive(root, pub, label.toByteArray(), 32)
                return Ratchet(k("garble-chain-v1", c.myPublic), 0, k("garble-chain-v1", c.theirPublic), 0, k("garble-header-v1", c.myPublic), k("garble-header-v1", c.theirPublic))
            } finally { root.fill(0) }
        }

        fun of(c: Contact): Ratchet = if (c.state.isEmpty()) start(c) else decode(c.state)

        fun decode(b: ByteArray): Ratchet = DataInputStream(ByteArrayInputStream(b)).use { i ->
            require(i.readInt() == VERSION)
            fun k() = ByteArray(32).also { i.readFully(it) }
            val r = Ratchet(k(), i.readInt(), k(), i.readInt(), k(), k())
            repeat(i.readInt().also { require(it in 0..MAX_SKIPPED) }) { r.skipped[i.readInt()] = k() }
            r
        }
        private fun hmac(key: ByteArray, b: Byte): ByteArray = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(byteArrayOf(b)) }
        /** One step: message key and the next chain key. */
        fun step(chain: ByteArray): Pair<ByteArray, ByteArray> = hmac(chain, 1) to hmac(chain, 2)
    }

    fun encode(): ByteArray {
        val bo = ByteArrayOutputStream()
        DataOutputStream(bo).use { o ->
            o.writeInt(VERSION); o.write(sendChain); o.writeInt(sendN); o.write(recvChain); o.writeInt(recvN); o.write(headerSend); o.write(headerRecv)
            o.writeInt(skipped.size); for ((n, k) in skipped) { o.writeInt(n); o.write(k) }
        }
        return bo.toByteArray()
    }

    /** Key for the next message this phone sends. */
    fun nextSend(): Pair<Int, ByteArray> {
        val (mk, next) = step(sendChain); sendChain.fill(0); sendChain = next
        return (sendN++) to mk
    }

    /** Key for incoming message [n], or null if it was already opened (its key is gone) or is impossibly far ahead. */
    fun keyFor(n: Int): ByteArray? {
        if (n < recvN) return skipped.remove(n)
        if (n - recvN > MAX_GAP) return null
        var chain = recvChain
        while (recvN < n) {
            val (mk, next) = step(chain); if (chain !== recvChain) chain.fill(0); chain = next
            skipped[recvN] = mk; recvN++
            while (skipped.size > MAX_SKIPPED) { val oldest = skipped.keys.first(); skipped.remove(oldest)?.fill(0) }
        }
        val (mk, next) = step(chain); if (chain !== recvChain) chain.fill(0)
        recvChain.fill(0); recvChain = next; recvN = n + 1
        return mk
    }

    fun wipe() { sendChain.fill(0); recvChain.fill(0); headerSend.fill(0); headerRecv.fill(0); skipped.values.forEach { it.fill(0) } }
}

/** What's inside a message, before padding. */
data class Payload(val text: String, val sentAt: Long, val expiresInSec: Int = 0, val readOnce: Boolean = false, val type: Int = TYPE_TEXT, val fileName: String = "", val data: ByteArray = ByteArray(0)) {
    companion object { const val TYPE_TEXT = 0; const val TYPE_FILE = 1 }
}

/** How garble looks when sent: code-style text (default) or ordinary-looking words. */
enum class Style { CODE, WORDS }

/**
 * Words disguise: the same bytes written as everyday English words (11 bits a word, from the standard
 * 2,048-word list). About three times longer than code style, but looks like a list of words.
 */
object WordStyle {
    private val index by lazy { Pairing.words.withIndex().associate { (i, w) -> w to i } }
    fun encode(raw: ByteArray): String {
        val words = mutableListOf<String>(); var acc = 0L; var bits = 0
        for (b in raw) { acc = (acc shl 8) or (b.toLong() and 0xff); bits += 8; while (bits >= 11) { bits -= 11; words += Pairing.words[((acc shr bits) and 0x7ff).toInt()] } }
        if (bits > 0) words += Pairing.words[((acc shl (11 - bits)) and 0x7ff).toInt()]
        return words.chunked(12).joinToString("\n") { it.joinToString(" ") }
    }
    fun decode(words: List<String>, byteCount: Int): ByteArray? {
        val out = ByteArray(byteCount); var acc = 0L; var bits = 0; var o = 0
        for (w in words) { val v = index[w] ?: return null; acc = (acc shl 11) or v.toLong(); bits += 11; while (bits >= 8 && o < byteCount) { bits -= 8; out[o++] = (acc shr bits).toByte() }; acc = acc and ((1L shl bits) - 1) }
        return if (o == byteCount) out else null
    }
    fun wordsFor(byteCount: Int) = (byteCount * 8 + 10) / 11
    /** Runs of list words in [text], longest first. */
    fun runs(text: String, min: Int): List<List<String>> {
        val out = mutableListOf<List<String>>(); var cur = mutableListOf<String>()
        for (t in text.lowercase().split(Regex("[^a-z]+"))) { if (t.isEmpty()) continue; if (index.containsKey(t)) cur.add(t) else { if (cur.size >= min) out += cur; cur = mutableListOf() } }
        if (cur.size >= min) out += cur
        return out.sortedByDescending { it.size }
    }
}

/**
 * The garble format.
 *
 * Text message to a contact: 1 | nonce(24) | header = XChaCha(headerKey, nonce, n:4) (20) | body = XChaCha(messageKey, nonce, padded payload)
 * Group message:             3 | nonce(24) | header = XChaCha(groupHeaderKey, nonce, "GRP1") | body = XChaCha(HKDF(groupKey, nonce), nonce, padded(sender id, sender name, payload))
 * As text: "gx1." + base64url (code style), or the same bytes as words (words style). Text round it,
 * spaces and line breaks added by other apps are ignored.
 *
 * Padded payloads are rounded up to 128, 256, 512 … bytes so short and long messages look alike, and
 * because garble only comes in those lengths it can be cut cleanly out of surrounding text.
 */
object GarbleCodec {
    const val PREFIX = "gx1."
    const val V_TEXT: Byte = 1
    const val V_GROUP: Byte = 3
    const val HEADER = 4 + XChaCha.TAG
    const val MAX_TEXT = 20_000
    private val GROUP_MARK = "GRP1".toByteArray()
    private val random = SecureRandom()
    private val FIND = Regex("gx1\\.[A-Za-z0-9_\\-\\s]{40,}")

    sealed class Opened {
        /** [contact] or [group] is set. For groups, [senderId]/[senderName] say who wrote it. */
        data class Message(val contact: Contact?, val group: Group?, val payload: Payload, val id: String, val senderId: String? = null, val senderName: String? = null) : Opened()
        /** This phone sent it. */
        data class Mine(val contact: Contact?, val group: Group?, val id: String) : Opened()
        data class FromBlocked(val contact: Contact) : Opened()
        /** For a known contact, but its key has already been used (opened before). */
        data class AlreadyOpened(val contact: Contact, val id: String) : Opened()
        data object NotForYou : Opened()
        data object Damaged : Opened()
    }

    private fun bucketsUpTo(max: Int): List<Int> { val out = mutableListOf<Int>(); var b = 128; while (b <= 4096) { out += b; b *= 2 }; b = 8192; while (b <= max) { out += b; b += 4096 }; return out }
    /** Every possible message size in bytes, longest first. */
    val rawLengths: List<Int> by lazy { bucketsUpTo(256 * 1024).map { 1 + 24 + HEADER + it + XChaCha.TAG }.sortedDescending() }
    private val textLengths: List<Int> by lazy { rawLengths.map { (it * 4 + 2) / 3 } }

    /** Short id for a message, the same on both phones whichever style it was sent in. */
    fun idOf(raw: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(raw).copyOfRange(0, 12).joinToString("") { "%02x".format(it) }

    fun render(raw: ByteArray, style: Style) = if (style == Style.WORDS) WordStyle.encode(raw) else PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(raw)

    /** Possible messages in [text] as raw bytes, best guess first (code style, then words style). */
    fun candidates(text: String): List<ByteArray> {
        val out = mutableListOf<ByteArray>()
        for (m in FIND.findAll(text)) {
            val body = m.value.filterNot { it.isWhitespace() }.substring(PREFIX.length)
            for (len in textLengths) if (len <= body.length) runCatching { Base64.getUrlDecoder().decode(body.substring(0, len)) }.getOrNull()?.let { out += it }
        }
        val minWords = WordStyle.wordsFor(rawLengths.last())
        // Ordinary words next to the garble can also be list words, so try a few starting points, from the front and lined up with the end.
        for (run in WordStyle.runs(text, minWords)) for (len in rawLengths) {
            val w = WordStyle.wordsFor(len); if (w > run.size) continue
            val starts = (0..minOf(run.size - w, 12)).toMutableSet().apply { (maxOf(0, run.size - w - 12)..(run.size - w)).forEach { add(it) } }
            for (st in starts.sorted()) WordStyle.decode(run.subList(st, st + w), len)?.takeIf { it[0] == V_TEXT || it[0] == V_GROUP }?.let { out += it }
        }
        return out.filter { it.isNotEmpty() && (it[0] == V_TEXT || it[0] == V_GROUP) }
    }
    fun contains(text: String) = candidates(text).isNotEmpty()

    fun bucket(n: Int): Int { var b = 128; while (b < n && b < 4096) b *= 2; return if (n <= b) b else ((n + 4095) / 4096) * 4096 }
    fun pad(payload: ByteArray): ByteArray {
        val out = ByteArray(bucket(payload.size + 4))
        ByteBuffer.wrap(out).putInt(payload.size); System.arraycopy(payload, 0, out, 4, payload.size)
        return out
    }
    fun unpad(b: ByteArray): ByteArray { val n = ByteBuffer.wrap(b).int; require(n in 0..b.size - 4); return b.copyOfRange(4, 4 + n) }

    fun encodePayload(p: Payload): ByteArray {
        val bo = ByteArrayOutputStream()
        DataOutputStream(bo).use { o ->
            o.writeByte(p.type); o.writeByte(if (p.readOnce) 1 else 0); o.writeLong(p.sentAt); o.writeInt(p.expiresInSec)
            val t = p.text.toByteArray(Charsets.UTF_8); o.writeInt(t.size); o.write(t)
            if (p.type == Payload.TYPE_FILE) { o.writeUTF(p.fileName); o.writeInt(p.data.size); o.write(p.data) }
        }
        return bo.toByteArray()
    }
    fun decodePayload(b: ByteArray): Payload = DataInputStream(ByteArrayInputStream(b)).use { i ->
        val type = i.readUnsignedByte(); val flags = i.readUnsignedByte(); val at = i.readLong(); val exp = i.readInt()
        val tn = i.readInt(); require(tn in 0..b.size); val text = ByteArray(tn).also { i.readFully(it) }.toString(Charsets.UTF_8)
        if (type == Payload.TYPE_FILE) {
            val name = i.readUTF(); val dn = i.readInt(); require(dn in 0..b.size)
            Payload(text, at, exp, flags and 1 == 1, type, name, ByteArray(dn).also { i.readFully(it) })
        } else Payload(text, at, exp, flags and 1 == 1, type)
    }

    /** Message bytes for [c], and the contact with its keys moved on. The caller saves the contact first. */
    fun sealRaw(c: Contact, p: Payload): Pair<ByteArray, Contact> {
        val r = Ratchet.of(c)
        val (n, mk) = r.nextSend()
        try {
            val nonce = XChaCha.nonce(random)
            val head = XChaCha.seal(r.headerSend, nonce, ByteBuffer.allocate(4).putInt(n).array(), byteArrayOf(V_TEXT))
            val aad = byteArrayOf(V_TEXT) + nonce + head
            return (aad + XChaCha.seal(mk, nonce, pad(encodePayload(p)), aad)) to c.copy(state = r.encode())
        } finally { mk.fill(0) }
    }

    fun seal(c: Contact, p: Payload, style: Style = Style.CODE): Pair<String, Contact> {
        require(p.text.length <= MAX_TEXT) { "Messages can be up to ${"%,d".format(MAX_TEXT)} characters." }
        val (raw, next) = sealRaw(c, p)
        return render(raw, style) to next
    }

    fun groupHeaderKey(g: Group) = Hkdf.derive(g.secret, ByteArray(0), "garble-group-header-v1".toByteArray(), 32)
    fun groupMessageKey(g: Group, nonce: ByteArray) = Hkdf.derive(g.secret, nonce, "garble-group-msg-v1".toByteArray(), 32)

    fun sealGroupRaw(g: Group, myName: String, p: Payload): ByteArray {
        val nonce = XChaCha.nonce(random)
        val hk = groupHeaderKey(g); val mk = groupMessageKey(g, nonce)
        try {
            val head = XChaCha.seal(hk, nonce, GROUP_MARK, byteArrayOf(V_GROUP))
            val aad = byteArrayOf(V_GROUP) + nonce + head
            val name = Pairing.trimName(myName).toByteArray()
            val inner = hexBytes(g.memberId) + byteArrayOf(name.size.toByte()) + name + encodePayload(p)
            return aad + XChaCha.seal(mk, nonce, pad(inner), aad)
        } finally { hk.fill(0); mk.fill(0) }
    }
    fun sealGroup(g: Group, myName: String, p: Payload, style: Style = Style.CODE): String {
        require(p.text.length <= MAX_TEXT) { "Messages can be up to ${"%,d".format(MAX_TEXT)} characters." }
        return render(sealGroupRaw(g, myName, p), style)
    }
    private fun hexBytes(h: String) = ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private fun hexOf(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    private fun readHeader(key: ByteArray, raw: ByteArray): ByteArray? = try {
        XChaCha.open(key, raw.copyOfRange(1, 25), raw.copyOfRange(25, 25 + HEADER), byteArrayOf(raw[0]))
    } catch (_: XChaCha.AuthFailed) { null }

    /**
     * Opens text containing garble by trying each contact's and group's header key. For a new contact
     * message, also returns the contact with its keys moved on (the used key is deleted); the caller saves it.
     */
    fun open(text: String, contacts: List<Contact>, groups: List<Group> = emptyList(), alreadyRead: (String) -> Boolean = { false }): Pair<Opened, Contact?> {
        var result: Pair<Opened, Contact?> = Opened.Damaged to null
        for (raw in candidates(text)) {
            result = openRaw(raw, contacts, groups, alreadyRead)
            if (result.first != Opened.Damaged && result.first != Opened.NotForYou) return result
        }
        return result
    }

    fun openRaw(raw: ByteArray, contacts: List<Contact>, groups: List<Group> = emptyList(), alreadyRead: (String) -> Boolean = { false }): Pair<Opened, Contact?> {
        if (raw.size < 1 + 24 + HEADER + 128 + XChaCha.TAG) return Opened.Damaged to null
        val id = idOf(raw)
        val nonce = raw.copyOfRange(1, 25); val aad = raw.copyOfRange(0, 25 + HEADER); val body = raw.copyOfRange(25 + HEADER, raw.size)
        when (raw[0]) {
            V_TEXT -> for (c in contacts) {
                val r = try { Ratchet.of(c) } catch (_: Exception) { continue }
                if (readHeader(r.headerSend, raw) != null) return Opened.Mine(c, null, id) to null
                val n = readHeader(r.headerRecv, raw)?.let { ByteBuffer.wrap(it).int } ?: continue
                if (c.blocked) return Opened.FromBlocked(c) to null
                if (alreadyRead(id)) return Opened.AlreadyOpened(c, id) to null
                val mk = r.keyFor(n) ?: return Opened.AlreadyOpened(c, id) to null
                return try {
                    Opened.Message(c, null, decodePayload(unpad(XChaCha.open(mk, nonce, body, aad))), id) to c.copy(state = r.encode())
                } catch (_: Exception) { Opened.Damaged to null } finally { mk.fill(0) }
            }
            V_GROUP -> for (g in groups) {
                val hk = groupHeaderKey(g)
                val mark = try { readHeader(hk, raw) } finally { hk.fill(0) } ?: continue
                if (!mark.contentEquals(GROUP_MARK)) continue
                val mk = groupMessageKey(g, nonce)
                return try {
                    val inner = unpad(XChaCha.open(mk, nonce, body, aad))
                    val sender = hexOf(inner.copyOfRange(0, 8)); val nl = inner[8].toInt() and 0xff
                    val name = String(inner, 9, nl)
                    if (sender == g.memberId) Opened.Mine(null, g, id) to null
                    else Opened.Message(null, g, decodePayload(inner.copyOfRange(9 + nl, inner.size)), id, sender, name) to null
                } catch (_: Exception) { Opened.Damaged to null } finally { mk.fill(0) }
            }
            else -> return Opened.Damaged to null
        }
        return Opened.NotForYou to null
    }
}
