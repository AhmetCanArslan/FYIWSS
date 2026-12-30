package com.arslan.fyiwss

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The capture helper runs inside Shizuku as the shell user. */
internal object ShizukuController {

    fun running(): Boolean = Shizuku.pingBinder()

    /** A process just started for a broadcast gets Shizuku's binder only a moment later. */
    fun awaitBinder() {
        val received = CountDownLatch(1)
        val listener = Shizuku.OnBinderReceivedListener { received.countDown() }
        Shizuku.addBinderReceivedListenerSticky(listener)
        try {
            received.await(3, TimeUnit.SECONDS)
        } finally {
            Shizuku.removeBinderReceivedListener(listener)
        }
    }

    fun allowed(): Boolean = Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED

    private fun args(context: Context) =
        Shizuku.UserServiceArgs(ComponentName(context.packageName, ScreenCaptureService::class.java.name))
            .daemon(false).processNameSuffix("capture").version(ScreenCaptureService.HELPER_VERSION)

    fun bind(context: Context, connection: ServiceConnection) = Shizuku.bindUserService(args(context), connection)

    /** With [remove] the helper process ends. */
    fun unbind(context: Context, connection: ServiceConnection, remove: Boolean) =
        Shizuku.unbindUserService(args(context), connection, remove)

}
