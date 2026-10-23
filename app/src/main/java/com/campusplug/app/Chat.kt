package com.campusplug.app

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import kotlinx.coroutines.delay
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
        .addOnSuccessListener { Track.event("chat_opened"); onReady(convo) }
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
                        (if (c.lastSenderId == me.uid) "You: " else "") + previewText(c.lastMessage),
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
fun ChatScreen(convo: Conversation, me: FirebaseUser, onBack: () -> Unit, onBlock: () -> Unit, onOpenListing: (Listing) -> Unit = {}, onRateSeller: () -> Unit = {}) {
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
                        it.millis("createdAt"),
                        it.getString("replyTo") ?: "",
                        it.getString("replyText") ?: "",
                        it.getString("replyFrom") ?: "",
                        it.getBoolean("deleted") ?: false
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

    var replyingTo by remember { mutableStateOf<ChatMessage?>(null) }

    fun sendRaw(t: String) {
        val msgRef = convoRef.collection("messages").document()
        val data = hashMapOf<String, Any>(
            "senderId" to me.uid,
            "text" to t,
            "createdAt" to FieldValue.serverTimestamp()
        )
        replyingTo?.let { r ->
            data["replyTo"] = r.id
            data["replyText"] = previewText(r.text).take(80)
            data["replyFrom"] = r.senderId
        }
        replyingTo = null
        db.batch()
            .set(msgRef, data)
            .update(
                convoRef,
                hashMapOf<String, Any>(
                    "lastMessage" to t,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "lastSenderId" to me.uid
                )
            )
            .commit()
            .addOnSuccessListener { Track.event("message_sent") }
            .addOnFailureListener { Track.problem("message_send_failed", it); toast(it.message ?: "Message not sent. Try again.") }
    }

    fun send() {
        val t = text.trim()
        if (t.isEmpty()) return
        text = ""
        sendRaw(t)
    }

    // "Delete for everyone": the message stays as a quiet line so the chat doesn't jump around.
    fun deleteMessage(m: ChatMessage) {
        convoRef.collection("messages").document(m.id)
            .update(
                mapOf<String, Any>(
                    "text" to "This message was deleted",
                    "deleted" to true,
                    "replyTo" to "",
                    "replyText" to ""
                )
            )
            .addOnFailureListener { toast(it.message ?: "Couldn't delete it. Try again.") }
        if (messages.lastOrNull()?.id == m.id) {
            convoRef.update("lastMessage", "This message was deleted")
        }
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

    var tipOpen by rememberSaveable { mutableStateOf(true) }
    var offerOpen by remember { mutableStateOf(false) }
    var meetOpen by remember { mutableStateOf(false) }
    var meetPlace by remember { mutableStateOf("") }
    var meetTime by remember { mutableStateOf("") }
    var offerText by remember { mutableStateOf("") }
    var listing by remember(convo.listingId) { mutableStateOf<Listing?>(null) }
    LaunchedEffect(convo.listingId) {
        if (convo.listingId.isNotBlank()) {
            db.collection("listings").document(convo.listingId).get()
                .addOnSuccessListener { if (it.exists()) listing = it.toListing() }
        }
    }
    val iAmBuyer = convo.buyerId == me.uid
    var online by remember(convo.id) { mutableStateOf(false) }
    DisposableEffect(convo.id) {
        val reg = db.collection("users").document(convo.otherId(me.uid))
            .addSnapshotListener { d, e ->
                if (e != null || d == null) return@addSnapshotListener
                val ms = try { d.getTimestamp("lastSeen")?.toDate()?.time ?: 0L } catch (x: Exception) { 0L }
                online = ms > 0L && System.currentTimeMillis() - ms <= 300_000L
            }
        onDispose { reg.remove() }
    }
    var jobDone by remember(convo.id) { mutableStateOf(convo.completedAt > 0L) }
    var otherReadAt by remember(convo.id) { mutableStateOf(0L) }
    DisposableEffect(convo.id) {
        val reg = convoRef.addSnapshotListener { d, e ->
            if (e != null || d == null) return@addSnapshotListener
            jobDone = try { d.millis("completedAt") > 0L } catch (x: Exception) { false }
            otherReadAt = try { d.millis("reads." + convo.otherId(me.uid)) } catch (x: Exception) { 0L }
        }
        onDispose { reg.remove() }
    }
    val isWanted = convo.listingId.startsWith("wanted_")
    val isSvc = listing?.isService == true
    val quickReplies = if (isWanted)
        listOf("I have this for you", "Can we meet at the Library?", "What's your budget?", "Here's a photo")
    else if (isSvc && iAmBuyer)
        listOf("Are you available this week?", "How much for my request?", "Where do you work from?", "Can we meet at the Library?")
    else if (isSvc)
        listOf("Yes, I'm available", "Tell me what you need", "I can meet at the Library", "Sorry, fully booked this week")
    else if (iAmBuyer)
        listOf("Is it still available?", "Can we meet at the Library?", "Can you do a lower price?", "On my way")
    else
        listOf("Yes, it's still available", "I can meet at the Library", "Sorry, it's sold", "On my way")

    if (meetOpen) {
        val shareCtx = LocalContext.current
        AlertDialog(
            onDismissRequest = { meetOpen = false },
            confirmButton = {
                TextButton(
                    enabled = meetPlace.isNotBlank() && meetTime.isNotBlank(),
                    onClick = {
                        meetOpen = false
                        shareMeetup(shareCtx, other, listing, convo.listingTitle, meetPlace.trim(), meetTime.trim())
                    }
                ) { Text("Share") }
            },
            dismissButton = { TextButton(onClick = { meetOpen = false }) { Text("Cancel") } },
            title = { Text("Share my meet-up") },
            text = {
                Column {
                    Text(
                        "Send the details to a friend through WhatsApp, SMS or any app, so someone knows where you are.",
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Where", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                    OutlinedTextField(
                        value = meetPlace,
                        onValueChange = { if (it.length <= 60) meetPlace = it },
                        singleLine = true,
                        placeholder = { Text("e.g. Library entrance") },
                        shape = RoundedCornerShape(18.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("When", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("In 30 min", false) { meetTime = clockIn(30) }
                        Chip("In 1 hour", false) { meetTime = clockIn(60) }
                        Chip("In 2 hours", false) { meetTime = clockIn(120) }
                    }
                    OutlinedTextField(
                        value = meetTime,
                        onValueChange = { if (it.length <= 40) meetTime = it },
                        singleLine = true,
                        placeholder = { Text("e.g. Today 4pm") },
                        shape = RoundedCornerShape(18.dp)
                    )
                }
            },
            containerColor = Surface1
        )
    }

    if (offerOpen) {
        val amount = offerText.toLongOrNull() ?: 0L
        AlertDialog(
            onDismissRequest = { offerOpen = false },
            confirmButton = {
                TextButton(
                    enabled = amount > 0L,
                    onClick = { offerOpen = false; sendRaw(OFFER_PREFIX + money(amount)) }
                ) { Text("Send offer") }
            },
            dismissButton = { TextButton(onClick = { offerOpen = false }) { Text("Cancel") } },
            title = { Text("Make an offer") },
            text = {
                Column {
                    val asking = listing?.price?.toLong()
                    if (asking != null) Text("Listed at KSh " + money(asking), fontSize = 13.sp, color = TextSecondary)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = offerText,
                        onValueChange = { v -> offerText = v.filter { it.isDigit() }.take(7) },
                        singleLine = true,
                        placeholder = { Text("Amount in KSh") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                        shape = RoundedCornerShape(18.dp)
                    )
                }
            }
        )
    }

    var uploading by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf<String?>(null) }
    val chatScope = rememberCoroutineScope()
    val chatCtx = LocalContext.current
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: android.net.Uri? ->
        if (uri != null) {
            uploading = true
            chatScope.launch {
                val url = uploadImage(chatCtx, uri)
                uploading = false
                if (url != null) sendRaw(IMG_PREFIX + url) else toast("Couldn't send the photo. " + lastUploadError)
            }
        }
    }
    val clipboard = LocalClipboardManager.current
    var menuMsg by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<ChatMessage?>(null) }
    val lastMineId = messages.lastOrNull { it.senderId == me.uid }?.id

    // Voice messages: tap the microphone, speak, tap send.
    val recorder = remember { VoiceRecorder(chatCtx) }
    var recording by remember { mutableStateOf(false) }
    var recSeconds by remember { mutableStateOf(0) }

    fun sendVoice() {
        recording = false
        val rec = recorder.finish()
        if (rec == null) {
            toast("That was too short. Speak a little longer.")
            return
        }
        uploading = true
        chatScope.launch {
            val url = uploadAudio(rec.first)
            rec.first.delete()
            uploading = false
            if (url != null) sendRaw(VOICE_PREFIX + url + " " + rec.second)
            else toast("Couldn't send the voice message. " + lastUploadError)
        }
    }

    fun cancelVoice() {
        recording = false
        recorder.cancel()
    }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            if (recorder.start()) {
                recSeconds = 0
                recording = true
            } else {
                toast("Couldn't start recording.")
            }
        } else {
            toast("Allow the microphone to send voice messages.")
        }
    }

    fun startVoice() {
        if (ContextCompat.checkSelfPermission(chatCtx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            if (recorder.start()) {
                recSeconds = 0
                recording = true
            } else {
                toast("Couldn't start recording.")
            }
        } else {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(recording) {
        if (recording) {
            while (recSeconds < 120) {
                delay(1000)
                recSeconds++
            }
            if (recording) sendVoice()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            VoicePlayer.stop()
            recorder.cancel()
        }
    }

    if (deleteTarget != null) {
        val target = deleteTarget!!
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            confirmButton = { TextButton(onClick = { deleteMessage(target); deleteTarget = null }) { Text("Delete", color = Danger) } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
            title = { Text("Delete this message?") },
            text = { Text("It is removed for both of you.", fontSize = 14.sp) },
            containerColor = Surface1
        )
    }

    val bigPhoto = viewer
    if (bigPhoto != null) {
        val allPhotos = messages.mapNotNull { chatImageUrl(it.text) }
        PhotoViewer(allPhotos, allPhotos.indexOf(bigPhoto).coerceAtLeast(0)) { viewer = null }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(
            Modifier
                .fillMaxWidth()
                .card(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .pressScale(onBack, 0.92f)
                    .card(CircleShape)
                    .semantics { contentDescription = "Back" },
                contentAlignment = Alignment.Center
            ) { LineIcon(0, TextPrimary, 22.dp) }
            Avatar(other, 44.dp)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(other, modifier = Modifier.weight(1f, fill = false), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (convo.otherId(me.uid) in LocalVerified.current) VerifiedMark()
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (online) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF4ADE80)))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        if (online) "online now" else if (isWanted) "Wanted request" else if (iAmBuyer) "Seller" else "Buyer",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextSecondary
                    )
                }
            }
            Box {
                EmojiCircle("⋮", "More", { menuOpen = true })
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Share my meet-up") },
                        onClick = {
                            menuOpen = false
                            meetPlace = listing?.location.orEmpty()
                            meetTime = clockIn(60)
                            meetOpen = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Block $other", color = Danger) },
                        onClick = { menuOpen = false; confirmBlock = true }
                    )
                }
            }
        }

        // The item being discussed, so nobody loses track of what the chat is about.
        val l = listing
        if (l != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(top = 12.dp)
                    .pressScale({ onOpenListing(l) }, 0.98f)
                    .card(RoundedCornerShape(22.dp))
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ListingImage(l, Modifier.size(54.dp).clip(RoundedCornerShape(14.dp)), 22.sp, 200, 200)
                Column(Modifier.weight(1f)) {
                    Text(l.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (l.status == "sold") closedWord(l.category) else l.priceText(),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp,
                        color = if (l.status == "sold") TextSecondary else Purple
                    )
                }
                Text(
                    "View",
                    color = OnBrand,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.clip(CircleShape).background(BrandBright).padding(horizontal = 16.dp, vertical = 9.dp)
                )
            }
        }

        if (isWanted) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(top = 12.dp)
                    .card(RoundedCornerShape(22.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Wanted: " + convo.listingTitle,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (l != null && l.isService && l.sellerId == me.uid) {
            if (!jobDone) {
                Text(
                    "Mark job done with $other",
                    color = OnBrand,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .padding(horizontal = 14.dp)
                        .padding(top = 10.dp)
                        .heightIn(min = 44.dp)
                        .pressScale({
                            convoRef.update("completedAt", com.google.firebase.firestore.FieldValue.serverTimestamp())
                                .addOnFailureListener { toast(it.message ?: "Couldn't update it. Try again.") }
                            jobDone = true
                            toast("Marked done. $other can now rate you.")
                        }, 0.97f)
                        .clip(CircleShape)
                        .background(BrandBright)
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                )
            } else {
                Text(
                    "\u2713 Job done. $other can rate you. Your service stays listed.",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 18.dp).padding(top = 10.dp)
                )
            }
        }
        if (l != null && !l.isService && l.sellerId == me.uid && l.status != "sold" && l.status != "removed") {
            Text(
                if (l.kind == Kind.HOUSING) "Mark as taken by $other" else "Mark as sold to $other",
                color = OnBrand,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier
                    .padding(horizontal = 14.dp)
                    .padding(top = 10.dp)
                    .heightIn(min = 44.dp)
                    .pressScale({
                        markListingSold(db, l.id, convo.buyerId) { ok ->
                            if (ok) {
                                listing = l.copy(status = "sold", soldTo = convo.buyerId)
                                toast("Marked as sold")
                            } else toast("Couldn't update it. Try again.")
                        }
                    }, 0.97f)
                    .clip(CircleShape)
                    .background(BrandBright)
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            )
        }
        if (l != null && iAmBuyer && ((l.status == "sold" && l.soldTo == me.uid) || (l.isService && jobDone))) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFFFFE08A).copy(alpha = 0.22f))
                    .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (l.isService) "\u2605 How was $other's service? Your rating helps other students." else "\u2605 How was your deal with $other? Your rating helps other students.",
                    modifier = Modifier.weight(1f),
                    color = TextPrimary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Rate",
                    color = OnBrand,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .heightIn(min = 44.dp)
                        .pressScale(onRateSeller, 0.95f)
                        .clip(CircleShape)
                        .background(BrandBright)
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                        .wrapContentSize(Alignment.Center)
                )
            }
        }

        if (tipOpen) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFFFF6A13).copy(alpha = 0.2f))
                    .padding(start = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LineIcon(1, TextPrimary, 24.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    if (l != null) safetyShort(l.category) else "Meet in a public spot like the Library. Pay on pickup.",
                    modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                    color = TextPrimary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Box(
                    Modifier.size(44.dp).pressScale({ tipOpen = false }, 0.9f),
                    contentAlignment = Alignment.Center
                ) {
                    Text("✕", color = TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (!isWanted && messages.isNotEmpty()) {
            Text(
                "\uD83D\uDCCD Share my meet-up with a friend",
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(horizontal = 14.dp)
                    .padding(top = 8.dp)
                    .heightIn(min = 44.dp)
                    .pressScale({
                        meetPlace = listing?.location.orEmpty()
                        meetTime = clockIn(60)
                        meetOpen = true
                    }, 0.97f)
                    .card(CircleShape, shadow = false)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .wrapContentSize(Alignment.Center)
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
        ) {
            itemsIndexed(messages, key = { _, m -> m.id }) { i, m ->
                val mine = m.senderId == me.uid
                fun ts(x: ChatMessage) = if (x.createdAt > 0L) x.createdAt else System.currentTimeMillis()
                val t = ts(m)
                val prev = messages.getOrNull(i - 1)
                val next = messages.getOrNull(i + 1)
                val newDay = prev == null || dayNum(ts(prev)) != dayNum(t)
                val groupStart = newDay || prev == null || prev.senderId != m.senderId || t - ts(prev) > 300_000L
                val groupEnd = next == null || next.senderId != m.senderId || ts(next) - t > 300_000L || dayNum(ts(next)) != dayNum(t)
                Column(
                    Modifier.fillMaxWidth().padding(top = if (i == 0) 0.dp else if (groupStart) 12.dp else 3.dp),
                    horizontalAlignment = if (mine) Alignment.End else Alignment.Start
                ) {
                    if (newDay) {
                        Box(Modifier.fillMaxWidth().padding(bottom = 10.dp), contentAlignment = Alignment.Center) {
                            Text(
                                dayLabel(t),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextSecondary,
                                modifier = Modifier.card(CircleShape, shadow = false).padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                    val imgUrl = if (m.text.startsWith(IMG_PREFIX)) m.text.removePrefix(IMG_PREFIX).trim().takeIf { it.startsWith("https://") } else null
                    val voice = voiceNoteOf(m.text)
                    val offer = if (imgUrl == null && voice == null) offerAmount(m.text, OFFER_PREFIX) else null
                    Box {
                    if (imgUrl != null) {
                        RemoteImage(
                            imgUrl,
                            Modifier
                                .size(220.dp, 165.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .pointerInput(imgUrl) {
                                    detectTapGestures(
                                        onTap = { viewer = imgUrl },
                                        onLongPress = { if (!m.deleted) menuMsg = m.id }
                                    )
                                },
                            600,
                            450
                        )
                    } else if (voice != null) {
                        VoiceBubble(
                            voice,
                            mine,
                            Modifier.pointerInput(m.id) {
                                detectTapGestures(onLongPress = { if (!m.deleted) menuMsg = m.id })
                            }
                        )
                    } else if (offer != null) {
                        val later = messages.drop(i + 1)
                        val reply = later.firstOrNull {
                            it.senderId != m.senderId &&
                                (offerAmount(it.text, ACCEPT_PREFIX) == offer || offerAmount(it.text, DECLINE_PREFIX) == offer)
                        }
                        val accepted = reply != null && offerAmount(reply.text, ACCEPT_PREFIX) == offer
                        val declined = reply != null && !accepted
                        val replaced = reply == null && later.any { offerAmount(it.text, OFFER_PREFIX) != null }
                        val soldNow = listing?.status == "sold"
                        OfferCard(
                            amount = offer,
                            mine = mine,
                            accepted = accepted,
                            declined = declined,
                            closed = replaced || (soldNow && !accepted),
                            canRespond = !mine && reply == null && !replaced && !soldNow,
                            onAccept = { sendRaw(ACCEPT_PREFIX + money(offer)) },
                            onDecline = { sendRaw(DECLINE_PREFIX + money(offer)) }
                        )
                    } else {
                    val top = if (groupStart) 26.dp else 8.dp
                    val bottom = if (groupEnd) 26.dp else 8.dp
                    val shape = if (mine) RoundedCornerShape(topStart = 26.dp, topEnd = top, bottomEnd = bottom, bottomStart = 26.dp)
                    else RoundedCornerShape(topStart = top, topEnd = 26.dp, bottomEnd = 26.dp, bottomStart = bottom)
                    Column(
                        Modifier
                            .widthIn(max = 290.dp)
                            .then(
                                if (mine && !m.deleted) Modifier
                                    .shadow(12.dp, shape, ambientColor = Color(0xFFFF6A13).copy(alpha = 0.45f), spotColor = Color(0xFFFF6A13).copy(alpha = 0.55f))
                                    .clip(shape)
                                    .background(BrandBright)
                                else Modifier.card(shape, shadow = false)
                            )
                            .pointerInput(m.id) {
                                detectTapGestures(onLongPress = { if (!m.deleted) menuMsg = m.id })
                            }
                            .padding(horizontal = 18.dp, vertical = 12.dp)
                    ) {
                        if (m.replyTo.isNotBlank() && !m.deleted) {
                            Row(
                                Modifier
                                    .padding(bottom = 6.dp)
                                    .pointerInput(m.replyTo) {
                                        detectTapGestures(onTap = {
                                            val idx = messages.indexOfFirst { it.id == m.replyTo }
                                            if (idx >= 0) chatScope.launch { listState.animateScrollToItem(idx) }
                                        })
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier
                                        .width(3.dp)
                                        .height(30.dp)
                                        .clip(CircleShape)
                                        .background(if (mine) OnBrand.copy(alpha = 0.55f) else Purple)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(
                                        if (m.replyFrom == me.uid) "You" else other,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (mine) OnBrand else Purple
                                    )
                                    Text(
                                        m.replyText,
                                        fontSize = 12.sp,
                                        color = if (mine) OnBrand else TextSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Text(
                            m.text,
                            color = if (m.deleted) TextSecondary else if (mine) OnBrand else TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = if (m.deleted) FontWeight.Normal else FontWeight.Medium,
                            fontStyle = if (m.deleted) FontStyle.Italic else FontStyle.Normal,
                            lineHeight = 22.sp
                        )
                    }
                    }
                    DropdownMenu(expanded = menuMsg == m.id, onDismissRequest = { menuMsg = null }) {
                        DropdownMenuItem(text = { Text("Reply") }, onClick = { replyingTo = m; menuMsg = null })
                        if (imgUrl == null && voice == null && offer == null) {
                            DropdownMenuItem(
                                text = { Text("Copy") },
                                onClick = {
                                    clipboard.setText(AnnotatedString(m.text))
                                    menuMsg = null
                                    toast("Copied")
                                }
                            )
                        }
                        if (mine) {
                            DropdownMenuItem(
                                text = { Text("Delete", color = Danger) },
                                onClick = { deleteTarget = m; menuMsg = null }
                            )
                        }
                    }
                    }
                    if (groupEnd) {
                        Text(
                            java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(t)) +
                                (if (mine && m.id == lastMineId && !m.deleted) (if (otherReadAt >= t) "  \u00B7  Seen" else "  \u00B7  Sent") else ""),
                            fontSize = 11.sp,
                            color = TextSecondary,
                            modifier = Modifier.padding(top = 3.dp, start = 6.dp, end = 6.dp)
                        )
                    }
                }
            }
        }

        val replyTarget = replyingTo
        if (replyTarget != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 6.dp)
                    .card(RoundedCornerShape(18.dp), shadow = false)
                    .padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.width(3.dp).height(32.dp).clip(CircleShape).background(Purple))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(
                        "Replying to " + (if (replyTarget.senderId == me.uid) "yourself" else other),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Purple
                    )
                    Text(
                        previewText(replyTarget.text),
                        fontSize = 13.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    Modifier.size(44.dp).pressScale({ replyingTo = null }, 0.9f),
                    contentAlignment = Alignment.Center
                ) {
                    Text("\u2715", color = TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (text.isEmpty() && !recording) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (iAmBuyer && l != null && l.status != "sold" && l.status != "removed") {
                    item {
                        Text(
                            if (l.kind == Kind.SERVICE || l.kind == Kind.HOUSING) "\uD83D\uDCB0 Offer a price" else "\uD83D\uDCB0 Make an offer",
                            color = OnBrand,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .pressScale({ offerText = ""; offerOpen = true }, 0.95f)
                                .clip(CircleShape)
                                .background(BrandBright)
                                .padding(horizontal = 18.dp, vertical = 12.dp)
                                .wrapContentSize(Alignment.Center)
                        )
                    }
                }
                items(quickReplies) { q -> Chip(q, false) { text = q } }
            }
        }
        val canSend = text.isNotBlank()
        if (recording) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .card(RoundedCornerShape(30.dp))
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(52.dp)
                        .pressScale({ cancelVoice() }, 0.9f)
                        .semantics { contentDescription = "Cancel the recording" },
                    contentAlignment = Alignment.Center
                ) {
                    Text("\u2715", color = TextSecondary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.size(10.dp).clip(CircleShape).background(Danger))
                Text(
                    "Recording  " + clock(recSeconds),
                    modifier = Modifier.weight(1f),
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Box(
                    Modifier
                        .size(52.dp)
                        .pressScale({ sendVoice() }, 0.9f)
                        .clip(RoundedCornerShape(26.dp))
                        .background(BrandBright)
                        .semantics { contentDescription = "Send the voice message" },
                    contentAlignment = Alignment.Center
                ) {
                    LineIcon(2, OnBrand, 24.dp)
                }
            }
        } else Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .card(RoundedCornerShape(30.dp))
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Box(
                Modifier
                    .size(52.dp)
                    .pressScale({ if (!uploading) photoPicker.launch("image/*") }, 0.9f)
                    .semantics { contentDescription = "Send a photo" },
                contentAlignment = Alignment.Center
            ) {
                if (uploading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Purple)
                else LineIcon(3, TextSecondary, 24.dp)
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message") },
                shape = RoundedCornerShape(24.dp),
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = Purple,
                    focusedPlaceholderColor = TextSecondary,
                    unfocusedPlaceholderColor = TextSecondary
                )
            )
            Box(
                Modifier
                    .size(52.dp)
                    .pressScale({ if (canSend) send() else startVoice() }, 0.9f)
                    .shadow(10.dp, RoundedCornerShape(26.dp), ambientColor = Color(0xFFFF6A13).copy(alpha = 0.4f), spotColor = Color(0xFFFF6A13).copy(alpha = 0.5f))
                    .clip(RoundedCornerShape(26.dp))
                    .background(BrandBright)
                    .semantics { contentDescription = "Send" },
                contentAlignment = Alignment.Center
            ) {
                LineIcon(if (canSend) 2 else 4, OnBrand, 24.dp)
            }
        }
    }
}

private fun dayNum(ms: Long): Long = (ms + java.util.TimeZone.getDefault().getOffset(ms)) / 86_400_000L

private fun dayLabel(ms: Long): String {
    val diff = dayNum(System.currentTimeMillis()) - dayNum(ms)
    return when {
        diff <= 0L -> "Today"
        diff == 1L -> "Yesterday"
        else -> java.text.SimpleDateFormat("EEE, d MMM", java.util.Locale.getDefault()).format(java.util.Date(ms))
    }
}

/** Hand-drawn line icons for the chat: 0 = back chevron, 1 = shield, 2 = send arrow. */
@Composable
private fun LineIcon(kind: Int, color: Color, iconSize: androidx.compose.ui.unit.Dp) {
    androidx.compose.foundation.Canvas(Modifier.size(iconSize)) {
        val u = this.size.minDimension / 24f
        val p = androidx.compose.ui.graphics.Path()
        when (kind) {
            0 -> {
                p.moveTo(15f * u, 5f * u); p.lineTo(8f * u, 12f * u); p.lineTo(15f * u, 19f * u)
            }
            1 -> {
                p.moveTo(12f * u, 3f * u); p.lineTo(20f * u, 6f * u); p.lineTo(20f * u, 12f * u)
                p.cubicTo(20f * u, 17f * u, 16f * u, 20f * u, 12f * u, 21f * u)
                p.cubicTo(8f * u, 20f * u, 4f * u, 17f * u, 4f * u, 12f * u)
                p.lineTo(4f * u, 6f * u); p.close()
            }
            4 -> {
                p.addRoundRect(androidx.compose.ui.geometry.RoundRect(9f * u, 3f * u, 15f * u, 14f * u, 3f * u, 3f * u))
                p.moveTo(6f * u, 11f * u); p.cubicTo(6f * u, 17f * u, 18f * u, 17f * u, 18f * u, 11f * u)
                p.moveTo(12f * u, 16f * u); p.lineTo(12f * u, 20f * u)
                p.moveTo(9f * u, 20f * u); p.lineTo(15f * u, 20f * u)
            }
            3 -> {
                p.addRect(androidx.compose.ui.geometry.Rect(3f * u, 5f * u, 21f * u, 19f * u))
                p.moveTo(3f * u, 16f * u); p.lineTo(9f * u, 11f * u); p.lineTo(13f * u, 15f * u)
                p.lineTo(16f * u, 12f * u); p.lineTo(21f * u, 17f * u)
            }
            else -> {
                p.moveTo(4f * u, 12f * u); p.lineTo(20f * u, 4f * u); p.lineTo(14f * u, 20f * u)
                p.lineTo(11f * u, 13f * u); p.close()
            }
        }
        drawPath(
            p, color,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = 2f * u,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round
            )
        )
    }
}

// Offers travel as plain chat messages, so they work with the existing database rules.
private const val OFFER_PREFIX = "\uD83D\uDCB0 Offer: KSh "
private const val ACCEPT_PREFIX = "\u2705 Offer accepted: KSh "
private const val DECLINE_PREFIX = "\u274C Offer declined: KSh "

private fun offerAmount(text: String, prefix: String): Long? =
    if (text.startsWith(prefix)) text.removePrefix(prefix).filter { it.isDigit() }.toLongOrNull() else null

private fun money(n: Long): String = java.text.NumberFormat.getIntegerInstance(java.util.Locale.US).format(n)

@Composable
private fun OfferCard(
    amount: Long,
    mine: Boolean,
    accepted: Boolean,
    declined: Boolean,
    closed: Boolean,
    canRespond: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    Column(
        Modifier
            .widthIn(max = 290.dp)
            .card(RoundedCornerShape(26.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Text(
            if (mine) "Your offer" else "Offer received",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextSecondary
        )
        Text(
            "KSh " + money(amount),
            fontSize = 28.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Purple
        )
        when {
            accepted -> Text("\u2713 Accepted", color = Color(0xFF4ADE80), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 6.dp))
            declined -> Text("Declined", color = TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            closed -> Text("No longer open", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            canRespond -> Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Accept",
                    color = OnBrand,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .pressScale(onAccept, 0.95f)
                        .clip(CircleShape)
                        .background(BrandBright)
                        .padding(horizontal = 22.dp, vertical = 12.dp)
                        .wrapContentSize(Alignment.Center)
                )
                Text(
                    "Decline",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .pressScale(onDecline, 0.95f)
                        .card(CircleShape, shadow = false)
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                        .wrapContentSize(Alignment.Center)
                )
            }
            else -> Text("Waiting for a reply\u2026", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}
