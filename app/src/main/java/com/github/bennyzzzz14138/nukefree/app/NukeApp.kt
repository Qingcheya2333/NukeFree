package com.github.bennyzzzz14138.nukefree.app

import android.app.Application
import com.github.bennyzzzz14138.nukefree.ConfigBus

class NukeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ConfigBus.init()
    }
}
