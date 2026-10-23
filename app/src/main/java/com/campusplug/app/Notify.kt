package com.campusplug.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** What the app is doing right now, so we don't notify about a chat you are already looking at. */
object AppState {
    @Volatile var foreground: Boolean = false
    @Volatile var openChatId: String? = null
    /** True while an account is being deleted, so nothing writes the profile back. */
    @Volatile var deleting: Boolean = false
}

/** Set when you tap a notification; the app opens that chat as soon as the chat list is loaded. */
object Nav {
    var pendingChat by mutableStateOf<String?>(null)
    var pendingListing by mutableStateOf<String?>(null)
}

object Prefs {
    private fun p(c: Context) = c.getSharedPreferences("cp", Context.MODE_PRIVATE)
    fun notifyEnabled(c: Context): Boolean = p(c).getBoolean("notify", true)
    fun setNotify(c: Context, on: Boolean) { p(c).edit().putBoolean("notify", on).apply() }
    fun askedPermission(c: Context): Boolean = p(c).getBoolean("asked_notif", false)
    fun setAskedPermission(c: Context) { p(c).edit().putBoolean("asked_notif", true).apply() }
}

private const val CHANNEL_MESSAGES = "messages"

fun canNotify(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= 33) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    } else {
        true
    }

/** One notification per chat. Posting again for the same chat updates it instead of stacking. */
fun showMessageNotification(context: Context, convoId: String, title: String, body: String, listingTitle: String) {
    if (!Prefs.notifyEnabled(context) || !canNotify(context)) return

    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= 26) {
        val channel = NotificationChannel(CHANNEL_MESSAGES, "Messages", NotificationManager.IMPORTANCE_HIGH)
        channel.description = "New chat messages"
        manager.createNotificationChannel(channel)
    }

    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra("openChat", convoId)
    }
    val pending = PendingIntent.getActivity(
        context,
        convoId.hashCode(),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
        .setSmallIcon(R.drawable.ic_stat_cp)
        .setContentTitle(title)
        .setContentText(body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setSubText(listingTitle)
        .setColor(0xFFFF6A13.toInt())
        .setAutoCancel(true)
        .setOnlyAlertOnce(true)
        .setCategory(NotificationCompat.CATEGORY_MESSAGE)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setContentIntent(pending)
        .build()

    NotificationManagerCompat.from(context).notify(convoId.hashCode(), notification)
}

private const val CHANNEL_DEALS = "deals"

/** "Price dropped" notification. Tapping it opens the listing through its share link. */
fun showPriceDropNotification(context: Context, listingId: String, title: String, body: String) {
    if (!Prefs.notifyEnabled(context) || !canNotify(context)) return

    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (Build.VERSION.SDK_INT >= 26) {
        val channel = NotificationChannel(CHANNEL_DEALS, "Price drops", NotificationManager.IMPORTANCE_DEFAULT)
        channel.description = "When something you saved gets cheaper"
        manager.createNotificationChannel(channel)
    }

    val intent = Intent(
        Intent.ACTION_VIEW,
        android.net.Uri.parse("https://" + SHARE_HOST + "/l/" + listingId),
        context,
        MainActivity::class.java
    ).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }
    val pending = PendingIntent.getActivity(
        context,
        listingId.hashCode(),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val notification = NotificationCompat.Builder(context, CHANNEL_DEALS)
        .setSmallIcon(R.drawable.ic_stat_cp)
        .setContentTitle(title)
        .setContentText(body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setColor(0xFFFF6A13.toInt())
        .setAutoCancel(true)
        .setCategory(NotificationCompat.CATEGORY_PROMO)
        .setContentIntent(pending)
        .build()

    NotificationManagerCompat.from(context).notify(listingId.hashCode(), notification)
}
