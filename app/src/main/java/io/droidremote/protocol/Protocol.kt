package io.droidremote.protocol

import java.util.UUID

/*
 * Galaxy's Edge Droid Depot droid BLE protocol.
 *
 * Sources (community reverse engineering, not Disney documentation):
 *  - pyDroidDepot (Jordan Maxwell, Graimalkin fork, MIT) - command ids, framing, LEDs, head, scripts
 *  - Droid-Toolbox (ruthsarian, MIT) - audio groups, volume range, beacon payloads
 *  - baptistelaget's WebBluetooth write-up - original service/characteristic UUIDs and motor frames
 *
 * Frame layout written to the command characteristic:
 *   [0x20 | (len - 1)] [0x42 if multipurpose else 0x00] [command id] [0x40 | payload len] [payload...]
 */

object DroidUuids {
    val SERVICE: UUID = UUID.fromString("09b600a0-3e42-41fc-b474-e9c0c8f0c801")
    val COMMAND: UUID = UUID.fromString("09b600b1-3e42-41fc-b474-e9c0c8f0c801")
    val NOTIFY: UUID = UUID.fromString("09b600b0-3e42-41fc-b474-e9c0c8f0c801")
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
}

/** Bluetooth SIG company id used in droid and park beacon advertisements (Disney). */
const val DISNEY_MANUFACTURER_ID = 0x0183

object CommandId {
    const val FIRMWARE_INFO = 0x01
    const val PAIRING_LED = 0x02
    const val RGB_LED = 0x03
    const val FLASH_PAIRING_LED = 0x04
    const val MOTOR = 0x05
    const val SCRIPT = 0x0C
    const val HEARTBEAT = 0x0E
    const val MULTIPURPOSE = 0x0F

    // Notifications from the droid
    const val R_HEAD_EVENT = 0x80
    const val FIRMWARE_INFO_RESPONSE = 0x81
}

object MultiCmd {
    const val AUDIO = 0x00
    const val CENTER_R_HEAD = 0x01
    const val ROTATE_R_HEAD = 0x02
    const val ROTATE_R_HEAD_NO_RAMP = 0x03
    const val ROTATE_B_HEAD = 0x04
    const val DRIVE_B_UNIT = 0x05
}

object AudioOp {
    const val SET_VOLUME = 0x0E
    const val PLAY_RANDOM_FROM_GROUP = 0x10
    const val PLAY_RANDOM_FROM_GROUP_NO_LEDS = 0x11
    const val PLAY_SELECTED_TRACK = 0x18
    const val CYCLE_SELECTED_GROUP = 0x1C
    const val SELECT_GROUP = 0x1F
    const val LOOP_GROUP = 0x21
    const val FLASH_HEAD_LEDS = 0x45
    const val LED_ON = 0x48
    const val LED_OFF = 0x49
    const val DISABLE_HEAD_LEDS = 0x4A
    const val ENABLE_HEAD_LEDS = 0x4B
}

enum class Motor(val id: Int) { LEFT(0), RIGHT(1), HEAD(2) }

/**
 * A parked droid mustn't roll off its shelf. Held back while parked: any wheel motor frame with a speed
 * above zero, and the droid's own scripts, which run inside the droid where the app can't filter their
 * motor commands. A script the owner has seen stay put ([stillScripts]) goes through. So do stops
 * (speed 0), the dome, sounds and lights, and the chirp sent on connect.
 */
object Parking {
    private const val CONNECT_CHIRP = 0x11

    fun blocks(frame: ByteArray, stillScripts: Set<Int> = emptySet()): Boolean {
        if (frame.size < 5 || frame[1].toInt() != 0) return false // multipurpose frames: dome, audio, lights
        val payload = { i: Int -> frame.getOrNull(4 + i)?.toInt()?.and(0xFF) }
        return when (frame[2].toInt() and 0xFF) {
            CommandId.MOTOR -> {
                val motor = (payload(0) ?: return false) and 0x0F
                val speed = payload(1) ?: 0
                (motor == Motor.LEFT.id || motor == Motor.RIGHT.id) && speed > 0
            }
            CommandId.SCRIPT -> payload(0).let { it != CONNECT_CHIRP && it !in stillScripts }
            else -> false
        }
    }
}

