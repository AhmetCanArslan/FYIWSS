package com.arslan.fyiwss

import android.app.Application

class FyiwssApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Shizuku wakes this process when it starts, so the buttons are taken over again after a reboot.
        ShizukuController.Listener { ScreenshotButtons.sync(this) }.add()
    }
}
