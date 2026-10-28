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
    val featuredUntil: Long = 0L,
    /** When an admin last tapped Feature. The newest one is shown first on Home. */
    val featuredAt: Long = 0L,
    /** Price before the latest drop, and when it dropped. */
    val oldPrice: Double = 0.0,
    val priceDroppedAt: Long = 0L,
    /** When the item sold and who bought it (if the seller said). */
    val soldAt: Long = 0L,
    val soldTo: String = "",
    /** Counters the app bumps when students open or save the listing. */
    val views: Int = 0,
    val saves: Int = 0,
    /** Services: the provider is not taking new requests for now. */
    val paused: Boolean = false,
    /** "per hour", "per month" ... for services and rooms. */
    val priceUnit: String = "",
    val sellerCampus: String = "",
    val quantity: Int = 1,
    /** "sell" (default), "free" (given away) or "swap" (traded for something). */
    val dealType: String = DEAL_SELL,
    /** Swap: what the owner would like in return. */
    val swapFor: String = ""
)

/** Featured, and not past its end date (no end date means it stays featured). */
val Listing.isFeatured: Boolean
    get() = featured && (featuredUntil == 0L || featuredUntil > System.currentTimeMillis())

/** Categories where counting makes no sense (you can't have "5 haircuts in stock"), so no stock number is asked for or shown. */
val NO_STOCK_CATEGORIES = setOf("Services")

val Listing.hasStock: Boolean
    get() = category !in NO_STOCK_CATEGORIES

/** Rooms are "available", goods are "in stock". */
fun stockLabel(category: String, n: Int): String =
    if (category == "Accommodation") "$n available" else "$n in stock"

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
    val lastMessageAt: Long = 0L,
    val lastReadAt: Long = 0L,
    /** Services: when the provider marked the job done. */
    val completedAt: Long = 0L
) {
    fun isUnread(me: String): Boolean =
        lastMessage.isNotBlank() && lastSenderId.isNotBlank() && lastSenderId != me && lastMessageAt > lastReadAt
    fun otherName(myUid: String) = if (myUid == sellerId) buyerName else sellerName
    fun otherId(myUid: String) = if (myUid == sellerId) buyerId else sellerId
}

data class ChatMessage(val id: String, val senderId: String, val text: String, val createdAt: Long)

const val DEAL_SELL = "sell"
const val DEAL_FREE = "free"
const val DEAL_SWAP = "swap"

val Listing.isFree: Boolean get() = dealType == DEAL_FREE
val Listing.isSwap: Boolean get() = dealType == DEAL_SWAP
/** Free and swap listings carry no price, so offers and price changes do not apply. */
val Listing.hasPrice: Boolean get() = !isFree && !isSwap

val SPOTS = listOf("Main gate", "Library", "Cafeteria", "Student centre")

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
    // A service is never "sold": an old sold flag on a service is ignored, so it shows as available again.
    status = (getString("status") ?: "active").let { st -> if (st == "sold" && getString("category") == "Services") "active" else st },
    createdAt = millis("createdAt"),
    imageUrls = (get("imageUrls") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
    featured = getBoolean("featured") ?: false,
    featuredUntil = try { millis("featuredUntil") } catch (e: Exception) { 0L },
    featuredAt = try { millis("featuredAt") } catch (e: Exception) { 0L },
    oldPrice = try { getDouble("oldPrice") ?: 0.0 } catch (e: Exception) { 0.0 },
    priceDroppedAt = try { millis("priceDroppedAt") } catch (e: Exception) { 0L },
    soldAt = try { millis("soldAt") } catch (e: Exception) { 0L },
    soldTo = try { getString("soldTo") ?: "" } catch (e: Exception) { "" },
    views = try { (getLong("views") ?: 0L).toInt() } catch (e: Exception) { 0 },
    saves = try { (getLong("saves") ?: 0L).toInt() } catch (e: Exception) { 0 },
    paused = getBoolean("paused") ?: false,
    priceUnit = getString("priceUnit") ?: "",
    sellerCampus = getString("sellerUniversityId") ?: "",
    quantity = (getLong("quantity") ?: 1L).toInt().let { q -> if (getString("category") == "Services") 1 else q },
    dealType = (getString("dealType") ?: DEAL_SELL).let { if (it == DEAL_FREE || it == DEAL_SWAP) it else DEAL_SELL },
    swapFor = getString("swapFor") ?: ""
)

fun DocumentSnapshot.toConversation(myUid: String = "") = Conversation(
    id = id,
    listingId = getString("listingId") ?: "",
    listingTitle = getString("listingTitle") ?: "",
    sellerId = getString("sellerId") ?: "",
    sellerName = getString("sellerName") ?: "Student",
    buyerId = getString("buyerId") ?: "",
    buyerName = getString("buyerName") ?: "Student",
    lastMessage = getString("lastMessage") ?: "",
    lastSenderId = getString("lastSenderId") ?: "",
    lastMessageAt = millis("lastMessageAt"),
    lastReadAt = if (myUid.isBlank()) 0L else try { millis("reads.$myUid") } catch (e: Exception) { 0L },
    completedAt = try { millis("completedAt") } catch (e: Exception) { 0L }
)
