// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.sheet

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.garble.MainActivity
import uk.jj.garble.crypto.GarbleCodec
import uk.jj.garble.data.ContactBook
import uk.jj.garble.data.Decrypted
import uk.jj.garble.data.Messenger
import uk.jj.garble.security.Garble
import uk.jj.garble.security.QuickUnlock
import uk.jj.garble.security.Vault
import uk.jj.garble.security.WrongTryGuard
import uk.jj.garble.ui.Clip
import uk.jj.garble.ui.chat.DecryptedCard
import uk.jj.garble.ui.chat.GarbleResult
import uk.jj.garble.ui.chat.RecipientPicker
import uk.jj.garble.ui.chat.OptionsPanel
import uk.jj.garble.ui.chat.SendOptions
import uk.jj.garble.ui.chat.summary
import uk.jj.garble.ui.chat.describe
import uk.jj.garble.ui.chat.workDir
import uk.jj.garble.ui.chat.sizeOf
import uk.jj.garble.ui.chat.shareFile
import uk.jj.garble.crypto.FileCodec
import uk.jj.garble.data.Peer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import uk.jj.garble.ui.components.PasswordField
import uk.jj.garble.ui.components.PrimaryButton
import uk.jj.garble.ui.components.SecondaryButton
import uk.jj.garble.ui.theme.GarbleTheme
import uk.jj.garble.ui.theme.P

/**
 * Garble on top of any app: from the text-selection menu ("Garble") or Share.
 * Selected garble is opened; any other text is encrypted, and in an editable box the selection is
 * replaced with the garble straight away. Garble is unlocked inside the sheet and locks again as soon
 * as it closes.
 */
class SheetActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        Garble.init(this)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        MainActivity.applyWindowSecurity(this)
        val process = intent?.action == Intent.ACTION_PROCESS_TEXT
        val text = (if (process) intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT) else intent?.getCharSequenceExtra(Intent.EXTRA_TEXT))?.toString().orEmpty()
        val replaceable = process && !intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
        @Suppress("DEPRECATION")
        val stream: android.net.Uri? = if (!process) (if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java) else intent?.getParcelableExtra(Intent.EXTRA_STREAM)) else null
        setContent {
            GarbleTheme(Garble.prefs.theme) {
                SheetContent(text, replaceable, stream = stream, onReplace = { g -> setResult(Activity.RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, g)); finish() }, onClose = { finish() }, onOpenChat = { id ->
                    startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_CHAT, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                    finish()
                }, onOpenApp = { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish() })
            }
        }
    }

    override fun onStop() { super.onStop(); if (!isChangingConfigurations && !QuickUnlock.prompting && uk.jj.garble.security.PickerHold.remaining() == 0L) finish() }
}

