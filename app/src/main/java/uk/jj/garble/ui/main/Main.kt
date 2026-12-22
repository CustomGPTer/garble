// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.main

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SouthEast
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.IconButton
import uk.jj.garble.data.Contact
import uk.jj.garble.data.ContactBook
import uk.jj.garble.ui.components.Avatar
import uk.jj.garble.ui.contacts.ContactDetail
import uk.jj.garble.ui.contacts.ContactRow
import uk.jj.garble.ui.pair.PairScreen
import uk.jj.garble.ui.groups.GroupInfo
import uk.jj.garble.ui.groups.JoinGroup
import uk.jj.garble.ui.groups.NewGroup
import uk.jj.garble.ui.chat.OptionsPanel
import uk.jj.garble.ui.chat.SendOptions
import uk.jj.garble.ui.chat.summary
import uk.jj.garble.ui.chat.workDir
import uk.jj.garble.data.GroupBook
import uk.jj.garble.data.Peer
import uk.jj.garble.security.Garble
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Tune
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.jj.garble.ui.chat.ChatScreen
import uk.jj.garble.ui.chat.expiryClock
import uk.jj.garble.ui.chat.readAttachment
import uk.jj.garble.ui.chat.rememberFileSaver
import uk.jj.garble.ui.chat.DecryptedCard
import uk.jj.garble.ui.chat.GarbleResult
import uk.jj.garble.ui.chat.MessageField
import uk.jj.garble.ui.chat.RecipientPicker
import uk.jj.garble.ui.chat.timeOf
import uk.jj.garble.ui.Clip
import uk.jj.garble.ui.AppBus
import uk.jj.garble.data.Chats
import uk.jj.garble.data.Decrypted
import uk.jj.garble.data.Messenger
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import uk.jj.garble.ui.components.EmptyState
import uk.jj.garble.ui.components.SecondaryButton
import uk.jj.garble.ui.components.GlassCard
import uk.jj.garble.ui.components.Pill
import uk.jj.garble.ui.components.PrimaryButton
import uk.jj.garble.ui.components.ScreenTitle
import uk.jj.garble.ui.settings.SettingsScreen
import uk.jj.garble.ui.theme.AuroraBackground
import uk.jj.garble.ui.theme.Manrope
import uk.jj.garble.ui.theme.Mono
import uk.jj.garble.ui.theme.P

enum class Tab(val label: String, val icon: ImageVector) {
    CHATS("Chats", Icons.Rounded.Forum),
    ENCRYPT("Encrypt", Icons.Rounded.Lock),
    DECRYPT("Decrypt", Icons.Rounded.LockOpen),
    CONTACTS("Contacts", Icons.Rounded.Group),
    SETTINGS("Settings", Icons.Rounded.Settings),
}

/** A full-screen page on top of the tabs. */
sealed class Overlay {
    data class Pair(val replaceId: String? = null) : Overlay()
    data class Person(val id: String) : Overlay()
    data class Chat(val id: String) : Overlay()
    data object NewGroup : Overlay()
    data object JoinGroup : Overlay()
    data class GroupInfo(val id: String) : Overlay()
}

