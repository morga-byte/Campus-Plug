package com.campusplug.app

import com.google.firebase.firestore.DocumentSnapshot

data class Listing(
    val id: String,
    val title: String,
    val price: Double,
    val category: String,
    val description: String,
    val location: String,
    val sellerId: String,
    val sellerName: String,
    val status: String,
    val createdAt: Long,
    val imageUrls: List<String> = emptyList(),
    val featured: Boolean = false,
    val featuredUntil: Long = 0L
)

/** Featured, and not past its end date (no end date means it stays featured). */
val Listing.isFeatured: Boolean
    get() = featured && (featuredUntil == 0L || featuredUntil > System.currentTimeMillis())

data class Conversation(
    val id: String,
    val listingId: String,
    val listingTitle: String,
    val sellerId: String,
    val sellerName: String,
    val buyerId: String,
    val buyerName: String,
    val lastMessage: String = "",
    val lastSenderId: String = "",
    val lastMessageAt: Long = 0L
) {
    fun otherName(myUid: String) = if (myUid == sellerId) buyerName else sellerName
    fun otherId(myUid: String) = if (myUid == sellerId) buyerId else sellerId
}

data class ChatMessage(val id: String, val senderId: String, val text: String, val createdAt: Long)

val CATEGORIES = listOf(
    "Electronics", "Phones", "Clothes & Shoes", "Books & Notes", "Gaming",
    "Furniture", "Food", "Services", "Accommodation", "Other"
)

val CAMPUSES = listOf(
    "University of Nairobi", "Kenyatta University",
    "Jomo Kenyatta University of Agriculture and Technology", "Moi University",
    "Egerton University", "Maseno University", "Technical University of Kenya",
    "Dedan Kimathi University of Technology", "Strathmore University",
    "United States International University - Africa", "Mount Kenya University",
    "Karatina University", "Kisii University",
    "Masinde Muliro University of Science and Technology",
    "Technical University of Mombasa", "University of Eldoret", "Pwani University",
    "Chuka University", "Meru University of Science and Technology",
    "South Eastern Kenya University", "Laikipia University", "Kabarak University",
    "Daystar University", "Catholic University of Eastern Africa",
    "Africa International University", "Kenya Methodist University", "Riara University",
    "Zetech University", "Amref International University", "KCA University",
    "Co-operative University of Kenya", "Multimedia University of Kenya",
    "University of Embu", "Murang'a University of Technology",
    "Kaimosi Friends University", "Rongo University", "Taita Taveta University",
    "Tom Mboya University", "Kirinyaga University", "Garissa University",
    "Alupe University", "Bomet University College", "Tharaka University",
    "KAG East University", "Other"
)

private val ESTIMATE = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

fun DocumentSnapshot.millis(field: String): Long =
    getTimestamp(field, ESTIMATE)?.toDate()?.time ?: 0L

fun DocumentSnapshot.toListing() = Listing(
    id = id,
    title = getString("title") ?: "",
    price = getDouble("price") ?: 0.0,
    category = getString("category") ?: "",
    description = getString("description") ?: "",
    location = getString("location") ?: "",
    sellerId = getString("sellerId") ?: "",
    sellerName = getString("sellerName") ?: "Student",
    status = getString("status") ?: "active",
    createdAt = millis("createdAt"),
    imageUrls = (get("imageUrls") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
    featured = getBoolean("featured") ?: false,
    featuredUntil = try { millis("featuredUntil") } catch (e: Exception) { 0L }
)

fun DocumentSnapshot.toConversation() = Conversation(
    id = id,
    listingId = getString("listingId") ?: "",
    listingTitle = getString("listingTitle") ?: "",
    sellerId = getString("sellerId") ?: "",
    sellerName = getString("sellerName") ?: "Student",
    buyerId = getString("buyerId") ?: "",
    buyerName = getString("buyerName") ?: "Student",
    lastMessage = getString("lastMessage") ?: "",
    lastSenderId = getString("lastSenderId") ?: "",
    lastMessageAt = millis("lastMessageAt")
)
