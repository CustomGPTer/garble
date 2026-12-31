// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.sheet

import uk.jj.garble.R
import uk.jj.garble.Str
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
import uk.jj.garble.ui.chat.outputFile
import uk.jj.garble.ui.chat.readAttachment
import uk.jj.garble.ui.chat.rememberFileSaver
import uk.jj.garble.ui.chat.sizeOf
import uk.jj.garble.ui.chat.shareFile
import uk.jj.garble.crypto.FileCodec
import uk.jj.garble.data.Peer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import uk.jj.garble.ui.components.PasswordField
import uk.jj.garble.ui.components.PrimaryButton
import uk.jj.garble.ui.components.SecondaryButton
import uk.jj.garble.ui.problem
import uk.jj.garble.ui.theme.GarbleTheme
import uk.jj.garble.ui.theme.P
import uk.jj.garble.ui.waitProblem

/**
 * Garble on top of any app: from the text-selection menu ("Garble") or Share.
 * Selected garble is opened; any other text is encrypted, and in an editable box the selection is
 * replaced with the garble straight away. Garble is unlocked inside the sheet and locks again as soon
 * as it closes.
 */
class SheetActivity : ComponentActivity() {
    override fun attachBaseContext(base: android.content.Context) { super.attachBaseContext(base); Str.apply(this) }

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
                TextButton(onClick = onClose) { Text(Str.t(R.string.close), color = p.muted) }
            }
            Spacer(Modifier.height(12.dp))
            when {
                !Garble.vault.isSetUp -> {
                    Text(Str.t(R.string.set_up_garble_first_create_your), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(16.dp)); PrimaryButton(Str.t(R.string.open_garble), icon = Icons.Rounded.OpenInNew, onClick = onOpenApp)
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
    var tries by remember(text) { mutableStateOf(0) }
    val result = remember(text, tries) { runCatching { Messenger.receive(text) }.getOrElse { Decrypted.Damaged } }
    var copied by remember { mutableStateOf(false) }
    DecryptedCard(result, onOpenChat = { onOpenChat(it.threadId) }, onCopy = { t -> Clip.copySecret(context, t); copied = true }, retry = { tries++ })
    if (copied) Text(Str.t(R.string.copied_garble_will_try_to_clear), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
    Spacer(Modifier.height(12.dp))
    SecondaryButton(Str.t(R.string.done), onClick = onClose)
}

@Composable
private fun EncryptPart(text: String, replaceable: Boolean, onReplace: (String) -> Unit, onOpenApp: () -> Unit) {
    val p = P
    val cs by ContactBook.contacts.collectAsState()
    val gs by uk.jj.garble.data.GroupBook.groups.collectAsState()
    val peers = remember(cs, gs) { Peer.all().sortedWith(compareBy({ it.isGroup }, { it.name.lowercase() })) }
    var to by remember { mutableStateOf(peers.firstOrNull()?.threadId) }
    var made by remember { mutableStateOf<String?>(null) }
    var madeUntil by remember { mutableStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }
    var options by remember { mutableStateOf(SendOptions(style = Garble.prefs.style)) }
    var showOptions by remember { mutableStateOf(false) }
    if (peers.isEmpty()) {
        Text(Str.t(R.string.pair_a_contact_first_then_you), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp)); PrimaryButton(Str.t(R.string.open_garble), icon = Icons.Rounded.OpenInNew, onClick = onOpenApp); return
    }
    if (text.isBlank()) { Text(Str.t(R.string.select_some_text_first_then_choose), style = MaterialTheme.typography.bodyMedium); return }
    val target = peers.firstOrNull { it.threadId == to } ?: peers.first()
    made?.let { g -> GarbleResult(g, target, expiresAt = madeUntil, onCopied = {}); return }
    Text(Str.t(R.string.encrypt_for_2), style = MaterialTheme.typography.labelSmall, color = p.faint)
    Spacer(Modifier.height(8.dp))
    RecipientPicker(peers, target.threadId) { to = it.threadId }
    Spacer(Modifier.height(12.dp))
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (p.dark) p.surface else p.surfaceStrong).border(1.dp, p.border, RoundedCornerShape(16.dp)).padding(14.dp)) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = p.text, maxLines = 5, overflow = TextOverflow.Ellipsis)
    }
    TextButton(onClick = { showOptions = !showOptions }) { Text(options.summary() ?: Str.t(R.string.options), color = if (options.summary() != null) p.warn else p.teal) }
    if (showOptions) { OptionsPanel(options) { options = it }; Spacer(Modifier.height(8.dp)) }
    error?.let { Text(it, color = p.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
    Spacer(Modifier.height(6.dp))
    PrimaryButton(if (replaceable) Str.t(R.string.encrypt_and_replace) else Str.t(R.string.encrypt), icon = Icons.Rounded.Lock) {
        val until = options.deadline()
        runCatching { Messenger.send(target.threadId, text.trim(), options.expiresInSec, options.readOnce, options.style) }.onSuccess { g -> if (replaceable) onReplace(g) else { made = g; madeUntil = until } }.onFailure { error = problem(it, R.string.couldnt_encrypt) }
    }
    if (replaceable) Text(Str.t(R.string.your_text_is_swapped_for_garble), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
}

/** A shared file: open it if it's a .garble file, otherwise encrypt it for a contact. */
@Composable
private fun FilePart(uri: android.net.Uri, onOpenChat: (String) -> Unit, onClose: () -> Unit, onOpenApp: () -> Unit) {
    val p = P
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isGarble by remember(uri) { mutableStateOf<Boolean?>(null) }
    var details by remember(uri) { mutableStateOf<Pair<String, Long>?>(null) }
    var result by remember(uri) { mutableStateOf<Decrypted?>(null) }
    var made by remember(uri) { mutableStateOf<java.io.File?>(null) }
    var busy by remember(uri) { mutableStateOf(false) }
    var error by remember(uri) { mutableStateOf<String?>(null) }
    var status by remember(uri) { mutableStateOf<String?>(null) }
    var tries by remember(uri) { mutableStateOf(0) }
    val saveFile = rememberFileSaver { status = it }
    LaunchedEffect(uri, tries) {
        isGarble = null
        result = null
        status = null
        val file = withContext(Dispatchers.IO) { describe(context, uri) }
        details = file
        val container = withContext(Dispatchers.IO) {
            runCatching {
                checkNotNull(context.contentResolver.openInputStream(uri)).buffered().use { FileCodec.looksLikeContainer(it) }
            }
        }
        if (container.isFailure) {
            error = Str.t(R.string.unable_to_read_this_file_check)
            return@LaunchedEffect
        }
        error = null
        isGarble = container.getOrNull()
        if (isGarble == true) result = readAttachment(context, uri)
    }
    if (isGarble == null) {
        Text(error ?: Str.t(R.string.checking_file), style = MaterialTheme.typography.bodyMedium)
        if (error != null) SecondaryButton(Str.t(R.string.retry)) { error = null; tries++ }
        return
    }
    if (isGarble == true) {
        val r = result
        if (r == null) Text(Str.t(R.string.opening), style = MaterialTheme.typography.bodyMedium) else {
            DecryptedCard(r, onOpenChat = { onOpenChat(it.threadId) }, onSave = saveFile, retry = { tries++ })
            status?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp)) }
            if (r == Decrypted.Damaged || r == Decrypted.NotForYou || r == Decrypted.StorageError) {
                Spacer(Modifier.height(12.dp))
                SecondaryButton(Str.t(R.string.encrypt_as_an_ordinary_file)) { isGarble = false }
            }
        }
        Spacer(Modifier.height(12.dp)); SecondaryButton(Str.t(R.string.done), onClick = onClose)
        return
    }
    val contacts by ContactBook.contacts.collectAsState()
    if (contacts.isEmpty()) { Text(Str.t(R.string.pair_a_contact_first_then_you_2), style = MaterialTheme.typography.bodyMedium); Spacer(Modifier.height(16.dp)); PrimaryButton(Str.t(R.string.open_garble), icon = Icons.Rounded.OpenInNew, onClick = onOpenApp); return }
    val peers = remember(contacts) { contacts.map { Peer.of(it) }.sortedBy { it.name.lowercase() } }
    var to by remember { mutableStateOf(peers.first().threadId) }
    val (name, size) = details ?: return
    made?.let { f ->
        Text(Str.t(R.string.encrypted_file_ready), style = MaterialTheme.typography.titleMedium)
        Text("${f.name} · ${sizeOf(f.length())}", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(12.dp)); PrimaryButton(Str.t(R.string.send_file), icon = Icons.Rounded.Lock) { shareFile(context, f) }
        return
    }
    Text(Str.t(R.string.encrypt_file_for), style = MaterialTheme.typography.labelSmall, color = p.faint)
    Spacer(Modifier.height(8.dp))
    RecipientPicker(peers, to) { if (!busy) to = it.threadId }
    Spacer(Modifier.height(10.dp))
    Text("📎 $name" + if (size > 0) " · ${sizeOf(size)}" else "", style = MaterialTheme.typography.bodyLarge, color = p.text)
    Spacer(Modifier.height(14.dp))
    PrimaryButton(Str.t(R.string.encrypt_file), icon = Icons.Rounded.Lock, busy = busy, enabled = size <= FileCodec.MAX_BYTES) {
        busy = true
        val target = to
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val out = outputFile(context, name)
                    try {
                        context.contentResolver.openInputStream(uri)!!.use { input ->
                            out.outputStream().buffered().use { output ->
                                Messenger.sendFile(target, name, size.coerceAtLeast(0), context.contentResolver.getType(uri) ?: "application/octet-stream", input, output)
                            }
                        }
                        out
                    } catch (e: Throwable) { out.delete(); throw e }
                }
            }
            busy = false
            r.onSuccess { made = it; error = null }.onFailure { error = problem(it, R.string.couldnt_encrypt_that_file_try_again) }
        }
    }
    if (size > FileCodec.MAX_BYTES) Text(Str.t(R.string.files_can_be_up_to_100_mb), color = p.danger, style = MaterialTheme.typography.bodySmall)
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
    fun quickUnlock() { if (!busy && quick && Build.VERSION.SDK_INT >= 30) QuickUnlock.unlock(activity, vault) { e -> if (e != null) message = e } }
    LaunchedEffect(Unit) {
        if (quick && wait == 0L && !Garble.duressSet(context)) {
            delay(250)
            if (pw.isEmpty() && !vault.isOpen) quickUnlock()
        }
    }
    fun unlock() {
        val min = if (Garble.duressSet(context)) 4 else Vault.MIN_PASSWORD
        if (busy || wait > 0 || pw.length < min) { if (pw.isNotEmpty() && pw.length < min) message = Str.f(R.string.passwords_have_at_least_characters, min); return }
        QuickUnlock.cancel()
        val chars = pw.toCharArray(); pw = ""; busy = true; message = Str.t(R.string.checking)
        scope.launch {
            val r = withContext(Dispatchers.Default) { runCatching { Garble.unlockAny(context, chars) { Garble.eraseEverything(context) } } }
            busy = false; r.onSuccess { o -> message = if (o == Garble.Outcome.WIPED) Str.t(R.string.garble_isnt_set_up_on_this) else null }.onFailure { message = problem(it, R.string.incorrect_password) }
            wait = runCatching { vault.guard().remaining() }.getOrDefault(0L)
        }
    }
    Text(Str.t(R.string.unlock_to_continue), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(10.dp))
    PasswordField(pw, { pw = it }, Str.t(R.string.master_password), onAction = { unlock() }, enabled = !busy && wait == 0L)
    val status = if (wait > 0) waitProblem(wait) else message
    if (status != null) Text(status, style = MaterialTheme.typography.bodySmall, color = if (status == Str.t(R.string.checking)) p.muted else p.danger, modifier = Modifier.padding(top = 8.dp))
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PrimaryButton(Str.t(R.string.unlock_sheet), icon = Icons.Rounded.LockOpen, enabled = pw.isNotEmpty() && wait == 0L, busy = busy, modifier = Modifier.weight(1f)) { unlock() }
        if (quick) SecondaryButton(Str.t(R.string.quick_short), icon = Icons.Rounded.Fingerprint, enabled = !busy && wait == 0L, modifier = Modifier.weight(0.7f)) { quickUnlock() }
    }
}

