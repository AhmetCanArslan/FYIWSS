package com.arslan.fyiwss

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private val shizuku = ShizukuController.Listener { runOnUiThread(::render) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.main)
        // For the toasts after a capture; does nothing once granted.
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        findViewById<Switch>(R.id.buttons).apply {
            isChecked = ScreenshotButtons.isOn(context)
            setOnCheckedChangeListener { _, on ->
                ScreenshotButtons.setOn(context, on)
                render()
            }
        }
        findViewById<Switch>(R.id.preview).apply {
            val settings = ScreenshotButtons.settings(context)
            isChecked = settings.getBoolean("preview", true)
            setOnCheckedChangeListener { _, on -> settings.edit().putBoolean("preview", on).apply() }
        }
        findViewById<Switch>(R.id.toast).apply {
            val settings = ScreenshotButtons.settings(context)
            isChecked = settings.getBoolean("toast", true)
            setOnCheckedChangeListener { _, on -> settings.edit().putBoolean("toast", on).apply() }
        }
        findViewById<Button>(R.id.copy).setOnClickListener {
            val command = getString(R.string.adb_command)
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("adb", command))
        }
        link(R.id.github, "https://github.com/AhmetCanArslan/FYIWSS")
        link(R.id.coffee, "https://buymeacoffee.com/ahmetcanarslan")
        ScreenshotButtons.onChange = ::render
        shizuku.add()
    }

    override fun onResume() {
        super.onResume()
        // Try again: whoever held the buttons may have let go.
        if (ScreenshotButtons.failed) ScreenshotButtons.sync(this)
        render() // Shizuku may have been installed meanwhile
    }

    override fun onDestroy() {
        shizuku.remove()
        ScreenshotButtons.onChange = null
        super.onDestroy()
    }

    private fun link(button: Int, url: String) =
        findViewById<Button>(button).setOnClickListener {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } // no browser
        }

    private fun render() {
        val openShizuku = { runCatching { startActivity(ShizukuController.openIntent(this)) }; Unit }
        when {
            !ShizukuController.installed(this) -> show(R.string.install_shizuku, R.string.get_shizuku, openShizuku)
            !ShizukuController.running() -> show(R.string.start_shizuku, R.string.open_shizuku, openShizuku)
            !ShizukuController.allowed() -> show(R.string.allow_in_shizuku, R.string.allow, ShizukuController::requestPermission)
            else -> show(R.string.ready)
        }
        findViewById<View>(R.id.buttons).isEnabled = ShizukuController.running() && ShizukuController.allowed()
        findViewById<View>(R.id.buttons_failed).visibility =
            if (ScreenshotButtons.isOn(this) && ScreenshotButtons.failed) View.VISIBLE else View.GONE
    }

    private fun show(status: Int, action: Int? = null, onClick: () -> Unit = {}) {
        findViewById<TextView>(R.id.status).setText(status)
        findViewById<Button>(R.id.action).apply {
            visibility = if (action == null) View.GONE else View.VISIBLE
            action?.let(::setText)
            setOnClickListener { onClick() }
        }
    }
}
