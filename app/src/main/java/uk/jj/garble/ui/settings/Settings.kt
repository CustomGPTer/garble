// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.settings

import uk.jj.garble.R
import uk.jj.garble.Str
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
import androidx.compose.material.icons.rounded.Translate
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
import uk.jj.garble.ui.crackTime
import uk.jj.garble.ui.problem
import uk.jj.garble.ui.shown
import uk.jj.garble.ui.theme.P

const val SITE = "https://torusapps.com/garble/"
const val HOME = "https://torusapps.com/"
const val SOURCE = "https://github.com/CustomGPTer/garble"

private fun autoLockLabel(ms: Long) = when (ms) { 0L -> Str.t(R.string.instantly_when_you_leave_garble); 60_000L -> Str.t(R.string.after_1_minute); 5 * 60_000L -> Str.t(R.string.after_5_minutes); else -> Str.t(R.string.after_15_minutes) }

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
            transfer = Str.t(R.string.saving_backup)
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
                    notice = Str.t(R.string.backup_saved_keep_the_file_and)
                } else notice = Str.t(R.string.couldnt_save_the_backup_check_storage)
            }
        } else if (uri != null) notice = Str.t(R.string.save_interrupted_create_the_backup_again)
    }
    fun launchSave() {
        uk.jj.garble.security.PickerHold.start()
        runCatching {
            saveBackup.launch("Garble backup " + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.UK).format(java.util.Date()) + Backup.EXTENSION)
        }.onFailure { uk.jj.garble.security.PickerHold.end(); notice = Str.t(R.string.couldnt_open_the_picker_tap_retry) }
    }
    androidx.compose.runtime.LaunchedEffect(backupBytes) { if (backupBytes != null) launchSave() }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uk.jj.garble.security.PickerHold.end()
        if (uri != null) {
            transfer = Str.t(R.string.reading_backup)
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
                                require(bytes.size().toLong() + n <= limit) { Str.t(R.string.this_backup_is_too_large_for) }
                                bytes.write(buffer, 0, n)
                            }
                            bytes.toByteArray()
                        }
                    }
                }
                transfer = null
                read.onSuccess { restoreBytes = it; dialog = "restore" }
                    .onFailure { notice = if (it is IllegalArgumentException) problem(it, R.string.couldnt_read_the_backup) else Str.t(R.string.couldnt_read_the_backup) }
            }
        }
    }

    fun open(url: String) { try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: ActivityNotFoundException) { notice = Str.t(R.string.no_browser_is_available) } }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
            ScreenTitle(Str.t(R.string.settings))
            Spacer(Modifier.height(8.dp))
            // Privacy summary card
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(17.dp)).background(p.accent), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Shield, null, tint = p.onAccent, modifier = Modifier.size(26.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(Str.t(R.string.your_vault_is_locked_tight), style = MaterialTheme.typography.titleMedium)
                        Text(Str.t(R.string.argon2id_master_password_security_chip_key), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(Str.t(R.string.no_internet_permission), Icons.Rounded.CloudOff)
                    Pill(Str.t(R.string.no_account), colour = p.violet)
                }
            }

            SectionLabel(Str.t(R.string.security))
            GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
                SettingRow(Icons.Rounded.Key, Str.t(R.string.change_master_password), onClick = { dialog = "password" })
                Hairline()
                SettingRow(
                    Icons.Rounded.Fingerprint, Str.t(R.string.quick_unlock),
                    if (!quickAvailable) (if (Build.VERSION.SDK_INT < 30) Str.t(R.string.needs_android_11_or_later) else Str.t(R.string.set_up_a_fingerprint_face_or)) else Str.t(R.string.fingerprint_face_or_phone_pin),
                    enabled = quickAvailable,
                    trailing = {
                        GarbleSwitch(quickOn, enabled = quickAvailable, onChange = { on ->
                            if (Garble.decoyActive) { if (on) notice = Str.t(R.string.quick_unlock_couldnt_be_turned_on) }
                            else if (on && activity != null && Build.VERSION.SDK_INT >= 30) QuickUnlock.enroll(activity, Garble.vault) { e -> refresh++; if (e != null && e != QuickUnlock.CANCELLED) notice = e }
                            else { QuickUnlock.forget(context); refresh++ }
                        })
                    },
                )
                Hairline()
                SettingRow(Icons.Rounded.Timer, Str.t(R.string.auto_lock), autoLockLabel(autoLock), onClick = { dialog = "autolock" })
                Hairline()
                SettingRow(Icons.Rounded.ScreenLockPortrait, Str.t(R.string.block_screenshots), Str.t(R.string.also_hides_garble_in_the_recent), trailing = {
                    GarbleSwitch(!screenshots, onChange = { block -> screenshots = !block; prefs.allowScreenshots = !block; activity?.let { uk.jj.garble.MainActivity.applyWindowSecurity(it) } })
                })
                Hairline()
                SettingRow(Icons.Rounded.WarningAmber, Str.t(R.string.erase_after_10_wrong_passwords), Str.t(R.string.wipes_everything_on_the_tenth_wrong), tint = p.warn, trailing = {
                    GarbleSwitch(eraseTen, onChange = { on -> if (on) dialog = "eraseTen" else { runCatching { Garble.vault.guard().setErase(false) }; eraseTen = false } })
                })
                Hairline()
                SettingRow(Icons.Rounded.Lock, Str.t(R.string.lock_now), onClick = onLockNow)
            }

            if (!Garble.decoyActive) {
                SectionLabel(Str.t(R.string.duress))
                GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
                    SettingRow(Icons.Rounded.TheaterComedy, Str.t(R.string.decoy_pin), if (decoyOn) Str.t(R.string.on_typing_it_opens_an_empty) else Str.t(R.string.opens_an_empty_looking_garble_if),
                        onClick = { dialog = if (decoyOn) "decoyOff" else "decoy" }, trailing = { GarbleSwitch(decoyOn, onChange = { dialog = if (decoyOn) "decoyOff" else "decoy" }) })
                    Hairline()
                    SettingRow(Icons.Rounded.LocalFireDepartment, Str.t(R.string.wipe_pin), if (wipeOn) Str.t(R.string.on_typing_it_erases_everything) else Str.t(R.string.erases_everything_when_typed_at_the), tint = p.danger,
                        onClick = { dialog = if (wipeOn) "wipeOff" else "wipe" }, trailing = { GarbleSwitch(wipeOn, onChange = { dialog = if (wipeOn) "wipeOff" else "wipe" }) })
                }
            }

            SectionLabel(Str.t(R.string.backup))
            transfer?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (backupBytes != null && transfer == null) {
                TextButton(onClick = { launchSave() }) { Text(Str.t(R.string.retry_saving_backup)) }
                TextButton(onClick = { backupBytes = null }) { Text(Str.t(R.string.discard_unsaved_backup)) }
            }
            GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
                SettingRow(Icons.Rounded.Backup, Str.t(R.string.create_encrypted_backup), Str.t(R.string.contacts_keys_groups_and_chats_locked), enabled = transfer == null && backupBytes == null, onClick = { dialog = "backup" })
                Hairline()
                SettingRow(Icons.Rounded.Restore, Str.t(R.string.restore_a_backup), Str.t(R.string.adds_a_backups_contacts_and_chats), enabled = transfer == null, onClick = {
                    uk.jj.garble.security.PickerHold.start()
                    runCatching { openBackup.launch(arrayOf("*/*")) }.onFailure {
                        uk.jj.garble.security.PickerHold.end()
                        notice = Str.t(R.string.couldnt_open_the_file_picker_try)
                    }
                })
            }

            SectionLabel(Str.t(R.string.appearance))
            GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
                SettingRow(Icons.Rounded.Palette, Str.t(R.string.theme), trailing = null)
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
                            Text(when (t) { Prefs.Theme.DARK -> Str.t(R.string.theme_dark); Prefs.Theme.AMOLED -> "AMOLED"; Prefs.Theme.LIGHT -> Str.t(R.string.theme_light) },
                                style = MaterialTheme.typography.labelLarge, color = if (sel) p.teal else p.muted)
                        }
                    }
                }
                Hairline()
                SettingRow(Icons.Rounded.Animation, Str.t(R.string.opening_animation), Str.t(R.string.plays_when_garble_starts), trailing = {
                    GarbleSwitch(opening, onChange = { opening = it; prefs.openingAnimation = it })
                })
                Hairline()
                SettingRow(Icons.Rounded.TextFields, Str.t(R.string.garble_looks_like), Str.t(R.string.you_can_change_it_for_any), trailing = null)
                Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Style.CODE to Str.t(R.string.style_code), Style.WORDS to Str.t(R.string.style_words)).forEach { (st, label) ->
                        val sel = st == style
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (sel) p.teal.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
                            .border(1.dp, if (sel) p.teal else p.border, RoundedCornerShape(14.dp)).clickable { style = st; prefs.style = st }.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            Text(label, style = MaterialTheme.typography.labelLarge, color = if (sel) p.teal else p.muted)
                        }
                    }
                }
                Hairline()
                SettingRow(Icons.Rounded.Translate, Str.t(R.string.language), Str.name(Str.language()), onClick = { dialog = "language" })
            }

            SectionLabel(Str.t(R.string.about))
            GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 12.dp)) {
                    Text("Garble ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                    Text("Garble by Jonathan Jackson – torusapps.com", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
                    Text(Str.t(R.string.developed_by_jonathan_jackson_2026), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
                    Text(Str.t(R.string.privacy_by_design_garble_has_no), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
                Hairline()
                SettingRow(Icons.Rounded.Language, Str.t(R.string.website), "torusapps.com/garble", onClick = { open(SITE) })
                SettingRow(Icons.Rounded.Apps, Str.t(R.string.more_apps), "torusapps.com", onClick = { open(HOME) })
                SettingRow(Icons.Rounded.Policy, Str.t(R.string.privacy_policy), onClick = { open(SITE + "privacy/") })
                SettingRow(Icons.Rounded.Code, Str.t(R.string.open_source_gpl_3_0), Str.t(R.string.view_source_and_licence), onClick = { open(SOURCE) })
                SettingRow(Icons.Rounded.Email, Str.t(R.string.email), "hello@torusapps.com", onClick = {
                    try { context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:hello@torusapps.com"))) } catch (_: ActivityNotFoundException) { notice = Str.t(R.string.no_email_app_is_available) }
                })
            }

            SectionLabel(Str.t(R.string.danger_zone))
            GlassCard(Modifier.fillMaxWidth(), padding = 6.dp) {
                SettingRow(Icons.Rounded.DeleteForever, Str.t(R.string.erase_everything), Str.t(R.string.contacts_keys_messages_and_settings), tint = p.danger, onClick = { dialog = "erase" })
            }
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { Pill(Str.t(R.string.privacy_by_design), Icons.Rounded.Shield) }
            Spacer(Modifier.height(28.dp))
        }
    }

    when (dialog) {
        "password" -> ChangePasswordDialog(onDismiss = { dialog = null }, onDone = { dialog = null; notice = Str.t(R.string.master_password_changed) }, onErased = onErased)
        "autolock" -> AutoLockDialog(autoLock, onDismiss = { dialog = null }) { autoLock = it; prefs.autoLockMs = it; dialog = null }
        "language" -> LanguageDialog(onDismiss = { dialog = null }) { tag -> dialog = null; Str.choose(tag); activity?.recreate() }
        "eraseTen" -> ConfirmDialog(
            title = Str.t(R.string.erase_after_10_wrong_passwords_2),
            body = Str.t(R.string.if_anyone_types_the_wrong_master),
            confirm = Str.t(R.string.turn_on), danger = true, onDismiss = { dialog = null },
        ) { runCatching { Garble.vault.guard().setErase(true) }; eraseTen = true; dialog = null }
        "erase" -> EraseDialog(onDismiss = { dialog = null }, onErased = onErased)
        "decoy" -> PinDialog(Str.t(R.string.set_a_decoy_pin), Str.t(R.string.type_this_instead_of_your_master), onDismiss = { dialog = null }) { pin ->
            check(!Garble.decoy.isSetUp) { Str.t(R.string.decoy_already_set_up) }
            Garble.resetDecoy()
            Garble.decoy.create(pin.copyOf())
            Garble.decoy.lock()
            refresh++
            null
        }
        "decoyOff" -> ConfirmDialog(Str.t(R.string.turn_off_the_decoy_pin), Str.t(R.string.the_empty_decoy_garble_and_anything), Str.t(R.string.turn_off), onDismiss = { dialog = null }) {
            dialog = null
            scope.launch {
                val removed = withContext(Dispatchers.IO) { runCatching { Garble.resetDecoy() } }
                removed.onFailure { notice = problem(it, R.string.could_not_remove_decoy_try_again) }
                refresh++
            }
        }
        "wipe" -> PinDialog(Str.t(R.string.set_a_wipe_pin), Str.t(R.string.typing_this_at_the_lock_screen), onDismiss = { dialog = null }) { pin ->
            Duress.setWipe(context, pin.copyOf())
            refresh++
            null
        }
        "wipeOff" -> ConfirmDialog(Str.t(R.string.turn_off_the_wipe_pin), Str.t(R.string.typing_it_will_no_longer_erase), Str.t(R.string.turn_off), onDismiss = { dialog = null }) { Duress.clearWipe(context); refresh++; dialog = null }
        "backup" -> PinDialog(Str.t(R.string.backup_password), Str.t(R.string.the_backup_is_locked_with_this), min = 8, button = Str.t(R.string.create_backup), onDismiss = { dialog = null }) { pw ->
            val contents = Backup.Contents(MyName.get(), ContactBook.contacts.value, GroupBook.groups.value, Chats.allChats())
            backupBytes = Backup.write(contents, pw.copyOf())
            null
        }
        "restore" -> PinDialog(Str.t(R.string.open_backup), Str.t(R.string.type_the_password_you_chose_when), min = 1, confirm = false, button = Str.t(R.string.restore), onDismiss = { dialog = null; restoreBytes = null }) { pw ->
            val bytes = restoreBytes ?: return@PinDialog Str.t(R.string.no_backup_selected)
            val c = try { Backup.read(bytes, pw.copyOf()) } catch (e: Exception) { return@PinDialog problem(e, R.string.couldnt_open_that_backup) }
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
            notice = Str.f(R.string.restored_contacts_and_groups, added, if (practiceReset) Str.t(R.string.restored_practice_note) else "")
            null
        }
    }
    notice?.let { n -> ConfirmDialog(title = "Garble", body = n, confirm = Str.t(R.string.ok), onDismiss = { notice = null }, cancel = null) { notice = null } }
}

/** One or two secret boxes with a check; [onSubmit] runs off the main thread and returns an error or null when done. */
@Composable
fun PinDialog(title: String, body: String, min: Int = 4, confirm: Boolean = true, button: String = Str.t(R.string.save), onDismiss: () -> Unit, onSubmit: (CharArray) -> String?) {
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
            val r = withContext(Dispatchers.Default) { runCatching { onSubmit(chars) }.getOrElse { problem(it, R.string.something_went_wrong) } }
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
                PasswordField(a, { a = it; error = null }, if (min >= 8) Str.t(R.string.password) else Str.t(R.string.pin_or_password), imeAction = if (confirm) ImeAction.Next else ImeAction.Done, onAction = if (confirm) null else ({ submit() }), enabled = !busy)
                if (confirm) { Spacer(Modifier.height(10.dp)); PasswordField(b, { b = it; error = null }, Str.t(R.string.type_it_again), onAction = { submit() }, enabled = !busy, isError = b.isNotEmpty() && b != a) }
                if (error != null) Text(error!!, color = p.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = ok, onClick = { submit() }) { Text(if (busy) Str.t(R.string.working) else button, color = if (ok) p.teal else p.faint, style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(Str.t(R.string.cancel), color = p.muted, style = MaterialTheme.typography.labelLarge) } },
    )
}

