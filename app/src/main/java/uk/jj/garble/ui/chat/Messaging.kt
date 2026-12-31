// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.chat

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material.icons.rounded.NoEncryption
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import uk.jj.garble.crypto.Style
import uk.jj.garble.data.Decrypted
import uk.jj.garble.data.Peer
import uk.jj.garble.ui.Clip
import uk.jj.garble.ui.label
import uk.jj.garble.ui.numberLocale
import uk.jj.garble.ui.shown
import uk.jj.garble.ui.shownLocale
import uk.jj.garble.ui.components.Avatar
import uk.jj.garble.ui.components.GlassCard
import uk.jj.garble.ui.components.GarbleSwitch
import uk.jj.garble.ui.components.PrimaryButton
import uk.jj.garble.ui.components.SecondaryButton
import uk.jj.garble.ui.theme.Manrope
import uk.jj.garble.ui.theme.Mono
import uk.jj.garble.ui.theme.P
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import uk.jj.garble.R
import uk.jj.garble.Str

fun timeOf(ms: Long): String {
    val now = Calendar.getInstance(); val then = Calendar.getInstance().apply { timeInMillis = ms }
    val sameDay = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
    val locale = shownLocale()
    return SimpleDateFormat(if (locale == Locale.UK) (if (sameDay) "HH:mm" else "d MMM, HH:mm") else DateFormat.getBestDateTimePattern(locale, if (sameDay) "HHmm" else "dMMMHHmm"), locale).format(Date(ms))
}

fun leftOf(expiresAt: Long): String {
    val s = (expiresAt - System.currentTimeMillis()) / 1000
    return when { s <= 0 -> Str.t(R.string.left_now); s < 60 -> Str.f(R.string.left_seconds, s); s < 3600 -> Str.f(R.string.left_minutes, s / 60); s < 86_400 -> Str.f(R.string.left_hours, s / 3600); else -> Str.f(R.string.left_days, s / 86_400) }
}

/** Disappearing-message choices: label (a text in strings.xml) and seconds. */
val TIMERS = listOf(R.string.timer_off to 0, R.string.timer_1_min to 60, R.string.timer_1_hour to 3600, R.string.timer_1_day to 86_400, R.string.timer_7_days to 7 * 86_400)

/** Options for the next message: disappear timer, read once and how the garble looks. */
data class SendOptions(val expiresInSec: Int = 0, val readOnce: Boolean = false, val style: Style = Style.CODE) {
    fun deadline(): Long = if (expiresInSec > 0) System.currentTimeMillis() + expiresInSec * 1000L else 0L
}

@Composable
fun OptionsPanel(o: SendOptions, onChange: (SendOptions) -> Unit) {
    val p = P
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (p.dark) p.surface else p.surfaceStrong).border(1.dp, p.border, RoundedCornerShape(18.dp)).padding(12.dp)) {
        Text(Str.t(R.string.disappears_after), style = MaterialTheme.typography.labelSmall, color = p.faint)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TIMERS.forEach { (label, sec) -> Chip(Str.t(label), o.expiresInSec == sec) { onChange(o.copy(expiresInSec = sec)) } }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Str.t(R.string.read_once), style = MaterialTheme.typography.titleSmall)
                Text(Str.t(R.string.shown_once_files_can_be_saved), style = MaterialTheme.typography.bodySmall)
            }
            GarbleSwitch(o.readOnce, onChange = { onChange(o.copy(readOnce = it)) })
        }
        Spacer(Modifier.height(8.dp))
        Text(Str.t(R.string.looks_like), style = MaterialTheme.typography.labelSmall, color = p.faint)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(Str.t(R.string.chip_code_example), o.style == Style.CODE) { onChange(o.copy(style = Style.CODE)) }
            Chip(Str.t(R.string.chip_words_example), o.style == Style.WORDS) { onChange(o.copy(style = Style.WORDS)) }
        }
    }
}

