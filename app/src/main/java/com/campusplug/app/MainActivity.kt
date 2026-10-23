package com.campusplug.app

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.google.firebase.auth.FirebaseAuth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        // The app lifts its own content above the keyboard (imePadding), so the system
        // must not also slide the whole window up. Without this, a chat box jumps a full
        // keyboard height too high and the header and messages disappear off the top.
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        CpDark.enabled = getSharedPreferences("cp", MODE_PRIVATE).getBoolean("dark", true)
        Nav.pendingChat = intent?.getStringExtra("openChat")
        if (savedInstanceState == null) {
            Nav.pendingListing = listingIdFrom(intent)
        }

        val auth = FirebaseAuth.getInstance()

        setContent {
            var user by remember { mutableStateOf(auth.currentUser) }

            DisposableEffect(Unit) {
                val listener = FirebaseAuth.AuthStateListener { user = it.currentUser }
                auth.addAuthStateListener(listener)
                onDispose { auth.removeAuthStateListener(listener) }
            }

            val dark = CpDark.enabled
            val view = LocalView.current
            SideEffect {
                val bars = WindowCompat.getInsetsController(window, view)
                bars.isAppearanceLightStatusBars = !dark
                bars.isAppearanceLightNavigationBars = !dark
            }

            CampusPlugTheme {
                val u = user
                if (u == null) {
                    CampusPlugAuth(auth = auth, onSuccess = {})
                } else {
                    CampusPlugApp(auth = auth, user = u)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppState.foreground = true
    }

    override fun onStop() {
        super.onStop()
        AppState.foreground = false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        Nav.pendingChat = intent.getStringExtra("openChat")
        listingIdFrom(intent)?.let { Nav.pendingListing = it }
    }
}

/** Reads the listing id out of a shared link like https://<SHARE_HOST>/l/<id>. */
private fun listingIdFrom(intent: Intent?): String? {
    val u = intent?.data ?: return null
    if (u.host != SHARE_HOST) return null
    val seg = u.pathSegments
    if (seg.size < 2 || seg[0] != "l") return null
    return seg[1].takeIf { Regex("[A-Za-z0-9]{10,40}").matches(it) }
}

