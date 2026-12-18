package io.droidremote.protocol

/**
 * A tiny line-based routine language.
 *
 *   # comment
 *   forward <speed> <ms>         back <speed> <ms>
 *   spin left|right <speed> <ms> drive <left> <right> <ms>   (speeds -255..255)
 *   dome left|right <speed> <ms> dome center
 *   sound <group> [track]        (no track = droid picks one and animates)
 *   volume <0-31>
 *   led on|off <mask|all>        leds auto|manual [mask|all]
 *   script <id>                  wait <ms>
 *   stop                         raw <hex>
 *   loop <n> ... end
 */
sealed interface Step {
    data class Drive(val left: Int, val right: Int, val ms: Int) : Step
    data class Dome(val speed: Int, val ms: Int) : Step
    data object DomeCenter : Step
    data class Sound(val group: Int, val track: Int?) : Step
    data class Volume(val level: Int) : Step
    data class Led(val on: Boolean, val mask: Int) : Step
    data class LedAuto(val auto: Boolean, val mask: Int) : Step
    data class Script(val id: Int) : Step
    data class Wait(val ms: Int) : Step
    data object Stop : Step
    class Raw(val bytes: ByteArray) : Step
    data class Loop(val count: Int, val steps: List<Step>) : Step
}

data class ParseResult(val steps: List<Step>, val errors: List<String>) {
    val ok get() = errors.isEmpty()
}

object RoutineParser {
    private const val MAX_MS = 60_000

    fun parse(text: String): ParseResult {
        val errors = mutableListOf<String>()
        val stack = ArrayDeque<Pair<Int, MutableList<Step>>>()
        stack.addLast(1 to mutableListOf())

        text.lines().forEachIndexed { idx, rawLine ->
            val lineNo = idx + 1
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) return@forEachIndexed
            val t = line.split(Regex("\\s+")).map { it.lowercase() }
            fun err(msg: String) { errors += "line $lineNo: $msg" }
            fun int(i: Int, min: Int, max: Int): Int? {
                val v = t.getOrNull(i)?.let { s ->
                    if (s.startsWith("0x")) s.drop(2).toIntOrNull(16) else s.toIntOrNull()
                }
                if (v == null) { err("expected a number at position ${i + 1}"); return null }
                if (v !in min..max) { err("$v out of range $min..$max"); return null }
                return v
            }
            fun mask(i: Int): Int? = if (t.getOrNull(i) == "all") RUnitLed.ALL else int(i, 0, 255)
            fun add(s: Step?) { if (s != null) stack.last().second += s }

            when (t[0]) {
                "forward", "back" -> {
                    val s = int(1, 0, 255); val ms = int(2, 0, MAX_MS)
                    if (s != null && ms != null) add(Step.Drive(if (t[0] == "back") -s else s, if (t[0] == "back") -s else s, ms))
                }
                "spin" -> {
                    val dir = t.getOrNull(1)
                    val s = int(2, 0, 255); val ms = int(3, 0, MAX_MS)
                    when {
                        dir != "left" && dir != "right" -> err("spin needs left or right")
                        s != null && ms != null -> add(if (dir == "left") Step.Drive(-s, s, ms) else Step.Drive(s, -s, ms))
                    }
                }
                "drive" -> {
                    val l = int(1, -255, 255); val r = int(2, -255, 255); val ms = int(3, 0, MAX_MS)
                    if (l != null && r != null && ms != null) add(Step.Drive(l, r, ms))
                }
                "dome" -> when (t.getOrNull(1)) {
                    "center", "centre" -> add(Step.DomeCenter)
                    "left", "right" -> {
                        val s = int(2, 0, 255); val ms = int(3, 0, MAX_MS)
                        if (s != null && ms != null) add(Step.Dome(if (t[1] == "left") -s else s, ms))
                    }
                    else -> err("dome needs left, right or center")
                }
                "sound" -> {
                    val g = int(1, 1, 12)
                    val tr = if (t.size > 2) int(2, 1, 99) else null
                    if (g != null && (t.size <= 2 || tr != null)) add(Step.Sound(g, tr))
                }
                "volume" -> add(int(1, 0, 31)?.let { Step.Volume(it) })
                "led" -> {
                    val on = when (t.getOrNull(1)) { "on" -> true; "off" -> false; else -> null }
                    if (on == null) err("led needs on or off") else add(mask(2)?.let { Step.Led(on, it) })
                }
                "leds" -> {
                    val auto = when (t.getOrNull(1)) { "auto" -> true; "manual" -> false; else -> null }
                    val m = if (t.size > 2) mask(2) else RUnitLed.ALL
                    if (auto == null) err("leds needs auto or manual") else if (m != null) add(Step.LedAuto(auto, m))
                }
                "script" -> {
                    val id = int(1, 1, 255)
                    if (id != null) { if (id in BLOCKED_SCRIPTS) err("script $id is blocked (full-throttle test)") else add(Step.Script(id)) }
                }
                "wait" -> add(int(1, 0, MAX_MS)?.let { Step.Wait(it) })
                "stop" -> add(Step.Stop)
                "raw" -> {
                    val bytes = t.drop(1).joinToString("").hexToBytesOrNull()
                    if (bytes == null) err("raw needs hex bytes") else add(Step.Raw(bytes))
                }
                "loop" -> {
                    val n = int(1, 1, 100)
                    if (n != null) stack.addLast(n to mutableListOf())
                }
                "end" -> {
                    if (stack.size == 1) err("end without loop") else {
                        val (n, body) = stack.removeLast()
                        add(Step.Loop(n, body))
                    }
                }
                else -> err("unknown command '${t[0]}'")
            }
        }
        if (stack.size > 1) errors += "missing 'end' for ${stack.size - 1} loop(s)"
        return ParseResult(stack.first().second, errors)
    }

    /** Rough duration estimate in ms. */
    fun duration(steps: List<Step>): Long = steps.sumOf { s ->
        when (s) {
            is Step.Drive -> s.ms.toLong()
            is Step.Dome -> s.ms.toLong()
            is Step.Wait -> s.ms.toLong()
            is Step.Loop -> s.count * duration(s.steps)
            else -> 0L
        }
    }
}

