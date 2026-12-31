// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.groups

import uk.jj.garble.R
import uk.jj.garble.Str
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
import uk.jj.garble.ui.problem
import uk.jj.garble.ui.theme.AuroraBackground
import uk.jj.garble.ui.theme.P

@Composable
private fun Page(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    val p = P
    BackHandler(onBack = onBack)
    AuroraBackground {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, Str.t(R.string.back), tint = p.text) }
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
    Page(if (made == null) Str.t(R.string.new_group) else made!!.name, onClose) {
        val g = made
        if (g == null) {
            Look("", Contact.EMOJIS.random(), (0 until AvatarColours.size).random(), Str.t(R.string.create_group), emptyName = Str.t(R.string.new_group), verified = false) { name, emoji, colour ->
                val n = Group.create(name, emoji, colour); GroupBook.add(n); made = n
            }
        } else JoinCodeCard(g) { PrimaryButton(Str.t(R.string.open_the_group_chat), icon = Icons.Rounded.Groups) { onOpen(g) } }
    }
}

@Composable
private fun JoinCodeCard(g: Group, after: @Composable () -> Unit) {
    val p = P
    Avatar(g.emoji, g.colour, 72.dp, ring = true)
    Spacer(Modifier.height(10.dp))
    Text(Str.t(R.string.let_each_person_scan_this), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Spacer(Modifier.height(6.dp))
    Text(Str.t(R.string.they_choose_contacts_join_a_group), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    Spacer(Modifier.height(18.dp))
    GarbleQr(Group.joinCode(g), Modifier.fillMaxWidth(0.82f))
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill(Str.t(R.string.one_shared_key), Icons.Rounded.Lock); Pill(Str.t(R.string.in_person_only), colour = p.violet) }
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
    Page(Str.t(R.string.join_a_group), onClose) {
        val g = found
        if (g == null) {
            Text(Str.t(R.string.scan_the_groups_code_on_the), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            QrScanner(Modifier.fillMaxWidth(0.92f)) { text ->
                runCatching { Group.parseJoin(text) }.onSuccess { n ->
                    if (GroupBook.get(n.id) != null) error = Str.t(R.string.youre_already_in_that_group) else { haptics.performHapticFeedback(HapticFeedbackType.LongPress); found = n }
                }.onFailure { error = problem(it, R.string.t_scan_again) }
            }
            Spacer(Modifier.height(14.dp))
            Text(error ?: Str.t(R.string.point_the_camera_at_their_screen), color = if (error != null) p.danger else p.muted, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        } else {
            Spacer(Modifier.height(20.dp))
            Avatar(g.emoji, g.colour, 96.dp, ring = true)
            Spacer(Modifier.height(12.dp))
            Text(g.name, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(6.dp))
            Text(Str.t(R.string.join_this_group_everyone_in_it), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            PrimaryButton(Str.f(R.string.join, g.name), icon = Icons.Rounded.Groups) { GroupBook.add(g); onJoined(g) }
            Spacer(Modifier.height(10.dp))
            SecondaryButton(Str.t(R.string.cancel), onClick = onClose)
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
        if (showCode) { JoinCodeCard(g) { SecondaryButton(Str.t(R.string.done)) { showCode = false } }; return@Page }
        Avatar(g.emoji, g.colour, 96.dp, ring = true)
        Spacer(Modifier.height(10.dp))
        Text(g.name, style = MaterialTheme.typography.headlineMedium)
        SectionLabel(Str.t(R.string.members_whove_written), Modifier.fillMaxWidth())
        GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
            SettingRow(Icons.Rounded.Person, Str.t(R.string.you), trailing = null)
            g.members.values.filter { it.isNotBlank() }.distinct().forEach { n -> Hairline(); SettingRow(Icons.Rounded.Person, n, trailing = null) }
        }
        SectionLabel(Str.t(R.string.manage), Modifier.fillMaxWidth())
        GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
            SettingRow(Icons.Rounded.QrCode2, Str.t(R.string.show_group_code), Str.t(R.string.add_someone_in_person), onClick = { showCode = true })
            Hairline()
            SettingRow(Icons.Rounded.History, Str.t(R.string.keep_chat_history), Str.t(R.string.saved_encrypted_on_this_phone_so), trailing = { GarbleSwitch(g.keepHistory, onChange = { on ->
                if (on || uk.jj.garble.data.Chats.messages(g.threadId).isEmpty()) GroupBook.update(g.copy(keepHistory = on)) else history = true
            }) })
            Hairline()
            SettingRow(Icons.Rounded.DeleteForever, Str.t(R.string.leave_group), Str.t(R.string.removes_the_group_key_and_chat), tint = p.danger, onClick = { leave = true })
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Rounded.WarningAmber, null, tint = p.warn); Spacer(Modifier.width(10.dp))
            Text(Str.t(R.string.groups_share_one_key_so_they), style = MaterialTheme.typography.bodySmall)
        }
    }
    if (history) {
        val n = remember { uk.jj.garble.data.Chats.messages(g.threadId).size }
        AlertDialog(
            onDismissRequest = { history = false }, containerColor = p.surfaceStrong,
            title = { Text(Str.t(R.string.turn_off_chat_history)) },
            text = { Text(Str.q(R.plurals.history_off_warning, n, n, g.name)) },
            confirmButton = { TextButton(onClick = { GroupBook.update(g.copy(keepHistory = false)); uk.jj.garble.data.Chats.clear(g.threadId); history = false }) { Text(Str.t(R.string.delete_and_turn_off), color = p.danger) } },
            dismissButton = { TextButton(onClick = { history = false }) { Text(Str.t(R.string.cancel), color = p.muted) } },
        )
    }
    if (leave) AlertDialog(
        onDismissRequest = { leave = false }, containerColor = p.surfaceStrong,
        title = { Text(Str.f(R.string.leave, g.name)) }, text = { Text(Str.t(R.string.the_group_key_and_chat_are)) },
        confirmButton = { TextButton(onClick = { GroupBook.delete(g.id); leave = false; onClose() }) { Text(Str.t(R.string.leave_2), color = p.danger) } },
        dismissButton = { TextButton(onClick = { leave = false }) { Text(Str.t(R.string.cancel), color = p.muted) } },
    )
}
