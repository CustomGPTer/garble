// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.chat

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.garble.crypto.FileCodec
import uk.jj.garble.data.ChatMessage
import uk.jj.garble.data.Chats
import uk.jj.garble.data.ContactBook
import uk.jj.garble.data.Decrypted
import uk.jj.garble.data.GroupBook
import uk.jj.garble.data.Messenger
import uk.jj.garble.data.Peer
import uk.jj.garble.security.Garble
import uk.jj.garble.ui.Clip
import uk.jj.garble.ui.components.Avatar
import uk.jj.garble.ui.components.EmptyState
import uk.jj.garble.ui.components.GlassCard
import uk.jj.garble.ui.components.PrimaryButton
import uk.jj.garble.ui.theme.AuroraBackground
import uk.jj.garble.ui.theme.P
import java.io.File

/** Name and size of a picked file. */
fun describe(c: android.content.Context, uri: Uri): Pair<String, Long> {
    var name = "file"; var size = -1L
    runCatching { c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) { name = it.getString(0) ?: name; size = it.getLong(1) } } }
    return name to size
}

/** A name that's safe to use for a file Garble writes. */
fun safeName(name: String) = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().take(60).ifBlank { "file" }

/** Folder for files Garble makes or opens. Wiped when Garble locks. */
fun workDir(c: android.content.Context, sub: String) = File(c.cacheDir, "garble/$sub").apply { mkdirs() }