enum class Direction(val nibble: Int) { FORWARD(0x0), BACKWARD(0x8) }

/** R-unit LED bitmask values (pyDroidDepot). */
object RUnitLed {
    const val HEAD_LEFT = 1
    const val HEAD_MIDDLE = 2
    const val HEAD_RIGHT = 4
    const val ACCESSORY_LEFT = 8
    const val ACCESSORY_RIGHT = 16
    const val ALL = 31
}

/**
 * Audio groups on a personality chip, 1-based as shown to the user, named after Droid-Toolbox's table. How many
 * tracks each holds varies by chip; asking for one that isn't there plays nothing.
 */
val AUDIO_GROUPS = listOf(
    1 to "Market / general",
    2 to "Droid Depot",
    3 to "Resistance",
    4 to "Unknown area",
    5 to "Alert / droid detector",
    6 to "Dok-Ondar's",
    7 to "First Order",
    8 to "Activation",
    9 to "Unused accessory (often empty)",
    10 to "Unused (empty)",
    11 to "Blaster accessory",
    12 to "Thruster accessory",
)

/** Built-in scripts. 13 (0x0D) is a full-throttle motor test and is blocked. */
val SAFE_SCRIPTS = listOf(
    1 to "Market reaction",
    2 to "Droid Depot reaction",
    3 to "Resistance reaction",
    4 to "Unknown reaction",
    5 to "Cantina / alert reaction",
    6 to "Dok-Ondar's reaction",
    7 to "First Order reaction",
    8 to "Droid bay activation",
    0x11 to "Pairing chirp 1",
    0x12 to "Pairing chirp 2",
)
val BLOCKED_SCRIPTS = setOf(13, 0x13)

object Frames {
    /** "Login" value; the droid ignores commands until it sees this. Also stops its own advertising. */
    val LOGIN = byteArrayOf(0x22, 0x20, 0x01)

    fun command(id: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        require(payload.size <= 28) { "payload too long (${payload.size})" }
        val out = ByteArray(4 + payload.size)
        out[0] = ((payload.size + 3) or 0x20).toByte()
        out[1] = (if (id == CommandId.MULTIPURPOSE) 0x42 else 0x00).toByte()
        out[2] = id.toByte()
        out[3] = (payload.size + 0x40).toByte()
        payload.copyInto(out, 4)
        return out
    }

    fun multi(sub: Int, data: ByteArray = ByteArray(0)): ByteArray =
        command(CommandId.MULTIPURPOSE, byteArrayOf(0x44, sub.toByte()) + data)

    fun audio(op: Int, vararg data: Int): ByteArray =
        multi(MultiCmd.AUDIO, byteArrayOf(op.toByte()) + data.map { it.toByte() }.toByteArray())

    fun heartbeat(): ByteArray = command(CommandId.HEARTBEAT)

    fun firmwareInfo(): ByteArray = command(CommandId.FIRMWARE_INFO)

    /** speed 0..255, ramp in ms (0..65535), delay in ms. */
    fun motor(direction: Direction, motor: Motor, speed: Int, rampMs: Int = 300, delayMs: Int = 0): ByteArray {
        val s = speed.coerceIn(0, 255)
        val r = rampMs.coerceIn(0, 0xFFFF)
        val d = delayMs.coerceIn(0, 0xFFFF)
        return command(
            CommandId.MOTOR,
            byteArrayOf(
                ((direction.nibble shl 4) or motor.id).toByte(),
                s.toByte(),
                (r shr 8).toByte(), r.toByte(),
                (d shr 8).toByte(), d.toByte(),
            )
        )
    }

