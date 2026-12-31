// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.pair

import uk.jj.garble.R
import uk.jj.garble.Str
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.jj.garble.crypto.Pairing
import uk.jj.garble.crypto.X25519
import uk.jj.garble.data.Contact
import uk.jj.garble.data.ContactBook
import uk.jj.garble.security.MyName
import uk.jj.garble.ui.components.Avatar
import uk.jj.garble.ui.components.AvatarColours
import uk.jj.garble.ui.components.FitText
import uk.jj.garble.ui.components.GlassCard
import uk.jj.garble.ui.components.Pill
import uk.jj.garble.ui.components.PrimaryButton
import uk.jj.garble.ui.components.SecondaryButton
import uk.jj.garble.ui.problem
import uk.jj.garble.ui.theme.AuroraBackground
import uk.jj.garble.ui.theme.Manrope
import uk.jj.garble.ui.theme.Mono
import uk.jj.garble.ui.theme.P

private enum class Step { CODES, CHECK, MISMATCH, LOOK }

/**
 * Pairing in person. [replace] is a contact being re-paired (new keys, same name and look).
 * The key pair is made when this screen opens and stays the same until it closes, so it doesn't
 * matter who scans first.
 */
@Composable
fun PairScreen(replace: Contact? = null, onClose: () -> Unit, onPaired: (Contact) -> Unit, demoTheirs: Pairing.Code? = null, startStep: Int = 0) {
    val p = P
    val keys = remember { X25519.generate() }
    var myName by remember { mutableStateOf(MyName.get()) }
    var theirs by remember { mutableStateOf(demoTheirs) }
    var step by remember { mutableStateOf(Step.entries[startStep]) }
    var showMine by remember { mutableStateOf(true) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var editName by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val myCode = remember(myName) { Pairing.encode(keys.publicKey, myName) }

    BackHandler { when (step) { Step.CODES -> onClose(); Step.LOOK -> step = Step.CHECK; else -> step = Step.CODES } }

    fun scanned(text: String) {
        val code = try { Pairing.decode(text) } catch (e: Pairing.BadCode) { scanError = problem(e, R.string.t_scan_again); return }
        when {
            code.publicKey.contentEquals(keys.publicKey) -> scanError = Str.t(R.string.thats_your_own_code_scan_the)
            ContactBook.knows(code.publicKey) -> scanError = Str.t(R.string.youve_already_paired_with_that_code)
            else -> { haptics.performHapticFeedback(HapticFeedbackType.LongPress); scanError = null; theirs = code; step = Step.CHECK }
        }
    }

    AuroraBackground {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (step == Step.CODES) onClose() else step = if (step == Step.LOOK) Step.CHECK else Step.CODES }) {
                    Icon(if (step == Step.CODES) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack, Str.t(R.string.back), tint = p.text)
                }
                Text(if (replace != null) Str.f(R.string.re_pair_2, replace.name) else Str.t(R.string.pair_a_contact), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                StepDots(step.ordinal.coerceAtMost(2).let { if (step == Step.LOOK) 2 else it })
                Spacer(Modifier.width(14.dp))
            }
            AnimatedContent(step, transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(180)) }, label = "pair", modifier = Modifier.weight(1f)) { s ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(Modifier.widthIn(max = 520.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        when (s) {
                            Step.CODES -> Codes(showMine, { showMine = it }, myCode, myName, { editName = true }, scanError, ::scanned)
                            Step.CHECK -> theirs?.let { t -> Check(myCode, Pairing.safetyWords(keys.publicKey, t.publicKey), t.name, onMatch = { step = Step.LOOK }, onNoMatch = { step = Step.MISMATCH }) }
                            Step.MISMATCH -> Mismatch(onRetry = { theirs = null; step = Step.CODES; showMine = false }, onClose = onClose)
                            Step.LOOK -> theirs?.let { t ->
                                Look(
                                    initialName = replace?.name ?: t.name, initialEmoji = replace?.emoji ?: Contact.EMOJIS.random(), initialColour = replace?.colour ?: (0 until AvatarColours.size).random(),
                                    button = if (replace != null) Str.t(R.string.save_new_keys) else Str.t(R.string.save_contact),
                                ) { name, emoji, colour ->
                                    val c = Contact(
                                        id = replace?.id ?: Contact.newId(), name = name, emoji = emoji, colour = colour,
                                        myPrivate = keys.privateKey.clone(), myPublic = keys.publicKey, theirPublic = t.publicKey,
                                        pairedAt = System.currentTimeMillis(), verified = true, blocked = replace?.blocked ?: false, keepHistory = replace?.keepHistory ?: true,
                                    )
                                    runCatching { Pairing.rootKey(c.myPrivate, c.myPublic, c.theirPublic).fill(0) }.onSuccess {
                                        if (replace != null) ContactBook.update(c) else ContactBook.add(c)
                                        onPaired(c)
                                    }.onFailure { scanError = problem(it, R.string.t_scan_again); step = Step.CODES }
                                }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }

    if (editName) NameDialog(myName, onDismiss = { editName = false }) { n -> runCatching { MyName.set(n) }; myName = Pairing.trimName(n); editName = false }
}

@Composable
private fun StepDots(active: Int) {
    val p = P
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in 0..2) Box(Modifier.size(if (i == active) 22.dp else 7.dp, 7.dp).clip(CircleShape).background(if (i <= active) p.teal else p.border))
    }
}

@Composable
private fun Toggle(showMine: Boolean, onChange: (Boolean) -> Unit) {
    val p = P
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (p.dark) p.surface else p.surfaceStrong).border(1.dp, p.border, RoundedCornerShape(16.dp)).padding(4.dp)) {
        for ((mine, label, icon) in listOf(Triple(true, Str.t(R.string.show_my_code), Icons.Rounded.QrCode2), Triple(false, Str.t(R.string.scan_theirs), Icons.Rounded.QrCodeScanner))) {
            val sel = mine == showMine
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (sel) p.teal.copy(alpha = 0.18f) else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onChange(mine) }.padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = if (sel) p.teal else p.muted, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                FitText(label, MaterialTheme.typography.labelLarge.copy(color = if (sel) p.teal else p.muted))
            }
        }
    }
}

