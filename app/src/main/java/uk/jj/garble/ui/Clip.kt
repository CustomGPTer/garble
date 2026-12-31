// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui

import uk.jj.garble.R
import uk.jj.garble.Str
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import kotlinx.coroutines.flow.MutableStateFlow

/** Clipboard rules: garble copies normally; decrypted text only on request, marked sensitive, cleared after 30 s. */
object Clip {
    private val handler = Handler(Looper.getMainLooper())
    private fun cm(c: Context) = c.getSystemService(ClipboardManager::class.java)

    fun copyGarble(c: Context, garble: String) { cm(c).setPrimaryClip(ClipData.newPlainText("Garble", garble)) }

    fun copySecret(c: Context, text: String) {
        val token = java.util.UUID.randomUUID().toString()
        val clip = ClipData.newPlainText("Garble message", text)
        clip.description.extras = PersistableBundle().apply {
            putString("uk.jj.garble.clip", token)
            putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
        }
        cm(c).setPrimaryClip(clip)
        val app = c.applicationContext
        handler.postDelayed({
            // Never erase an unrelated or unreadable clipboard item.
            runCatching {
                val clipboard = cm(app)
                val now = clipboard.primaryClip ?: return@runCatching
                if (now.description.extras?.getString("uk.jj.garble.clip") == token &&
                    now.itemCount == 1 && now.getItemAt(0).text?.toString() == text &&
                    clipboard.primaryClipDescription?.extras?.getString("uk.jj.garble.clip") == token) {
                    clipboard.clearPrimaryClip()
                }
            }
        }, 30_000)
    }

    /** Reads the clipboard text. Android only allows this while Garble is on screen and focused. */
    fun read(c: Context): String? = runCatching { cm(c).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(c)?.toString() }.getOrNull()

    fun share(c: Context, garble: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, garble)
        c.startActivity(Intent.createChooser(send, Str.t(R.string.send_garble_with)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Small app-wide signals between the activity and the screens. */
object AppBus {
    /** Garble found on the clipboard when Garble came to the front, waiting to be opened. */
    val clipboardGarble = MutableStateFlow<String?>(null)
    /** A contact whose chat should open (from the in-app menu sheet). */
    val openChat = MutableStateFlow<String?>(null)
    /** Message ids already offered from the clipboard, so the same one isn't offered twice. */
    val offered = HashSet<String>()
    /** When the clipboard was last read, so it's only read again after something new is copied. */
    @Volatile var lastClipStamp = 0L
}
