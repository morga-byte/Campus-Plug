package com.campusplug.app

import android.os.Bundle
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics

/**
 * Small wrapper so the rest of the app never touches Analytics/Crashlytics directly.
 * Rule: only opaque IDs and coarse labels (category, campus). Never names, emails,
 * phone numbers, message text or listing titles.
 */
object Track {
    private fun analytics() = FirebaseAnalytics.getInstance(FirebaseApp.getInstance().applicationContext)

    /** Call once the person is signed in. Uses the Firebase uid, which is not personal data. */
    fun identify(uid: String, campus: String?) {
        try {
            analytics().setUserId(uid)
            if (!campus.isNullOrBlank()) analytics().setUserProperty("campus", campus.take(36))
            FirebaseCrashlytics.getInstance().setUserId(uid)
        } catch (_: Exception) {
            // Analytics must never crash the app.
        }
    }

    fun event(name: String, vararg params: Pair<String, String>) {
        try {
            val b = Bundle()
            for ((k, v) in params) b.putString(k, v.take(100))
            analytics().logEvent(name, b)
        } catch (_: Exception) {
            // Analytics must never crash the app.
        }
    }

    /** Records a handled problem so it shows up in Crashlytics as a non-fatal. */
    fun problem(where: String, t: Throwable) {
        try {
            FirebaseCrashlytics.getInstance().log(where)
            FirebaseCrashlytics.getInstance().recordException(t)
        } catch (_: Exception) {
            // Analytics must never crash the app.
        }
    }
}
