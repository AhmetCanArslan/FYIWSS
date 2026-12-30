package com.arslan.fyiwss

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The capture helper runs inside Shizuku as the shell user. */
internal object ShizukuController {

    private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    // Defined by the Shizuku manager app. Forks must keep it for client apps to work, so it finds
    // the official app and any fork alike, without relying on a package name.
    private const val SHIZUKU_API_PERMISSION = "moe.shizuku.manager.permission.API_V23"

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

    fun requestPermission() = Shizuku.requestPermission(0)

    /** [changed] runs whenever Shizuku starts, stops or answers a permission request. */
    class Listener(changed: () -> Unit) {
        private val received = Shizuku.OnBinderReceivedListener { changed() }
        private val dead = Shizuku.OnBinderDeadListener { changed() }
        private val permission = Shizuku.OnRequestPermissionResultListener { _, _ -> changed() }

        fun add() {
            Shizuku.addBinderReceivedListenerSticky(received)
            Shizuku.addBinderDeadListener(dead)
            Shizuku.addRequestPermissionResultListener(permission)
        }

        fun remove() {
            Shizuku.removeBinderReceivedListener(received)
            Shizuku.removeBinderDeadListener(dead)
            Shizuku.removeRequestPermissionResultListener(permission)
        }
    }

    private fun args(context: Context) =
        Shizuku.UserServiceArgs(ComponentName(context.packageName, ScreenCaptureService::class.java.name))
            .daemon(false).processNameSuffix("capture").version(ScreenCaptureService.HELPER_VERSION)

    fun bind(context: Context, connection: ServiceConnection) = Shizuku.bindUserService(args(context), connection)

    /** With [remove] the helper process ends. */
    fun unbind(context: Context, connection: ServiceConnection, remove: Boolean) =
        Shizuku.unbindUserService(args(context), connection, remove)

    // A daemon: it keeps running after the app's own process is gone.
    private fun buttonArgs(context: Context) =
        Shizuku.UserServiceArgs(ComponentName(context.packageName, ScreenshotButtonService::class.java.name))
            .daemon(true).processNameSuffix("buttons").version(ScreenshotButtonService.VERSION)

    fun bindButtons(context: Context, connection: ServiceConnection) =
        Shizuku.bindUserService(buttonArgs(context), connection)

    fun unbindButtons(context: Context, connection: ServiceConnection) =
        Shizuku.unbindUserService(buttonArgs(context), connection, true)

    /** Package of the installed Shizuku app (official or a fork), or null if none is installed. */
    private fun manager(context: Context): String? =
        runCatching { context.packageManager.getPermissionInfo(SHIZUKU_API_PERMISSION, 0).packageName }.getOrNull()

    /** True when a Shizuku app is installed, or a Shizuku service without an app (Sui) is running. */
    fun installed(context: Context): Boolean = manager(context) != null || running()

    /** Opens the Shizuku app, or the official one's Play Store page when none is installed. */
    fun openIntent(context: Context): Intent =
        (manager(context)?.let { context.packageManager.getLaunchIntentForPackage(it) }
            ?: Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$SHIZUKU_PACKAGE")))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
