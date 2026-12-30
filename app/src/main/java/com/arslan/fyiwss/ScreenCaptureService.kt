package com.arslan.fyiwss

import android.graphics.Bitmap
import android.os.IBinder
import android.os.ParcelFileDescriptor
import java.lang.reflect.InvocationTargetException
import kotlin.concurrent.thread

/**
 * Runs inside the Shizuku user-service process as the shell user, which holds the
 * permissions needed to ask SurfaceFlinger for secure layers. Uses hidden framework
 * APIs through reflection, so every step reports a readable reason when it fails.
 */
class ScreenCaptureService : IScreenCaptureHelper.Stub() {

    override fun capture(): ParcelFileDescriptor {
        val bitmap = try {
            captureWithScreenCapture()
        } catch (e: InvocationTargetException) {
            throw IllegalStateException("Capture failed: ${e.targetException}")
        } catch (e: ReflectiveOperationException) {
            throw IllegalStateException("Capture API not found on this Android version: $e")
        }
        val pipe = ParcelFileDescriptor.createReliablePipe()
        thread(name = "snap-writer") {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        throw IllegalStateException("Could not encode the screenshot")
                    }
                }
            } catch (e: Exception) {
                runCatching { pipe[1].closeWithError(e.message ?: "Screenshot encoding failed") }
            } finally {
                bitmap.recycle()
            }
        }
        return pipe[0]
    }

    /** Android 14+: capture through system_server so the secure-layer uid check passes. */
    private fun captureWithScreenCapture(): Bitmap {
        // Hidden API policy is stricter on newer releases; exempt the packages we reflect into
        // before loading anything (same mechanism as HiddenApiBypass, without the dependency).
        exemptHiddenApis()
        val screenCapture = Class.forName("android.window.ScreenCapture")

        val listener = createCaptureListener(screenCapture)
        val args = buildCaptureArgs()
        val buffer = captureThroughWindowManager(args, listener)
            ?: throw IllegalStateException("The system returned no screenshot (the screen may be off or locked)")
        return toSoftwareBitmap(buffer)
    }

    /** ScreenCapture.CaptureArgs.Builder on Android 14-16. */
    private fun buildCaptureArgs(): Any =
        buildWith(Class.forName("android.window.ScreenCapture\$CaptureArgs\$Builder"))
            ?: throw IllegalStateException("Cannot build the capture arguments")

    private fun buildWith(builderClass: Class<*>): Any? {
        val builder = newBuilder(builderClass) ?: return null
        setBoolean(builder, "setCaptureSecureLayers", true)
        setBoolean(builder, "setAllowProtected", true)
        return runCatching {
            builderClass.methods.first { it.name == "build" && it.parameterCount == 0 }.invoke(builder)
        }.getOrNull()
    }

    private fun newBuilder(builderClass: Class<*>): Any? {
        runCatching {
            builderClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        }.getOrNull()?.let { return it }
        // DisplayCaptureArgs.Builder (and some builds of CaptureArgs.Builder) take a display token.
        return runCatching {
            val token = Class.forName("android.view.SurfaceControl")
                .getMethod("getInternalDisplayToken").invoke(null)
            builderClass.getDeclaredConstructor(IBinder::class.java)
                .apply { isAccessible = true }.newInstance(token)
        }.getOrNull()
    }

    private fun setBoolean(target: Any, name: String, value: Boolean) {
        runCatching {
            target.javaClass.methods.first { it.name == name && it.parameterCount == 1 }.invoke(target, value)
        }.onFailure {
            android.util.Log.w("FYIWSS", "$name unavailable: $it")
        }
    }

    private fun createCaptureListener(screenCapture: Class<*>): Any =
        screenCapture.getDeclaredMethod("createSyncCaptureListener").apply { isAccessible = true }.invoke(null)
            ?: throw IllegalStateException("No synchronous capture listener")

    /** The path that works on 14+: system_server performs the capture, so the uid check passes. */
    private fun captureThroughWindowManager(args: Any, listener: Any): Any? {
        val service = Class.forName("android.view.WindowManagerGlobal")
            .getMethod("getWindowManagerService").invoke(null)
        val method = service.javaClass.methods
            .firstOrNull { it.name == "captureDisplay" && it.parameterCount == 3 } ?: return null
        method.invoke(service, 0, args, listener)
        return readBuffer(listener)
    }

    private fun readBuffer(listener: Any): Any {
        val nested = runCatching {
            Class.forName("android.window.ScreenCapture\$SynchronousScreenCaptureListener")
                .getMethod("getBuffer").invoke(listener)
        }.getOrNull()
        if (nested != null) return nested
        return runCatching { listener.javaClass.getMethod("getBuffer").invoke(listener) }.getOrNull()
            ?: throw IllegalStateException("The system returned no screenshot (the screen may be off or locked)")
    }

    private fun exemptHiddenApis() {
        runCatching {
            val vmRuntime = Class.forName("dalvik.system.VMRuntime")
            val runtime = vmRuntime.getDeclaredMethod("getRuntime").invoke(null)
            vmRuntime.getDeclaredMethod("setHiddenApiExemptions", Array<String>::class.java)
                .invoke(runtime, arrayOf("Landroid/window/", "Landroid/view/"))
        }.onFailure {
            android.util.Log.w("FYIWSS", "hidden API exemption unavailable: $it")
        }
    }

    private fun toSoftwareBitmap(screenshotHardwareBuffer: Any): Bitmap {
        val hardware = screenshotHardwareBuffer.javaClass.getMethod("asBitmap").invoke(screenshotHardwareBuffer) as Bitmap
        return try {
            hardware.copy(Bitmap.Config.ARGB_8888, false)
                ?: throw IllegalStateException("Could not copy the screenshot into memory")
        } finally {
            hardware.recycle()
        }
    }

    companion object {
        /** Bump whenever this file changes; Shizuku keeps the old helper across app updates otherwise. */
        const val HELPER_VERSION = 27

    }
}
