// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.lock

import uk.jj.garble.R
import uk.jj.garble.Str
import android.app.Activity
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.garble.security.Garble
import uk.jj.garble.security.QuickUnlock
import uk.jj.garble.security.Vault
import uk.jj.garble.security.WrongTryGuard
import uk.jj.garble.ui.components.PasswordField
import uk.jj.garble.ui.components.Pill
import uk.jj.garble.ui.components.PrimaryButton
import uk.jj.garble.ui.components.SecondaryButton
import uk.jj.garble.ui.opening.GlyphLock
import uk.jj.garble.ui.problem
import uk.jj.garble.ui.theme.AuroraBackground
import uk.jj.garble.ui.theme.P
import uk.jj.garble.ui.waitProblem

/**
 * Lock screen. The master password always works; quick unlock (fingerprint, face or phone PIN) is
 * offered first when it's turned on. Wrong-password waits count down here.
 */
@Composable
fun LockScreen(onErased: (String) -> Unit, autoPrompt: Boolean = true) {
    val p = P
    val context = LocalContext.current
    val activity = context as? Activity
    val vault = Garble.vault
    var pw by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var wait by remember { mutableLongStateOf(runCatching { vault.guard().remaining() }.getOrDefault(0L)) }
    var keyLost by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val quick = remember { QuickUnlock.enrolled(context) && QuickUnlock.available(context) }

    LaunchedEffect(Unit) { while (true) { wait = runCatching { vault.guard().remaining() }.getOrDefault(0L); delay(1000) } }

    fun quickUnlock() {
        if (busy || !quick || activity == null || Build.VERSION.SDK_INT < 30) return
        QuickUnlock.unlock(activity, vault) { e -> if (e != null) message = e }
    }
    // A device-authentication prompt always targets the real vault. Require an explicit tap
    // when a special PIN is set, including on upgrades with overlapping credentials.
    LaunchedEffect(Unit) {
        if (autoPrompt && quick && wait == 0L && !Garble.duressSet(context)) {
            delay(350)
            if (pw.isEmpty() && !vault.isOpen) quickUnlock()
        }
    }

    fun unlock() {
        if (busy || wait > 0) return
        if (pw.length < Vault.MIN_PASSWORD && !Garble.duressSet(context)) { message = Str.f(R.string.passwords_have_at_least_characters, Vault.MIN_PASSWORD); return }
        QuickUnlock.cancel()
        val chars = pw.toCharArray(); pw = ""
        busy = true; message = Str.t(R.string.checking)
        scope.launch {
            val r = withContext(Dispatchers.Default) {
                runCatching { Garble.unlockAny(context, chars) { Garble.eraseEverything(context) } }
            }
            busy = false
            r.onSuccess { o -> message = null; if (o == Garble.Outcome.WIPED) onErased("") }.onFailure { e ->
                when (e) {
                    is WrongTryGuard.Erased -> onErased(problem(e, R.string.garble_was_erased))
                    is Vault.KeyLost -> { keyLost = true; message = Str.t(R.string.key_can_no_longer_be_read) }
                    else -> message = problem(e, R.string.incorrect_password)
                }
                wait = runCatching { vault.guard().remaining() }.getOrDefault(0L)
            }
        }
    }

    AuroraBackground {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(48.dp))
            GlyphLock(150.dp)
            Text("Garble", style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.height(4.dp))
            Text(Str.t(R.string.locked_state), style = MaterialTheme.typography.titleMedium, color = p.teal)
            Spacer(Modifier.height(30.dp))
            PasswordField(pw, { pw = it; if (!busy) message = null }, Str.t(R.string.master_password), onAction = { unlock() }, enabled = !busy && wait == 0L)
            val status = if (wait > 0) waitProblem(wait) else message
            Text(
                status ?: " ", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                color = if (status != null && status != Str.t(R.string.checking)) p.danger else p.muted,
                modifier = Modifier.padding(top = 10.dp, bottom = 14.dp),
            )
            PrimaryButton(if (busy) Str.t(R.string.unlocking) else Str.t(R.string.unlock), icon = Icons.Rounded.LockOpen, enabled = wait == 0L && pw.isNotEmpty(), busy = busy) { unlock() }
            if (quick) {
                Spacer(Modifier.height(12.dp))
                SecondaryButton(Str.t(R.string.fingerprint_face_or_pin), icon = Icons.Rounded.Fingerprint, enabled = wait == 0L && !busy) { quickUnlock() }
            }
            Spacer(Modifier.weight(1f, fill = true))
            Spacer(Modifier.height(28.dp))
            Pill(Str.t(R.string.privacy_by_design), Icons.Rounded.Shield)
            Spacer(Modifier.height(18.dp))
        }
    }

    if (keyLost) {
        AlertDialog(
            onDismissRequest = { keyLost = false },
            title = { Text(Str.t(R.string.garble_cant_be_opened)) },
            text = { Text(Str.t(R.string.the_key_that_protects_garble_can)) },
            confirmButton = { TextButton(onClick = { Garble.eraseEverything(context); keyLost = false; onErased(Str.t(R.string.garble_was_reset_create_a_new)) }) { Text(Str.t(R.string.start_again), color = p.danger) } },
            dismissButton = { TextButton(onClick = { keyLost = false }) { Text(Str.t(R.string.not_now)) } },
            containerColor = p.surfaceStrong,
        )
    }
}
