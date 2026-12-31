package com.arslan.fyiwss

/**
 * Decides what happens to the grabbed buttons, apart from Android so it can be tested. Power and
 * volume down pressed within [WINDOW_MS] of each other call [fire] and never reach the system.
 * Every other press goes on through [send]. Codes and values are the kernel's, times are in ms.
 */
internal class ScreenshotChord(
    private val interactive: () -> Boolean,
    private val send: (code: Int, value: Int) -> Unit,
    private val fire: () -> Unit,
) {
    private enum class State { Waiting, Sent, Swallowed }
    private class Key(var state: State, var due: Long)

    private val keys = HashMap<Int, Key>()
    private var powerTapped: Long? = null

    /** When [onTimeout] has to run next, or null when nothing is waiting. */
    val due: Long? get() = keys.values.minOfOrNull { it.due }?.takeIf { it != NEVER }

    /** The kernel's own repeats are ignored; [onTimeout] makes them. */
    fun onKey(code: Int, value: Int, now: Long) {
        when (value) {
            DOWN -> press(code, now)
            UP -> release(code, now)
        }
    }

    fun onTimeout(now: Long) {
        for ((code, key) in keys) {
            if (now < key.due) continue
            if (key.state == State.Waiting) {
                forward(code, key, now)
            } else {
                key.due = now + REPEAT_MS
                send(code, REPEAT)
            }
        }
    }

    private fun press(code: Int, now: Long) {
        val key = Key(State.Waiting, now + WINDOW_MS)
        keys[code] = key
        // Screen off: pass on at once, the phone may go back to sleep before the window ends.
        // A further press of a double press goes on at once too: holding it back widens the gap
        // the system sees, past what some phones (Samsung) allow.
        val again = code == POWER && powerTapped?.let { now - it < MULTI_PRESS_MS } == true
        if (code == VOLUME_UP || again || !interactive()) return forward(code, key, now)
        val other = keys[if (code == POWER) VOLUME_DOWN else POWER]
        if (other?.state != State.Waiting) return
        for (it in listOf(key, other)) {
            it.state = State.Swallowed
            it.due = NEVER
        }
        fire()
    }

    private fun release(code: Int, now: Long) {
        val key = keys.remove(code) ?: return
        if (code == POWER && key.state != State.Swallowed) powerTapped = now
        if (key.state == State.Waiting) send(code, DOWN)
        if (key.state != State.Swallowed) send(code, UP)
    }

    private fun forward(code: Int, key: Key, now: Long) {
        key.state = State.Sent
        key.due = if (code == POWER) NEVER else now + REPEAT_START_MS
        send(code, DOWN)
    }

    companion object {
        const val VOLUME_DOWN = 114
        const val VOLUME_UP = 115
        const val POWER = 116

        const val UP = 0
        const val DOWN = 1
        const val REPEAT = 2

        /** The same window Android uses for its own key combinations. */
        const val WINDOW_MS = 150L
        private const val MULTI_PRESS_MS = 300L
        private const val REPEAT_START_MS = 400L
        private const val REPEAT_MS = 50L
        private const val NEVER = Long.MAX_VALUE
        private val BUTTONS = setOf(VOLUME_DOWN, VOLUME_UP, POWER)

        /** [others] are the keys besides power and volume; whoever grabs the device has to pass them on. */
        class Device(val path: String, val name: String, val keys: List<Int>, val held: Boolean) {
            val others = keys - BUTTONS
        }

        /**
         * The devices to grab, from the output of `getevent -p`: those with only power and volume
         * keys, and for a button found on none of them the device with the fewest other keys. Null
         * when they do not cover the combination, or while one of the keys is held (marked `*`),
         * because the system would never see its release.
         *
         * shortcut: a button that shares a device with a touchscreen or a switch is not supported;
         * upgrade by passing those events on too.
         */
        fun buttonDevices(getevent: String): List<Device>? {
            val all = getevent.split(Regex("add device \\d+: ")).drop(1).mapNotNull { device ->
                val keys = Regex("KEY \\(0001\\):((?:\\s+[0-9a-f]{4}\\*?(?![0-9a-f(]))+)").find(device)
                    ?.groupValues?.get(1)?.trim()?.split(Regex("\\s+")) ?: return@mapNotNull null
                val codes = keys.map { it.removeSuffix("*").toInt(16) }
                val name = Regex("name: +\"(.*)\"").find(device)?.groupValues?.get(1).orEmpty()
                Device(device.lineSequence().first().trim(), name, codes, keys.any { it.endsWith("*") })
                    .takeIf { it.others.isEmpty() || Regex("\\(000[235]\\):") !in device } // REL, ABS, SW
            }
            val best = listOf(POWER, VOLUME_DOWN).mapNotNull { key ->
                all.filter { key in it.keys }.minByOrNull { it.others.size }
            }
            val found = all.filter { it.others.isEmpty() || it in best }
            return found.takeIf { best.size == 2 && found.none { it.held } }
        }
    }
}