/** One conversation with a contact or group: history, a composer that makes garble, and Paste to open replies. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(threadId: String, onClose: () -> Unit, onInfo: () -> Unit, note: (String) -> Unit) {
    val p = P
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val contacts by ContactBook.contacts.collectAsState()
    val groups by GroupBook.groups.collectAsState()
    val tick by Chats.changes.collectAsState()
    val peer = remember(contacts, groups, threadId) { Peer.find(threadId) }
    var draft by remember { mutableStateOf("") }
    var made by remember { mutableStateOf<String?>(null) }
    var madeUntil by remember { mutableStateOf(0L) }
    var madeFile by remember { mutableStateOf<File?>(null) }
    var menu by remember { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(SendOptions(style = Garble.prefs.style)) }
    var confirmClear by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<ChatMessage?>(null) }
    var retryText by remember { mutableStateOf<String?>(null) }
    var popup by remember { mutableStateOf<Decrypted?>(null) }
    var practiceGarble by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    BackHandler { when { showOptions -> showOptions = false; made != null || madeFile != null -> { made = null; madeFile = null }; else -> onClose() } }
    if (peer == null) { LaunchedEffect(Unit) { onClose() }; return }
    val nextExpiry = remember(tick, threadId) {
        Chats.messages(threadId).map { it.expiresAt }.filter { it > 0 }.minOrNull() ?: 0L
    }
    val clock = expiryClock(nextExpiry)
    val messages = remember(tick, threadId, clock) { Chats.messages(threadId) }
    val selectedTime = expiryClock(selected?.expiresAt ?: 0L)
    LaunchedEffect(selectedTime, selected) { if (selected?.expired(selectedTime) == true) selected = null }
    val list = rememberLazyListState()
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) list.animateScrollToItem(messages.size - 1) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uk.jj.garble.security.PickerHold.end()
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        val selectedOptions = options
        val until = selectedOptions.deadline()
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val (name, size) = describe(context, uri)
                    if (size > FileCodec.MAX_BYTES) throw FileCodec.TooBig()
                    val out = outputFile(context, name)
                    try {
                        context.contentResolver.openInputStream(uri)!!.use { input -> out.outputStream().buffered().use { o ->
                            Messenger.sendFile(threadId, name, size.coerceAtLeast(0), context.contentResolver.getType(uri) ?: "application/octet-stream", input, o, selectedOptions.expiresInSec, selectedOptions.readOnce)
                        } }
                        out
                    } catch (e: Throwable) { out.delete(); throw e }
                }
            }
            busy = false
            r.onSuccess { madeFile = it; made = null; madeUntil = until }.onFailure { note(it.message ?: "Couldn't encrypt that file.") }
        }
    }

    fun pasteReply(retry: String? = null) {
        val text = retry ?: Clip.read(context)
        if (text.isNullOrBlank()) { note("The clipboard is empty. Copy their garble first."); return }
        val r = runCatching { Messenger.receive(text) }.getOrElse { Decrypted.Damaged }
        retryText = text.takeIf { r == Decrypted.StorageError }
        popup = null
        if (r is Decrypted.Read && r.peer.threadId == threadId) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress); practiceGarble = null
            if (!r.firstTime) note("Already in this chat.")
            if (!peer.keepHistory || r.message.readOnce) popup = r
        } else popup = r
    }

    fun send() {
        if (draft.isBlank() || busy) return
        val until = options.deadline()
        runCatching {
            if (peer.practice) Messenger.ensurePractice(Garble.store, threadId)
            Messenger.send(threadId, draft.trim(), options.expiresInSec, options.readOnce, options.style)
        }
            .onSuccess { g ->
                made = g; madeFile = null; madeUntil = until; draft = ""; Clip.copyGarble(context, g); note("Encrypted and copied. Paste it into any app.")
                showOptions = false
                if (peer.practice) practiceGarble = runCatching { Messenger.practiceReply(Garble.store, threadId) }
                    .onFailure { note("Practice partner could not reply. Check storage and try again.") }.getOrNull()
            }
            .onFailure { note(it.message ?: "Couldn't encrypt.") }
    }

    AuroraBackground(intensity = 0.6f) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = p.text) }
                Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).combinedClickable(onClick = onInfo).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(peer.emoji, peer.colour, 40.dp); Spacer(Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(peer.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            if (peer.verified) { Spacer(Modifier.width(5.dp)); Icon(Icons.Rounded.Verified, null, tint = p.success, modifier = Modifier.size(15.dp)) }
                            if (peer.isGroup) { Spacer(Modifier.width(5.dp)); Icon(Icons.Rounded.Groups, null, tint = p.violet, modifier = Modifier.size(16.dp)) }
                        }
                        Text(when { peer.practice -> "Practice chat"; peer.isGroup -> "Group · shared key"; peer.keepHistory -> "End-to-end encrypted"; else -> "History off" }, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More", tint = p.text) }
                    DropdownMenu(menu, { menu = false }, containerColor = p.surfaceStrong) {
                        DropdownMenuItem({ Text(if (peer.isGroup) "Group info" else "Contact info") }, leadingIcon = { Icon(Icons.Rounded.Info, null) }, onClick = { menu = false; onInfo() })
                        DropdownMenuItem({ Text("Clear chat") }, leadingIcon = { Icon(Icons.Rounded.DeleteSweep, null) }, onClick = { menu = false; confirmClear = true })
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (messages.isEmpty()) Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.Center) {
                    if (peer.practice) EmptyState(Icons.Rounded.School, "Practise here", "1. Type anything below and tap the lock.\n2. Garble makes your message into garble and copies it.\n3. Your practice partner replies. Copy the reply, then tap the paste button to open it.")
                    else EmptyState(Icons.Rounded.Lock, if (peer.isGroup) "Say hello to ${peer.name}" else "Say hello to ${peer.name.substringBefore(' ')}",
                        if (peer.isGroup) "Everyone who scanned the group code can read what you send here." else "Type below and Garble turns it into garble. Send it any way you like, then paste their reply here with the paste button.")
                } else LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(messages, key = { it.id }) { m -> Bubble(m, peer.isGroup, clock) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); selected = m } }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().heightIn(max = maxHeight * 0.8f).verticalScroll(rememberScrollState()).background(p.bar.copy(alpha = if (p.dark) 0.85f else 0.95f)).padding(horizontal = 12.dp, vertical = 10.dp)) {
                    if (!showOptions) practiceGarble?.let { g ->
                        GlassCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                            Text("Your practice partner replied", style = MaterialTheme.typography.titleSmall)
                            Text("Copy their garble, then tap the paste button to open it.", style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(8.dp))
                            PrimaryButton("Copy their reply", icon = Icons.Rounded.ContentCopy) { Clip.copyGarble(context, g); note("Copied. Now tap the paste button.") }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    if (!showOptions && practiceGarble == null) made?.let { g ->
                        GarbleResult(g, peer, expiresAt = madeUntil, onCopied = { note("Garble copied. Paste it into any app.") }) {
                            TextButton(onClick = { made = null }, modifier = Modifier.fillMaxWidth()) { Text("Done", color = p.muted) }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    if (!showOptions) madeFile?.let { f ->
                        if (madeUntil in 1..expiryClock(madeUntil)) {
                            Text("This file has expired.", style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { madeFile = null }) { Text("Dismiss") }
                            return@let
                        }
                        GlassCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                            Text("Encrypted file ready", style = MaterialTheme.typography.titleSmall)
                            Text("${f.name} · ${sizeOf(f.length())}. Send the .garble file any way you like.", style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(8.dp))
                            PrimaryButton("Send file", icon = Icons.Rounded.AttachFile) { if (madeUntil !in 1..System.currentTimeMillis()) shareFile(context, f) }
                            TextButton(onClick = { madeFile = null }, modifier = Modifier.fillMaxWidth()) { Text("Done", color = p.muted) }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    if (showOptions) {
                        OptionsPanel(options) { options = it }
                        if (!peer.isGroup) { Spacer(Modifier.height(8.dp)); uk.jj.garble.ui.components.SecondaryButton("Send a photo or file", icon = Icons.Rounded.AttachFile) { if (!busy) { showOptions = false; uk.jj.garble.security.PickerHold.start(); pick.launch(arrayOf("*/*")) } } }
                        Spacer(Modifier.height(10.dp))
                    }
                    options.summary()?.let { s -> Row(Modifier.padding(bottom = 6.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.Timer, null, tint = p.warn, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(6.dp)); Text(s, style = MaterialTheme.typography.labelMedium, color = p.warn) } }
                    Row(verticalAlignment = Alignment.Bottom) {
                        IconButton(onClick = { pasteReply() }, modifier = Modifier.size(48.dp).clip(CircleShape).background(p.surface)) { Icon(Icons.Rounded.ContentPaste, "Paste their reply", tint = p.teal) }
                        Spacer(Modifier.width(6.dp))
                        IconButton(onClick = { showOptions = !showOptions }, modifier = Modifier.size(48.dp).clip(CircleShape).background(if (showOptions) p.teal.copy(alpha = 0.18f) else p.surface)) {
                            Icon(if (showOptions) Icons.Rounded.Close else Icons.Rounded.Add, if (showOptions) "Close options" else "Options, photos and files", tint = p.teal)
                        }
                        Spacer(Modifier.width(8.dp))
                        MessageField(draft, { if (it.length <= 20_000) draft = it }, "Message", Modifier.weight(1f), minLines = 1)
                        Spacer(Modifier.width(8.dp))
                        IconButton(onClick = { send() }, enabled = draft.isNotBlank() && !busy,
                            modifier = Modifier.size(52.dp).clip(CircleShape).background(if (draft.isNotBlank()) p.accent else SolidColor(p.border)),
                        ) { Icon(Icons.Rounded.Lock, "Encrypt", tint = if (draft.isNotBlank()) p.onAccent else p.faint) }
                    }
                }
            }
        }
    }

    selected?.takeUnless { it.expired(selectedTime) }?.let { m ->
        AlertDialog(
            onDismissRequest = { selected = null }, containerColor = p.surfaceStrong,
            title = { Text(if (m.outgoing) "You sent · ${timeOf(m.at)}" else "${m.sender.ifBlank { peer.name }} · ${timeOf(m.at)}", style = MaterialTheme.typography.titleMedium) },
            text = { Text(if (m.fileName.isNotEmpty()) "📎 ${m.fileName}" else m.text, style = MaterialTheme.typography.bodyLarge, color = p.text) },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    if (m.outgoing && m.garble.isNotEmpty()) TextButton(onClick = { if (m.expired()) return@TextButton; Clip.copyGarble(context, m.garble); selected = null; note("Garble copied.") }) { Text("Copy garble again", color = p.teal) }
                    if (m.fileName.isEmpty()) TextButton(onClick = { if (m.expired()) return@TextButton; Clip.copySecret(context, m.text); selected = null; note("Copied. Garble will try to clear this copy in 30 seconds.") }) { Text("Copy text", color = p.teal) }
                    TextButton(onClick = { Chats.remove(threadId, m.id); selected = null }) { Text("Delete from this phone", color = p.danger) }
                }
            },
        )
    }
    popup?.let { r ->
        AlertDialog(onDismissRequest = { popup = null }, containerColor = p.surfaceStrong, text = { Column(Modifier.verticalScroll(rememberScrollState())) { DecryptedCard(r, retry = { pasteReply(retryText) }) } }, confirmButton = { TextButton(onClick = { popup = null }) { Text("OK", color = p.teal) } })
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false }, containerColor = p.surfaceStrong,
        title = { Text("Clear this chat?") },
        text = { Text("Every message in this chat is wiped from this phone. Garble you already sent stays where you sent it.") },
        confirmButton = { TextButton(onClick = { Chats.clear(threadId); confirmClear = false }) { Text("Clear", color = p.danger) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel", color = p.muted) } },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(m: ChatMessage, group: Boolean, @Suppress("UNUSED_PARAMETER") clock: Long, onLong: () -> Unit) {
    val p = P
    val shape = if (m.outgoing) RoundedCornerShape(20.dp, 20.dp, 5.dp, 20.dp) else RoundedCornerShape(20.dp, 20.dp, 20.dp, 5.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.outgoing) Arrangement.End else Arrangement.Start) {
        Column(
            Modifier.widthIn(max = 300.dp).clip(shape)
                .then(if (m.outgoing) Modifier.background(p.accent) else Modifier.background(p.surfaceStrong))
                .then(if (m.readOnce) Modifier.border(1.dp, p.warn.copy(alpha = 0.6f), shape) else Modifier)
                .combinedClickable(onClick = {}, onLongClick = onLong)
                .padding(horizontal = 14.dp, vertical = 9.dp),
            horizontalAlignment = if (m.outgoing) Alignment.End else Alignment.Start,
        ) {
            if (group && !m.outgoing && m.sender.isNotBlank()) Text(m.sender, style = MaterialTheme.typography.labelMedium, color = p.violet)
            Text(if (m.fileName.isNotEmpty()) "📎 ${m.fileName}" else m.text, style = MaterialTheme.typography.bodyLarge, color = if (m.outgoing) p.onAccent else p.text)
            Spacer(Modifier.height(2.dp))
            val extra = when { m.readOnce -> " · read once"; m.expiresAt > 0 -> " · ⏱ ${leftOf(m.expiresAt)}"; else -> "" }
            Text(timeOf(m.at) + extra, style = MaterialTheme.typography.labelSmall.copy(letterSpacing = TextUnit.Unspecified), color = if (m.outgoing) p.onAccent.copy(alpha = 0.65f) else p.faint, textAlign = TextAlign.End)
        }
    }
}
