package dev.opencallrecorder

import android.app.Application
import dev.opencallrecorder.data.Prefs
import dev.opencallrecorder.data.Store
import dev.opencallrecorder.sync.Sync
import dev.opencallrecorder.sync.SyncPrefs
import dev.opencallrecorder.update.Updates

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        SyncPrefs.init(this)
        Store.init(this)
        Notifications.createChannels(this)
        Sync.init(this)
        Updates.schedule(this)
        RecordWidget.refresh(this)
    }
}