@Composable
fun SheetContent(text: String, replaceable: Boolean, onReplace: (String) -> Unit, onClose: () -> Unit, onOpenChat: (String) -> Unit, onOpenApp: () -> Unit, stream: android.net.Uri? = null) {
    val p = P
    var open by remember { mutableStateOf(Garble.vault.isOpen) }
    val slide = remember { Animatable(1f) }
    LaunchedEffect(Unit) { slide.animateTo(0f, tween(320)) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val l: (Boolean) -> Unit = { o -> open = o }
        Garble.addListener(l); onDispose { Garble.removeListener(l) }
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f * (1 - slide.value))).clickable(remember { MutableInteractionSource() }, null, onClick = onClose), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().graphicsLayer { translationY = size.height * slide.value }
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(p.bg).border(1.dp, p.border, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .clickable(remember { MutableInteractionSource() }, null) {}
                .navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp).clip(CircleShape).background(p.border))
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(p.accent), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Lock, null, tint = p.onAccent, modifier = Modifier.size(18.dp)) }
                Spacer(Modifier.width(10.dp))
                Text("Garble", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose) { Text("Close", color = p.muted) }
            }
            Spacer(Modifier.height(12.dp))
            when {
                !Garble.vault.isSetUp -> {
                    Text("Set up Garble first: create your master password and pair a contact.", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(16.dp)); PrimaryButton("Open Garble", icon = Icons.Rounded.OpenInNew, onClick = onOpenApp)
                }
                !open -> CompactUnlock()
                stream != null -> FilePart(stream, onOpenChat, onClose, onOpenApp)
                GarbleCodec.contains(text) -> DecryptPart(text, onOpenChat, onClose)
                else -> EncryptPart(text, replaceable, onReplace, onOpenApp)
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun DecryptPart(text: String, onOpenChat: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val result = remember { runCatching { Messenger.receive(text) }.getOrElse { Decrypted.Damaged } }
    var copied by remember { mutableStateOf(false) }
    DecryptedCard(result, onOpenChat = { onOpenChat(it.threadId) }, onCopy = { t -> Clip.copySecret(context, t); copied = true })
    if (copied) Text("Copied. The clipboard clears in 30 seconds.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
    Spacer(Modifier.height(12.dp))
    SecondaryButton("Done", onClick = onClose)
}

@Composable
private fun EncryptPart(text: String, replaceable: Boolean, onReplace: (String) -> Unit, onOpenApp: () -> Unit) {
    val p = P
    val cs by ContactBook.contacts.collectAsState()
    val gs by uk.jj.garble.data.GroupBook.groups.collectAsState()
    val peers = remember(cs, gs) { Peer.all().sortedWith(compareBy({ it.isGroup }, { it.name.lowercase() })) }
    var to by remember { mutableStateOf(peers.firstOrNull()?.threadId) }
    var made by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var options by remember { mutableStateOf(SendOptions(style = Garble.prefs.style)) }
    var showOptions by remember { mutableStateOf(false) }
    if (peers.isEmpty()) {
        Text("Pair a contact first, then you can encrypt messages for them from any app.", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp)); PrimaryButton("Open Garble", icon = Icons.Rounded.OpenInNew, onClick = onOpenApp); return
    }
    if (text.isBlank()) { Text("Select some text first, then choose Garble.", style = MaterialTheme.typography.bodyMedium); return }
    val target = peers.firstOrNull { it.threadId == to } ?: peers.first()
    made?.let { g -> GarbleResult(g, target, onCopied = {}); return }
    Text("ENCRYPT FOR", style = MaterialTheme.typography.labelSmall, color = p.faint)
    Spacer(Modifier.height(8.dp))
    RecipientPicker(peers, target.threadId) { to = it.threadId }
    Spacer(Modifier.height(12.dp))
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (p.dark) p.surface else p.surfaceStrong).border(1.dp, p.border, RoundedCornerShape(16.dp)).padding(14.dp)) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = p.text, maxLines = 5, overflow = TextOverflow.Ellipsis)
    }
    TextButton(onClick = { showOptions = !showOptions }) { Text(options.summary() ?: "Options", color = if (options.summary() != null) p.warn else p.teal) }
    if (showOptions) { OptionsPanel(options) { options = it }; Spacer(Modifier.height(8.dp)) }
    error?.let { Text(it, color = p.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
    Spacer(Modifier.height(6.dp))
    PrimaryButton(if (replaceable) "Encrypt and replace" else "Encrypt", icon = Icons.Rounded.Lock) {
        runCatching { Messenger.send(target.threadId, text.trim(), options.expiresInSec, options.readOnce, options.style) }.onSuccess { g -> if (replaceable) onReplace(g) else made = g }.onFailure { error = it.message }
    }
    if (replaceable) Text("Your text is swapped for garble in the box you're typing in. Just press send.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
}

/** A shared file: open it if it's a .garble file, otherwise encrypt it for a contact. */
@Composable
private fun FilePart(uri: android.net.Uri, onOpenChat: (String) -> Unit, onClose: () -> Unit, onOpenApp: () -> Unit) {
    val p = P
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isGarble = remember { runCatching { context.contentResolver.openInputStream(uri)?.use { it.read() } == FileCodec.V_FILE.toInt() }.getOrDefault(false) }
    var result by remember { mutableStateOf<Decrypted?>(null) }
    var made by remember { mutableStateOf<java.io.File?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var toSave by remember { mutableStateOf<Decrypted.FileRead?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { out ->
        uk.jj.garble.security.PickerHold.end()
        val f = toSave; toSave = null
        if (out != null && f != null) runCatching { context.contentResolver.openOutputStream(out)!!.use { o -> f.file.inputStream().use { it.copyTo(o) } } }
    }
    if (isGarble) {
        LaunchedEffect(Unit) { result = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)!!.buffered().use { Messenger.receiveFile(it, workDir(context, "in")) } }.getOrElse { Decrypted.Damaged } } }
        val r = result
        if (r == null) Text("Opening…", style = MaterialTheme.typography.bodyMedium) else DecryptedCard(r, onOpenChat = { onOpenChat(it.threadId) }, onSave = { f -> toSave = f; uk.jj.garble.security.PickerHold.start(); saver.launch(f.message.fileName) })
        Spacer(Modifier.height(12.dp)); SecondaryButton("Done", onClick = onClose)
        return
    }
    val contacts by ContactBook.contacts.collectAsState()
    if (contacts.isEmpty()) { Text("Pair a contact first, then you can send them encrypted files.", style = MaterialTheme.typography.bodyMedium); Spacer(Modifier.height(16.dp)); PrimaryButton("Open Garble", icon = Icons.Rounded.OpenInNew, onClick = onOpenApp); return }
    val peers = remember(contacts) { contacts.map { Peer.of(it) }.sortedBy { it.name.lowercase() } }
    var to by remember { mutableStateOf(peers.first().threadId) }
    val (name, size) = remember { describe(context, uri) }
    made?.let { f ->
        Text("Encrypted file ready", style = MaterialTheme.typography.titleMedium)
        Text("${f.name} · ${sizeOf(f.length())}", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(12.dp)); PrimaryButton("Send file", icon = Icons.Rounded.Lock) { shareFile(context, f) }
        return
    }
    Text("ENCRYPT FILE FOR", style = MaterialTheme.typography.labelSmall, color = p.faint)
    Spacer(Modifier.height(8.dp))
    RecipientPicker(peers, to) { to = it.threadId }
    Spacer(Modifier.height(10.dp))
    Text("📎 $name" + if (size > 0) " · ${sizeOf(size)}" else "", style = MaterialTheme.typography.bodyLarge, color = p.text)
    Spacer(Modifier.height(14.dp))
    PrimaryButton("Encrypt file", icon = Icons.Rounded.Lock, busy = busy, enabled = size <= FileCodec.MAX_BYTES) {
        busy = true
        scope.launch {
            val out = java.io.File(workDir(context, "out"), uk.jj.garble.ui.chat.safeName(name.substringBeforeLast('.')) + FileCodec.EXTENSION)
            val r = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)!!.use { i -> out.outputStream().buffered().use { o -> Messenger.sendFile(to, name, size.coerceAtLeast(0), context.contentResolver.getType(uri) ?: "application/octet-stream", i, o) } } } }
            busy = false
            r.onSuccess { made = out; error = null }.onFailure { out.delete(); error = it.message?.takeIf { m -> m.isNotBlank() } ?: "Couldn't encrypt that file. Try again." }
        }
    }
    if (size > FileCodec.MAX_BYTES) Text("Files can be up to 100 MB.", color = p.danger, style = MaterialTheme.typography.bodySmall)
    error?.let { Text(it, color = p.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
}

/** Unlock inside the sheet: quick unlock first if it's on, the master password always works. */
@Composable
private fun CompactUnlock() {
    val p = P
    val context = LocalContext.current
    val activity = context as Activity
    val vault = Garble.vault
    var pw by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var wait by remember { mutableLongStateOf(runCatching { vault.guard().remaining() }.getOrDefault(0L)) }
    val scope = rememberCoroutineScope()
    val quick = remember { QuickUnlock.enrolled(context) && QuickUnlock.available(context) }
    LaunchedEffect(Unit) { while (true) { wait = runCatching { vault.guard().remaining() }.getOrDefault(0L); delay(1000) } }
    fun quickUnlock() { if (quick && Build.VERSION.SDK_INT >= 30) QuickUnlock.unlock(activity, vault) { e -> if (e != null) message = e } }
    LaunchedEffect(Unit) { if (quick && wait == 0L) { delay(250); quickUnlock() } }
    fun unlock() {
        val min = if (Garble.duressSet(context)) 4 else Vault.MIN_PASSWORD
        if (busy || wait > 0 || pw.length < min) { if (pw.isNotEmpty() && pw.length < min) message = "Passwords have at least $min characters."; return }
        val chars = pw.toCharArray(); pw = ""; busy = true; message = "Checking…"
        scope.launch {
            val r = withContext(Dispatchers.Default) { runCatching { Garble.unlockAny(context, chars) { Garble.eraseEverything(context) } } }
            busy = false; r.onSuccess { o -> message = if (o == Garble.Outcome.WIPED) "Garble isn't set up on this phone." else null }.onFailure { message = it.message ?: "Incorrect password." }
            wait = runCatching { vault.guard().remaining() }.getOrDefault(0L)
        }
    }
    Text("Unlock to continue", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(10.dp))
    PasswordField(pw, { pw = it }, "Master password", onAction = { unlock() }, enabled = !busy && wait == 0L)
    val status = if (wait > 0) "Too many wrong passwords. Try again in ${WrongTryGuard.describe(wait)}." else message
    if (status != null) Text(status, style = MaterialTheme.typography.bodySmall, color = if (status == "Checking…") p.muted else p.danger, modifier = Modifier.padding(top = 8.dp))
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PrimaryButton("Unlock", icon = Icons.Rounded.LockOpen, enabled = pw.isNotEmpty() && wait == 0L, busy = busy, modifier = Modifier.weight(1f)) { unlock() }
        if (quick) SecondaryButton("Quick", icon = Icons.Rounded.Fingerprint, modifier = Modifier.weight(0.7f)) { quickUnlock() }
    }
}

