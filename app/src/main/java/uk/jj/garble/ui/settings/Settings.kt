// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.settings

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.garble.BuildConfig
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.TextFields
import uk.jj.garble.crypto.Style
import uk.jj.garble.data.Backup
import uk.jj.garble.data.Chats
import uk.jj.garble.data.ContactBook
import uk.jj.garble.data.GroupBook
import uk.jj.garble.security.Duress
import uk.jj.garble.security.MyName
import uk.jj.garble.security.Garble
import uk.jj.garble.security.PasswordStrength
import uk.jj.garble.security.Prefs
import uk.jj.garble.security.QuickUnlock
import uk.jj.garble.security.Vault
import uk.jj.garble.security.WrongTryGuard
import uk.jj.garble.ui.components.GarbleSwitch
import uk.jj.garble.ui.components.GlassCard
import uk.jj.garble.ui.components.Hairline
import uk.jj.garble.ui.components.PasswordField
import uk.jj.garble.ui.components.Pill
import uk.jj.garble.ui.components.ScreenTitle
import uk.jj.garble.ui.components.SectionLabel
import uk.jj.garble.ui.components.SettingRow
import uk.jj.garble.ui.components.StrengthMeter
import uk.jj.garble.ui.theme.P

const val SITE = "https://torusapps.com/garble/"
const val HOME = "https://torusapps.com/"
const val SOURCE = "https://github.com/CustomGPTer/garble"

private fun autoLockLabel(ms: Long) = when (ms) { 0L -> "Instantly when you leave Garble"; 60_000L -> "After 1 minute"; 5 * 60_000L -> "After 5 minutes"; else -> "After 15 minutes" }

