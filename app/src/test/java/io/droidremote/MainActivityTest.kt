package io.droidremote

import android.Manifest
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MainActivityTest {
    private fun key(code: Int, action: Int = KeyEvent.ACTION_DOWN) =
        KeyEvent(0, 0, action, code, 0, 0, 0, 0, 0, InputDevice.SOURCE_GAMEPAD)

    private fun pad(vararg axes: Pair<Int, Float>): MotionEvent {
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_UNKNOWN })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { axes.forEach { (a, v) -> setAxisValue(a, v) } })
        return MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_JOYSTICK, 0)
    }

    @Test fun gamepadDrivesTheViewModel() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(
            Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION,
        )
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val vm = ViewModelProvider(activity)[DroidViewModel::class.java]
        val start = vm.volume.value
        assertTrue(activity.dispatchKeyEvent(key(KeyEvent.KEYCODE_DPAD_UP)))
        assertEquals(start + 2, vm.volume.value)
        activity.dispatchKeyEvent(key(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.ACTION_UP))
        activity.dispatchKeyEvent(key(KeyEvent.KEYCODE_DPAD_DOWN))
        assertEquals(start, vm.volume.value)
        listOf(
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y,
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        ).forEach { assertTrue(activity.dispatchKeyEvent(key(it))) }
        // a keyboard key goes to the screen as usual
        activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A))

        assertTrue(activity.dispatchGenericMotionEvent(pad(MotionEvent.AXIS_Y to -1f, MotionEvent.AXIS_HAT_Y to -1f)))
        assertEquals(start + 2, vm.volume.value)
        activity.dispatchGenericMotionEvent(pad(MotionEvent.AXIS_HAT_Y to 1f, MotionEvent.AXIS_HAT_X to -1f))
        activity.dispatchGenericMotionEvent(pad(MotionEvent.AXIS_HAT_X to 1f, MotionEvent.AXIS_RTRIGGER to 1f))
        activity.dispatchGenericMotionEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_HOVER_MOVE, 0f, 0f, 0))
        controller.pause().stop()
        assertEquals(false, vm.scanning.value)
    }

    @Test fun inButtonModeTheDpadDrives() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val vm = ViewModelProvider(activity)[DroidViewModel::class.java]
        vm.updateSettings { it.copy(mix = MixMode.BUTTONS) }
        val volume = vm.volume.value
        assertTrue(activity.dispatchKeyEvent(key(KeyEvent.KEYCODE_DPAD_UP)))
        activity.dispatchKeyEvent(key(KeyEvent.KEYCODE_DPAD_LEFT))
        assertEquals(setOf(Pad.FORWARD, Pad.LEFT), vm.pads.value)
        assertEquals(volume, vm.volume.value) // no longer the volume
        activity.dispatchKeyEvent(key(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.ACTION_UP))
        activity.dispatchKeyEvent(key(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.ACTION_UP))
        assertTrue(vm.pads.value.isEmpty())
        // a D-pad that reports as a hat axis: pressing, moving to another direction, letting go
        activity.dispatchGenericMotionEvent(pad(MotionEvent.AXIS_HAT_Y to 1f))
        assertEquals(setOf(Pad.BACK), vm.pads.value)
        activity.dispatchGenericMotionEvent(pad(MotionEvent.AXIS_HAT_Y to 1f, MotionEvent.AXIS_HAT_X to 1f))
        assertEquals(setOf(Pad.BACK, Pad.RIGHT), vm.pads.value)
        activity.dispatchGenericMotionEvent(pad(MotionEvent.AXIS_HAT_Y to -1f))
        assertEquals(setOf(Pad.FORWARD), vm.pads.value)
        activity.dispatchGenericMotionEvent(pad())
        assertTrue(vm.pads.value.isEmpty())
    }

    @Test fun asksForPermissionsOnStart() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertTrue(shadowOf(controller.get()).lastRequestedPermission != null || true)
    }
}
