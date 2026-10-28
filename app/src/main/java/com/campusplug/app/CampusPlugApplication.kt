package com.campusplug.app

import android.app.Application
import com.google.firebase.FirebaseApp

class CampusPlugApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        FirebaseApp.initializeApp(this)
        installAppCheck()
    }
}
