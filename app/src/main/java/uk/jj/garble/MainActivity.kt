// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import uk.jj.garble.security.Garble
import uk.jj.garble.security.Prefs
import uk.jj.garble.security.QuickUnlock
import uk.jj.garble.ui.lock.LockScreen
import uk.jj.garble.ui.main.MainScreen
import uk.jj.garble.ui.main.Tab
import uk.jj.garble.ui.onboarding.Onboarding
import uk.jj.garble.ui.opening.OpeningScreen
import uk.jj.garble.ui.theme.GarbleTheme

/** Locks the vault when Garble is left (instantly by default) and whenever the screen turns off. */
class GarbleApp : Application() {
    private val handler = Handler(Looper.getMainLooper())
    private val lockTask = Runnable { Garble.lock() }

    override fun onCreate() {
        super.onCreate()
        Str.init(this)
        Garble.init(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) { handler.removeCallbacks(lockTask) }
            override fun onStop(owner: LifecycleOwner) {
                if (QuickUnlock.prompting) return // the phone's own PIN screen is showing on top
                val ms = Garble.prefs.autoLockMs + uk.jj.garble.security.PickerHold.remaining() // Garble's file picker is on top
                if (ms <= 0L) Garble.lock() else handler.postDelayed(lockTask, ms)
            }
        })
        val screenOff = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { uk.jj.garble.security.PickerHold.end(); Garble.lock() } }
        ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
    }
}

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_OPEN_CHAT = "uk.jj.garble.OPEN_CHAT"

        /** Blocks screenshots and screen recording unless the user allowed them, and always hides Garble in Recents. */
        fun applyWindowSecurity(a: Activity) {
            if (Garble.prefs.allowScreenshots) a.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            else a.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            if (Build.VERSION.SDK_INT >= 33) a.setRecentsScreenshotEnabled(false)
        }
    }

    private var theme by mutableStateOf(Prefs.Theme.DARK)
    private var open by mutableStateOf(false)

    override fun attachBaseContext(base: Context) { super.attachBaseContext(base); Str.apply(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        Garble.init(this)
        theme = Garble.prefs.theme
        applyEdge()
        super.onCreate(savedInstanceState)
        applyWindowSecurity(this)
        open = Garble.vault.isOpen
        setContent { GarbleTheme(theme) { Root(firstLaunch = savedInstanceState == null) } }
        handleIntent(intent)
    }

    private fun applyEdge() {
        val dark = theme != Prefs.Theme.LIGHT
        val bars = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
    }

    @Composable
    private fun Root(firstLaunch: Boolean) {
        var showOpening by rememberSaveable { mutableStateOf(firstLaunch && Garble.prefs.openingAnimation) }
        var notice by rememberSaveable { mutableStateOf<String?>(null) }
        var tab by rememberSaveable { mutableStateOf(Tab.CHATS) }
        var setUp by rememberSaveable { mutableStateOf(Garble.vault.isSetUp) }

        DisposableEffect(Unit) {
            val l: (Boolean) -> Unit = { o -> runOnUiThread { open = o; if (!o) setUp = Garble.vault.isSetUp else if (hasWindowFocus()) checkClipboard() } }
            Garble.addListener(l)
            onDispose { Garble.removeListener(l) }
        }
        // Erasing the decoy leaves the real Garble untouched, so go back to the lock screen rather than set-up
        // (setting up again would replace the real Garble's key).
        val erased: (String) -> Unit = { msg -> setUp = Garble.real.isSetUp; notice = if (setUp) null else msg.ifBlank { null }; open = false; tab = Tab.CHATS; theme = Garble.prefs.theme; applyEdge() }

        val screen = when {
            showOpening -> "opening"
            !setUp -> "onboarding"
            !open -> "lock"
            else -> "main"
        }
        AnimatedContent(screen, transitionSpec = { fadeIn(tween(380)) togetherWith fadeOut(tween(260)) }, label = "root") { s ->
            when (s) {
                "opening" -> OpeningScreen { showOpening = false }
                "onboarding" -> Onboarding(onDone = { notice = null; setUp = true; open = Garble.vault.isOpen }, notice = notice)
                "lock" -> LockScreen(onErased = erased)
                else -> MainScreen(
                    tab = tab, onTab = { tab = it },
                    onLockNow = { Garble.lock() },
                    onErased = erased,
                    onThemeChanged = { theme = Garble.prefs.theme; applyEdge() },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyWindowSecurity(this)
        open = Garble.vault.isOpen
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: android.content.Intent?) {
        intent?.getStringExtra(EXTRA_OPEN_CHAT)?.let { uk.jj.garble.ui.AppBus.openChat.value = it; intent.removeExtra(EXTRA_OPEN_CHAT) }
    }

    /** Android only lets an app read the clipboard while it has focus, so check here. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) checkClipboard()
    }

    private fun checkClipboard() {
        if (!Garble.vault.isOpen) return
        val cm = getSystemService(android.content.ClipboardManager::class.java)
        if (cm?.hasPrimaryClip() != true) return
        val desc = cm.primaryClipDescription ?: return
        if (!desc.hasMimeType("text/*")) return
        // Reading the clipboard makes Android 12+ show "pasted from your clipboard", so only read something newly copied.
        val stamp = desc.timestamp
        if (stamp != 0L && stamp == uk.jj.garble.ui.AppBus.lastClipStamp) return
        uk.jj.garble.ui.AppBus.lastClipStamp = stamp
        val text = uk.jj.garble.ui.Clip.read(this) ?: return
        val raw = uk.jj.garble.crypto.GarbleCodec.candidates(text).firstOrNull() ?: return
        val id = uk.jj.garble.crypto.GarbleCodec.idOf(raw)
        if (id in uk.jj.garble.ui.AppBus.offered || uk.jj.garble.data.Chats.wasSeen(id)) return
        uk.jj.garble.ui.AppBus.offered += id
        uk.jj.garble.ui.AppBus.clipboardGarble.value = text
    }
}
