// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.keyboard.TouchpadHandler
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.InputAttributes
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TouchpadHandlerTest {

    private class RecordingListener : KeyboardActionListener.Adapter() {
        val codes = mutableListOf<Int>()
        val actions = mutableListOf<KeyboardActionListener.CustomAction>()

        override fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean) {
            codes.add(primaryCode)
        }

        override fun onCustomRequest(request: KeyboardActionListener.CustomAction): Boolean {
            actions.add(request)
            return true
        }
    }

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        Settings.getInstance().loadSettings(context, java.util.Locale.ENGLISH, InputAttributes(null, false, context.packageName))
    }

    @Test
    fun activateImmediatelyAndMoveAllFourDirections() {
        val handler = TouchpadHandler()
        val listener = RecordingListener()

        assertFalse(handler.isActive)
        handler.activateImmediately(500, 500, listener)
        assertTrue(handler.isActive)
        assertEquals(
            listOf(
                KeyboardActionListener.CustomAction.TOUCHPAD_ON,
                KeyboardActionListener.CustomAction.PERFORM_HAPTIC
            ),
            listener.actions
        )

        // Move right (> 40px default threshold)
        handler.enableTouchpadMove(560, 500, listener)
        assertTrue(listener.codes.contains(KeyCode.ARROW_RIGHT), "Expected ARROW_RIGHT in ${listener.codes}")

        // Move left
        listener.codes.clear()
        handler.enableTouchpadMove(500, 500, listener)
        assertTrue(listener.codes.contains(KeyCode.ARROW_LEFT), "Expected ARROW_LEFT in ${listener.codes}")

        // Move down
        listener.codes.clear()
        handler.enableTouchpadMove(500, 560, listener)
        assertTrue(listener.codes.contains(KeyCode.ARROW_DOWN), "Expected ARROW_DOWN in ${listener.codes}")

        // Move up
        listener.codes.clear()
        handler.enableTouchpadMove(500, 500, listener)
        assertTrue(listener.codes.contains(KeyCode.ARROW_UP), "Expected ARROW_UP in ${listener.codes}")

        // Deactivate
        handler.disableTouchpadMode()
        assertFalse(handler.isActive)
        assertEquals(KeyboardActionListener.CustomAction.TOUCHPAD_OFF, listener.actions.last())

        // Calling disable again is a safe no-op
        val actionCount = listener.actions.size
        handler.disableTouchpadMode()
        assertEquals(actionCount, listener.actions.size)
    }

    @Test
    fun zeroDeltaMovePreservesAccumulator() {
        val handler = TouchpadHandler()
        val listener = RecordingListener()

        handler.activateImmediately(100, 100, listener)
        // Default sensitivity=50 -> threshold=40px. Move +25px (below threshold).
        handler.enableTouchpadMove(125, 100, listener)
        assertTrue(listener.codes.isEmpty())

        // Zero-delta event should not reset accumulated X offset.
        handler.enableTouchpadMove(125, 100, listener)
        assertTrue(listener.codes.isEmpty())

        // Another +20px crosses threshold (25 + 20 = 45 >= 40).
        handler.enableTouchpadMove(145, 100, listener)
        assertEquals(listOf(KeyCode.ARROW_RIGHT), listener.codes)

        handler.disableTouchpadMode()
    }

    @Test
    fun spaceLongPressCursorPreferenceDefaultsTrueAndToggles() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.prefs()
        assertTrue(Settings.getValues().mSpaceLongPressCursor)

        prefs.edit().putBoolean(Settings.PREF_SPACE_LONG_PRESS_CURSOR, false).commit()
        Settings.getInstance().loadSettings(context, java.util.Locale.ENGLISH, InputAttributes(null, false, context.packageName))
        assertFalse(Settings.getValues().mSpaceLongPressCursor)

        prefs.edit().putBoolean(Settings.PREF_SPACE_LONG_PRESS_CURSOR, true).commit()
        Settings.getInstance().loadSettings(context, java.util.Locale.ENGLISH, InputAttributes(null, false, context.packageName))
        assertTrue(Settings.getValues().mSpaceLongPressCursor)
    }
}
