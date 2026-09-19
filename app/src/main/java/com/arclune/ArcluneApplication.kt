package com.arclune

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class ArcluneApplication : Application() {

    override fun onCreate() {
        super.onCreate()
    }
}
