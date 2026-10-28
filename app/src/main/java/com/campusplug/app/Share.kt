package com.campusplug.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent

/** Shared links look like https://<SHARE_HOST>/l/<listing id>. They open the app (or a preview page). */
const val SHARE_HOST = "campus-plug-f6997.web.app"

fun listingLink(l: Listing): String = "https://$SHARE_HOST/l/${l.id}"

fun shareText(l: Listing): String {
    val sb = StringBuilder()
    sb.append("🛒 ").append(l.title.trim()).append('\n')
    sb.append(if (l.hasPrice) "💰 " else "🎁 ").append(l.priceText()).append(if (l.isSwap && l.swapFor.isNotBlank()) " for " + l.swapFor.trim() else "").append('\n')
    if (l.location.isNotBlank()) sb.append("📍 ").append(l.location.trim()).append('\n')
    sb.append('\n').append(listingLink(l)).append('\n')
    sb.append("\nOn Campus Plug, the student marketplace.")
    return sb.toString()
}

/** Opens WhatsApp straight to its share screen; falls back to the normal share sheet if it is not installed. */
fun shareToWhatsApp(context: Context, l: Listing) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, shareText(l))
    }
    Track.event("listing_shared", "via" to "whatsapp", "category" to l.category)
    try {
        context.startActivity(Intent(send).setPackage("com.whatsapp"))
    } catch (e: ActivityNotFoundException) {
        context.startActivity(Intent.createChooser(send, "Share listing"))
    }
}

/** The normal Android share sheet (any app). */
fun shareAnywhere(context: Context, l: Listing) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, shareText(l))
    }
    Track.event("listing_shared", "via" to "other", "category" to l.category)
    context.startActivity(Intent.createChooser(send, "Share listing"))
}
