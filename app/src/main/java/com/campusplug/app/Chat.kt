package com.campusplug.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

/** Creates (or reuses) the conversation doc for this buyer + listing, then opens it. */
fun startConversation(
    db: FirebaseFirestore,
    me: FirebaseUser,
    listing: Listing,
    onReady: (Conversation) -> Unit,
    onError: (String) -> Unit
) {
    val myName = me.displayName?.takeIf { it.isNotBlank() } ?: "Student"
    val convo = Conversation(
        id = "${listing.id}_${me.uid}",
        listingId = listing.id,
        listingTitle = listing.title,
        sellerId = listing.sellerId,
        sellerName = listing.sellerName,
        buyerId = me.uid,
        buyerName = myName
    )
    val data = hashMapOf<String, Any>(
        "listingId" to convo.listingId,
        "listingTitle" to convo.listingTitle,
        "sellerId" to convo.sellerId,
        "sellerName" to convo.sellerName,
        "buyerId" to convo.buyerId,
        "buyerName" to convo.buyerName,
        "participants" to listOf(convo.buyerId, convo.sellerId)
    )
    db.collection("conversations").document(convo.id)
        .set(data, SetOptions.merge())
        .addOnSuccessListener { onReady(convo) }
        .addOnFailureListener { onError(it.message ?: "Could not open chat.") }
}

@Composable
fun InboxScreen(me: FirebaseUser, onOpen: (Conversation) -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    var convos by remember { mutableStateOf(emptyList<Conversation>()) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(me.uid) {
        val reg = db.collection("conversations")
            .whereArrayContains("participants", me.uid)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    error = e.message
                    return@addSnapshotListener
                }
                convos = snap?.documents.orEmpty()
                    .map { it.toConversation() }
                    .filter { it.lastMessage.isNotBlank() }
                    .sortedByDescending { it.lastMessageAt }
            }
        onDispose { reg.remove() }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(14.dp))
        Text("Messages", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Spacer(Modifier.height(12.dp))
        if (error != null) Text(error!!, color = Color(0xFFFF7777), fontSize = 13.sp)

        if (convos.isEmpty()) {
            Text(
                "No conversations yet.\nTap \"Message seller\" on a listing to start one.",
                color = TextSecondary
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(convos, key = { it.id }) { c ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { onOpen(c) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = CardBackground),
                        border = BorderStroke(1.dp, GlassBorder)
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(c.otherName(me.uid), fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text(c.listingTitle, fontSize = 12.sp, color = PurpleLight, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(4.dp))
                            Text(c.lastMessage, fontSize = 14.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChatScreen(convo: Conversation, me: FirebaseUser, onBack: () -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    val convoRef = remember(convo.id) { db.collection("conversations").document(convo.id) }
    var messages by remember { mutableStateOf(emptyList<ChatMessage>()) }
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    DisposableEffect(convo.id) {
        val reg = convoRef.collection("messages")
            .orderBy("createdAt")
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    error = e.message
                    return@addSnapshotListener
                }
                messages = snap?.documents.orEmpty().map {
                    ChatMessage(it.id, it.getString("senderId") ?: "", it.getString("text") ?: "")
                }
            }
        onDispose { reg.remove() }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    fun send() {
        val t = text.trim()
        if (t.isEmpty()) return
        text = ""
        val msgRef = convoRef.collection("messages").document()
        db.batch()
            .set(
                msgRef,
                hashMapOf<String, Any>(
                    "senderId" to me.uid,
                    "text" to t,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            .update(
                convoRef,
                hashMapOf<String, Any>(
                    "lastMessage" to t,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "lastSenderId" to me.uid
                )
            )
            .commit()
            .addOnFailureListener { error = it.message ?: "Message failed to send." }
    }

    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("←", color = PurpleLight, fontSize = 20.sp) }
            Column {
                Text(convo.otherName(me.uid), fontWeight = FontWeight.Bold, color = TextPrimary)
                Text(convo.listingTitle, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(messages, key = { it.id }) { m ->
                val mine = m.senderId == me.uid
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start
                ) {
                    Box(
                        Modifier
                            .widthIn(max = 280.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (mine) Purple else CardBackground)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) { Text(m.text, color = Color.White, fontSize = 15.sp) }
                }
            }
        }

        if (error != null) Text(error!!, color = Color(0xFFFF7777), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 14.dp))

        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message") },
                shape = RoundedCornerShape(24.dp),
                maxLines = 4,
                colors = fieldColors()
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { send() },
                enabled = text.isNotBlank(),
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Purple)
            ) { Text("Send") }
        }
    }
}
