package io.droidremote

import android.view.KeyEvent

/** The buttons of a gamepad that can be given a job. The sticks and triggers aren't here: they always steer. */
enum class PadButton(val label: String, val keyCode: Int) {
    A("A", KeyEvent.KEYCODE_BUTTON_A),
    B("B", KeyEvent.KEYCODE_BUTTON_B),
    X("X", KeyEvent.KEYCODE_BUTTON_X),
    Y("Y", KeyEvent.KEYCODE_BUTTON_Y),
    L1("L1", KeyEvent.KEYCODE_BUTTON_L1),
    R1("R1", KeyEvent.KEYCODE_BUTTON_R1),
    L3("Left stick, pressed", KeyEvent.KEYCODE_BUTTON_THUMBL),
    R3("Right stick, pressed", KeyEvent.KEYCODE_BUTTON_THUMBR),
    START("Start", KeyEvent.KEYCODE_BUTTON_START),
    SELECT("Select", KeyEvent.KEYCODE_BUTTON_SELECT),
    UP("D-pad up", KeyEvent.KEYCODE_DPAD_UP),
    DOWN("D-pad down", KeyEvent.KEYCODE_DPAD_DOWN),
    LEFT("D-pad left", KeyEvent.KEYCODE_DPAD_LEFT),
    RIGHT("D-pad right", KeyEvent.KEYCODE_DPAD_RIGHT);

    /** The direction key this is in Buttons mode, where the D-pad drives whatever it's bound to. */
    val drives: Pad? get() = when (this) {
        UP -> Pad.FORWARD
        DOWN -> Pad.BACK
        LEFT -> Pad.LEFT
        RIGHT -> Pad.RIGHT
        else -> null
    }

    companion object {
        fun ofKey(keyCode: Int): PadButton? = entries.firstOrNull { it.keyCode == keyCode }
    }
}

/** What a gamepad button can do. [hold] actions run for as long as the button is down. */
enum class PadAction(val label: String, val group: String, val hold: Boolean = false) {
    NONE("Nothing", "Off"),
    STOP("Stop everything", "Droid"),
    PARK("Park or unpark", "Droid"),
    ACCESSORY("Fire the accessory", "Droid"),
    DOME_LEFT("Turn dome left", "Dome", hold = true),
    DOME_RIGHT("Turn dome right", "Dome", hold = true),
    CENTER_DOME("Center dome", "Dome"),
    FORWARD("Drive forward", "Drive", hold = true),
    BACK("Drive back", "Drive", hold = true),
    TURN_LEFT("Turn left", "Drive", hold = true),
    TURN_RIGHT("Turn right", "Drive", hold = true),
    CHATTER("Chatter", "Sounds"),
    HAPPY("Happy", "Sounds"),
    RESISTANCE("Resistance", "Sounds"),
    ALERT("Alert", "Sounds"),
    SCARED("Scared", "Sounds"),
    NEXT_TRACK("Next track", "Sounds"),
    VOLUME_UP("Volume up", "Sounds"),
    VOLUME_DOWN("Volume down", "Sounds"),
    RUN_ROUTINE("Run the routine in the editor", "Routines"),
    STOP_ROUTINE("Stop the routine", "Routines");

    /** The sound bank a sound action plays from. */
    val soundGroup: Int? get() = when (this) {
        CHATTER -> 1
        HAPPY -> 2
        RESISTANCE -> 3
        ALERT -> 5
        SCARED -> 7
        else -> null
    }

    val pad: Pad? get() = when (this) {
        FORWARD -> Pad.FORWARD
        BACK -> Pad.BACK
        TURN_LEFT -> Pad.LEFT
        TURN_RIGHT -> Pad.RIGHT
        else -> null
    }
}

/** Which action each button has. Saved as "A=CHATTER;B=SCARED"; anything unreadable falls back to the default. */
object PadBindings {
    val DEFAULT: Map<PadButton, PadAction> = mapOf(
        PadButton.A to PadAction.CHATTER,
        PadButton.B to PadAction.SCARED,
        PadButton.X to PadAction.RESISTANCE,
        PadButton.Y to PadAction.HAPPY,
        PadButton.L1 to PadAction.STOP,
        PadButton.R1 to PadAction.CENTER_DOME,
        PadButton.L3 to PadAction.NONE,
        PadButton.R3 to PadAction.CENTER_DOME,
        PadButton.START to PadAction.RUN_ROUTINE,
        PadButton.SELECT to PadAction.STOP_ROUTINE,
        PadButton.UP to PadAction.VOLUME_UP,
        PadButton.DOWN to PadAction.VOLUME_DOWN,
        PadButton.LEFT to PadAction.NEXT_TRACK,
        PadButton.RIGHT to PadAction.ALERT,
    )

    fun encode(m: Map<PadButton, PadAction>): String = PadButton.entries.joinToString(";") { "${it.name}=${(m[it] ?: PadAction.NONE).name}" }

    fun decode(s: String?): Map<PadButton, PadAction> {
        val read = s.orEmpty().split(';').mapNotNull { pair ->
            val (k, v) = pair.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
            val button = PadButton.entries.firstOrNull { it.name == k } ?: return@mapNotNull null
            val action = PadAction.entries.firstOrNull { it.name == v } ?: return@mapNotNull null
            button to action
        }.toMap()
        return DEFAULT + read
    }
}
