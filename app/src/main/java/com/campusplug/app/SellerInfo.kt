package com.campusplug.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

/*
 * A seller's public "about me" and optional contact details.
 * Kept in sellerProfiles/{uid}, a document every signed-in student can read and only the owner can write.
 * (The users/{uid} document is private, so it can't hold anything other students should see.)
 * Contact details are opt-in. Turning them off wipes the number from the document.
 */

class SellerInfo(val bio: String, val phone: String, val instagram: String)

/** Turns what a student typed into digits with a country code, e.g. 0712 345 678 becomes 254712345678. Empty if it doesn't look right. */
fun cleanPhone(raw: String): String {
    val hasPlus = raw.trim().startsWith("+")
    var d = raw.filter { it.isDigit() }
    if (d.startsWith("00")) {
        d = d.substring(2)
    } else if (!hasPlus && d.length == 10 && d.startsWith("0")) {
        d = "254" + d.substring(1)
    } else if (!hasPlus && d.length == 9 && (d.startsWith("7") || d.startsWith("1"))) {
        d = "254" + d
    }
    return if (d.length in 11..15) d else ""
}

private fun cleanHandle(raw: String): String {
    val t = raw.trim().removePrefix("@").filter { it.isLetterOrDigit() || it == '.' || it == '_' }
    return if (t.length > 30) t.substring(0, 30) else t
}

private fun openLink(context: Context, uri: String, action: String) {
    try {
        val i = Intent(action, Uri.parse(uri))
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
    } catch (e: Exception) {
        toast("Couldn't open that on this phone.")
    }
}

@Composable
private fun rememberSellerInfo(uid: String): SellerInfo? {
    val db = remember { FirebaseFirestore.getInstance() }
    var info by remember(uid) { mutableStateOf<SellerInfo?>(null) }
    DisposableEffect(uid) {
        val reg = db.collection("sellerProfiles").document(uid).addSnapshotListener { d, e ->
            if (e == null) {
                info = SellerInfo(d?.getString("bio") ?: "", d?.getString("phone") ?: "", d?.getString("instagram") ?: "")
            }
        }
        onDispose { reg.remove() }
    }
    return info
}

/** Shown on a seller's public profile: what they wrote about themselves, and how to reach them if they chose to share. */
@Composable
fun SellerAbout(sellerId: String, mine: Boolean) {
    val info = rememberSellerInfo(sellerId)
    if (info != null) {
        val any = info.bio.isNotBlank() || info.phone.isNotBlank() || info.instagram.isNotBlank()
        if (any) {
            SellerAboutCard(info)
        } else if (mine) {
            Text(
                "Add a short bio and contact details so buyers can get to know you. Open Account, then Your profile.",
                fontSize = 13.sp,
                color = TextSecondary,
                modifier = Modifier.padding(bottom = 14.dp)
            )
        }
    }
}

@Composable
private fun SellerAboutCard(info: SellerInfo) {
    val context = LocalContext.current
    val hasBio = info.bio.isNotBlank()
    val hasPhone = info.phone.isNotBlank()
    val hasInsta = info.instagram.isNotBlank()
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp).card(RoundedCornerShape(22.dp)).padding(14.dp)) {
        if (hasBio) {
            Text("About", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
            Spacer(Modifier.height(4.dp))
            Text(info.bio, fontSize = 15.sp, color = TextPrimary)
        }
        if (hasPhone || hasInsta) {
            if (hasBio) Spacer(Modifier.height(14.dp))
            Text("Contact", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hasPhone) {
                    SpButton("\uD83D\uDCDE Call") { openLink(context, "tel:+" + info.phone, Intent.ACTION_DIAL) }
                    SpButton("\uD83D\uDCAC WhatsApp") { openLink(context, "https://wa.me/" + info.phone, Intent.ACTION_VIEW) }
                }
                if (hasInsta) {
                    SpButton("\uD83D\uDCF8 Instagram") { openLink(context, "https://instagram.com/" + info.instagram, Intent.ACTION_VIEW) }
                }
            }
            if (hasPhone) {
                Spacer(Modifier.height(6.dp))
                Text("+" + info.phone, fontSize = 12.sp, color = TextSecondary)
            }
            Spacer(Modifier.height(4.dp))
            Text("Chat in the app first. Meet in a public spot and pay on pickup.", fontSize = 11.sp, color = TextSecondary)
        }
    }
}

@Composable
private fun RowScope.SpButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.weight(1f).heightIn(min = 44.dp).pressScale(onClick, 0.97f).clip(RoundedCornerShape(14.dp)).background(Surface2),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary, textAlign = TextAlign.Center)
    }
}