@Composable
fun SettingsScreen(onLockNow: () -> Unit, onErased: (String) -> Unit, onThemeChanged: () -> Unit) {
    val p = P
    val context = LocalContext.current
    val activity = context as? Activity
    val prefs = Garble.prefs
    var refresh by remember { mutableIntStateOf(0) }
    // In the decoy, quick unlock always shows as off: it belongs to the real Garble, and turning it on here would replace it.
    var quickOn by remember(refresh) { mutableStateOf(!Garble.decoyActive && QuickUnlock.enrolled(context)) }
    val quickAvailable = remember { QuickUnlock.available(context) }
    var autoLock by remember { mutableLongStateOf(prefs.autoLockMs) }
    var screenshots by remember { mutableStateOf(prefs.allowScreenshots) }
    var opening by remember { mutableStateOf(prefs.openingAnimation) }
    var eraseTen by remember { mutableStateOf(runCatching { Garble.vault.guard().eraseEnabled }.getOrDefault(false)) }
    var theme by remember { mutableStateOf(prefs.theme) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var style by remember { mutableStateOf(prefs.style) }
    var decoyOn by remember(refresh) { mutableStateOf(Garble.decoy.isSetUp) }
    var wipeOn by remember(refresh) { mutableStateOf(Duress.wipeSet(context)) }
    var backupBytes by remember { mutableStateOf<ByteArray?>(null) }
    var restoreBytes by remember { mutableStateOf<ByteArray?>(null) }
    val scope = rememberCoroutineScope()
    var transfer by remember { mutableStateOf<String?>(null) }
    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        uk.jj.garble.security.PickerHold.end()
        val bytes = backupBytes
        if (uri != null && bytes != null) {
            transfer = "Saving backup…"
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { output ->
                            bytes.inputStream().use { it.copyTo(output, 65536) }
                        }
                    }.isSuccess
                }
                transfer = null
                if (saved) {
                    backupBytes = null
                    notice = "Backup saved. Keep the file and its password safe. Together they open everything."
                } else notice = "Couldn't save the backup. Check storage and tap Retry saving backup."
            }
        } else if (uri != null) notice = "Save interrupted. Create the backup again."
    }
    fun launchSave() {
        uk.jj.garble.security.PickerHold.start()
        runCatching {
            saveBackup.launch("Garble backup " + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.UK).format(java.util.Date()) + Backup.EXTENSION)
        }.onFailure { uk.jj.garble.security.PickerHold.end(); notice = "Couldn't open the picker. Tap Retry saving backup." }
    }
    androidx.compose.runtime.LaunchedEffect(backupBytes) { if (backupBytes != null) launchSave() }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uk.jj.garble.security.PickerHold.end()
        if (uri != null) {
            transfer = "Reading backup…"
            scope.launch {
                val read = withContext(Dispatchers.IO) {
                    runCatching {
                        checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                            val bytes = java.io.ByteArrayOutputStream()
                            val buffer = ByteArray(65536)
                            val limit = minOf(Runtime.getRuntime().maxMemory(), Int.MAX_VALUE.toLong())
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                require(bytes.size().toLong() + n <= limit) { "This backup is too large for the available memory." }
                                bytes.write(buffer, 0, n)
                            }
                            bytes.toByteArray()
                        }
                    }
                }
                transfer = null
                read.onSuccess { restoreBytes = it; dialog = "restore" }
                    .onFailure { notice = (it as? IllegalArgumentException)?.message ?: "Couldn't read the backup. Check access and try again." }
            }
        }
    }

    fun open(url: String) { try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: ActivityNotFoundException) { notice = "No browser is available." } }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
            ScreenTitle("Settings")
            Spacer(Modifier.height(8.dp))
            // Privacy summary card
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(17.dp)).background(p.accent), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Shield, null, tint = p.onAccent, modifier = Modifier.size(26.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Your vault is locked tight", style = MaterialTheme.typography.titleMedium)
                        Text("Argon2id master password, security-chip key, AES-256 storage.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("No internet permission", Icons.Rounded.CloudOff)
                    Pill("No account", colour = p.violet)
                }
            }

            SectionLabel("Security")
            GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
                SettingRow(Icons.Rounded.Key, "Change master password", onClick = { dialog = "password" })
                Hairline()
                SettingRow(
                    Icons.Rounded.Fingerprint, "Quick unlock",
                    if (!quickAvailable) (if (Build.VERSION.SDK_INT < 30) "Needs Android 11 or later" else "Set up a fingerprint, face or screen lock on this phone first") else "Fingerprint, face or your phone's PIN",
                    enabled = quickAvailable,
                    trailing = {
                        GarbleSwitch(quickOn, enabled = quickAvailable, onChange = { on ->
                            if (Garble.decoyActive) { if (on) notice = "Quick unlock couldn't be turned on. Try again later." }
                            else if (on && activity != null && Build.VERSION.SDK_INT >= 30) QuickUnlock.enroll(activity, Garble.vault) { e -> refresh++; if (e != null && e != "Cancelled") notice = e }
                            else { QuickUnlock.forget(context); refresh++ }
                        })
                    },
                )
                Hairline()
                SettingRow(Icons.Rounded.Timer, "Auto-lock", autoLockLabel(autoLock), onClick = { dialog = "autolock" })
                Hairline()
                SettingRow(Icons.Rounded.ScreenLockPortrait, "Block screenshots", "Also hides Garble in the recent apps screen", trailing = {
                    GarbleSwitch(!screenshots, onChange = { block -> screenshots = !block; prefs.allowScreenshots = !block; activity?.let { uk.jj.garble.MainActivity.applyWindowSecurity(it) } })
                })
                Hairline()
                SettingRow(Icons.Rounded.WarningAmber, "Erase after 10 wrong passwords", "Wipes everything on the tenth wrong try", tint = p.warn, trailing = {
                    GarbleSwitch(eraseTen, onChange = { on -> if (on) dialog = "eraseTen" else { runCatching { Garble.vault.guard().setErase(false) }; eraseTen = false } })
                })
                Hairline()
                SettingRow(Icons.Rounded.Lock, "Lock now", onClick = onLockNow)
            }

            if (!Garble.decoyActive) {
                SectionLabel("Duress")
                GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
                    SettingRow(Icons.Rounded.TheaterComedy, "Decoy PIN", if (decoyOn) "On. Typing it opens an empty Garble" else "Opens an empty-looking Garble if you're forced to unlock",
                        onClick = { dialog = if (decoyOn) "decoyOff" else "decoy" }, trailing = { GarbleSwitch(decoyOn, onChange = { dialog = if (decoyOn) "decoyOff" else "decoy" }) })
                    Hairline()
                    SettingRow(Icons.Rounded.LocalFireDepartment, "Wipe PIN", if (wipeOn) "On. Typing it erases everything" else "Erases everything when typed at the lock screen", tint = p.danger,
                        onClick = { dialog = if (wipeOn) "wipeOff" else "wipe" }, trailing = { GarbleSwitch(wipeOn, onChange = { dialog = if (wipeOn) "wipeOff" else "wipe" }) })
                }
            }

            SectionLabel("Backup")
            transfer?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (backupBytes != null && transfer == null) {
                TextButton(onClick = { launchSave() }) { Text("Retry saving backup") }
                TextButton(onClick = { backupBytes = null }) { Text("Discard unsaved backup") }
            }
            GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
                SettingRow(Icons.Rounded.Backup, "Create encrypted backup", "Contacts, keys, groups and chats, locked with its own password", enabled = transfer == null && backupBytes == null, onClick = { dialog = "backup" })
                Hairline()
                SettingRow(Icons.Rounded.Restore, "Restore a backup", "Adds a backup's contacts and chats to this phone", enabled = transfer == null, onClick = {
                    uk.jj.garble.security.PickerHold.start()
                    runCatching { openBackup.launch(arrayOf("*/*")) }.onFailure {
                        uk.jj.garble.security.PickerHold.end()
                        notice = "Couldn't open the file picker. Try again."
                    }
                })
            }

            SectionLabel("Appearance")
            GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
                SettingRow(Icons.Rounded.Palette, "Theme", trailing = null)
                Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Prefs.Theme.entries.forEach { t ->
                        val sel = t == theme
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                                .background(if (sel) p.teal.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
                                .border(1.dp, if (sel) p.teal else p.border, RoundedCornerShape(14.dp))
                                .clickable { theme = t; prefs.theme = t; onThemeChanged() }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(when (t) { Prefs.Theme.DARK -> "Dark"; Prefs.Theme.AMOLED -> "AMOLED"; Prefs.Theme.LIGHT -> "Light" },
                                style = MaterialTheme.typography.labelLarge, color = if (sel) p.teal else p.muted)
                        }
                    }
                }
                Hairline()
                SettingRow(Icons.Rounded.Animation, "Opening animation", "Plays when Garble starts", trailing = {
                    GarbleSwitch(opening, onChange = { opening = it; prefs.openingAnimation = it })
                })
                Hairline()
                SettingRow(Icons.Rounded.TextFields, "Garble looks like", "You can change it for any message", trailing = null)
                Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Style.CODE to "Code", Style.WORDS to "Words").forEach { (st, label) ->
                        val sel = st == style
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (sel) p.teal.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
                            .border(1.dp, if (sel) p.teal else p.border, RoundedCornerShape(14.dp)).clickable { style = st; prefs.style = st }.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            Text(label, style = MaterialTheme.typography.labelLarge, color = if (sel) p.teal else p.muted)
                        }
                    }
                }
            }

            SectionLabel("About")
            GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 12.dp)) {
                    Text("Garble ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                    Text("Garble by Jonathan Jackson – torusapps.com", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
                    Text("Developed by Jonathan Jackson © 2026", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
                    Text("Privacy by design. Garble has no internet permission, so nothing can leave your phone. Updates come from the Torus Apps app or torusapps.com.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
                Hairline()
                SettingRow(Icons.Rounded.Language, "Website", "torusapps.com/garble", onClick = { open(SITE) })
                SettingRow(Icons.Rounded.Apps, "More apps", "torusapps.com", onClick = { open(HOME) })
                SettingRow(Icons.Rounded.Policy, "Privacy policy", onClick = { open(SITE + "privacy/") })
                SettingRow(Icons.Rounded.Code, "Open source (GPL-3.0)", "View source and licence", onClick = { open(SOURCE) })
                SettingRow(Icons.Rounded.Email, "Email", "hello@torusapps.com", onClick = {
                    try { context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:hello@torusapps.com"))) } catch (_: ActivityNotFoundException) { notice = "No email app is available." }
                })
            }

            SectionLabel("Danger zone")
            GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
                SettingRow(Icons.Rounded.DeleteForever, "Erase everything", "Contacts, keys, messages and settings", tint = p.danger, onClick = { dialog = "erase" })
            }
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { Pill("Privacy by design", Icons.Rounded.Shield) }
            Spacer(Modifier.height(28.dp))
        }
    }

    when (dialog) {
        "password" -> ChangePasswordDialog(onDismiss = { dialog = null }, onDone = { dialog = null; notice = "Master password changed." }, onErased = onErased)
        "autolock" -> AutoLockDialog(autoLock, onDismiss = { dialog = null }) { autoLock = it; prefs.autoLockMs = it; dialog = null }
        "eraseTen" -> ConfirmDialog(
            title = "Erase after 10 wrong passwords?",
            body = "If anyone types the wrong master password 10 times in a row, Garble wipes all contacts, keys and messages. This can't be undone.",
            confirm = "Turn on", danger = true, onDismiss = { dialog = null },
        ) { runCatching { Garble.vault.guard().setErase(true) }; eraseTen = true; dialog = null }
        "erase" -> EraseDialog(onDismiss = { dialog = null }, onErased = onErased)
        "decoy" -> PinDialog("Set a decoy PIN", "Type this instead of your master password and Garble opens empty, as if nothing's in it. At least 4 characters, different from your master password. Quick unlock always opens your real Garble, so turn it off if you might be forced to unlock.", onDismiss = { dialog = null }) { pin ->
            check(!Garble.decoy.isSetUp) { "Decoy already set up." }
            Garble.resetDecoy()
            Garble.decoy.create(pin.copyOf())
            Garble.decoy.lock()
            refresh++
            null
        }
        "decoyOff" -> ConfirmDialog("Turn off the decoy PIN?", "The empty decoy Garble and anything in it are deleted.", "Turn off", onDismiss = { dialog = null }) {
            dialog = null
            scope.launch {
                val removed = withContext(Dispatchers.IO) { runCatching { Garble.resetDecoy() } }
                removed.onFailure { notice = it.message ?: "Could not remove decoy. Try again." }
                refresh++
            }
        }
        "wipe" -> PinDialog("Set a wipe PIN", "Typing this at the lock screen erases Garble completely: contacts, keys and messages. At least 4 characters, different from your master password and decoy PIN.", onDismiss = { dialog = null }) { pin ->
            Duress.setWipe(context, pin.copyOf())
            refresh++
            null
        }
        "wipeOff" -> ConfirmDialog("Turn off the wipe PIN?", "Typing it will no longer erase anything.", "Turn off", onDismiss = { dialog = null }) { Duress.clearWipe(context); refresh++; dialog = null }
        "backup" -> PinDialog("Backup password", "The backup is locked with this password (at least 8 characters). Without it the backup can't be opened, by anyone.", min = 8, button = "Create backup", onDismiss = { dialog = null }) { pw ->
            val contents = Backup.Contents(MyName.get(), ContactBook.contacts.value, GroupBook.groups.value, Chats.allChats())
            backupBytes = Backup.write(contents, pw.copyOf())
            null
        }
        "restore" -> PinDialog("Open backup", "Type the password you chose when you made this backup.", min = 1, confirm = false, button = "Restore", onDismiss = { dialog = null; restoreBytes = null }) { pw ->
            val bytes = restoreBytes ?: return@PinDialog "No backup selected."
            val c = try { Backup.read(bytes, pw.copyOf()) } catch (e: Exception) { return@PinDialog e.message ?: "Couldn't open that backup." }
            var added = 0
            var practiceReset = false
            val recovering = ContactBook.unreadable || GroupBook.unreadable || Chats.unreadable
            if (recovering) { ContactBook.recover(Garble.store); GroupBook.recover(Garble.store); Chats.recover(Garble.store) }
            c.contacts.forEach { k -> if (ContactBook.get(k.id) == null) { ContactBook.add(Backup.skipAhead(k)); added++ } }
            c.groups.forEach { g -> if (GroupBook.get(g.id) == null) { GroupBook.add(g); added++ } }
            Chats.restore(c.chats, replaceUnreadable = recovering)
            c.contacts.filter { it.id.startsWith(uk.jj.garble.data.Peer.PRACTICE) }.forEach { contact ->
                if (uk.jj.garble.data.Messenger.ensurePractice(Garble.store, contact.id)) practiceReset = true
            }
            if (MyName.get().isBlank() && c.myName.isNotBlank()) runCatching { MyName.set(c.myName) }
            restoreBytes = null
            notice = "Restored $added contacts and groups, and their chats." +
                if (practiceReset) " Practice chat has a fresh local partner. Your saved conversation is still available." else ""
            null
        }
    }
    notice?.let { n -> ConfirmDialog(title = "Garble", body = n, confirm = "OK", onDismiss = { notice = null }, cancel = null) { notice = null } }
}