/** What a new routine opens with: a short script that runs as it is and shows most of the commands. */
val STARTER_ROUTINE = """
    # A starter routine: change it, test it, save it.
    # One step per line. Text after a # is a note.
    # Speeds are 0 to 255, times in milliseconds.

    volume 20            # 0 to 31
    sound 1              # bank 1, the droid picks the track
    dome left 140 500    # left or right, speed, time
    dome right 140 1000
    dome center

    leds manual all      # take over the dome lights
    loop 3               # repeat down to end
      led off all
      wait 150
      led on all
      wait 150
    end
    leds auto            # hand the lights back

    forward 130 600      # speed, time
    wait 300
    back 130 600
    spin left 150 400    # turn on the spot
    spin right 150 400
    drive 180 120 800    # left wheel, right wheel, time
    stop                 # stop every motor

    sound 2 1            # bank 2, track 1
    # script 3           # a built-in reaction: remove the first # to run it
""".trimIndent() + "\n"

val PRESET_ROUTINES = linkedMapOf(
    "Look around" to """
        # scan the room with the dome
        leds auto
        sound 1
        dome left 140 700
        wait 400
        dome right 140 1400
        wait 400
        dome center
        sound 2
    """.trimIndent(),
    "Shelf chatter" to """
        # dome, chirps and lights only, so it plays while parked
        sound 1
        dome left 180 300
        dome right 180 600
        dome center
        leds manual 7
        led on 7
        wait 300
        led off 7
        sound 2
        dome right 120 400
        dome center
        leds auto
    """.trimIndent(),
    "Happy wiggle" to """
        volume 24
        sound 2
        loop 3
          spin left 150 250
          spin right 150 250
        end
        dome left 200 300
        dome right 200 300
        dome center
        sound 3
    """.trimIndent(),
    "Patrol" to """
        # drive a slow square-ish loop
        loop 4
          forward 120 1200
          wait 300
          spin right 150 600
          wait 300
          sound 1
        end
        stop
    """.trimIndent(),
    "Alarm" to """
        sound 5
        loop 4
          led off all
          wait 150
          led on all
          wait 150
        end
        leds auto
        spin left 220 900
        sound 7
    """.trimIndent(),
)
