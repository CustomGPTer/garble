// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.onboarding

import uk.jj.garble.R
import uk.jj.garble.Str
import android.app.Activity
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.garble.security.Garble
import uk.jj.garble.security.PasswordStrength
import uk.jj.garble.security.QuickUnlock
import uk.jj.garble.security.Vault
import uk.jj.garble.ui.components.GlassCard
import uk.jj.garble.ui.components.PasswordField
import uk.jj.garble.ui.components.Pill
import uk.jj.garble.ui.components.PrimaryButton
import uk.jj.garble.ui.components.SecondaryButton
import uk.jj.garble.ui.components.StrengthMeter
import uk.jj.garble.ui.crackTime
import uk.jj.garble.ui.opening.GlyphLock
import uk.jj.garble.ui.problem
import uk.jj.garble.ui.shown
import uk.jj.garble.ui.theme.AuroraBackground
import uk.jj.garble.ui.theme.P

private enum class Step { WELCOME, PASSWORD, QUICK }

/** First run: welcome, create the master password, then optionally turn on quick unlock. */
@Composable
fun Onboarding(onDone: () -> Unit, notice: String? = null) {
    var step by rememberSaveable { mutableStateOf(Step.WELCOME) }
    val context = LocalContext.current
    AuroraBackground {
        AnimatedContent(
            targetState = step,
            transitionSpec = { (slideInHorizontally(tween(320)) { it / 3 } + fadeIn(tween(320))) togetherWith (slideOutHorizontally(tween(260)) { -it / 4 } + fadeOut(tween(200))) },
            label = "onboarding",
        ) { s ->
            when (s) {
                Step.WELCOME -> Welcome(notice) { step = Step.PASSWORD }
                Step.PASSWORD -> CreatePassword { if (QuickUnlock.available(context)) step = Step.QUICK else onDone() }
                Step.QUICK -> QuickUnlockOffer(onDone)
            }
        }
    }
}