    /** R-unit dome. left = true rotates counter-clockwise (pyDroidDepot "Forward/Left"). */
    fun rotateHead(left: Boolean, speed: Int, rampMs: Int = 300, bUnit: Boolean = false): ByteArray {
        val r = rampMs.coerceIn(0, 0xFFFF)
        return multi(
            if (bUnit) MultiCmd.ROTATE_B_HEAD else MultiCmd.ROTATE_R_HEAD,
            byteArrayOf(
                (if (left) 0x00 else 0xFF).toByte(),
                speed.coerceIn(0, 255).toByte(),
                (r shr 8).toByte(), r.toByte(),
                0, 0,
            )
        )
    }

    fun centerHead(speed: Int = 255, offset: Int = 0): ByteArray =
        multi(MultiCmd.CENTER_R_HEAD, byteArrayOf(speed.coerceIn(0, 255).toByte(), offset.toByte()))

    fun script(id: Int, action: Int = 2): ByteArray {
        require(id !in BLOCKED_SCRIPTS) { "script $id is blocked (full-throttle test)" }
        return command(CommandId.SCRIPT, byteArrayOf(id.toByte(), action.toByte()))
    }

    /** volume 0..31 */
    fun volume(level: Int): ByteArray = audio(AudioOp.SET_VOLUME, level.coerceIn(0, 31))

    /** Select a group then play a specific track. Both 1-based. */
    fun playTrack(group: Int, track: Int): List<ByteArray> = listOf(
        audio(AudioOp.SELECT_GROUP, group - 1),
        audio(AudioOp.PLAY_SELECTED_TRACK, track - 1),
    )

    /** Droid picks a track from the group and animates its LEDs. 1-based group. */
    fun playRandom(group: Int, withLeds: Boolean = true): ByteArray =
        audio(if (withLeds) AudioOp.PLAY_RANDOM_FROM_GROUP else AudioOp.PLAY_RANDOM_FROM_GROUP_NO_LEDS, group - 1)

    fun cycleTrack(): ByteArray = audio(AudioOp.CYCLE_SELECTED_GROUP)

    fun ledOn(mask: Int) = audio(AudioOp.LED_ON, mask and 0xFF)
    fun ledOff(mask: Int) = audio(AudioOp.LED_OFF, mask and 0xFF)
    fun disableHeadLeds(mask: Int) = audio(AudioOp.DISABLE_HEAD_LEDS, mask and 0xFF)
    fun enableHeadLeds(mask: Int) = audio(AudioOp.ENABLE_HEAD_LEDS, mask and 0xFF)

    fun pairingLed(on: Boolean) = command(CommandId.PAIRING_LED, byteArrayOf(0, if (on) 0xFF.toByte() else 0))
}

/** Parsed notification from the droid. */
data class DroidNotification(val commandId: Int, val unknown1: Int, val unknown3: Int, val data: ByteArray) {
    override fun toString(): String {
        val label = when (commandId) {
            CommandId.R_HEAD_EVENT -> "head event ${headEventName()}"
            CommandId.FIRMWARE_INFO_RESPONSE -> "firmware ${data.toHex()}"
            else -> "cmd 0x%02x".format(commandId)
        }
        return "$label [${data.toHex()}]"
    }

    fun headEventName(): String = when (data.getOrNull(1)?.toInt()?.and(0xFF)) {
        2 -> "started"
        3 -> "moving right"
        4 -> "moving left"
        130 -> "stopped"
        131 -> "hit left limit"
        132 -> "hit right limit"
        else -> "?"
    }

    companion object {
        fun parse(bytes: ByteArray): DroidNotification? {
            if (bytes.size < 4) return null
            val size = (bytes[0].toInt() and 0xFF) - 0x1F
            if (size != bytes.size) return null
            return DroidNotification(
                commandId = bytes[2].toInt() and 0xFF,
                unknown1 = bytes[1].toInt() and 0xFF,
                unknown3 = bytes[3].toInt() and 0xFF,
                data = bytes.copyOfRange(4, bytes.size),
            )
        }
    }
}

