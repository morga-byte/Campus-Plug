package com.campusplug.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlin.math.cos
import kotlin.math.sin

/** Where students email to get verified. (CONTACT_EMAIL stays the admin login, so do not change it.) */
const val SUPPORT_EMAIL = "campusplug.help@gmail.com"

/** The same blue as the verified tick on X. */
private val VerifiedBlue = Color(0xFF1D9BF0)

/** The ids of every verified student. Provided once at the top of the app so any screen can read it. */
val LocalVerified = compositionLocalOf<Set<String>> { emptySet() }

@Composable
fun rememberVerifiedIds(): Set<String> {
    val db = remember { FirebaseFirestore.getInstance() }
    var ids by remember { mutableStateOf(emptySet<String>()) }
    DisposableEffect(Unit) {
        val reg = db.collection("verifiedUsers").addSnapshotListener { snap, e ->
            if (e != null) return@addSnapshotListener
            ids = snap?.documents.orEmpty().map { it.id }.toSet()
        }
        onDispose { reg.remove() }
    }
    return ids
}

/** Blue scalloped seal with a white tick, drawn to sit right beside a name. */
@Composable
fun VerifiedMark(modifier: Modifier = Modifier, markSize: Dp = 16.dp) {
    Canvas(modifier.size(markSize)) {
        val w = this.size.width
        val cx = w / 2f
        val cy = this.size.height / 2f
        val outer = (w / 2f) * 0.88f
        val inner = outer * 0.84f
        val bumps = 8
        val seal = Path()
        for (i in 0 until bumps * 2) {
            val r = if (i % 2 == 0) outer else inner
            val a = Math.PI * i / bumps - Math.PI / 2
            val x = cx + (r * cos(a)).toFloat()
            val y = cy + (r * sin(a)).toFloat()
            if (i == 0) seal.moveTo(x, y) else seal.lineTo(x, y)
        }
        seal.close()
        drawPath(seal, VerifiedBlue)
        drawPath(seal, VerifiedBlue, style = Stroke(width = outer * 0.2f, join = StrokeJoin.Round))
        val tick = Path()
        tick.moveTo(w * 0.29f, w * 0.52f)
        tick.lineTo(w * 0.44f, w * 0.67f)
        tick.lineTo(w * 0.72f, w * 0.36f)
        drawPath(tick, Color.White, style = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Seal plus the words, for places with room (the Get verified sheet). */
@Composable
fun VerifiedBadge(modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(VerifiedBlue.copy(alpha = 0.14f))
            .padding(start = 6.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        VerifiedMark(markSize = 16.dp)
        Text("Verified student", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = VerifiedBlue)
    }
}

// ---------- Admin actions ----------

suspend fun approveVerification(db: FirebaseFirestore, uid: String, name: String) {
    db.collection("verifiedUsers").document(uid).set(
        hashMapOf<String, Any>("name" to name, "verifiedAt" to FieldValue.serverTimestamp())
    ).awaitTask()
    db.collection("verifyRequests").document(uid).update("status", "approved").awaitTask()
    logAdmin(db, "approve_verify", uid, name)
}

suspend fun rejectVerification(db: FirebaseFirestore, uid: String) {
    db.collection("verifyRequests").document(uid).update("status", "rejected").awaitTask()
    logAdmin(db, "reject_verify", uid)
}

suspend fun revokeVerification(db: FirebaseFirestore, uid: String) {
    db.collection("verifiedUsers").document(uid).delete().awaitTask()
    db.collection("verifyRequests").document(uid).delete().awaitTask()
    logAdmin(db, "revoke_verify", uid)
}

// ---------- Student side ----------

private fun openVerifyEmail(context: Context, name: String, accountEmail: String, campus: String) {
    val body = "Hi Campus Plug,\n\nPlease verify me as a student.\n\n" +
        "Name: $name\nCampus Plug account email: $accountEmail\nCampus: $campus\n\n" +
        "(I am sending this from my campus email address.)"
    val intent = Intent(Intent.ACTION_SENDTO).apply {
        data = Uri.parse("mailto:")
        putExtra(Intent.EXTRA_EMAIL, arrayOf(SUPPORT_EMAIL))
        putExtra(Intent.EXTRA_SUBJECT, "Campus Plug verification")
        putExtra(Intent.EXTRA_TEXT, body)
    }
    try {
        context.startActivity(intent)
    } catch (e: Exception) {
        toast("No email app found. Email $SUPPORT_EMAIL from your campus address.")
    }
}

@Composable
fun GetVerifiedContent(user: FirebaseUser, campus: String, verified: Boolean, onClose: () -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    val context = LocalContext.current
    val name = user.displayName?.takeIf { it.isNotBlank() } ?: "Student"
    val accountEmail = user.email ?: ""
    var status by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }

    DisposableEffect(user.uid) {
        val reg = db.collection("verifyRequests").document(user.uid).addSnapshotListener { snap, e ->
            if (e != null) return@addSnapshotListener
            status = snap?.takeIf { it.exists() }?.getString("status")
        }
        onDispose { reg.remove() }
    }

    Text("Get verified", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
    Spacer(Modifier.height(8.dp))

    if (verified) {
        VerifiedBadge()
        Spacer(Modifier.height(10.dp))
        Text(
            "You're a verified student. Buyers see your badge on your listings and in chats.",
            fontSize = 14.sp,
            color = TextSecondary
        )
        Spacer(Modifier.height(16.dp))
        PrimaryButton("Done", onClose, Modifier.fillMaxWidth())
        return
    }

    Text(
        "Verified students get a badge on their listings and in chats, so buyers trust them more.",
        fontSize = 14.sp,
        color = TextSecondary
    )
    Spacer(Modifier.height(14.dp))
    Text("How it works", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
    Spacer(Modifier.height(4.dp))
    Text(
        "1. Tap the button below.\n" +
            "2. Send the email that opens. It must come from your campus email (it ends in .ac.ke).\n" +
            "3. We reply to your campus address. Once approved, your badge appears.",
        fontSize = 14.sp,
        lineHeight = 21.sp,
        color = TextSecondary
    )
    Spacer(Modifier.height(12.dp))

    when (status) {
        "pending" -> Text(
            "Request received. If you haven't emailed us yet, send it now from your campus address.",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = PurpleLight
        )
        "rejected" -> Text(
            "Your last request wasn't approved. You can try again with your campus email.",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Danger
        )
        else -> {}
    }
    Spacer(Modifier.height(14.dp))

    PrimaryButton(
        if (status == "pending") "Open email again" else "Request verification",
        {
            if (status == "pending") {
                openVerifyEmail(context, name, accountEmail, campus)
            } else {
                sending = true
                db.collection("verifyRequests").document(user.uid).set(
                    hashMapOf<String, Any>(
                        "uid" to user.uid,
                        "name" to name,
                        "accountEmail" to accountEmail,
                        "campus" to campus,
                        "status" to "pending",
                        "requestedAt" to FieldValue.serverTimestamp()
                    )
                ).addOnSuccessListener {
                    sending = false
                    toast("Request sent. Now email us from your campus address.")
                    openVerifyEmail(context, name, accountEmail, campus)
                }.addOnFailureListener {
                    sending = false
                    toast(it.message ?: "Couldn't send the request.")
                }
            }
        },
        Modifier.fillMaxWidth(),
        loading = sending
    )
    Spacer(Modifier.height(10.dp))
    GhostButton("Close", onClose, Modifier.fillMaxWidth())
}
