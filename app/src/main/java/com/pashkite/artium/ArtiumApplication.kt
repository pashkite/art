package com.pashkite.artium

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class ArtiumApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // A crash is kept on the device and explained at the next launch (no crash service, no network).
        CrashLog.install(this, BuildConfig.VERSION_NAME)
    }
}
