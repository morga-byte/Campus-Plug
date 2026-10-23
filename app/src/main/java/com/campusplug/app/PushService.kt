package com.campusplug.app

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

private fun saveToken(uid: String, token: String) {
    FirebaseFirestore.getInstance().collection("users").document(uid)
        .set(hashMapOf<String, Any>("fcmTokens" to FieldValue.arrayUnion(token)), SetOptions.merge())
}

/** Saves this phone's push address on the signed-in user, so the server knows where to send. */
fun registerPushToken(uid: String) {
    FirebaseMessaging.getInstance().token.addOnSuccessListener { token -> saveToken(uid, token) }
}

class PushService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        saveToken(uid, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        if (data["type"] == "price") {
            val owner = data["to"]
            if (owner == null || owner != FirebaseAuth.getInstance().currentUser?.uid) return
            if (AppState.foreground) return
            val lid = data["listingId"] ?: return
            showPriceDropNotification(
                applicationContext,
                lid,
                data["title"] ?: "Price drop",
                data["body"] ?: ""
            )
            return
        }
        val convoId = data["cid"] ?: return
        // Only show it if the person this message is for is the one signed in on this phone.
        // Without this, a logged-out phone (or someone else's login) would still show their chats.
        val to = data["to"]
        if (to == null || to != FirebaseAuth.getInstance().currentUser?.uid) return
        // While the app is open, the in-app banner and badges already cover it.
        if (AppState.foreground) return
        showMessageNotification(
            applicationContext,
            convoId,
            data["title"] ?: "New message",
            data["body"] ?: "",
            data["listing"] ?: ""
        )
    }
}
