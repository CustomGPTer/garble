// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.contacts

import android.text.format.DateFormat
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import uk.jj.garble.crypto.Pairing
import uk.jj.garble.data.Contact
import uk.jj.garble.data.ContactBook
import uk.jj.garble.ui.components.Avatar
import uk.jj.garble.ui.components.GarbleSwitch
import uk.jj.garble.ui.components.GlassCard
import uk.jj.garble.ui.components.Hairline
import uk.jj.garble.ui.components.Pill
import uk.jj.garble.ui.components.SectionLabel
import uk.jj.garble.ui.components.SettingRow
import uk.jj.garble.ui.label
import uk.jj.garble.ui.pair.Look
import uk.jj.garble.ui.pair.NameDialog
import uk.jj.garble.ui.pair.SafetyWords
import uk.jj.garble.ui.shownLocale
import uk.jj.garble.ui.theme.AuroraBackground
import uk.jj.garble.ui.theme.P
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import uk.jj.garble.R
import uk.jj.garble.Str

fun pairedDate(ms: Long): String {
    val locale = shownLocale()
    return SimpleDateFormat(if (locale == Locale.UK) "d MMM yyyy" else DateFormat.getBestDateTimePattern(locale, "dMMMy"), locale).format(Date(ms))
}

/** One row in the contact list. */
@Composable
fun ContactRow(c: Contact, subtitle: String = Str.f(R.string.paired_date, pairedDate(c.pairedAt)), onClick: () -> Unit) {
    val p = P
    GlassCard(Modifier.fillMaxWidth(), padding = 14.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(c.emoji, c.colour, 50.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(c.label, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    if (c.verified) { Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.Verified, Str.t(R.string.verified), tint = p.success, modifier = Modifier.size(16.dp)) }
                    if (c.blocked) { Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.Block, Str.t(R.string.blocked), tint = p.danger, modifier = Modifier.size(16.dp)) }
                }
                Text(subtitle, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp), maxLines = 1)
            }
        }
    }
}