/** Advertisement info from a droid's 0x0183 manufacturer data. */
data class DroidAdvert(val personality: Int, val affiliation: Int, val pairedWithRemote: Boolean) {
    val personalityName: String get() = PERSONALITIES[personality] ?: "Unknown 0x%02x".format(personality)
    val affiliationName: String get() = when (affiliation) {
        in 0..3 -> "Scoundrel"
        in 4..7 -> "Resistance"
        in 8..11 -> "First Order"
        else -> "None"
    }

    companion object {
        /** data excludes the 2-byte company id (as Android's ScanRecord returns it). */
        fun parse(data: ByteArray?): DroidAdvert? {
            if (data == null || data.size < 6) return null
            val n = data.size
            return DroidAdvert(
                personality = data[n - 1].toInt() and 0xFF,
                affiliation = ((data[n - 2].toInt() and 0xFF) - 0x80) / 2,
                pairedWithRemote = (data[n - 3].toInt() and 0x80) != 0,
            )
        }
    }
}

val PERSONALITIES = mapOf(
    0x01 to "R-Series", 0x02 to "BB-Series", 0x03 to "Blue", 0x04 to "Gray", 0x05 to "Red",
    0x06 to "Orange", 0x07 to "Purple", 0x08 to "Black", 0x09 to "CB-23", 0x0A to "Yellow",
    0x0B to "C1-Series", 0x0C to "D-O", 0x0D to "Blue 2", 0x0E to "BD Unit", 0x0F to "A-LT Unit",
    0x10 to "Drum Kit",
)

/** Park beacon payloads (manufacturer data after the 0x0183 company id), per Droid-Toolbox. */
object Beacons {
    val LOCATIONS = listOf(
        1 to "Market", 2 to "Droid Depot", 3 to "Resistance", 4 to "Unknown",
        5 to "Droid detector / alert", 6 to "Dok-Ondar's", 7 to "First Order",
    )

    /** reactMinutes: min gap between reactions. minRssi: 20..80 meaning -20..-80 dBm. */
    fun location(locationId: Int, reactMinutes: Int = 2, minRssi: Int = 38): ByteArray = byteArrayOf(
        0x0A, 0x04,
        locationId.coerceIn(0, 7).toByte(),
        ((reactMinutes.coerceIn(0, 19)) * 12).toByte(),
        (0x80 + minRssi.coerceIn(20, 80)).toByte(),
        0x01,
    )

    /** affiliation: 1 Scoundrel, 5 Resistance, 9 First Order. */
    fun droid(personality: Int, affiliation: Int, paired: Boolean = true): ByteArray = byteArrayOf(
        0x03, 0x04, 0x44,
        (0x01 or (if (paired) 0x80 else 0)).toByte(),
        (0x80 + affiliation * 2).toByte(),
        personality.toByte(),
    )
}

fun ByteArray.toHex(sep: String = ""): String = joinToString(sep) { "%02x".format(it.toInt() and 0xFF) }

fun String.hexToBytesOrNull(): ByteArray? {
    val clean = filter { !it.isWhitespace() && it != ':' && it != ',' }.removePrefix("0x")
    if (clean.isEmpty() || clean.length % 2 != 0) return null
    return try {
        ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    } catch (e: NumberFormatException) {
        null
    }
}

/**
 * Stick-to-motor mapping. The droid's motors stall (and whine) below a minimum PWM value,
 * so any stick deflection past the deadzone starts at [start] and scales up to [top].
 */
