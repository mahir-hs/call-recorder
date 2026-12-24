package dev.opencallrecorder

import android.app.Application
import dev.opencallrecorder.data.Prefs
import dev.opencallrecorder.data.Store

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Store.init(this)
        Notifications.createChannels(this)
    }
}
