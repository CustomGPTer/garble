// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.crypto

import uk.jj.garble.data.Contact
import uk.jj.garble.security.Hkdf
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Encrypted files (.garble), up to 100 MB, for one contact. Uses the contact's next one-time key, like a
 * text message, so files get forward secrecy too. The file is processed in 1 MB chunks, each sealed with
 * its own nonce and its position, and the last chunk is marked, so chunks can't be reordered, dropped
 * or cut off without it being noticed.
 *
 * Layout: 2 | nonce(24) | header(20) | meta length(4) | sealed meta | chunks: length(4) | sealed chunk …
 */
object FileCodec {
    const val V_FILE: Byte = 2
    const val CHUNK = 1 shl 20
    const val MAX_BYTES = 100L * 1024 * 1024
    const val EXTENSION = ".garble"
    private val random = SecureRandom()

    data class Meta(val name: String, val size: Long, val mime: String, val sentAt: Long, val expiresInSec: Int = 0, val readOnce: Boolean = false)
    class TooBig : IllegalArgumentException("Files can be up to 100 MB.")

    sealed class Result {
        data class Opened(val contact: Contact, val meta: Meta, val next: Contact, val id: String) : Result()
        data class Mine(val contact: Contact) : Result()
        data class Blocked(val contact: Contact) : Result()
        data class AlreadyOpened(val contact: Contact) : Result()
        data object NotForYou : Result()
        data object Damaged : Result()
    }

    private fun keys(mk: ByteArray) = Hkdf.derive(mk, ByteArray(0), "garble-file-meta".toByteArray(), 32) to Hkdf.derive(mk, ByteArray(0), "garble-file-data".toByteArray(), 32)
    private fun chunkNonce(nonce: ByteArray, i: Long) = nonce.copyOfRange(0, 16) + ByteBuffer.allocate(8).putLong(i + 1).array()
    private fun chunkAad(prefix: ByteArray, i: Long, last: Boolean) = prefix + ByteBuffer.allocate(9).putLong(i).put(if (last) 1 else 0).array()

    private fun encodeMeta(m: Meta): ByteArray = ByteArrayOutputStream().also { bo -> DataOutputStream(bo).use { o ->
        o.writeUTF(m.name.take(200)); o.writeLong(m.size); o.writeUTF(m.mime.take(100)); o.writeLong(m.sentAt); o.writeInt(m.expiresInSec); o.writeBoolean(m.readOnce)
    } }.toByteArray()
    private fun decodeMeta(b: ByteArray): Meta = DataInputStream(ByteArrayInputStream(b)).use { i -> Meta(i.readUTF(), i.readLong(), i.readUTF(), i.readLong(), i.readInt(), i.readBoolean()) }

    private fun readFully(input: InputStream, n: Int): ByteArray { val b = ByteArray(n); var o = 0; while (o < n) { val r = input.read(b, o, n - o); if (r < 0) throw EOFException(); o += r }; return b }
    /** Legacy files have no magic string. Verify the entire container structure before
     * choosing a UI. The normal open path still authenticates each part. */
    fun looksLikeContainer(input: InputStream): Boolean {
        val stream = DataInputStream(input)
        fun skipExact(count: Int) {
            var left = count
            val buf = ByteArray(minOf(count, 32768))
            while (left > 0) {
                val n = stream.read(buf, 0, minOf(left, buf.size))
                if (n <= 0) throw EOFException()
                left -= n
            }
        }
        try {
            if (stream.read() != V_FILE.toInt()) return false
            skipExact(24 + GarbleCodec.HEADER)
            val meta = stream.readInt()
            if (meta !in 16..1_000_000) return false
            skipExact(meta)
            var total = 0L
            var next = stream.read()
            while (next >= 0) {
                val size = (next shl 24) or (stream.readUnsignedByte() shl 16) or stream.readUnsignedShort()
                if (size !in XChaCha.TAG..CHUNK + XChaCha.TAG) return false
                total += size - XChaCha.TAG
                if (total > MAX_BYTES) return false
                skipExact(size)
                next = stream.read()
                if (next < 0) return true
                if (size != CHUNK + XChaCha.TAG) return false
            }
            return false
        } catch (_: EOFException) { return false }
    }

    private fun fill(input: InputStream, buf: ByteArray): Int { var o = 0; while (o < buf.size) { val r = input.read(buf, o, buf.size - o); if (r < 0) break; o += r }; return o }