@Composable
fun MainScreen(tab: Tab, onTab: (Tab) -> Unit, onLockNow: () -> Unit, onErased: (String) -> Unit, onThemeChanged: () -> Unit, startOverlay: Overlay? = null) {
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var overlay by remember { mutableStateOf(startOverlay) }
    val note: (String) -> Unit = { m -> scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(m) } }
    val pair: () -> Unit = { overlay = Overlay.Pair() }
    val open: (Contact) -> Unit = { overlay = Overlay.Chat(it.id) }
    val openPeer: (Peer) -> Unit = { overlay = Overlay.Chat(it.threadId) }
    val newGroup: () -> Unit = { overlay = Overlay.NewGroup }
    val joinGroup: () -> Unit = { overlay = Overlay.JoinGroup }
    val requested by AppBus.openChat.collectAsState()
    LaunchedEffect(requested) { requested?.let { id -> if (Peer.find(id) != null) overlay = Overlay.Chat(id); AppBus.openChat.value = null } }
    val clip by AppBus.clipboardGarble.collectAsState()
    var retryClip by remember { mutableStateOf<String?>(null) }
    var clipResult by remember { mutableStateOf<Decrypted?>(null) }

    Box(Modifier.fillMaxSize()) {
    AnimatedContent(overlay, transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(180)) }, label = "overlay") { o ->
        when (o) {
            is Overlay.Pair -> PairScreen(
                replace = o.replaceId?.let { ContactBook.get(it) },
                onClose = { overlay = null },
                onPaired = { c -> overlay = Overlay.Person(c.id); note("${c.name} is paired and verified.") },
            )
            is Overlay.Person -> ContactDetail(o.id, onClose = { overlay = null }, onRepair = { c -> overlay = Overlay.Pair(c.id) }, onMessage = { c -> overlay = Overlay.Chat(c.id) })
            is Overlay.Chat -> ChatScreen(o.id, onClose = { overlay = null }, onInfo = { overlay = if (o.id.startsWith("g-")) Overlay.GroupInfo(o.id.removePrefix("g-")) else Overlay.Person(o.id) }, note = note)
            Overlay.NewGroup -> NewGroup(onClose = { overlay = null }, onOpen = { g -> overlay = Overlay.Chat(g.threadId) })
            Overlay.JoinGroup -> JoinGroup(onClose = { overlay = null }, onJoined = { g -> overlay = Overlay.Chat(g.threadId); note("You joined ${g.name}.") })
            is Overlay.GroupInfo -> GroupInfo(o.id, onClose = { overlay = Overlay.Chat("g-" + o.id) })
            null -> AuroraBackground(intensity = 0.7f) {
                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets(0),
                    bottomBar = { GarbleBottomBar(tab, onTab) },
                ) { inner ->
                    AnimatedContent(tab, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) }, label = "tab", modifier = Modifier.padding(inner)) { t ->
                        when (t) {
                            Tab.CHATS -> ChatsTab(pair, openPeer)
                            Tab.ENCRYPT -> EncryptTab(pair, openPeer, note)
                            Tab.DECRYPT -> DecryptTab(openPeer, note)
                            Tab.CONTACTS -> ContactsTab(pair, { overlay = Overlay.Person(it.id) }, openPeer, newGroup, joinGroup)
                            Tab.SETTINGS -> SettingsScreen(onLockNow = onLockNow, onErased = onErased, onThemeChanged = onThemeChanged)
                        }
                    }
                }
                ClipBanner(clip != null, onOpen = { clip?.let { retryClip = it; clipResult = runCatching { Messenger.receive(it) }.getOrElse { Decrypted.Damaged } }; AppBus.clipboardGarble.value = null }, onDismiss = { AppBus.clipboardGarble.value = null })
            }
        }
    }
    SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = if (overlay == null) 96.dp else 90.dp))
    }
    clipResult?.let { r ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { clipResult = null }, containerColor = P.surfaceStrong,
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DecryptedCard(r, onOpenChat = { c -> clipResult = null; overlay = Overlay.Chat(c.threadId) },
                        retry = { retryClip?.let { clipResult = runCatching { Messenger.receive(it) }.getOrDefault(Decrypted.StorageError) } })
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { clipResult = null }) { Text("Close", color = P.teal) } },
        )
    }
}

@Composable
private fun ClipBanner(visible: Boolean, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val p = P
    AnimatedVisibility(visible, enter = slideInVertically { -it }, exit = slideOutVertically { -it }) {
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp)) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.accent).clickable(onClick = onOpen).padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.ContentPasteGo, null, tint = p.onAccent); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Garble on your clipboard", style = MaterialTheme.typography.titleSmall, color = p.onAccent)
                    Text("Tap to open it", style = MaterialTheme.typography.bodySmall, color = p.onAccent.copy(alpha = 0.75f))
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Dismiss", tint = p.onAccent) }
            }
        }
    }
}

/** Full-width bottom bar docked to the bottom edge (never floating). */
@Composable
fun GarbleBottomBar(tab: Tab, onTab: (Tab) -> Unit) {
    val p = P
    Column {
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.border))
        NavigationBar(containerColor = p.bar, tonalElevation = 0.dp) {
            Tab.entries.forEach { t ->
                NavigationBarItem(
                    selected = t == tab,
                    onClick = { onTab(t) },
                    icon = { Icon(t.icon, contentDescription = null) },
                    label = { Text(t.label, fontFamily = Manrope, fontWeight = if (t == tab) FontWeight.ExtraBold else FontWeight.SemiBold, fontSize = 11.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = p.teal, selectedTextColor = p.teal, indicatorColor = p.teal.copy(alpha = 0.16f),
                        unselectedIconColor = p.muted, unselectedTextColor = p.muted,
                    ),
                )
            }
        }
    }
}

@Composable
private fun TabPage(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.widthIn(max = 640.dp).fillMaxWidth()) { Column { content(); Spacer(Modifier.height(28.dp)) } }
    }
}

