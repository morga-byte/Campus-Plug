package com.campusplug.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shown instead of an endless spinner when the app can't reach the server. */
@Composable
fun SlowStartScreen(failed: Boolean, onRetry: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize().glassBackdrop(), color = Color.Transparent) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            LogoMark(72.dp)
            Spacer(Modifier.height(24.dp))
            Text(
                if (failed) "Couldn't connect" else "Taking longer than usual",
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Check your internet connection, then try again.",
                fontSize = 14.sp,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(22.dp))
            PrimaryButton("Try again", onRetry, Modifier.fillMaxWidth())
        }
    }
}