/** One or two secret boxes with a check; [onSubmit] runs off the main thread and returns an error or null when done. */
@Composable
fun PinDialog(title: String, body: String, min: Int = 4, confirm: Boolean = true, button: String = "Save", onDismiss: () -> Unit, onSubmit: (CharArray) -> String?) {
    val p = P
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val ok = a.length >= min && (!confirm || a == b) && !busy
    fun submit() {
        if (!ok || busy) return
        busy = true; val chars = a.toCharArray()
        scope.launch {
            val r = withContext(Dispatchers.Default) { runCatching { onSubmit(chars) }.getOrElse { it.message ?: "Something went wrong." } }
            busy = false; chars.fill('\u0000')
            if (r == null) onDismiss() else error = r
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() }, containerColor = p.surfaceStrong,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Text(body, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
                PasswordField(a, { a = it; error = null }, if (min >= 8) "Password" else "PIN or password", imeAction = if (confirm) ImeAction.Next else ImeAction.Done, onAction = if (confirm) null else ({ submit() }), enabled = !busy)
                if (confirm) { Spacer(Modifier.height(10.dp)); PasswordField(b, { b = it; error = null }, "Type it again", onAction = { submit() }, enabled = !busy, isError = b.isNotEmpty() && b != a) }
                if (error != null) Text(error!!, color = p.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = ok, onClick = { submit() }) { Text(if (busy) "Working…" else button, color = if (ok) p.teal else p.faint, style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel", color = p.muted, style = MaterialTheme.typography.labelLarge) } },
    )
}

@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, danger: Boolean = false, cancel: String? = "Cancel", onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val p = P
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = p.surfaceStrong,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = if (danger) p.danger else p.teal, style = MaterialTheme.typography.labelLarge) } },
        dismissButton = cancel?.let { { TextButton(onClick = onDismiss) { Text(it, color = p.muted, style = MaterialTheme.typography.labelLarge) } } },
    )
}

