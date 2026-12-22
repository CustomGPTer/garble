// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.chat

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.garble.data.Chats
import uk.jj.garble.data.Decrypted
import uk.jj.garble.data.Messenger
import uk.jj.garble.security.Garble
import uk.jj.garble.security.PickerHold
import java.io.File

/** Use an absolute deadline. An idle list still invalidates if its final timer has elapsed. */
@Composable
internal fun expiryClock(until: Long): Long {
    val owner = LocalLifecycleOwner.current
    var now by remember(until) { mutableLongStateOf(System.currentTimeMillis()) }
    DisposableEffect(owner, until) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) now = System.currentTimeMillis()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(until) {
        while (isActive && until > 0) {
            val left = until - System.currentTimeMillis()
            if (left <= 0) { now = System.currentTimeMillis(); break }
            delay(minOf(1000L, left))
            now = System.currentTimeMillis()
        }
    }
    return now
}

internal fun outputFile(c: Context, name: String): File {
    val dir = java.nio.file.Files.createTempDirectory(workDir(c, "out").toPath(), "send-").toFile()
    return File(dir, safeName(name.substringBeforeLast('.')) + uk.jj.garble.crypto.FileCodec.EXTENSION)
}

internal suspend fun readAttachment(c: Context, uri: Uri): Decrypted = withContext(Dispatchers.IO) {
    try {
        checkNotNull(c.contentResolver.openInputStream(uri)).buffered().use { Messenger.receiveFile(it, workDir(c, "in")) }
    } catch (_: Exception) { Decrypted.StorageError }
}

/** Keep the result on screen after cancellation or an unsuccessful write. */
@Composable
internal fun rememberFileSaver(note: (String) -> Unit): (Decrypted.FileRead) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Decrypted.FileRead?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        PickerHold.end()
        val result = pending
        if (result == null || uri == null) {
            pending = null
            if (uri != null) note("Save interrupted. Open the attachment and try again.")
        } else scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    check(!result.message.expired() && Garble.vault.isOpen)
                    result.file.inputStream().use { input ->
                        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { output ->
                            val chunk = ByteArray(65536)
                            while (true) {
                                val n = input.read(chunk)
                                if (n < 0) break
                                check(isActive && !result.message.expired() && Garble.vault.isOpen)
                                output.write(chunk, 0, n)
                            }
                            output.flush()
                        }
                    }
                    Chats.releaseFile(result.message.id)
                }.isSuccess
            }
            pending = null
            note(when {
                saved -> "File saved."
                result.message.expired() -> "The file expired before saving finished."
                else -> "Save failed. Check storage and tap Save to retry."
            })
        }
    }
    return { result ->
        when {
            pending != null -> note("A save is already in progress.")
            result.message.expired() -> note("This file has expired.")
            else -> {
                pending = result
                PickerHold.start()
                runCatching { saver.launch(result.file.name) }.onFailure {
                    pending = null
                    PickerHold.end()
                    note("Could not open the file picker. Tap Save to retry.")
                }
            }
        }
    }
}