@Composable
fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val p = P
    Box(
        Modifier.clip(CircleShape).background(if (selected) p.teal.copy(alpha = 0.18f) else Color.Transparent).border(1.dp, if (selected) p.teal else p.border, CircleShape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
    ) { Text(label, style = MaterialTheme.typography.labelMedium, color = if (selected) p.teal else p.muted) }
}

/** Small summary of non-default options, shown on the options button. */
fun SendOptions.summary(): String? = listOfNotNull(
    TIMERS.firstOrNull { it.second == expiresInSec && it.second > 0 }?.first?.let { Str.t(it) },
    if (readOnce) Str.t(R.string.option_read_once) else null,
    if (style == Style.WORDS) Str.t(R.string.option_words) else null,
).takeIf { it.isNotEmpty() }?.joinToString(" · ")

/** Horizontal picker of contacts and groups to encrypt for. */
@Composable
fun RecipientPicker(peers: List<Peer>, selected: String?, onSelect: (Peer) -> Unit) {
    val p = P
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(peers, key = { it.threadId }) { c ->
            val sel = c.threadId == selected
            Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable { onSelect(c) }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(62.dp).clip(CircleShape).border(if (sel) 3.dp else 0.dp, if (sel) p.teal else Color.Transparent, CircleShape).padding(if (sel) 5.dp else 4.dp)) {
                    Avatar(c.emoji, c.colour, 54.dp)
                }
                Text(if (c.isGroup) c.name else c.label.substringBefore(' '), style = MaterialTheme.typography.labelMedium, color = if (sel) p.teal else p.muted, modifier = Modifier.padding(top = 4.dp).width(66.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun MessageField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, minLines: Int = 3, mono: Boolean = false) {
    val p = P
    OutlinedTextField(
        value, onChange, modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        placeholder = { Text(placeholder, fontFamily = Manrope, color = p.faint) },
        minLines = minLines, maxLines = 10,
        textStyle = if (mono) MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono, color = p.text, fontSize = 13.sp) else MaterialTheme.typography.bodyLarge.copy(color = p.text),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        shape = RoundedCornerShape(18.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = p.teal, unfocusedBorderColor = p.border, cursorColor = p.teal,
            focusedContainerColor = if (p.dark) p.surface else p.surfaceStrong, unfocusedContainerColor = if (p.dark) p.surface else p.surfaceStrong,
        ),
    )
}

/** The garble just made, with Copy and Share. */
@Composable
fun GarbleResult(garble: String, to: Peer, onCopied: () -> Unit, expiresAt: Long = 0L, extra: (@Composable () -> Unit)? = null) {
    if (expiresAt in 1..expiryClock(expiresAt)) {
        Problem(Icons.Rounded.Timer, Str.t(R.string.expired), Str.t(R.string.the_message_can_no_longer_be))
        return
    }
    val p = P
    val context = LocalContext.current
    AnimatedVisibility(true, enter = fadeIn() + slideInVertically { it / 6 }) {
        GlassCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(to.emoji, to.colour, 34.dp); Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(Str.f(R.string.garble_for, to.label), style = MaterialTheme.typography.titleSmall)
                    Text(if (to.isGroup) Str.f(R.string.everyone_in_can_open_this, to.label) else Str.f(R.string.only_s_phone_can_open_this, to.label.substringBefore(' ')), style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (p.dark) Color(0x33000000) else p.bgDeep).border(1.dp, p.border, RoundedCornerShape(14.dp)).padding(12.dp)) {
                Text(garble, fontFamily = Mono, fontSize = 12.sp, lineHeight = 17.sp, color = p.text, maxLines = 5, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton(Str.t(R.string.copy), icon = Icons.Rounded.ContentCopy, modifier = Modifier.weight(1f)) { if (expiresAt !in 1..System.currentTimeMillis()) { Clip.copyGarble(context, garble); onCopied() } }
                SecondaryButton(Str.t(R.string.share), icon = Icons.Rounded.Share, modifier = Modifier.weight(1f)) { if (expiresAt !in 1..System.currentTimeMillis()) Clip.share(context, garble) }
            }
            if (extra != null) { Spacer(Modifier.height(10.dp)); extra() }
        }
    }
}

