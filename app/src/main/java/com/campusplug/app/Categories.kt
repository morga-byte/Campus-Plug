package com.campusplug.app

/**
 * What kind of thing a category sells. The kind decides how a listing behaves:
 *  - GOODS: one-off items. They have stock and can be sold.
 *  - FOOD: goods that are made again, so "sold out" and restock instead of "sold".
 *  - SERVICE: an ongoing offer (laundry, braids, tutoring). It is never sold, many
 *    customers can ask, and the provider can pause it when they are fully booked.
 *  - HOUSING: rooms. They are "available" until "taken".
 */
enum class Kind { GOODS, FOOD, SERVICE, HOUSING }

fun kindOf(category: String): Kind = when (category) {
    "Services" -> Kind.SERVICE
    "Accommodation" -> Kind.HOUSING
    "Food" -> Kind.FOOD
    else -> Kind.GOODS
}

val Listing.kind: Kind get() = kindOf(category)
val Listing.isService: Boolean get() = kind == Kind.SERVICE

/** The word shown when none are left. */
fun closedWord(category: String): String = when (kindOf(category)) {
    Kind.HOUSING -> "Taken"
    Kind.FOOD -> "Sold out"
    else -> "Sold"
}

/** Button text for the seller to close a listing. Services have no such button. */
fun closeActionLabel(category: String, all: Boolean = false): String = when (kindOf(category)) {
    Kind.HOUSING -> if (all) "Mark all taken" else "Mark as taken"
    Kind.FOOD -> if (all) "Mark all sold out" else "Mark as sold out"
    else -> if (all) "Mark all sold" else "Mark as sold"
}

/** How the price is counted. Goods have no unit. */
fun unitOptions(category: String): List<String> = when (kindOf(category)) {
    Kind.SERVICE -> listOf("per job", "per hour", "per session", "per day")
    Kind.HOUSING -> listOf("per month", "per semester", "per night")
    else -> emptyList()
}

fun defaultUnit(category: String): String = unitOptions(category).firstOrNull() ?: ""

private fun shortUnit(unit: String): String = when (unit) {
    "per job" -> "/job"
    "per hour" -> "/hr"
    "per session" -> "/session"
    "per day" -> "/day"
    "per month" -> "/mo"
    "per semester" -> "/sem"
    "per night" -> "/night"
    else -> ""
}

/** "KSh 500 per hour", or "KSh 500/hr" when space is tight. */
fun Listing.priceText(short: Boolean = false): String = when {
    isFree -> "Free"
    isSwap -> "Swap"
    else -> priceTextRaw(short)
}

private fun Listing.priceTextRaw(short: Boolean): String =
    formatPrice(price) + when {
        priceUnit.isBlank() -> ""
        short -> shortUnit(priceUnit)
        else -> " " + priceUnit
    }

/** Safety advice that fits what is being bought. */
fun safetyText(category: String): String = when (kindOf(category)) {
    Kind.SERVICE -> "Agree on the job and the price in chat first. Pay when the work is done."
    Kind.HOUSING -> "Visit the place before you pay any deposit. Never send money to someone you haven't met."
    else -> "Meet in a public place on campus. Check the item first and pay only when you have it."
}

fun safetyShort(category: String): String = when (kindOf(category)) {
    Kind.SERVICE -> "Agree on the job and price here. Pay when the work is done."
    Kind.HOUSING -> "Visit the place before paying any deposit."
    else -> "Meet in a public spot like the Library. Pay on pickup."
}

/** Short badge text for the deal type, or null for a normal sale. */
fun Listing.dealBadge(): String? = when {
    isFree -> "\uD83C\uDF81 Free"
    isSwap -> "\uD83D\uDD04 Swap"
    else -> null
}

/** Only everyday goods can be given away or swapped. */
fun canGiveOrSwap(category: String): Boolean = kindOf(category) == Kind.GOODS
