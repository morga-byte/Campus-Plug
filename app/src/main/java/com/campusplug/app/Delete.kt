package com.campusplug.app

import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
}

/**
 * Removes everything tied to this account from Firestore.
 * Safe to run twice: if it stops half way (for example, no internet), run it again.
 */
suspend fun deleteAccountData(db: FirebaseFirestore, user: FirebaseUser) {
    AppState.deleting = true
    val uid = user.uid

    // 1. Listings. Keep a purge record of the photo links first, so the photos
    //    can also be removed from the image host.
    val listings = db.collection("listings").whereEqualTo("sellerId", uid).get().awaitTask()
    val imageUrls = mutableListOf<String>()
    for (d in listings.documents) {
        (d.get("imageUrls") as? List<*>)?.filterIsInstance<String>()?.let { imageUrls.addAll(it) }
    }
    db.collection("deletionRequests").add(
        hashMapOf<String, Any>(
            "uid" to uid,
            "imageUrls" to imageUrls,
            "requestedAt" to FieldValue.serverTimestamp()
        )
    ).awaitTask()
    for (d in listings.documents) d.reference.delete().awaitTask()

    // 2. Chats: delete the messages this user sent and hide their name.
    val convos = db.collection("conversations").whereArrayContains("participants", uid).get().awaitTask()
    for (c in convos.documents) {
        val sent = c.reference.collection("messages").whereEqualTo("senderId", uid).get().awaitTask()
        for (m in sent.documents) m.reference.delete().awaitTask()

        val nameField = if (c.getString("buyerId") == uid) "buyerName" else "sellerName"
        val changes = hashMapOf<String, Any>(nameField to "Deleted user")
        if (c.getString("lastSenderId") == uid) changes["lastMessage"] = "Message deleted"
        c.reference.update(changes).awaitTask()
    }

    // 3. Ratings this person gave.
    val given = db.collection("ratings").whereEqualTo("raterId", uid).get().awaitTask()
    for (r in given.documents) r.reference.delete().awaitTask()

    // 4. Block list and profile.
    val blocked = db.collection("users").document(uid).collection("blocked").get().awaitTask()
    for (b in blocked.documents) b.reference.delete().awaitTask()
    db.collection("users").document(uid).delete().awaitTask()
}