@Composable
fun ChatsTab(onPair: () -> Unit, onOpen: (Peer) -> Unit) = TabPage {
    val contacts by ContactBook.contacts.collectAsState()
    val groups by GroupBook.groups.collectAsState()
    val tick by Chats.changes.collectAsState()
    val peers = remember(contacts, groups) { Peer.all() }
    ScreenTitle("Chats", "Your private conversations", trailing = if (peers.isEmpty()) null else ({ AddButton(onPair) }))
    if (ContactBook.unreadable || GroupBook.unreadable || Chats.unreadable) {
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Text("Some saved data couldn't be read", style = MaterialTheme.typography.titleSmall, color = P.danger)
            Text("Garble has left it exactly as it was and won't save over it. Restoring a backup in Settings brings your contacts and chats back. Questions: hello@torusapps.com.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }
    }
    if (peers.isEmpty()) {
        Spacer(Modifier.height(56.dp))
        EmptyState(Icons.Rounded.Forum, "No chats yet", "Pair with someone in person, then every message you swap through any app shows up here, readable only to the two of you.") {
            PrimaryButton("Pair a contact", icon = Icons.Rounded.QrCodeScanner, modifier = Modifier.widthIn(max = 320.dp), onClick = onPair)
        }
    } else {
        Spacer(Modifier.height(12.dp))
        val previewExpiry = remember(peers, tick) {
            peers.mapNotNull { Chats.last(it.threadId)?.expiresAt }.filter { it > 0 }.minOrNull() ?: 0L
        }
        val current = expiryClock(previewExpiry)
        val withLast = remember(peers, tick, current) { peers.map { it to Chats.last(it.threadId) } }
        withLast.sortedByDescending { (_, m) -> m?.at ?: 0L }.forEach { (c, m) ->
            PeerRow(c, m?.let { (if (it.outgoing) "You: " else if (it.sender.isNotBlank()) it.sender + ": " else "") + (if (it.fileName.isNotEmpty()) "📎 " + it.fileName else it.text.replace('\n', ' ')) + "  ·  " + timeOf(it.at) }
                ?: if (c.practice) "Tap to practise" else "No messages yet. Say hello") { onOpen(c) }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
fun PeerRow(c: Peer, subtitle: String, onClick: () -> Unit) {
    val p = P
    GlassCard(Modifier.fillMaxWidth(), padding = 14.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(c.emoji, c.colour, 50.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(c.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    if (c.verified) { Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.Verified, "Verified", tint = p.success, modifier = Modifier.size(16.dp)) }
                    if (c.isGroup) { Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.Groups, "Group", tint = p.violet, modifier = Modifier.size(17.dp)) }
                    if (c.practice) { Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.School, "Practice", tint = p.warn, modifier = Modifier.size(16.dp)) }
                }
                Text(subtitle, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun AddButton(onClick: () -> Unit) {
    val p = P
    IconButton(onClick = onClick, modifier = Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(p.accent)) {
        Icon(Icons.Rounded.Add, "Pair a contact", tint = p.onAccent)
    }
}

@Composable
fun EncryptTab(onPair: () -> Unit, onOpen: (Peer) -> Unit, note: (String) -> Unit) = TabPage {
    val p = P
    val context = LocalContext.current
    val cs by ContactBook.contacts.collectAsState()
    val gs by GroupBook.groups.collectAsState()
    val contacts = remember(cs, gs) { Peer.all() }
    var options by remember { mutableStateOf(SendOptions(style = Garble.prefs.style)) }
    var showOptions by remember { mutableStateOf(false) }
    var to by rememberSaveable { mutableStateOf<String?>(null) }
    var text by rememberSaveable { mutableStateOf("") }
    var made by remember { mutableStateOf<String?>(null) }
    var madeUntil by remember { mutableStateOf(0L) }
    ScreenTitle("Encrypt", "Turn a message into garble")
    if (contacts.isEmpty()) {
        Spacer(Modifier.height(16.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Text("HOW IT LOOKS", style = MaterialTheme.typography.labelSmall, color = p.faint)
            Spacer(Modifier.height(14.dp))
            Box(Modifier.clip(RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp)).background(p.accent).padding(horizontal = 16.dp, vertical = 11.dp).align(Alignment.End)) {
                Text("See you at 7 by the station?", style = MaterialTheme.typography.bodyLarge, color = p.onAccent)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.SouthEast, null, tint = p.teal, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text("Encrypted for one contact", style = MaterialTheme.typography.labelMedium, color = p.teal)
            }
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (p.dark) Color(0x33000000) else p.bgDeep).border(1.dp, p.border, RoundedCornerShape(14.dp)).padding(14.dp)) {
                Text("gx1.AU8QvRk2LwZ7tNcYb0p_Hs4aGmE1dUfX9oJiTq3zW-VrKy6nBeLhC5xPfM8sQjD2tYwGcN0vHbR7kLuZ1aE4mS9…", fontFamily = Mono, fontSize = 13.sp, lineHeight = 19.sp, color = p.text)
            }
            Spacer(Modifier.height(10.dp))
            Text("Paste that into WhatsApp, email, a text, anywhere. To everyone else it's just garble.", style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(36.dp))
        EmptyState(Icons.AutoMirrored.Rounded.Send, "Pair a contact to start", "Messages are locked to a person, so you'll need at least one paired contact.") {
            PrimaryButton("Pair a contact", icon = Icons.Rounded.QrCodeScanner, modifier = Modifier.widthIn(max = 320.dp), onClick = onPair)
        }
        return@TabPage
    }
    val target = contacts.firstOrNull { it.threadId == to } ?: contacts.firstOrNull().also { to = it?.threadId }
    Spacer(Modifier.height(14.dp))
    Text("TO", style = MaterialTheme.typography.labelSmall, color = p.faint)
    Spacer(Modifier.height(8.dp))
    RecipientPicker(contacts.sortedWith(compareBy({ it.isGroup }, { it.name.lowercase() })), to) { to = it.threadId; made = null }
    Spacer(Modifier.height(14.dp))
    MessageField(text, { if (it.length <= 20_000) { text = it; made = null } }, "Write your message…", minLines = 4)
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.TextButton(onClick = { showOptions = !showOptions }) {
            Icon(Icons.Rounded.Tune, null, tint = p.teal, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
            Text(options.summary() ?: "Options", color = if (options.summary() != null) p.warn else p.teal, style = MaterialTheme.typography.labelLarge)
        }
    }
    if (showOptions) { OptionsPanel(options) { options = it }; Spacer(Modifier.height(10.dp)) }
    PrimaryButton("Encrypt for ${target?.let { if (it.isGroup) it.name else it.name.substringBefore(' ') } ?: ""}", icon = Icons.Rounded.Lock, enabled = text.isNotBlank() && target != null) {
        val t = target ?: return@PrimaryButton
        val until = options.deadline()
        runCatching { Messenger.send(t.threadId, text.trim(), options.expiresInSec, options.readOnce, options.style) }.onSuccess { made = it; madeUntil = until; text = ""; Clip.copyGarble(context, it); note("Encrypted and copied. Paste it into any app.") }.onFailure { note(it.message ?: "Couldn't encrypt.") }
    }
    made?.let { g -> target?.let { t ->
        Spacer(Modifier.height(16.dp))
        GarbleResult(g, t, expiresAt = madeUntil, onCopied = { note("Garble copied.") }) {
            androidx.compose.material3.TextButton(onClick = { onOpen(t) }, modifier = Modifier.fillMaxWidth()) { Text("Open the chat", color = p.teal, style = MaterialTheme.typography.labelLarge) }
        }
    } }
    Spacer(Modifier.height(18.dp))
    Text("Tip: in any app, type your message, select it and tap Garble in the menu. It turns into garble right there in the chat box.", style = MaterialTheme.typography.bodySmall)
}

@Composable
fun DecryptTab(onOpen: (Peer) -> Unit, note: (String) -> Unit) = TabPage {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var result by remember { mutableStateOf<Decrypted?>(null) }
    val saveFile = rememberFileSaver(note)
    var retry by remember { mutableStateOf<(() -> Unit)?>(null) }
    var opening by remember { mutableStateOf(false) }
    fun openFile(uri: android.net.Uri) {
        if (opening) return
        opening = true
        scope.launch {
            result = readAttachment(context, uri)
            retry = if (result == Decrypted.StorageError) ({ openFile(uri) }) else null
            opening = false
        }
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uk.jj.garble.security.PickerHold.end()
        if (uri != null) openFile(uri)
    }
    fun go(t: String) {
        if (opening) return
        result = runCatching { Messenger.receive(t) }.getOrElse { Decrypted.Damaged }
        if (result is Decrypted.Read) text = ""
        retry = if (result == Decrypted.StorageError) ({ go(t) }) else null
    }
    ScreenTitle("Decrypt", "Read garble from any app")
    Spacer(Modifier.height(14.dp))
    PrimaryButton("Paste and decrypt", icon = Icons.Rounded.ContentPasteGo) {
        val c = Clip.read(context)
        if (c.isNullOrBlank()) note("The clipboard is empty. Copy the garble first.") else go(c)
    }
    Spacer(Modifier.height(12.dp))
    MessageField(text, { text = it; result = null }, "…or paste garble here", minLines = 3, mono = true)
    if (text.isNotBlank()) { Spacer(Modifier.height(10.dp)); SecondaryButton("Decrypt", icon = Icons.Rounded.LockOpen) { go(text) } }
    Spacer(Modifier.height(10.dp))
    SecondaryButton(if (opening) "Opening file…" else "Open a .garble file", icon = Icons.Rounded.FileOpen, enabled = !opening) { uk.jj.garble.security.PickerHold.start(); opener.launch(arrayOf("*/*")) }
    result?.let { Spacer(Modifier.height(16.dp)); DecryptedCard(it, onOpenChat = onOpen, onCopy = { t -> Clip.copySecret(context, t); note("Copied. Garble will try to clear this copy in 30 seconds.") }, onSave = saveFile, retry = retry) }
    Spacer(Modifier.height(26.dp))
    Text("OTHER WAYS", style = MaterialTheme.typography.labelSmall, color = P.faint)
    Spacer(Modifier.height(10.dp))
    Way(Icons.Rounded.TextFields, "Highlight it anywhere", "Select the garble in WhatsApp, Gmail or any app, then tap Garble in the menu. It opens on top, without leaving the chat.", 1)
    Spacer(Modifier.height(12.dp))
    Way(Icons.Rounded.Share, "Share it to Garble", "Use Share on a message and pick Garble.", 2)
    Spacer(Modifier.height(12.dp))
    Way(Icons.Rounded.ContentPaste, "Just open Garble", "Copy the garble, open Garble and it's spotted straight away.", 3)
}

@Composable
private fun Way(icon: ImageVector, title: String, body: String, n: Int) {
    val p = P
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(p.teal.copy(alpha = 0.22f), p.violet.copy(alpha = 0.12f)))), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = p.teal, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 3.dp))
            }
            Text("$n", fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = p.faint)
        }
    }
}