@Composable
fun Welcome(notice: String?, onNext: () -> Unit) {
    val p = P
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(28.dp))
        GlyphLock(132.dp)
        Text("Garble", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(6.dp))
        Text(Str.t(R.string.send_private_messages_through_any_app), style = MaterialTheme.typography.bodyLarge, color = p.muted, textAlign = TextAlign.Center)
        if (notice != null) {
            Spacer(Modifier.height(16.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.WarningAmber, null, tint = p.warn); Spacer(Modifier.width(10.dp))
                    Text(notice, style = MaterialTheme.typography.bodyMedium, color = p.text)
                }
            }
        }
        Spacer(Modifier.height(26.dp))
        Feature(Icons.Rounded.Forum, Str.t(R.string.encrypt_anywhere), Str.t(R.string.whatsapp_email_texts_socials_anywhere_you))
        Feature(Icons.Rounded.QrCode2, Str.t(R.string.paired_in_person), Str.t(R.string.scan_each_others_qr_codes_once))
        Feature(Icons.Rounded.CloudOff, Str.t(R.string.nothing_leaves_your_phone), Str.t(R.string.no_internet_permission_no_account_no))
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("XChaCha20-Poly1305", Icons.Rounded.Shield)
            Pill("X25519", Icons.Rounded.Key, colour = p.violet)
        }
        Spacer(Modifier.weight(1f, fill = true))
        Spacer(Modifier.height(28.dp))
        PrimaryButton(Str.t(R.string.get_started), onClick = onNext)
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, body: String) {
    val p = P
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(Brush.linearGradient(listOf(p.teal.copy(alpha = 0.2f), p.cyan.copy(alpha = 0.08f)))).border(1.dp, p.teal.copy(alpha = 0.25f), RoundedCornerShape(15.dp)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = p.teal, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
fun CreatePassword(onCreated: () -> Unit) {
    val p = P
    var pw by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val confirmFocus = remember { FocusRequester() }
    val strength = remember(pw) { PasswordStrength.check(pw) }
    val mismatch = confirm.isNotEmpty() && confirm != pw
    val canCreate = pw.length >= Vault.MIN_PASSWORD && strength.score >= 1 && confirm == pw && !busy

    fun create() {
        if (!canCreate) return
        busy = true; error = null
        val chars = pw.toCharArray()
        scope.launch {
            val result = withContext(Dispatchers.Default) { runCatching { Garble.vault.create(chars) } }
            busy = false
            result.onSuccess { pw = ""; confirm = ""; onCreated() }.onFailure { error = problem(it, R.string.couldnt_create_the_vault) }
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(30.dp))
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(p.accent), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Key, null, tint = p.onAccent, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(Str.t(R.string.create_your_master_password), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(Str.t(R.string.it_locks_garble_and_everything_in), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
        PasswordField(pw, { pw = it; error = null }, Str.t(R.string.master_password), imeAction = ImeAction.Next, onAction = { confirmFocus.requestFocus() }, enabled = !busy)
        Spacer(Modifier.height(12.dp))
        StrengthMeter(if (pw.isEmpty()) -1 else strength.score, if (pw.isEmpty()) Str.f(R.string.at_least_characters, Vault.MIN_PASSWORD) else shown(strength.label), if (pw.length >= Vault.MIN_PASSWORD) crackTime(strength.crackTime) else "")
        Spacer(Modifier.height(16.dp))
        PasswordField(confirm, { confirm = it; error = null }, Str.t(R.string.type_it_again), onAction = { create() }, focusRequester = confirmFocus, isError = mismatch, enabled = !busy)
        if (mismatch) Text(Str.t(R.string.the_passwords_dont_match_yet), style = MaterialTheme.typography.bodySmall, color = p.danger, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
        if (error != null) Text(error!!, style = MaterialTheme.typography.bodySmall, color = p.danger, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
        Spacer(Modifier.height(20.dp))
        GlassCard(Modifier.fillMaxWidth(), padding = 14.dp) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.WarningAmber, null, tint = p.warn, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(10.dp))
                Text(Str.t(R.string.there_is_no_reset_if_you), style = MaterialTheme.typography.bodySmall, color = p.text)
            }
        }
        Spacer(Modifier.weight(1f, fill = true))
        Spacer(Modifier.height(24.dp))
        PrimaryButton(if (busy) Str.t(R.string.securing_your_vault) else Str.t(R.string.create_vault), enabled = canCreate, busy = busy, onClick = { create() })
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
fun QuickUnlockOffer(onDone: () -> Unit) {
    val p = P
    val activity = LocalContext.current as Activity
    var error by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(120.dp).clip(RoundedCornerShape(40.dp)).background(Brush.linearGradient(listOf(p.teal.copy(alpha = 0.22f), p.violet.copy(alpha = 0.14f)))).border(1.dp, p.teal.copy(alpha = 0.3f), RoundedCornerShape(40.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Fingerprint, null, tint = p.teal, modifier = Modifier.size(64.dp))
        }
        Spacer(Modifier.height(28.dp))
        Text(Str.t(R.string.unlock_faster), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(Str.t(R.string.use_your_fingerprint_face_or_your), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        if (error != null) { Spacer(Modifier.height(12.dp)); Text(error!!, style = MaterialTheme.typography.bodySmall, color = p.danger, textAlign = TextAlign.Center) }
        Spacer(Modifier.weight(1.3f))
        PrimaryButton(Str.t(R.string.turn_on_quick_unlock), icon = Icons.Rounded.Fingerprint) {
            if (Build.VERSION.SDK_INT >= 30) QuickUnlock.enroll(activity, Garble.vault) { e -> if (e == null) onDone() else if (e != QuickUnlock.CANCELLED) error = e }
        }
        Spacer(Modifier.height(12.dp))
        SecondaryButton(Str.t(R.string.not_now), onClick = onDone)
        Spacer(Modifier.height(20.dp))
    }
}
