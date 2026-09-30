package com.campusplug.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Send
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
        .addOnFailureListener { onError(it.message ?: "Couldn't open the chat. Try again.") }
}

private fun hm(ms: Long): String =
    if (ms <= 0L) "" else java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ms))

@Composable
fun InboxScreen(me: FirebaseUser, blockedIds: Set<String>, onOpen: (Conversation) -> Unit) {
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
        Spacer(Modifier.height(16.dp))
        Text("Messages", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = TextPrimary, letterSpacing = (-0.4).sp)
        Spacer(Modifier.height(14.dp))
        if (error != null) Text(error!!, color = Danger, fontSize = 13.sp)

        val visible = convos.filter { it.otherId(me.uid) !in blockedIds }

        if (visible.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("💬", fontSize = 44.sp)
                Spacer(Modifier.height(12.dp))
                Text("No messages yet", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Open a listing and tap Message seller to start a chat.",
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                items(visible, key = { it.id }) { c ->
                    val shape = RoundedCornerShape(16.dp)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(Surface1)
                            .border(1.dp, GlassBorder, shape)
                            .clickable { onOpen(c) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Avatar(c.otherName(me.uid), 48.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    c.otherName(me.uid),
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(timeAgo(c.lastMessageAt), fontSize = 11.sp, color = TextSecondary)
                            }
                            Text(
                                c.listingTitle,
                                fontSize = 12.sp,
                                color = PurpleLight,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                (if (c.lastSenderId == me.uid) "You: " else "") + c.lastMessage,
                                fontSize = 14.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChatScreen(convo: Conversation, me: FirebaseUser, onBack: () -> Unit, onBlock: () -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    val convoRef = remember(convo.id) { db.collection("conversations").document(convo.id) }
    var messages by remember { mutableStateOf(emptyList<ChatMessage>()) }
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val other = convo.otherName(me.uid)
    var menuOpen by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }

    DisposableEffect(convo.id) {
        val reg = convoRef.collection("messages")
            .orderBy("createdAt")
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    error = e.message
                    return@addSnapshotListener
                }
                messages = snap?.documents.orEmpty().map {
                    ChatMessage(
                        it.id,
                        it.getString("senderId") ?: "",
                        it.getString("text") ?: "",
                        it.millis("createdAt")
                    )
                }
            }
        onDispose { reg.remove() }
    }

    // Item 0 is the safety note, so the newest message sits at index messages.size.
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size)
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
            .addOnFailureListener { error = it.message ?: "Message not sent. Try again." }
    }

    if (confirmBlock) {
        AlertDialog(
            onDismissRequest = { confirmBlock = false },
            confirmButton = {
                TextButton(onClick = { confirmBlock = false; onBlock() }) { Text("Block", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmBlock = false }) { Text("Cancel") } },
            title = { Text("Block $other?") },
            text = { Text("You won't see their listings or messages. You can unblock them in Account.") },
            containerColor = Surface2
        )
    }

    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
        Row(
            Modifier.fillMaxWidth().background(Surface1).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = TextPrimary) }
            Spacer(Modifier.width(6.dp))
            Avatar(other, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(other, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Text(
                    convo.listingTitle,
                    fontSize = 12.sp,
                    color = PurpleLight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).clickable { menuOpen = true },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Default.MoreVert, contentDescription = "More", tint = TextPrimary) }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Block $other", color = Danger) },
                        onClick = { menuOpen = false; confirmBlock = true }
                    )
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Surface2)
                        .padding(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = Amber, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Meet in a public place on campus. Pay only after you've checked the item.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }
            items(messages, key = { it.id }) { m ->
                val mine = m.senderId == me.uid
                Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                    Box(
                        Modifier
                            .widthIn(max = 290.dp)
                            .clip(
                                RoundedCornerShape(
                                    topStart = 18.dp, topEnd = 18.dp,
                                    bottomStart = if (mine) 18.dp else 4.dp,
                                    bottomEnd = if (mine) 4.dp else 18.dp
                                )
                            )
                            .background(if (mine) Purple else Surface2)
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) { Text(m.text, color = Color.White, fontSize = 15.sp) }
                    val t = hm(m.createdAt)
                    if (t.isNotEmpty()) {
                        Text(t, fontSize = 10.sp, color = TextSecondary, modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp))
                    }
                }
            }
        }

        if (error != null) {
            Text(error!!, color = Danger, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }

        Row(
            Modifier.fillMaxWidth().background(Surface1).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom
        ) {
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
            Box(
                Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(if (text.isNotBlank()) Purple else Surface2)
                    .clickable(enabled = text.isNotBlank()) { send() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Send, contentDescription = "Send", tint = Color.White)
            }
        }
    }
}