@Composable
fun ContactsTab(onPair: () -> Unit, onOpen: (Contact) -> Unit, onOpenPeer: (Peer) -> Unit, onNewGroup: () -> Unit, onJoinGroup: () -> Unit) = TabPage {
    val p = P
    val contacts by ContactBook.contacts.collectAsState()
    val groups by GroupBook.groups.collectAsState()
    ScreenTitle("Contacts", if (contacts.isEmpty()) "People you've paired with" else "${contacts.count { !it.id.startsWith(Peer.PRACTICE) }} paired", trailing = if (contacts.isEmpty()) null else ({ AddButton(onPair) }))
    if (contacts.isEmpty() && groups.isEmpty()) {
        Spacer(Modifier.height(40.dp))
        EmptyState(Icons.Rounded.QrCodeScanner, "Pair your first contact", "Meet up, open Garble on both phones and scan each other's QR codes. A six-word safety code confirms it's really them.") {
            Column(Modifier.widthIn(max = 320.dp)) {
                PrimaryButton("Pair a contact", icon = Icons.Rounded.QrCodeScanner, onClick = onPair)
                Spacer(Modifier.height(10.dp))
                SecondaryButton("Try a practice chat", icon = Icons.Rounded.School) { onOpenPeer(Peer.of(Messenger.createPractice(Garble.store))) }
            }
        }
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            Pill("In person only", colour = p.violet)
            Pill("Keys never leave your phone")
        }
    } else {
        Spacer(Modifier.height(12.dp))
        contacts.sortedBy { it.name.lowercase() }.forEach { c -> ContactRow(c, subtitle = if (c.id.startsWith(Peer.PRACTICE)) "Practice partner on this phone" else "Paired ${uk.jj.garble.ui.contacts.pairedDate(c.pairedAt)}", onClick = { onOpen(c) }); Spacer(Modifier.height(10.dp)) }
        if (groups.isNotEmpty()) {
            Text("GROUPS", style = MaterialTheme.typography.labelSmall, color = p.faint, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp, start = 6.dp))
            groups.sortedBy { it.name.lowercase() }.forEach { g -> PeerRow(Peer.of(g), "Group · shared key") { onOpenPeer(Peer.of(g)) }; Spacer(Modifier.height(10.dp)) }
        }
        Spacer(Modifier.height(8.dp))
        PrimaryButton("Pair a contact", icon = Icons.Rounded.QrCodeScanner, onClick = onPair)
    }
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SecondaryButton("New group", icon = Icons.Rounded.GroupAdd, modifier = Modifier.weight(1f), onClick = onNewGroup)
        SecondaryButton("Join a group", icon = Icons.Rounded.Groups, modifier = Modifier.weight(1f), onClick = onJoinGroup)
    }
}
