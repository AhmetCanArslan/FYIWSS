package com.arslan.fyiwss

import android.content.Context
import android.hardware.input.InputManager
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.MessageQueue.OnFileDescriptorEventListener.EVENT_INPUT
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.system.Os
import android.util.Log
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import java.io.File
import java.io.FileDescriptor
import java.io.Writer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.system.exitProcess
import org.json.JSONObject

/**
 * Takes Power + Volume down over from the system. Runs as the shell user in a Shizuku process of
 * its own that outlives the app and sleeps in the kernel until a button is pressed.
 *
 * It holds the power button, so it never carries on after an error: when the process ends, the
 * kernel gives the buttons back to Android.
 */
class ScreenshotButtonService(private val context: Context) : Binder() {

    private val thread = HandlerThread("screenshot-buttons", Process.THREAD_PRIORITY_URGENT_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private val power = context.getSystemService(PowerManager::class.java)
    private val input = context.getSystemService(InputManager::class.java)
    private val inject = InputManager::class.java.getMethod("injectInputEvent", InputEvent::class.java, Int::class.java)
    private val sent = HashMap<Int, KeyEvent>()
    private val chord = ScreenshotChord(power::isInteractive, ::send, ::capture)
    private val timeout = Runnable {
        orExit {
            chord.onTimeout(SystemClock.uptimeMillis())
            schedule()
        }
    }

    init {
        handler.post { orExit { grab(attempts = 20) } }
    }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == SHIZUKU_DESTROY) exitProcess(0)
        return super.onTransact(code, data, reply, flags)
    }

    private fun grab(attempts: Int) {
        val listing = ProcessBuilder("getevent", "-p").redirectErrorStream(true).start().inputStream.bufferedReader().readText()
        val devices = ScreenshotChord.buttonDevices(listing)
        if (devices == null) {
            check(attempts > 0) { "no usable power and volume buttons" }
            handler.postDelayed({ orExit { grab(attempts - 1) } }, 500)
            return
        }
        val ioctl = Os::class.java.getMethod("ioctlInt", FileDescriptor::class.java, Int::class.java)
        for (device in devices) {
            val fd = ParcelFileDescriptor.open(File(device.path), ParcelFileDescriptor.MODE_READ_ONLY)
            ioctl.invoke(null, fd.fileDescriptor, EVIOCGRAB) // fails when another app holds the button
            val others = if (device.others.isEmpty()) null else openTwin(device)
            // The lambda keeps fd open: closing it would give the button back.
            thread.looper.queue.addOnFileDescriptorEventListener(fd.fileDescriptor, EVENT_INPUT) { _, _ ->
                orExit { read(fd, others) }
                EVENT_INPUT
            }
        }
        Log.i(TAG, "buttons: holding ${devices.map { it.path }}")
    }

    /**
     * A virtual device for the other keys of a grabbed one. It has the same name, so that Android
     * uses the same key layout for it, and is gone when this process ends.
     */
    private fun openTwin(device: ScreenshotChord.Companion.Device): Writer {
        val process = ProcessBuilder("uinput", "-").redirectErrorStream(true).redirectOutput(File("/dev/null")).start()
        // Android 14 only knows usb and bluetooth, whose keys also wake the screen.
        val bus = if (Build.VERSION.SDK_INT > Build.VERSION_CODES.UPSIDE_DOWN_CAKE) "host" else "usb"
        return process.outputStream.writer().apply {
            // 100 and 101 are UI_SET_EVBIT and UI_SET_KEYBIT.
            write(
                """{"id":1,"command":"register","name":${JSONObject.quote(device.name)},"vid":0,"pid":0,"bus":"$bus",""" +
                    """"configuration":[{"type":100,"data":[$EV_KEY]},{"type":101,"data":${device.others}}]}""" + "\n",
            )
            flush()
        }
    }

    private fun read(fd: ParcelFileDescriptor, others: Writer?) {
        val buffer = ByteBuffer.allocate(EVENT_SIZE * 64).order(ByteOrder.nativeOrder())
        val size = Os.read(fd.fileDescriptor, buffer.array(), 0, buffer.capacity())
        check(size > 0) { "button device is gone" }
        for (at in 0 until size step EVENT_SIZE) {
            if (buffer.getShort(at + TIME_SIZE).toInt() != EV_KEY) continue
            val code = buffer.getShort(at + TIME_SIZE + 2).toInt()
            val value = buffer.getInt(at + TIME_SIZE + 4)
            if (code in KEY_CODES) {
                chord.onKey(code, value, SystemClock.uptimeMillis())
            } else {
                others?.write("""{"id":1,"command":"inject","events":[$EV_KEY,$code,$value,0,0,0]}""" + "\n")
                others?.flush()
            }
        }
        schedule()
    }

    private fun schedule() {
        handler.removeCallbacks(timeout)
        chord.due?.let { handler.postAtTime(timeout, it) }
    }

    private fun send(code: Int, value: Int) {
        val now = SystemClock.uptimeMillis()
        val event = when (value) {
            ScreenshotChord.DOWN -> KeyEvent(
                now, now, KeyEvent.ACTION_DOWN, KEY_CODES.getValue(code), 0, 0,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD,
            )
            ScreenshotChord.REPEAT -> sent.getValue(code).let { KeyEvent.changeTimeRepeat(it, now, it.repeatCount + 1) }
            else -> KeyEvent.changeTimeRepeat(KeyEvent.changeAction(sent.getValue(code), KeyEvent.ACTION_UP), now, 0)
        }
        sent[code] = event
        inject.invoke(input, event, INJECT_ASYNC)
    }

    /** The app may not be running, so it is started the same way adb does it. */
    private fun capture() {
        ProcessBuilder(
            "cmd", "activity", "broadcast", "--receiver-foreground", "-n",
            "${context.packageName}/${CaptureReceiver::class.java.name}",
        ).redirectErrorStream(true).redirectOutput(File("/dev/null")).start()
    }

    private fun orExit(block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            Log.e(TAG, "buttons: giving them back", e)
            exitProcess(1)
        }
    }

    companion object {
        /** Raise it when this class or [ScreenshotChord] changes, so Shizuku replaces the running one. */
        const val VERSION = 2

        private const val TAG = "FYIWSS"
        private const val SHIZUKU_DESTROY = 16777115
        private const val EVIOCGRAB = 0x40044590
        private const val EV_KEY = 1
        private const val INJECT_ASYNC = 0

        // struct input_event: a timeval of two longs, then type, code and value.
        private val TIME_SIZE = if (Process.is64Bit()) 16 else 8
        private val EVENT_SIZE = TIME_SIZE + 8

        private val KEY_CODES = mapOf(
            ScreenshotChord.POWER to KeyEvent.KEYCODE_POWER,
            ScreenshotChord.VOLUME_DOWN to KeyEvent.KEYCODE_VOLUME_DOWN,
            ScreenshotChord.VOLUME_UP to KeyEvent.KEYCODE_VOLUME_UP,
        )
    }
}
