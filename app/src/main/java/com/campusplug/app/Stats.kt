package com.campusplug.app

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.util.Date
import kotlinx.coroutines.delay

/**
 * Records that this person opened the app (at most once an hour) and when they joined,
 * so the admin panel can count active and new users.
 */
fun touchActive(context: Context, user: FirebaseUser) {
    val prefs = context.getSharedPreferences("cp", Context.MODE_PRIVATE)
    val key = "touch_" + user.uid
    val now = System.currentTimeMillis()
    if (AppState.deleting) return
    if (now - prefs.getLong(key, 0L) < 3_600_000L) return

    val data = hashMapOf<String, Any>("lastActive" to FieldValue.serverTimestamp())
    val created = user.metadata?.creationTimestamp ?: 0L
    if (created > 0L) data["joinedAt"] = Timestamp(Date(created))

    FirebaseFirestore.getInstance().collection("users").document(user.uid)
        .set(data, SetOptions.merge())
        .addOnSuccessListener { prefs.edit().putLong(key, now).apply() }
}

/**
 * While the app is open, tells Firestore every couple of minutes that this person is here.
 * The admin Users tab reads it to show who is online. Stops while an account is being deleted.
 */
@Composable
fun PresenceHeartbeat(user: FirebaseUser, campus: String) {
    val campusNow by rememberUpdatedState(campus)
    LaunchedEffect(user.uid) {
        var last = 0L
        while (true) {
            val now = System.currentTimeMillis()
            if (AppState.foreground && !AppState.deleting && now - last >= 150_000L) {
                last = now
                val name = user.displayName?.takeIf { it.isNotBlank() } ?: "Student"
                FirebaseFirestore.getInstance().collection("users").document(user.uid).set(
                    hashMapOf<String, Any>(
                        "lastSeen" to FieldValue.serverTimestamp(),
                        "name" to name,
                        "campus" to campusNow
                    ),
                    SetOptions.merge()
                )
            }
            delay(15_000L)
        }
    }
}
