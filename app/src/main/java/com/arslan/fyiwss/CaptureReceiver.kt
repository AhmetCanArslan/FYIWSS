package com.arslan.fyiwss

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kotlin.concurrent.thread

/**
 * `adb shell am broadcast -n com.arslan.fyiwss/.CaptureReceiver`
 * The manifest requires DUMP, which the shell holds and apps cannot get, so only adb can fire it.
 */
class CaptureReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        thread {
            val message = CaptureClient.capture(app)
            Handler(Looper.getMainLooper()).post {
                message?.let { Toast.makeText(app, it, Toast.LENGTH_SHORT).show() }
                pending.finish()
            }
        }
    }
}
