package com.campusplug.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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

@Composable
fun rememberConversations(myUid: String): ConvoState {
    val db = remember { FirebaseFirestore.getInstance() }
    var state by remember(myUid) { mutableStateOf(ConvoState(emptyList(), false, null)) }
    DisposableEffect(myUid) {
        val reg = db.collection("conversations")
            .whereArrayContains("participants", myUid)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    state = ConvoState(state.items, state.synced, e.message)
                    return@addSnapshotListener
                }
                val items = snap?.documents.orEmpty()
                    .map { it.toConversation(myUid) }
                    .filter { it.lastMessage.isNotBlank() }
                    .sortedByDescending { it.lastMessageAt }
                state = ConvoState(items, snap?.metadata?.isFromCache == false, null)
            }
        onDispose { reg.remove() }
    }
    return state
}

class ConvoState(val items: List<Conversation>, val synced: Boolean, val error: String?)

@Composable
fun InboxScreen(
    me: FirebaseUser,
    convos: List<Conversation>,
    error: String?,
    blockedIds: Set<String>,
    onOpen: (Conversation) -> Unit
) {
    val visible = convos.filter { it.otherId(me.uid) !in blockedIds }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Chats", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary) }
        if (error != null) item { ErrorNote(error) }
        if (visible.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("💬", fontSize = 54.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("No chats yet", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Open a listing and tap Message seller.",
                        color = TextSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        items(visible, key = { it.id }) { c ->
            val unread = c.isUnread(me.uid)
            ListRow(onClick = { onOpen(c) }) {
                Avatar(c.otherName(me.uid), 56.dp)
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            c.otherName(me.uid),
                            modifier = Modifier.weight(1f, fill = false),
                            fontWeight = if (unread) FontWeight.ExtraBold else FontWeight.Bold,
                            fontSize = 15.sp,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (c.otherId(me.uid) in LocalVerified.current) VerifiedMark(markSize = 15.dp)
                    }
                    Text(
                        c.listingTitle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Purple,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        (if (c.lastSenderId == me.uid) "You: " else "") + c.lastMessage,
                        fontSize = 13.sp,
                        fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                        color = if (unread) TextPrimary else TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (unread) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(Purple))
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
    val listState = rememberLazyListState()
    val other = convo.otherName(me.uid)
    var menuOpen by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }

    DisposableEffect(convo.id) {
        val reg = convoRef.collection("messages")
            .orderBy("createdAt")
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    toast(e.message ?: "Couldn't load the chat.")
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

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    // Opening the chat (and each new message while it is open) marks it as read.
    LaunchedEffect(convo.id, messages.size) {
        convoRef.update("reads.${me.uid}", FieldValue.serverTimestamp())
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
            .addOnFailureListener { toast(it.message ?: "Message not sent. Try again.") }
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
            containerColor = Surface1
        )
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EmojiCircle("←", "Back", onBack)
            Avatar(other, 44.dp)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(other, modifier = Modifier.weight(1f, fill = false), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (convo.otherId(me.uid) in LocalVerified.current) VerifiedMark()
                }
                Text(
                    convo.listingTitle,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                EmojiCircle("⋮", "More", { menuOpen = true })
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Block $other", color = Danger) },
                        onClick = { menuOpen = false; confirmBlock = true }
                    )
                }
            }
        }

        SafeBanner("Meet in a public place on campus.", Modifier.padding(horizontal = 14.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages, key = { it.id }) { m ->
                val mine = m.senderId == me.uid
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start
                ) {
                    val shape = RoundedCornerShape(
                        topStart = 20.dp, topEnd = 20.dp,
                        bottomStart = if (mine) 20.dp else 6.dp,
                        bottomEnd = if (mine) 6.dp else 20.dp
                    )
                    Text(
                        m.text,
                        color = if (mine) Color.White else TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 21.sp,
                        modifier = Modifier
                            .widthIn(max = 290.dp)
                            .then(
                                if (mine) Modifier.clip(shape).background(BrandBrush)
                                else Modifier.card(shape, shadow = false)
                            )
                            .padding(horizontal = 14.dp, vertical = 11.dp)
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message") },
                shape = RoundedCornerShape(20.dp),
                maxLines = 4,
                colors = fieldColors()
            )
            Box(
                Modifier
                    .size(52.dp)
                    .pressScale({ send() }, 0.9f)
                    .clip(CircleShape)
                    .background(BrandBrush),
                contentAlignment = Alignment.Center
            ) {
                Text("➤", color = Color.White, fontSize = 20.sp)
            }
        }
    }
}