/** The "Your profile" sheet: name, a short bio, and optional contact details. */
@Composable
fun EditProfileContent(user: FirebaseUser, onClose: () -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    var name by remember { mutableStateOf(user.displayName ?: "") }
    var bio by remember { mutableStateOf("") }
    var share by remember { mutableStateOf(false) }
    var phone by remember { mutableStateOf("") }
    var insta by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(user.uid) {
        db.collection("sellerProfiles").document(user.uid).get().addOnSuccessListener { d ->
            bio = d.getString("bio") ?: ""
            val p = d.getString("phone") ?: ""
            phone = if (p.isNotBlank()) "+" + p else ""
            insta = d.getString("instagram") ?: ""
            share = p.isNotBlank() || insta.isNotBlank()
        }
    }

    SheetTitle("Your profile")
    Text(
        "This is what other students see when they open your profile.",
        modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
        fontSize = 14.sp,
        color = TextSecondary
    )

    SpLabel("Name")
    OutlinedTextField(
        value = name,
        onValueChange = { if (it.length <= 40) name = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("Your name") },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        colors = fieldColors()
    )
    Spacer(Modifier.height(14.dp))

    SpLabel("About you")
    OutlinedTextField(
        value = bio,
        onValueChange = { if (it.length <= 200) bio = it },
        modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
        placeholder = { Text("e.g. 3rd year Computer Science. I sell textbooks and electronics. I reply fast.") },
        singleLine = false,
        shape = RoundedCornerShape(18.dp),
        colors = fieldColors()
    )
    Text(bio.length.toString() + " / 200", fontSize = 11.sp, color = TextSecondary, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)
    Spacer(Modifier.height(10.dp))

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Show my contact details", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Text("Anyone on Campus Plug can see them. Turn this off to hide them again.", fontSize = 12.sp, color = TextSecondary)
        }
        Switch(checked = share, onCheckedChange = { share = it })
    }

    if (share) {
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = phone,
            onValueChange = { if (it.length <= 16) phone = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Phone / WhatsApp, e.g. 0712 345 678") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            shape = RoundedCornerShape(18.dp),
            colors = fieldColors()
        )
        val cleaned = cleanPhone(phone)
        if (phone.isNotBlank()) {
            Text(
                if (cleaned.isBlank()) "That number doesn't look right." else "Buyers will reach you on +" + cleaned,
                fontSize = 12.sp,
                color = if (cleaned.isBlank()) Danger else TextSecondary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = insta,
            onValueChange = { if (it.length <= 31) insta = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Instagram username (optional)") },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            colors = fieldColors()
        )
    }

    Spacer(Modifier.height(18.dp))
    PrimaryButton(if (saving) "Saving..." else "Save profile", {
        if (!saving) {
            saving = true
            saveProfile(db, user, name, bio, share, phone, insta) { ok ->
                saving = false
                if (ok) onClose()
            }
        }
    }, Modifier.fillMaxWidth())
}

@Composable
private fun SpLabel(text: String) {
    Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextSecondary, modifier = Modifier.padding(bottom = 6.dp))
}

private fun saveProfile(
    db: FirebaseFirestore,
    user: FirebaseUser,
    name: String,
    bio: String,
    share: Boolean,
    phoneRaw: String,
    instaRaw: String,
    onFinish: (Boolean) -> Unit
) {
    val clean = name.trim()
    if (clean.isBlank()) {
        toast("Type your name first")
        onFinish(false)
        return
    }
    val p = if (share) cleanPhone(phoneRaw) else ""
    if (share && phoneRaw.isNotBlank() && p.isBlank()) {
        toast("Check the phone number")
        onFinish(false)
        return
    }
    val h = if (share) cleanHandle(instaRaw) else ""
    if (share && p.isBlank() && h.isBlank()) {
        toast("Add a phone number or Instagram, or turn contact details off")
        onFinish(false)
        return
    }
    if (clean != (user.displayName ?: "")) {
        user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(clean).build())
    }
    val rec = hashMapOf<String, Any>(
        "bio" to bio.trim(),
        "phone" to p,
        "instagram" to h,
        "updatedAt" to FieldValue.serverTimestamp()
    )
    db.collection("sellerProfiles").document(user.uid).set(rec)
        .addOnSuccessListener {
            toast("Profile saved")
            onFinish(true)
        }
        .addOnFailureListener {
            toast(it.message ?: "Couldn't save your profile.")
            onFinish(false)
        }
}
