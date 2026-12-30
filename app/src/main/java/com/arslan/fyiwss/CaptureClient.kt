package com.arslan.fyiwss

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import android.util.Log
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.concurrent.thread

/** App-side access to the capture helper, plus saving the result to the gallery. */
object CaptureClient {

    private const val TAG = "FYIWSS"

    @Volatile
    private var service: IScreenCaptureHelper? = null
    private var connection: ServiceConnection? = null

    /** Binds once and reuses the connection. */
    @Synchronized
    private fun connect(context: Context): IScreenCaptureHelper {
        service?.takeIf { it.asBinder().pingBinder() }?.let { return it }
        disconnect(context)
        val connected = CountDownLatch(1)
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                service = IScreenCaptureHelper.Stub.asInterface(binder)
                connected.countDown()
            }

            override fun onServiceDisconnected(name: ComponentName) {
                service = null
            }
        }
        connection = conn
        ShizukuController.bind(context, conn)
        connected.await(8, TimeUnit.SECONDS)
        return service ?: run {
            disconnect(context)
            throw TimeoutException("The capture helper did not start")
        }
    }

    @Synchronized
    private fun disconnect(context: Context, remove: Boolean = false) {
        val conn = connection ?: return
        connection = null
        service = null
        runCatching { ShizukuController.unbind(context, conn, remove) }
    }

    /** Blocks, so never call it on the main thread. Returns what to tell the user, if anything. */
    @Synchronized // one temporary file and one preview at a time
    fun capture(context: Context): String? {
        return try {
            ShizukuController.awaitBinder()
            if (!ShizukuController.running()) return context.getString(R.string.shizuku_not_running)
            if (!ShizukuController.allowed()) return context.getString(R.string.shizuku_permission_missing)
            Log.i(TAG, "snap: connecting")
            val svc = connect(context)
            Log.i(TAG, "snap: connected, capturing")
            // On its own thread so that a stuck helper can be given up on.
            val call = FutureTask { svc.capture() }
            thread { call.run() }
            val pfd = call.get(15, TimeUnit.SECONDS)
            Log.i(TAG, "snap: got pipe, saving")
            // Close the pipe on every path: a leaked read end blocks the helper's writer forever.
            val picture = PreviewActivity.file(context)
            try {
                ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                    picture.outputStream().use { input.copyTo(it) }
                }
                // The system's tool saves it and shows its own preview, so there is nothing left to do.
                val preview = ScreenshotButtons.settings(context).getBoolean("preview", true)
                if (preview && picture.length() > 0 && PreviewActivity.screenshot(context, svc)) return null
                val saved = CapturedImageStore.save(context) { out -> picture.inputStream().use { it.copyTo(out) } }
                Log.i(TAG, "snap: saved ${saved.name}")
            } finally {
                picture.delete()
            }
            context.getString(R.string.screenshot_taken)
                .takeIf { ScreenshotButtons.settings(context).getBoolean("toast", true) }
        } catch (e: TimeoutException) {
            Log.w(TAG, "snap timed out", e)
            disconnect(context, remove = true)
            context.getString(R.string.error_helper_slow)
        } catch (thrown: Exception) {
            val e = (thrown as? ExecutionException)?.cause ?: thrown
            Log.e(TAG, "snap failed", e)
            if (e is RemoteException) disconnect(context)
            val detail = e.message ?: e.javaClass.simpleName
            when {
                // DRM video comes back in a buffer that only the display hardware may read.
                detail.contains("protected buffers") ->
                    context.getString(R.string.error_protected_video)
                detail.contains("did not answer the capture request") ->
                    context.getString(R.string.error_capture_timeout)
                else -> context.getString(R.string.screenshot_failed, detail)
            }
        }
    }
}