fun fileUri(c: Context, f: File) = FileProvider.getUriForFile(c, c.packageName + ".files", f)

fun openWith(c: Context, f: File, mime: String) {
    val i = Intent(Intent.ACTION_VIEW).setDataAndType(fileUri(c, f), mime.ifBlank { "*/*" }).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { c.startActivity(Intent.createChooser(i, Str.t(R.string.open_with)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

fun shareFile(c: Context, f: File, mime: String = "application/octet-stream") {
    val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, fileUri(c, f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    c.startActivity(Intent.createChooser(i, Str.t(R.string.send_with)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
}

/** What a decrypt attempt found, as a card. */
@Composable
fun DecryptedCard(result: Decrypted, onOpenChat: ((Peer) -> Unit)? = null, onCopy: ((String) -> Unit)? = null, onSave: ((Decrypted.FileRead) -> Unit)? = null, retry: (() -> Unit)? = null) {
    val message = when (result) {
        is Decrypted.Read -> result.message
        is Decrypted.FileRead -> result.message
        is Decrypted.Sent -> result.message
        else -> null
    }
    val time = expiryClock(message?.expiresAt ?: 0L)
    if (message != null && message.expired(time)) {
        if (result is Decrypted.FileRead) androidx.compose.runtime.LaunchedEffect(result.file) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                uk.jj.garble.data.Chats.releaseFile(message.id)
                result.file.delete()
            }
        }
        Problem(Icons.Rounded.Timer, Str.t(R.string.expired), Str.t(R.string.this_message_has_passed_its_disappearing))
        return
    }
    val p = P
    val context = LocalContext.current
    when (result) {
        is Decrypted.Read -> GlassCard(Modifier.fillMaxWidth()) {
            Header(result.peer, (if (result.firstTime) "" else Str.t(R.string.opened_before_dot)) + timeOf(result.message.at), result.message.sender)
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)).background(if (p.dark) p.surfaceStrong else p.bgDeep).padding(14.dp)) {
                Text(result.message.shown(result.peer), style = MaterialTheme.typography.bodyLarge, color = p.text)
            }
            if (result.message.readOnce) Note(Icons.Rounded.LockClock, Str.t(R.string.read_once_this_isnt_saved_and), p.warn)
            else if (result.message.expiresAt > 0) Note(Icons.Rounded.Timer, Str.f(R.string.disappears_in, leftOf(result.message.expiresAt)), p.warn)
            if (onOpenChat != null || onCopy != null) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (onOpenChat != null) PrimaryButton(Str.t(R.string.open_chat), modifier = Modifier.weight(1f)) { onOpenChat(result.peer) }
                    if (onCopy != null && !result.message.readOnce) SecondaryButton(Str.t(R.string.copy_text_card), icon = Icons.Rounded.ContentCopy, modifier = Modifier.weight(1f)) { if (!result.message.expired()) onCopy(result.message.shown(result.peer)) }
                }
            }
        }
        is Decrypted.FileRead -> GlassCard(Modifier.fillMaxWidth()) {
            Header(result.peer, timeOf(result.message.at), "")
            Spacer(Modifier.height(12.dp))
            val preview = remember(result.file) {
                if (!result.mime.startsWith("image/")) null else runCatching {
                    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(result.file.path, o)
                    var s = 1; while (o.outWidth / s > 1600 || o.outHeight / s > 1600) s *= 2
                    BitmapFactory.decodeFile(result.file.path, BitmapFactory.Options().apply { inSampleSize = s })?.asImageBitmap()
                }.getOrNull()
            }
            if (preview != null) Image(preview, result.message.fileName, Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Fit)
            else Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (p.dark) p.surfaceStrong else p.bgDeep).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AttachFile, null, tint = p.teal); Spacer(Modifier.width(10.dp))
                Column { Text(result.message.fileName, style = MaterialTheme.typography.titleSmall); Text(sizeOf(result.file.length()), style = MaterialTheme.typography.bodySmall) }
            }
            if (result.message.expiresAt > 0) Note(Icons.Rounded.Timer, Str.f(R.string.disappears_in, leftOf(result.message.expiresAt)), p.warn)
            if (result.message.readOnce) Note(Icons.Rounded.LockClock, Str.t(R.string.read_once_save_it_now_if), p.warn)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (onSave != null) PrimaryButton(Str.t(R.string.save_file), icon = Icons.Rounded.Download, modifier = Modifier.weight(1f)) { if (!result.message.expired()) onSave(result) }
                SecondaryButton(Str.t(R.string.open_file), icon = Icons.Rounded.OpenInNew, modifier = Modifier.weight(1f)) { if (!result.message.expired()) openWith(context, result.file, result.mime) }
            }
        }
        is Decrypted.Sent -> Problem(Icons.Rounded.History, Str.t(R.string.you_sent_this), result.message?.let { m -> Str.f(R.string.sent_to_text, result.peer.label, (if (m.fileName.isNotEmpty()) "📎 ${m.fileName}" else "“${m.text}”")) } ?: Str.f(R.string.to_it_isnt_in_your_history, result.peer.label))
        is Decrypted.Blocked -> Problem(Icons.Rounded.Block, Str.t(R.string.from_a_blocked_contact), Str.f(R.string.is_blocked_so_garble_didnt_open, result.peer.label), p.danger)
        is Decrypted.Gone -> Problem(Icons.Rounded.LockClock, Str.t(R.string.already_opened), Str.f(R.string.this_is_from_but_it_was, result.peer.label))
        is Decrypted.Expired -> Problem(Icons.Rounded.Timer, Str.t(R.string.this_message_has_expired), Str.f(R.string.set_it_to_disappear_and_its, result.peer.label))
        Decrypted.StorageError -> Column {
            Problem(Icons.Rounded.ErrorOutline, Str.t(R.string.could_not_finish_opening), Str.t(R.string.keep_the_original_check_storage_and), p.warn)
            if (retry != null) { Spacer(Modifier.height(8.dp)); SecondaryButton(Str.t(R.string.retry), onClick = retry) }
        }
        Decrypted.NotForYou -> Problem(Icons.Rounded.NoEncryption, Str.t(R.string.not_for_you), Str.t(R.string.this_garble_wasnt_made_for_any))
        Decrypted.Damaged -> Problem(Icons.Rounded.ErrorOutline, Str.t(R.string.cant_read_this_garble), Str.t(R.string.part_of_it_is_missing_or), p.danger)
        Decrypted.NoGarble -> Problem(Icons.Rounded.ErrorOutline, Str.t(R.string.no_garble_found), Str.t(R.string.theres_no_garble_message_in_that))
    }
}

