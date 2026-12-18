package io.droidremote

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.droidremote.ui.App
import io.droidremote.ui.DroidRemoteTheme
import kotlin.math.abs

private val PERMISSIONS = arrayOf(
    Manifest.permission.BLUETOOTH_SCAN,
    Manifest.permission.BLUETOOTH_CONNECT,
    Manifest.permission.BLUETOOTH_ADVERTISE,
    Manifest.permission.ACCESS_COARSE_LOCATION,
    Manifest.permission.ACCESS_FINE_LOCATION,
)

class MainActivity : ComponentActivity() {
    private val vm: DroidViewModel by viewModels()
    private var hatX = 0
    private var hatY = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
        setContent {
            var granted by remember { mutableStateOf(hasPermissions()) }
            val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                granted = hasPermissions()
            }
            LaunchedEffect(Unit) { if (!granted) launcher.launch(PERMISSIONS) }
            DroidRemoteTheme {
                App(vm, granted) { launcher.launch(PERMISSIONS) }
            }
        }
    }

    /**
     * Full screen: the status and navigation bars stay hidden, so a thumb on a stick near the edge can't hit
     * Home. A swipe in from the edge shows them for a moment.
     */
    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // a dialog or the permission prompt can bring the bars back; hide them again on return
        if (hasFocus) hideSystemBars()
    }

    private fun hasPermissions() = PERMISSIONS.all {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    override fun onStop() {
        super.onStop()
        // Never leave a droid driving with nobody holding the controls.
        vm.emergencyStop()
        // And don't keep the radio scanning in the background.
        vm.stopScan()
    }

    // ---------------- gamepad ----------------

    private fun isPad(source: Int) =
        source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK ||
            source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (isPad(ev.source) && ev.action == MotionEvent.ACTION_MOVE) {
            val dev = ev.device
            fun axis(a: Int): Float {
                val v = ev.getAxisValue(a)
                val flat = dev?.getMotionRange(a, ev.source)?.flat ?: 0f
                return if (abs(v) > flat) v else 0f
            }
            vm.onGamepadSticks(axis(MotionEvent.AXIS_X), axis(MotionEvent.AXIS_Y), axis(MotionEvent.AXIS_Z), axis(MotionEvent.AXIS_RZ))
            val l2 = maxOf(axis(MotionEvent.AXIS_LTRIGGER), axis(MotionEvent.AXIS_BRAKE))
            val r2 = maxOf(axis(MotionEvent.AXIS_RTRIGGER), axis(MotionEvent.AXIS_GAS))
            vm.onGamepadTriggers(l2, r2)

            // D-pads that report as a hat axis instead of key events
            val hx = ev.getAxisValue(MotionEvent.AXIS_HAT_X).let { if (it > 0.5f) 1 else if (it < -0.5f) -1 else 0 }
            val hy = ev.getAxisValue(MotionEvent.AXIS_HAT_Y).let { if (it > 0.5f) 1 else if (it < -0.5f) -1 else 0 }
            if (hx != hatX) { hat(hatX, hx, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT); hatX = hx }
            if (hy != hatY) { hat(hatY, hy, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN); hatY = hy }
            return true
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    // Lint flags overriding ComponentActivity.dispatchKeyEvent as restricted; overriding the framework
    // Activity method is supported, and it's the only hook that sees gamepad keys before Compose focus does.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (isPad(event.source) && (KeyEvent.isGamepadButton(event.keyCode) || event.keyCode in DPAD_KEYS)) {
            // what each button does is the owner's choice (Workshop, Gamepad), so the view model decides
            when {
                event.action == KeyEvent.ACTION_UP -> pad(event.keyCode, false)
                event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 -> pad(event.keyCode, true)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    /** A hat axis moved from [old] to [new] (-1, 0 or 1): the key it left goes up, the one it reached goes down. */
    private fun hat(old: Int, new: Int, negKey: Int, posKey: Int) {
        if (old != 0) pad(if (old < 0) negKey else posKey, false)
        if (new != 0) pad(if (new < 0) negKey else posKey, true)
    }

    private fun pad(keyCode: Int, down: Boolean) {
        PadButton.ofKey(keyCode)?.let { vm.padKey(it, down) }
    }

    companion object {
        private val DPAD_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        )
    }
}
