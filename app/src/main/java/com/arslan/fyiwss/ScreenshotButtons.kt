package com.arslan.fyiwss

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/** The in-app switch for [ScreenshotButtonService]. */
internal object ScreenshotButtons : ServiceConnection {

    /** True once the service ended by itself: it could not take the buttons, or lost them. */
    var failed = false
        private set(value) {
            field = value
            onChange?.invoke()
        }

    /** The open screen, told when [failed] changes. */
    var onChange: (() -> Unit)? = null

    fun settings(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun isOn(context: Context) = settings(context).getBoolean("chord", true)

    fun setOn(context: Context, on: Boolean) {
        settings(context).edit().putBoolean("chord", on).apply()
        sync(context)
    }

    /** Starts or stops the service to match the switch. Safe to call when nothing changed. */
    fun sync(context: Context) {
        if (!ShizukuController.running() || !ShizukuController.allowed()) return
        if (isOn(context)) ShizukuController.bindButtons(context, this) else ShizukuController.unbindButtons(context, this)
    }

    override fun onServiceConnected(name: ComponentName, binder: IBinder) {
        // It tries for about 10 s to take the buttons and ends if it can't, so ask again after that.
        Handler(Looper.getMainLooper()).postDelayed({ if (binder.pingBinder()) failed = false }, 15_000)
    }

    override fun onServiceDisconnected(name: ComponentName) {
        failed = true
    }
}