fun sizeOf(b: Long): String = when {
    b < 1024 -> Str.q(R.plurals.size_bytes, b.toInt(), b)
    b < 1024 * 1024 -> Str.f(R.string.size_kb, String.format(numberLocale(), "%.0f", b / 1024.0))
    else -> Str.f(R.string.size_mb, String.format(numberLocale(), "%.1f", b / 1048576.0))
}

@Composable
private fun Header(peer: Peer, sub: String, sender: String) {
    val p = P
    Row(verticalAlignment = Alignment.CenterVertically) {
        Avatar(peer.emoji, peer.colour, 40.dp); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(peer.label, style = MaterialTheme.typography.titleMedium)
                if (peer.verified) { Spacer(Modifier.width(5.dp)); Icon(Icons.Rounded.Verified, null, tint = p.success, modifier = Modifier.size(15.dp)) }
                if (peer.isGroup) { Spacer(Modifier.width(5.dp)); Icon(Icons.Rounded.Groups, null, tint = p.violet, modifier = Modifier.size(16.dp)) }
            }
            Text((if (sender.isNotBlank()) "$sender · " else "") + sub, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Note(icon: ImageVector, text: String, colour: Color) {
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = colour, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = colour)
    }
}

@Composable
fun Problem(icon: ImageVector, title: String, body: String, colour: Color = P.warn) {
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(colour.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = colour, modifier = Modifier.size(22.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
}