/** Contact details: safety code, look, re-pair, block, delete. */
@Composable
fun ContactDetail(id: String, onClose: () -> Unit, onRepair: (Contact) -> Unit, onMessage: (Contact) -> Unit = {}) {
    val p = P
    val all by ContactBook.contacts.collectAsState()
    val c = all.firstOrNull { it.id == id }
    var dialog by remember { mutableStateOf<String?>(null) }
    BackHandler { if (dialog != null) dialog = null else onClose() }
    if (c == null) { androidx.compose.runtime.LaunchedEffect(Unit) { onClose() }; return }
    val words = remember(c.myPublic.contentHashCode(), c.theirPublic.contentHashCode()) { Pairing.safetyWords(c.myPublic, c.theirPublic) }
    val practice = c.id.startsWith(uk.jj.garble.data.Peer.PRACTICE)

    AuroraBackground {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, Str.t(R.string.back), tint = p.text) }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { dialog = "rename" }) { Icon(Icons.Rounded.Edit, Str.t(R.string.rename), tint = p.text) }
            }
            if (dialog == "look") {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(Modifier.widthIn(max = 520.dp)) {
                        Look(c.label, c.emoji, c.colour, Str.t(R.string.save), emptyName = if (practice) Str.t(R.string.practice_partner) else Str.t(R.string.contact), verified = !practice && c.verified) { n, e, col -> ContactBook.update(c.copy(name = if (n == c.label) c.name else n, emoji = e, colour = col)); dialog = null }
                        Spacer(Modifier.height(24.dp))
                    }
                }
                return@Column
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Avatar(c.emoji, c.colour, 104.dp, ring = true)
                    Spacer(Modifier.height(12.dp))
                    Text(c.label, style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (practice) Pill(Str.t(R.string.practice_partner_on_this_phone), colour = p.warn)
                        else if (c.verified) Pill(Str.t(R.string.verified_in_person), Icons.Rounded.Verified, colour = p.success) else Pill(Str.t(R.string.not_verified), colour = p.warn)
                        if (c.blocked) Pill(Str.t(R.string.blocked), Icons.Rounded.Block, colour = p.danger)
                    }
                    Spacer(Modifier.height(16.dp))
                    uk.jj.garble.ui.components.PrimaryButton(Str.f(R.string.message_to, c.label.substringBefore(' ')), icon = Icons.Rounded.Lock, modifier = Modifier.widthIn(max = 360.dp)) { onMessage(c) }

                    if (!practice) {
                        SectionLabel(Str.t(R.string.safety_code), Modifier.fillMaxWidth())
                        GlassCard(Modifier.fillMaxWidth(), padding = 16.dp) {
                            SafetyWords(words)
                            Spacer(Modifier.height(12.dp))
                            Text(Str.f(R.string.same_six_words_on_s_phone, c.label), style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    SectionLabel(Str.t(R.string.details), Modifier.fillMaxWidth())
                    GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
                        SettingRow(Icons.Rounded.Schedule, Str.t(R.string.paired_on), pairedDate(c.pairedAt), trailing = null)
                        Hairline()
                        SettingRow(Icons.Rounded.Key, Str.t(R.string.keys), Str.f(R.string.x25519_key_made_only_for_it, c.label), trailing = null)
                    }

                    SectionLabel(Str.t(R.string.manage), Modifier.fillMaxWidth())
                    GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
                        SettingRow(Icons.Rounded.History, Str.t(R.string.keep_chat_history), Str.t(R.string.saved_encrypted_on_this_phone_so), trailing = {
                            GarbleSwitch(c.keepHistory, onChange = { on ->
                                if (on || uk.jj.garble.data.Chats.messages(c.id).isEmpty()) ContactBook.update(c.copy(keepHistory = on)) else dialog = "history"
                            })
                        })
                        Hairline()
                        SettingRow(Icons.Rounded.Palette, Str.t(R.string.change_colour_and_emoji), onClick = { dialog = "look" })
                        Hairline()
                        if (!practice) {
                            SettingRow(Icons.Rounded.QrCodeScanner, Str.t(R.string.re_pair), Str.t(R.string.new_keys_do_it_together_in), onClick = { dialog = "repair" })
                            Hairline()
                        }
                        SettingRow(Icons.Rounded.Block, Str.t(R.string.block), Str.f(R.string.ignore_anything_from, c.label), tint = p.warn, trailing = {
                            GarbleSwitch(c.blocked, onChange = { ContactBook.update(c.copy(blocked = it)) })
                        })
                        Hairline()
                        SettingRow(Icons.Rounded.DeleteForever, Str.t(R.string.delete_contact), Str.t(R.string.removes_their_keys_from_this_phone), tint = p.danger, onClick = { dialog = "delete" })
                    }
                    Spacer(Modifier.height(28.dp))
                }
            }
        }
    }

    when (dialog) {
        "rename" -> NameDialog(c.label, title = Str.t(R.string.rename), hint = Str.t(R.string.only_you_see_this_name), onDismiss = { dialog = null }) { n -> if (n.isNotBlank()) ContactBook.update(c.copy(name = if (n == c.label) c.name else n)); dialog = null }
        "repair" -> Confirm(Str.f(R.string.re_pair_with, c.label), Str.f(R.string.youll_both_scan_new_codes_and, c.label), Str.t(R.string.re_pair), false, { dialog = null }) { dialog = null; onRepair(c) }
        "history" -> {
            val n = remember { uk.jj.garble.data.Chats.messages(c.id).size }
            Confirm(Str.t(R.string.turn_off_chat_history), Str.q(R.plurals.history_off_warning, n, n, c.label), Str.t(R.string.delete_and_turn_off), true, { dialog = null }) {
                ContactBook.update(c.copy(keepHistory = false)); uk.jj.garble.data.Chats.clear(c.id); dialog = null
            }
        }
        "delete" -> Confirm(Str.f(R.string.delete, c.label), Str.f(R.string.their_keys_are_wiped_from_this, c.label), Str.t(R.string.delete_2), true, { dialog = null }) { ContactBook.delete(c.id); dialog = null; onClose() }
    }
}

@Composable
private fun Confirm(title: String, body: String, confirm: String, danger: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val p = P
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = p.surfaceStrong,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = if (danger) p.danger else p.teal, style = MaterialTheme.typography.labelLarge) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(Str.t(R.string.cancel), color = p.muted, style = MaterialTheme.typography.labelLarge) } },
    )
}