@Composable
private fun AutoLockDialog(current: Long, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val p = P
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = p.surfaceStrong,
        title = { Text("Auto-lock", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                listOf(0L, 60_000L, 5 * 60_000L, 15 * 60_000L).forEach { v ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(v) }.padding(vertical = 12.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (v == current) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked, null, tint = if (v == current) p.teal else p.faint)
                        Spacer(Modifier.width(12.dp))
                        Text(autoLockLabel(v) + if (v == 0L) " (recommended)" else "", style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Text("Garble also locks whenever the screen turns off.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = p.teal) } },
    )
}

@Composable
private fun ChangePasswordDialog(onDismiss: () -> Unit, onDone: () -> Unit, onErased: (String) -> Unit) {
    val p = P
    val context = LocalContext.current
    var old by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val strength = remember(new) { PasswordStrength.check(new) }
    val ok = old.isNotEmpty() && new.length >= Vault.MIN_PASSWORD && strength.score >= 1 && new == confirm && !busy
    fun submit() {
        if (!ok || busy) return
        busy = true; error = null
        val o = old.toCharArray(); val n = new.toCharArray()
        scope.launch {
            val r = withContext(Dispatchers.Default) { runCatching { Garble.vault.changePassword(o, n) { Garble.eraseEverything(context) } } }
            busy = false
            r.onSuccess { onDone() }.onFailure { e -> if (e is WrongTryGuard.Erased) onErased(e.message ?: "Garble was erased.") else error = e.message ?: "Couldn't change the password." }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() }, containerColor = p.surfaceStrong,
        title = { Text("Change master password", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                PasswordField(old, { old = it; error = null }, "Current password", imeAction = ImeAction.Next, enabled = !busy)
                Spacer(Modifier.height(10.dp))
                PasswordField(new, { new = it; error = null }, "New password", imeAction = ImeAction.Next, enabled = !busy)
                Spacer(Modifier.height(8.dp))
                StrengthMeter(if (new.isEmpty()) -1 else strength.score, if (new.isEmpty()) "At least ${Vault.MIN_PASSWORD} characters" else strength.label, if (new.length >= Vault.MIN_PASSWORD) strength.crackTime else "")
                Spacer(Modifier.height(10.dp))
                PasswordField(confirm, { confirm = it; error = null }, "Type the new one again", onAction = { submit() }, enabled = !busy, isError = confirm.isNotEmpty() && confirm != new)
                if (error != null) Text(error!!, color = p.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = ok, onClick = { submit() }) { Text(if (busy) "Changing…" else "Change", color = if (ok) p.teal else p.faint, style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel", color = p.muted, style = MaterialTheme.typography.labelLarge) } },
    )
}

@Composable
private fun EraseDialog(onDismiss: () -> Unit, onErased: (String) -> Unit) {
    val p = P
    val context = LocalContext.current
    var pw by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun submit() {
        if (!(pw.isNotEmpty() && !busy)) return
        busy = true; val chars = pw.toCharArray()
        scope.launch {
            val r = withContext(Dispatchers.Default) { runCatching { Garble.vault.verify(chars) { Garble.eraseEverything(context) } } }
            busy = false
            r.onSuccess { Garble.eraseEverything(context); onErased("Garble was erased. Create a new master password to start again.") }
                .onFailure { e -> if (e is WrongTryGuard.Erased) onErased(e.message ?: "Garble was erased.") else error = e.message ?: "Incorrect password." }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() }, containerColor = p.surfaceStrong,
        icon = { Icon(Icons.Rounded.DeleteForever, null, tint = p.danger, modifier = Modifier.size(32.dp)) },
        title = { Text("Erase everything?", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center) },
        text = {
            Column {
                Text("All contacts, keys, messages and settings are wiped from this phone. Anything sent to you before can't be read again. This can't be undone.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(14.dp))
                PasswordField(pw, { pw = it; error = null }, "Master password to confirm", onAction = { submit() }, enabled = !busy)
                if (error != null) Text(error!!, color = p.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = pw.isNotEmpty() && !busy, onClick = { submit() }) { Text(if (busy) "Erasing…" else "Erase", color = p.danger, style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel", color = p.muted, style = MaterialTheme.typography.labelLarge) } },
    )
}
