package io.github.khaliltabbal.tabbalia

import android.app.Application

class TabbaliaApp : Application() {
    val reminders by lazy { Reminders(this) }

    override fun onCreate() {
        super.onCreate()
        AlarmNotification.createChannel(this)
        TravelNotification.createChannel(this)
        MissedNotification.createChannel(this)
    }
}
