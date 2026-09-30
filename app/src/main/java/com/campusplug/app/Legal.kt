package com.campusplug.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

// Filled in by update.sh. Change LEGAL_URL later with the sed command from the setup notes.
const val CONTACT_EMAIL = "Mwanyama169@gmail.com"
const val LEGAL_URL = "https://morga-byte.github.io/campusplug-legal"

fun openLegal(context: Context, page: String) {
    if (LEGAL_URL.isBlank()) {
        Toast.makeText(context, "The policy link isn't set up yet.", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(LEGAL_URL.trimEnd('/') + "/" + page))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (e: Exception) {
        Toast.makeText(context, "Couldn't open the page.", Toast.LENGTH_SHORT).show()
    }
}