@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, danger: Boolean = false, cancel: String? = Str.t(R.string.cancel), onDismiss: () -> Unit, onConfirm: () -> Unit) {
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
        title = { Text(Str.t(R.string.auto_lock), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                listOf(0L, 60_000L, 5 * 60_000L, 15 * 60_000L).forEach { v ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(v) }.padding(vertical = 12.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (v == current) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked, null, tint = if (v == current) p.teal else p.faint)
                        Spacer(Modifier.width(12.dp))
                        Text(autoLockLabel(v) + if (v == 0L) Str.t(R.string.recommended_suffix) else "", style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Text(Str.t(R.string.garble_also_locks_whenever_the_screen), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(Str.t(R.string.close), color = p.teal) } },
    )
}

@Composable
private fun LanguageDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val p = P
    val current = Str.language()
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = p.surfaceStrong,
        title = { Text(Str.t(R.string.language), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                (listOf("") + Str.LANGUAGES).forEach { tag ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(tag) }.padding(vertical = 12.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (tag == current) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked, null, tint = if (tag == current) p.teal else p.faint)
                        Spacer(Modifier.width(12.dp))
                        Text(Str.name(tag), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(Str.t(R.string.close), color = p.teal) } },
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
            r.onSuccess { onDone() }.onFailure { e -> if (e is WrongTryGuard.Erased) onErased(problem(e, R.string.garble_was_erased)) else error = problem(e, R.string.couldnt_change_the_password) }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() }, containerColor = p.surfaceStrong,
        title = { Text(Str.t(R.string.change_master_password), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                PasswordField(old, { old = it; error = null }, Str.t(R.string.current_password), imeAction = ImeAction.Next, enabled = !busy)
                Spacer(Modifier.height(10.dp))
                PasswordField(new, { new = it; error = null }, Str.t(R.string.new_password), imeAction = ImeAction.Next, enabled = !busy)
                Spacer(Modifier.height(8.dp))
                StrengthMeter(if (new.isEmpty()) -1 else strength.score, if (new.isEmpty()) Str.f(R.string.at_least_characters, Vault.MIN_PASSWORD) else shown(strength.label), if (new.length >= Vault.MIN_PASSWORD) crackTime(strength.crackTime) else "")
                Spacer(Modifier.height(10.dp))
                PasswordField(confirm, { confirm = it; error = null }, Str.t(R.string.type_the_new_one_again), onAction = { submit() }, enabled = !busy, isError = confirm.isNotEmpty() && confirm != new)
                if (error != null) Text(error!!, color = p.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = ok, onClick = { submit() }) { Text(if (busy) Str.t(R.string.changing) else Str.t(R.string.change_button), color = if (ok) p.teal else p.faint, style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(Str.t(R.string.cancel), color = p.muted, style = MaterialTheme.typography.labelLarge) } },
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
            r.onSuccess { Garble.eraseEverything(context); onErased(Str.t(R.string.garble_was_erased_create_a_new)) }
                .onFailure { e -> if (e is WrongTryGuard.Erased) onErased(problem(e, R.string.garble_was_erased)) else error = problem(e, R.string.incorrect_password) }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() }, containerColor = p.surfaceStrong,
        icon = { Icon(Icons.Rounded.DeleteForever, null, tint = p.danger, modifier = Modifier.size(32.dp)) },
        title = { Text(Str.t(R.string.erase_everything_2), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center) },
        text = {
            Column {
                Text(Str.t(R.string.all_contacts_keys_messages_and_settings), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(14.dp))
                PasswordField(pw, { pw = it; error = null }, Str.t(R.string.master_password_to_confirm), onAction = { submit() }, enabled = !busy)
                if (error != null) Text(error!!, color = p.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = pw.isNotEmpty() && !busy, onClick = { submit() }) { Text(if (busy) Str.t(R.string.erasing) else Str.t(R.string.erase), color = p.danger, style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(Str.t(R.string.cancel), color = p.muted, style = MaterialTheme.typography.labelLarge) } },
    )
}
