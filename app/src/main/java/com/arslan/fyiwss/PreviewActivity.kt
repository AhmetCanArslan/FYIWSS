package com.arslan.fyiwss

import android.app.Activity
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Log
import android.view.WindowInsets
import android.widget.ImageView
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Shows the capture full screen so the phone's own screenshot tool can photograph it and pop up its
 * usual preview. It must stay opaque: the app behind is then not visible, so Android does not tell it.
 */
class PreviewActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bitmap = BitmapFactory.decodeFile(file(this).path) ?: return finish()
        overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        window.setDecorFitsSystemWindows(false)
        setContentView(ImageView(this).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.FIT_XY
        })
        window.insetsController?.hide(WindowInsets.Type.systemBars())
        current = this
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && current === this) shown.countDown()
    }

    override fun onStop() {
        super.onStop()
        finish()
    }

    override fun onDestroy() {
        if (current === this) current = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var current: PreviewActivity? = null

        @Volatile
        private var shown = CountDownLatch(1)

        fun file(context: Context) = File(context.cacheDir, "capture.jpg")

        /**
         * Blocks. True when the system saved [file] through its own tool. The key is only pressed
         * once the picture is in front, otherwise the protected app itself would be screenshotted.
         */
        fun screenshot(context: Context, helper: IScreenCaptureHelper): Boolean {
            if (context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return false
            shown = CountDownLatch(1)
            return try {
                helper.openPreview(ComponentName(context, PreviewActivity::class.java).flattenToString())
                if (!shown.await(2, TimeUnit.SECONDS)) return false
                Thread.sleep(SETTLE_MS) // lets the app behind stop
                current?.hasWindowFocus() == true && helper.systemScreenshot()
            } catch (e: Exception) {
                Log.w("FYIWSS", "system preview failed", e)
                false
            } finally {
                current?.let { it.runOnUiThread(it::finish) }
            }
        }

        private const val SETTLE_MS = 400L
    }
}