@Composable
private fun Codes(showMine: Boolean, onToggle: (Boolean) -> Unit, myCode: String, myName: String, onEditName: () -> Unit, error: String?, onScan: (String) -> Unit) {
    val p = P
    Spacer(Modifier.height(6.dp))
    Text(Str.t(R.string.meet_up_and_swap_codes), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Spacer(Modifier.height(6.dp))
    Text(Str.t(R.string.each_of_you_shows_your_code), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    Spacer(Modifier.height(18.dp))
    Toggle(showMine, onToggle)
    Spacer(Modifier.height(18.dp))
    if (showMine) {
        GarbleQr(myCode, Modifier.fillMaxWidth(0.86f))
        Spacer(Modifier.height(14.dp))
        Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onEditName).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(Str.t(R.string.theyll_see_you_as), style = MaterialTheme.typography.bodyMedium)
            Text(myName.ifBlank { Str.t(R.string.no_name) }, style = MaterialTheme.typography.titleSmall, color = if (myName.isBlank()) p.faint else p.text)
            Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.Edit, Str.t(R.string.change_your_name), tint = p.teal, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.height(14.dp))
        SecondaryButton(Str.t(R.string.now_scan_their_code), icon = Icons.Rounded.QrCodeScanner) { onToggle(false) }
    } else {
        QrScanner(Modifier.fillMaxWidth(0.92f), onCode = onScan)
        Spacer(Modifier.height(14.dp))
        Text(error ?: Str.t(R.string.point_the_camera_at_the_code), style = MaterialTheme.typography.bodyMedium, color = if (error != null) p.danger else p.muted, textAlign = TextAlign.Center)
    }
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill(Str.t(R.string.fresh_key_for_this_contact))
        Pill(Str.t(R.string.nothing_sent_online), colour = p.violet)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Check(myCode: String, words: List<String>, theirName: String, onMatch: () -> Unit, onNoMatch: () -> Unit) {
    val p = P
    Spacer(Modifier.height(4.dp))
    Box(Modifier.size(56.dp).clip(CircleShape).background(p.success.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.CheckCircle, null, tint = p.success, modifier = Modifier.size(30.dp)) }
    Spacer(Modifier.height(12.dp))
    Text(if (theirName.isNotBlank()) Str.f(R.string.got_s_code, theirName) else Str.t(R.string.got_their_code), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Spacer(Modifier.height(6.dp))
    Text(Str.t(R.string.now_compare_the_safety_code_their), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    Spacer(Modifier.height(18.dp))
    GlassCard(Modifier.fillMaxWidth(), padding = 16.dp) {
        Text(Str.t(R.string.safety_code_2), style = MaterialTheme.typography.labelSmall, color = p.faint)
        Spacer(Modifier.height(12.dp))
        SafetyWords(words)
    }
    Spacer(Modifier.height(18.dp))
    PrimaryButton(Str.t(R.string.the_words_match), icon = Icons.Rounded.Verified, onClick = onMatch)
    Spacer(Modifier.height(10.dp))
    SecondaryButton(Str.t(R.string.they_dont_match), tint = p.danger, onClick = onNoMatch)
    Spacer(Modifier.height(22.dp))
    GlassCard(Modifier.fillMaxWidth(), padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GarbleQr(myCode, Modifier.size(84.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(Str.t(R.string.havent_they_scanned_yours_yet), style = MaterialTheme.typography.titleSmall)
                Text(Str.t(R.string.they_can_scan_this_their_words), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

/** Six numbered words in a 2 × 3 grid. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SafetyWords(words: List<String>) {
    val p = P
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
        words.forEachIndexed { i, w ->
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(p.teal.copy(alpha = 0.09f)).border(1.dp, p.teal.copy(alpha = 0.22f), RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${i + 1}", fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = p.faint)
                Spacer(Modifier.width(10.dp))
                Text(w, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = p.text)
            }
        }
    }
}

@Composable
private fun Mismatch(onRetry: () -> Unit, onClose: () -> Unit) {
    val p = P
    Spacer(Modifier.height(36.dp))
    Box(Modifier.size(84.dp).clip(CircleShape).background(p.danger.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.GppBad, null, tint = p.danger, modifier = Modifier.size(44.dp)) }
    Spacer(Modifier.height(18.dp))
    Text(Str.t(R.string.not_paired), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
    Spacer(Modifier.height(10.dp))
    Text(Str.t(R.string.different_words_mean_one_of_the), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    Spacer(Modifier.height(28.dp))
    PrimaryButton(Str.t(R.string.scan_again), icon = Icons.Rounded.QrCodeScanner, onClick = onRetry)
    Spacer(Modifier.height(10.dp))
    SecondaryButton(Str.t(R.string.cancel), onClick = onClose)
}

/** Name, emoji and colour for a contact. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Look(initialName: String, initialEmoji: String, initialColour: Int, button: String, emptyName: String = Str.t(R.string.new_contact), verified: Boolean = true, onSave: (String, String, Int) -> Unit) {
    val p = P
    var name by remember { mutableStateOf(initialName) }
    var emoji by remember { mutableStateOf(initialEmoji) }
    var colour by remember { mutableIntStateOf(initialColour) }
    Spacer(Modifier.height(6.dp))
    Avatar(emoji, colour, 96.dp, ring = true)
    Spacer(Modifier.height(10.dp))
    Text(name.ifBlank { emptyName }, style = MaterialTheme.typography.headlineSmall)
    Spacer(Modifier.height(4.dp))
    if (verified) Pill(Str.t(R.string.verified_in_person), Icons.Rounded.Verified, colour = p.success)
    Spacer(Modifier.height(20.dp))
    OutlinedTextField(
        name, { if (it.length <= 40) name = it }, label = { Text(Str.t(R.string.name), fontFamily = Manrope) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = p.text), shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = p.teal, unfocusedBorderColor = p.border, focusedLabelColor = p.teal, unfocusedLabelColor = p.muted, cursorColor = p.teal),
    )
    Spacer(Modifier.height(18.dp))
    Text(Str.t(R.string.colour_caps), style = MaterialTheme.typography.labelSmall, color = p.faint, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        AvatarColours.indices.forEach { i ->
            Box(Modifier.size(34.dp).clip(CircleShape).border(if (i == colour) 3.dp else 0.dp, p.text, CircleShape).clickable { colour = i }.padding(if (i == colour) 5.dp else 0.dp)) {
                Avatar("", i, 34.dp)
            }
        }
    }
    Spacer(Modifier.height(18.dp))
    Text(Str.t(R.string.emoji_caps), style = MaterialTheme.typography.labelSmall, color = p.faint, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(10.dp))
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), maxItemsInEachRow = 8) {
        Contact.EMOJIS.forEach { e ->
            Box(
                Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(12.dp)).background(if (e == emoji) p.teal.copy(alpha = 0.18f) else androidx.compose.ui.graphics.Color.Transparent)
                    .border(1.dp, if (e == emoji) p.teal else p.border, RoundedCornerShape(12.dp)).clickable { emoji = e },
                contentAlignment = Alignment.Center,
            ) { Text(e, fontSize = 20.sp) }
        }
    }
    Spacer(Modifier.height(24.dp))
    PrimaryButton(button, enabled = name.isNotBlank()) { onSave(name.trim(), emoji, colour) }
}

@Composable
fun NameDialog(current: String, title: String = Str.t(R.string.your_name), hint: String = Str.t(R.string.shown_to_people_when_they_scan), onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val p = P
    var v by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = p.surfaceStrong,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Text(hint, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(v, { if (it.length <= 40) v = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = p.text), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = p.teal, unfocusedBorderColor = p.border, cursorColor = p.teal))
            }
        },
        confirmButton = { TextButton(onClick = { onSave(v.trim()) }) { Text(Str.t(R.string.save), color = p.teal, style = MaterialTheme.typography.labelLarge) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(Str.t(R.string.cancel), color = p.muted, style = MaterialTheme.typography.labelLarge) } },
    )
}