/**
 * Sticks to wheel commands, each -1..1 (sign is direction, size is how far between start power and top speed).
 *
 * The droid's motors stall below start power, so any non-zero command runs a wheel at start power or more.
 * Mixing the turn in at full strength made the slightest sideways nudge spin both wheels at start power in
 * opposite directions. So: the deadzone is round (on the stick, not per wheel); a sideways push within about
 * 22 degrees of the axis turns on the spot, at [turn] of the straight speed; and a slight sideways drift while
 * driving is ignored, so a straight push stays straight.
 *
 * Steering while driving is an arc: the outside wheel keeps the driving speed and the inside one runs at a
 * share of it, down to 1 - arcTurn with the steering hard over. Adding the turn to both wheels, as this used
 * to, left the inside wheel well above start power, and the droid barely turned. [speeds] turns the share
 * into motor speeds, and stops the inside wheel once its share would put it under start power.
 *
 * [digital] works like the droid's own remote: past [DIGITAL_THRESHOLD] of travel the stick is one of eight
 * buttons, each at a fixed speed. Forward and back run at top speed, turning on the spot at [turn] of it, and
 * the diagonals arc with the steering hard over.
 */
object DriveMix {
    /** A sideways push turns on the spot when the throttle is under this fraction of it (about 22 degrees). */
    const val SNAP = 0.4f
    /** Driving with proportional sticks, steering under this fraction of the throttle is ignored (about 8 degrees). */
    const val STRAIGHT = 0.15f
    /** How far the stick has to go before a button counts as pressed. */
    const val DIGITAL_THRESHOLD = 0.35f
    const val TURN = 0.45f
    /** How much of its speed the inside wheel gives up with the steering hard over. */
    const val ARC = 0.7f

    /** [arc] marks steering while driving: the slower wheel is then a share of the faster one's speed. */
    data class Wheels(val left: Float, val right: Float, val arc: Boolean = false)

    /**
     * Motor speeds for [w], between [start] power and [top] speed. On an arc the inside wheel runs at its share
     * of the outside wheel's speed; a motor stalls under start power, so below that the inside wheel stops and
     * the droid swings round it.
     */
    fun speeds(w: Wheels, start: Int, top: Int, expo: Float = 0f): Pair<Int, Int> {
        if (!w.arc) return SpeedCurve.map(w.left, start, top, 0f, expo) to SpeedCurve.map(w.right, start, top, 0f, expo)
        val leftOuter = kotlin.math.abs(w.left) >= kotlin.math.abs(w.right)
        val o = if (leftOuter) w.left else w.right
        val i = if (leftOuter) w.right else w.left
        val outer = SpeedCurve.map(o, start, top, 0f, expo)
        val share = if (o == 0f) 0f else kotlin.math.abs(i / o)
        val v = kotlin.math.round(kotlin.math.abs(outer) * share).toInt()
        val inner = if (v < start.coerceIn(0, 255)) 0 else if (outer < 0) -v else v
        return if (leftOuter) outer to inner else inner to outer
    }

    /** The deadzone a stick shows: the larger of the setting and, when digital, the button threshold. */
    fun shownDeadzone(deadzone: Float, digital: Boolean) = if (digital) maxOf(deadzone, DIGITAL_THRESHOLD) else deadzone

