package com.arslan.fyiwss

import com.arslan.fyiwss.ScreenshotChord.Companion.DOWN
import com.arslan.fyiwss.ScreenshotChord.Companion.POWER
import com.arslan.fyiwss.ScreenshotChord.Companion.REPEAT
import com.arslan.fyiwss.ScreenshotChord.Companion.UP
import com.arslan.fyiwss.ScreenshotChord.Companion.VOLUME_DOWN
import com.arslan.fyiwss.ScreenshotChord.Companion.VOLUME_UP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenshotChordTest {

    private var screenOn = true
    private var fires = 0
    private val sent = mutableListOf<Pair<Int, Int>>()
    private val chord = ScreenshotChord({ screenOn }, { code, value -> sent += code to value }, { fires++ })

    @Test fun `the combination fires once in either order and never reaches the system`() {
        for ((first, second) in listOf(POWER to VOLUME_DOWN, VOLUME_DOWN to POWER)) {
            fires = 0
            chord.onKey(first, DOWN, 0)
            chord.onKey(second, DOWN, 149)
            assertNull(chord.due)
            chord.onTimeout(5_000)
            chord.onKey(first, UP, 5_000)
            chord.onKey(second, UP, 5_001)
            assertEquals(1, fires)
            assertEquals(emptyList<Pair<Int, Int>>(), sent)
        }
    }

    @Test fun `a tap is passed on when the key is released`() {
        chord.onKey(POWER, DOWN, 0)
        assertEquals(emptyList<Pair<Int, Int>>(), sent)
        chord.onKey(POWER, UP, 80)
        assertEquals(listOf(POWER to DOWN, POWER to UP), sent)
        assertNull(chord.due)
    }

    @Test fun `the second press of a double press is not held back`() {
        chord.onKey(POWER, DOWN, 0)
        chord.onKey(POWER, UP, 100)
        sent.clear()
        chord.onKey(POWER, DOWN, 250)
        assertEquals(listOf(POWER to DOWN), sent)
        chord.onKey(POWER, UP, 350)
        sent.clear()
        chord.onKey(POWER, DOWN, 1_000)
        assertEquals(emptyList<Pair<Int, Int>>(), sent)
    }

    @Test fun `a held power key goes down after the window and does not repeat`() {
        chord.onKey(POWER, DOWN, 0)
        assertEquals(150L, chord.due)
        chord.onTimeout(150)
        assertNull(chord.due)
        chord.onKey(POWER, UP, 900)
        assertEquals(listOf(POWER to DOWN, POWER to UP), sent)
    }

    @Test fun `a held volume key repeats until released`() {
        chord.onKey(VOLUME_DOWN, DOWN, 0)
        chord.onTimeout(150)
        chord.onKey(VOLUME_DOWN, REPEAT, 300) // from the kernel
        chord.onTimeout(550)
        chord.onTimeout(600)
        chord.onKey(VOLUME_DOWN, UP, 610)
        assertEquals(listOf(DOWN, REPEAT, REPEAT, UP), sent.map { it.second })
        assertNull(chord.due)
    }

    @Test fun `keys pressed too far apart are two normal presses`() {
        chord.onKey(POWER, DOWN, 0)
        chord.onTimeout(150)
        chord.onKey(VOLUME_DOWN, DOWN, 160)
        chord.onTimeout(310)
        assertEquals(0, fires)
        assertEquals(listOf(POWER to DOWN, VOLUME_DOWN to DOWN), sent)
    }

    @Test fun `with the screen off presses pass at once`() {
        screenOn = false
        chord.onKey(POWER, DOWN, 0)
        assertEquals(listOf(POWER to DOWN), sent)
        chord.onKey(VOLUME_DOWN, DOWN, 20)
        assertEquals(0, fires)
    }

    @Test fun `volume up is never held back`() {
        chord.onKey(VOLUME_UP, DOWN, 0)
        chord.onKey(POWER, DOWN, 10)
        assertEquals(listOf(VOLUME_UP to DOWN), sent)
        assertEquals(0, fires)
    }

    @Test fun `a release without a press is ignored`() {
        chord.onKey(VOLUME_DOWN, UP, 0)
        assertEquals(emptyList<Pair<Int, Int>>(), sent)
    }

    private fun device(n: Int, keys: String) =
        "add device $n: /dev/input/event$n\n  name:     \"dev$n\"\n  events:\n$keys  input props:\n    <none>\n"

    private fun paths(getevent: String) = ScreenshotChord.buttonDevices(getevent)?.map { it.path }

    @Test fun `only devices with nothing but power and volume keys are taken`() {
        val touch = device(4, "    KEY (0001): 008f  0145  014a \n    ABS (0003): 0000  : value 0, min 0, max 4095\n")
        val split = device(2, "    KEY (0001): 0072 \n") + touch + device(1, "    KEY (0001): 0074 \n") + device(0, "    KEY (0001): 0073 \n")
        assertEquals(listOf("/dev/input/event2", "/dev/input/event1", "/dev/input/event0"), paths(split))
        assertEquals(listOf("/dev/input/event3"), paths(touch + device(3, "    KEY (0001): 0072  0073  0074 \n    SW  (0005): 0000 \n")))
    }

    /** Tecno Camon 40 Pro: touchscreen, headset, gestures, power with an extra key, volume. */
    @Test fun `a button that shares its device is taken from the one with the fewest other keys`() {
        val listing = device(4, "    KEY (0001): 0011  0074  00be \n                00c3  014a \n    ABS (0003): 002f  : value 8, min 0, max 9\n") +
            device(3, "    KEY (0001): 0072  0073  00a4  0246 \n    SW  (0005): 0002  0004 \n") +
            device(2, "    KEY (0001): 001c  0066  0074  008b \n                008f  00fe \n") +
            device(0, "    KEY (0001): 0074  025d \n") + device(1, "    KEY (0001): 0072  0073 \n")
        val found = ScreenshotChord.buttonDevices(listing)!!
        assertEquals(listOf("/dev/input/event0", "/dev/input/event1"), found.map { it.path })
        assertEquals(listOf(listOf(0x25d), emptyList()), found.map { it.others })
        assertEquals("dev0", found[0].name)
    }

    @Test fun `no devices while a key is held or one is missing`() {
        assertNull(ScreenshotChord.buttonDevices(device(1, "    KEY (0001): 0074*\n") + device(2, "    KEY (0001): 0072 \n")))
        assertNull(ScreenshotChord.buttonDevices(device(1, "    KEY (0001): 0074 \n") + device(2, "    KEY (0001): 0073 \n")))
        assertNull(ScreenshotChord.buttonDevices(""))
    }
}