    /** Encrypts [input] for [c] into [out]. Returns the contact with its keys moved on and the message id. */
    fun seal(c: Contact, meta: Meta, input: InputStream, out: OutputStream): Pair<Contact, String> {
        if (meta.size > MAX_BYTES) throw TooBig()
        val r = Ratchet.of(c)
        val (n, mk) = r.nextSend()
        val (metaKey, dataKey) = keys(mk)
        val idHash = MessageDigest.getInstance("SHA-256")
        fun emit(b: ByteArray) { out.write(b); idHash.update(b) }
        try {
            val nonce = XChaCha.nonce(random)
            val head = XChaCha.seal(r.headerSend, nonce, ByteBuffer.allocate(4).putInt(n).array(), byteArrayOf(V_FILE))
            val prefix = byteArrayOf(V_FILE) + nonce + head
            emit(prefix)
            val sealedMeta = XChaCha.seal(metaKey, nonce, GarbleCodec.pad(encodeMeta(meta)), prefix)
            emit(ByteBuffer.allocate(4).putInt(sealedMeta.size).array()); emit(sealedMeta)
            var buf = ByteArray(CHUNK); var next = ByteArray(CHUNK)
            var len = fill(input, buf); var i = 0L; var total = len.toLong()
            while (true) {
                val nlen = if (len == CHUNK) fill(input, next) else 0
                val last = nlen == 0
                total += nlen; if (total > MAX_BYTES) throw TooBig()
                val sealed = XChaCha.seal(dataKey, chunkNonce(nonce, i), buf.copyOf(len), chunkAad(prefix, i, last))
                emit(ByteBuffer.allocate(4).putInt(sealed.size).array()); emit(sealed)
                if (last) break
                val t = buf; buf = next; next = t; len = nlen; i++
            }
            out.flush()
            return c.copy(state = r.encode()) to idHash.digest().copyOfRange(0, 12).joinToString("") { "%02x".format(it) }
        } finally { mk.fill(0); metaKey.fill(0); dataKey.fill(0) }
    }

    /**
     * Opens a .garble file. [output] is asked for somewhere to write once the sender and file details are
     * known (return null to stop). Nothing counts as opened unless every chunk checks out.
     */
    fun open(input: InputStream, contacts: List<Contact>, output: (Contact, Meta) -> OutputStream?): Result {
        val prefix = try { readFully(input, 1 + 24 + GarbleCodec.HEADER) } catch (_: EOFException) { return Result.Damaged }
        if (prefix[0] != V_FILE) return Result.Damaged
        val nonce = prefix.copyOfRange(1, 25); val head = prefix.copyOfRange(25, prefix.size)
        val idHash = MessageDigest.getInstance("SHA-256").apply { update(prefix) }
        for (c in contacts) {
            val r = try { Ratchet.of(c) } catch (_: Exception) { continue }
            fun hdr(k: ByteArray) = try { XChaCha.open(k, nonce, head, byteArrayOf(V_FILE)) } catch (_: XChaCha.AuthFailed) { null }
            if (hdr(r.headerSend) != null) return Result.Mine(c)
            val n = hdr(r.headerRecv)?.let { ByteBuffer.wrap(it).int } ?: continue
            if (c.blocked) return Result.Blocked(c)
            val mk = r.keyFor(n) ?: return Result.AlreadyOpened(c)
            val (metaKey, dataKey) = keys(mk); mk.fill(0)
            try {
                val ml = readFully(input, 4).also { idHash.update(it) }.let { ByteBuffer.wrap(it).int }
                if (ml !in 16..1_000_000) return Result.Damaged
                val sm = readFully(input, ml).also { idHash.update(it) }
                val meta = decodeMeta(GarbleCodec.unpad(XChaCha.open(metaKey, nonce, sm, prefix)))
                (output(c, meta) ?: return Result.Damaged).use { out ->
                    var i = 0L; var total = 0L
                    while (true) {
                        val cl = readFully(input, 4).also { idHash.update(it) }.let { ByteBuffer.wrap(it).int }
                        if (cl !in XChaCha.TAG..CHUNK + XChaCha.TAG) return Result.Damaged
                        val sealed = readFully(input, cl).also { idHash.update(it) }
                        val nonceI = chunkNonce(nonce, i)
                        val clear = try { XChaCha.open(dataKey, nonceI, sealed, chunkAad(prefix, i, false)) } catch (_: XChaCha.AuthFailed) { null }
                        if (clear != null) { out.write(clear); total += clear.size; i++; if (total > MAX_BYTES) return Result.Damaged; continue }
                        val lastClear = XChaCha.open(dataKey, nonceI, sealed, chunkAad(prefix, i, true))
                        out.write(lastClear); total += lastClear.size
                        break
                    }
                    if (total > MAX_BYTES || input.read() != -1) return Result.Damaged
                    out.flush()
                    // The size in the details is only what the sending phone was told, and some apps don't say. The
                    // numbered chunks and the sealed last-chunk mark already prove nothing is missing, so use the real size.
                    return Result.Opened(c, meta.copy(size = total), c.copy(state = r.encode()), idHash.digest().copyOfRange(0, 12).joinToString("") { "%02x".format(it) })
                }
            } catch (_: Exception) { return Result.Damaged } finally { metaKey.fill(0); dataKey.fill(0) }
        }
        return Result.NotForYou
    }
}