    /** One stick (or split sticks) to both wheels: [x] turns right, [y] drives forward. */
    fun arcade(
        x: Float, y: Float, turn: Float = TURN, deadzone: Float = SpeedCurve.DEADZONE, digital: Boolean = false, arcTurn: Float = ARC,
    ): Wheels {
        val cx = x.coerceIn(-1f, 1f); val cy = y.coerceIn(-1f, 1f)
        val mag = kotlin.math.hypot(cx, cy).coerceAtMost(1f)
        val dz = shownDeadzone(deadzone.coerceIn(0f, 0.9f), digital)
        if (mag <= dz || mag == 0f) return Wheels(0f, 0f)
        var tx = cx; var ty = cy
        // as eight buttons the diagonals need a clear push; a proportional stick steers from a slight lean
        if (kotlin.math.abs(tx) < (if (digital) SNAP else STRAIGHT) * kotlin.math.abs(ty)) tx = 0f
        if (kotlin.math.abs(ty) < SNAP * kotlin.math.abs(tx)) ty = 0f
        // motion starts just past the deadzone, so the whole stick is usable
        val m = if (digital) 1f else ((mag - dz) / (1f - dz)).coerceIn(0f, 1f)
        if (ty == 0f) {
            val v = kotlin.math.sign(tx) * m * turn.coerceIn(0.05f, 1f)
            return Wheels(v, -v)
        }
        val outer = kotlin.math.sign(ty) * m
        if (tx == 0f) return Wheels(outer, outer)
        // level with the throttle or past it, the steering is hard over
        val steer = if (digital) 1f else (kotlin.math.abs(tx) / kotlin.math.abs(ty)).coerceAtMost(1f)
        val inner = outer * (1f - steer * arcTurn.coerceIn(0f, 1f))
        // pushing right always swings the nose clockwise, so in reverse the inside wheel is the other one
        return if (tx * ty > 0f) Wheels(outer, inner, arc = true) else Wheels(inner, outer, arc = true)
    }
}

/** The start-power measurement: speed climbs while the key is held; letting go when the motor turns sets it. */
object Calibrate {
    const val FROM = 40
    const val STEP = 3
    const val STEP_MS = 90L
    /** Steps taken back off the release for reaction time. */
    const val REACTION_STEPS = 3

    /**
     * Start power for a release at [speed], or null when the key was let go too soon to have measured
     * anything: a quick tap would otherwise save a start power so low the motors stall and hum.
     */
    fun result(speed: Int): Int? {
        if (speed < FROM + STEP * (REACTION_STEPS + 3)) return null
        return (speed - STEP * REACTION_STEPS).coerceIn(FROM, 255)
    }
}

object SpeedCurve {
    const val DEADZONE = 0.08f

    /**
     * v: stick -1..1. deadzone: fraction of travel ignored around centre.
     * expo: 0 = linear, 1 = fully squared (fine control near start power).
     */
    fun map(v: Float, start: Int, top: Int, deadzone: Float = DEADZONE, expo: Float = 0.4f): Int {
        val a = kotlin.math.abs(v).coerceAtMost(1f)
        val dz = deadzone.coerceIn(0f, 0.9f)
        if (a <= dz || a == 0f) return 0
        val n = ((a - dz) / (1 - dz)).coerceIn(0f, 1f)
        val e = expo.coerceIn(0f, 1f)
        val lo = start.coerceIn(0, 255)
        val hi = top.coerceIn(lo, 255)
        val out = lo + (hi - lo) * ((1 - e) * n + e * n * n)
        return (if (v < 0) -1 else 1) * kotlin.math.round(out).toInt()
    }

    /**
     * Top speed as a fraction of the usable range: 0 is start power (the slowest the motor turns), 1 is full.
     * Measured from start power, so every position of the slider changes how fast the droid goes.
     */
    fun top(start: Int, fraction: Float): Int {
        val lo = start.coerceIn(0, 255)
        return kotlin.math.round(lo + (255 - lo) * fraction.coerceIn(0f, 1f)).toInt()
    }

    /**
     * Earlier versions stored top speed as a fraction of 255, which did nothing below start power.
     * Convert it to the same absolute speed on the new scale.
     */
    fun migrateTop(old: Float, start: Int): Float {
        val lo = start.coerceIn(0, 254)
        return ((255 * old - lo) / (255 - lo)).coerceIn(0f, 1f)
    }

    /** Hold a routine speed to [top], keeping its sign. */
    fun cap(speed: Int, top: Int): Int = if (speed < 0) -minOf(-speed, top) else minOf(speed, top)

    /** Raise a non-zero routine speed to at least [start] so routines don't stall either. */
    fun floor(speed: Int, start: Int): Int =
        if (speed == 0) 0 else (if (speed < 0) -1 else 1) * maxOf(kotlin.math.abs(speed), start).coerceAtMost(255)
}
