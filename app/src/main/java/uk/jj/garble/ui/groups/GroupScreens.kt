// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.groups

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import uk.jj.garble.data.Contact
import uk.jj.garble.data.Group
import uk.jj.garble.data.GroupBook
import uk.jj.garble.ui.components.Avatar
import uk.jj.garble.ui.components.AvatarColours
import uk.jj.garble.ui.components.GarbleSwitch
import uk.jj.garble.ui.components.GlassCard
import uk.jj.garble.ui.components.Hairline
import uk.jj.garble.ui.components.Pill
import uk.jj.garble.ui.components.PrimaryButton
import uk.jj.garble.ui.components.SecondaryButton
import uk.jj.garble.ui.components.SectionLabel
import uk.jj.garble.ui.components.SettingRow
import uk.jj.garble.ui.pair.GarbleQr
import uk.jj.garble.ui.pair.Look
import uk.jj.garble.ui.pair.QrScanner
import uk.jj.garble.ui.theme.AuroraBackground
import uk.jj.garble.ui.theme.P

@Composable
private fun Page(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    val p = P
    BackHandler(onBack = onBack)
    AuroraBackground {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = p.text) }
                Text(title, style = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { content(); Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

/** New group: name and look, then show its code for each person to scan. */
@Composable
fun NewGroup(onClose: () -> Unit, onOpen: (Group) -> Unit) {
    var made by remember { mutableStateOf<Group?>(null) }
    Page(if (made == null) "New group" else made!!.name, onClose) {
        val g = made
        if (g == null) {
            Look("", Contact.EMOJIS.random(), (0 until AvatarColours.size).random(), "Create group", emptyName = "New group", verified = false) { name, emoji, colour ->
                val n = Group.create(name, emoji, colour); GroupBook.add(n); made = n
            }
        } else JoinCodeCard(g) { PrimaryButton("Open the group chat", icon = Icons.Rounded.Groups) { onOpen(g) } }
    }
}

@Composable
private fun JoinCodeCard(g: Group, after: @Composable () -> Unit) {
    val p = P
    Avatar(g.emoji, g.colour, 72.dp, ring = true)
    Spacer(Modifier.height(10.dp))
    Text("Let each person scan this", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Spacer(Modifier.height(6.dp))
    Text("They choose Contacts › Join a group in Garble and point their camera here. Anyone who scans it can read the group, so only show it in person.", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    Spacer(Modifier.height(18.dp))
    GarbleQr(Group.joinCode(g), Modifier.fillMaxWidth(0.82f))
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("One shared key", Icons.Rounded.Lock); Pill("In person only", colour = p.violet) }
    Spacer(Modifier.height(20.dp))
    after()
}

/** Join a group by scanning its code. */
@Composable
fun JoinGroup(onClose: () -> Unit, onJoined: (Group) -> Unit) {
    val p = P
    val haptics = LocalHapticFeedback.current
    var found by remember { mutableStateOf<Group?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    Page("Join a group", onClose) {
        val g = found
        if (g == null) {
            Text("Scan the group's code on the organiser's phone.", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            QrScanner(Modifier.fillMaxWidth(0.92f)) { text ->
                runCatching { Group.parseJoin(text) }.onSuccess { n ->
                    if (GroupBook.get(n.id) != null) error = "You're already in that group." else { haptics.performHapticFeedback(HapticFeedbackType.LongPress); found = n }
                }.onFailure { error = it.message }
            }
            Spacer(Modifier.height(14.dp))
            Text(error ?: "Point the camera at their screen.", color = if (error != null) p.danger else p.muted, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        } else {
            Spacer(Modifier.height(20.dp))
            Avatar(g.emoji, g.colour, 96.dp, ring = true)
            Spacer(Modifier.height(12.dp))
            Text(g.name, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(6.dp))
            Text("Join this group? Everyone in it can read what you send, and you can read theirs.", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            PrimaryButton("Join ${g.name}", icon = Icons.Rounded.Groups) { GroupBook.add(g); onJoined(g) }
            Spacer(Modifier.height(10.dp))
            SecondaryButton("Cancel", onClick = onClose)
        }
    }
}

/** Group details: its code (to add people), who's written, history, leave. */
@Composable
fun GroupInfo(id: String, onClose: () -> Unit) {
    val p = P
    val groups by GroupBook.groups.collectAsState()
    val g = groups.firstOrNull { it.id == id }
    var showCode by remember { mutableStateOf(false) }
    var leave by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    if (g == null) { LaunchedEffect(Unit) { onClose() }; return }
    Page(g.name, { if (showCode) showCode = false else onClose() }) {
        if (showCode) { JoinCodeCard(g) { SecondaryButton("Done") { showCode = false } }; return@Page }
        Avatar(g.emoji, g.colour, 96.dp, ring = true)
        Spacer(Modifier.height(10.dp))
        Text(g.name, style = MaterialTheme.typography.headlineMedium)
        SectionLabel("Members who've written", Modifier.fillMaxWidth())
        GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
            SettingRow(Icons.Rounded.Person, "You", trailing = null)
            g.members.values.filter { it.isNotBlank() }.distinct().forEach { n -> Hairline(); SettingRow(Icons.Rounded.Person, n, trailing = null) }
        }
        SectionLabel("Manage", Modifier.fillMaxWidth())
        GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
            SettingRow(Icons.Rounded.QrCode2, "Show group code", "Add someone in person", onClick = { showCode = true })
            Hairline()
            SettingRow(Icons.Rounded.History, "Keep chat history", "Saved encrypted on this phone, so you can re-read messages", trailing = { GarbleSwitch(g.keepHistory, onChange = { on ->
                if (on || uk.jj.garble.data.Chats.messages(g.threadId).isEmpty()) GroupBook.update(g.copy(keepHistory = on)) else history = true
            }) })
            Hairline()
            SettingRow(Icons.Rounded.DeleteForever, "Leave group", "Removes the group key and chat from this phone", tint = p.danger, onClick = { leave = true })
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Rounded.WarningAmber, null, tint = p.warn); Spacer(Modifier.width(10.dp))
            Text("Groups share one key, so they don't have per-message forward secrecy. To remove someone, make a new group without them.", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (history) {
        val n = remember { uk.jj.garble.data.Chats.messages(g.threadId).size }
        AlertDialog(
            onDismissRequest = { history = false }, containerColor = p.surfaceStrong,
            title = { Text("Turn off chat history?") },
            text = { Text("This deletes the ${if (n == 1) "1 message" else "$n messages"} saved for ${g.name} on this phone, and new messages won't be saved. This can't be undone.") },
            confirmButton = { TextButton(onClick = { GroupBook.update(g.copy(keepHistory = false)); uk.jj.garble.data.Chats.clear(g.threadId); history = false }) { Text("Delete and turn off", color = p.danger) } },
            dismissButton = { TextButton(onClick = { history = false }) { Text("Cancel", color = p.muted) } },
        )
    }
    if (leave) AlertDialog(
        onDismissRequest = { leave = false }, containerColor = p.surfaceStrong,
        title = { Text("Leave ${g.name}?") }, text = { Text("The group key and chat are wiped from this phone. You'd need to scan the code again to rejoin.") },
        confirmButton = { TextButton(onClick = { GroupBook.delete(g.id); leave = false; onClose() }) { Text("Leave", color = p.danger) } },
        dismissButton = { TextButton(onClick = { leave = false }) { Text("Cancel", color = p.muted) } },
    )
}
