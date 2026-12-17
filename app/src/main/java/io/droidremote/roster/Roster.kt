package io.droidremote.roster

import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

/** Hardware-specific tuning that belongs to one droid, not to the app. */
data class Calibration(
    val driveStart: Int = 120,
    val domeStart: Int = 110,
    val swapWheels: Boolean = false,
    val invertDome: Boolean = false,
    val domeViaMotor2: Boolean = false,
    val volume: Int = 24,
)

data class SavedDroid(
    val address: String,
    val name: String,
    /** Personality chip id from the droid's advert, 0 when unknown. */
    val personality: Int = 0,
    /** Affiliation index from the advert (1 scoundrel, 5 resistance, 9 first order), -1 when unknown. */
    val affiliation: Int = -1,
    val calibration: Calibration = Calibration(),
    val claimedAt: Long = 0L,
    val lastConnectedAt: Long = 0L,
    /** What it looks like, entered by hand; null until the owner fills in the build sheet. */
    val build: DroidBuild? = null,
    /** Parked: the wheels are locked so it can sit on a shelf. Kept per droid, across restarts. */
    val parked: Boolean = false,
    /**
     * What the owner saw each built-in script do: true, the wheels moved; false, it stayed put.
     * Only scripts that stayed put run while parked. Kept per droid, since reactions differ by chip.
     */
    val scriptMoves: Map<Int, Boolean> = emptyMap(),
) {
    /**
     * False for a droid built on paper before the real one was claimed: it has a name and a build but no
     * Bluetooth address yet, only a stand-in id, so there is nothing to connect to.
     */
    val claimed: Boolean get() = !address.startsWith(PLAN_PREFIX)

    companion object {
        /** Starts the stand-in id of a droid that hasn't been claimed; no Bluetooth address can start this way. */
        const val PLAN_PREFIX = "plan:"
    }

    /** Scripts seen to stay put, so they can run while parked. */
    val stillScripts: Set<Int> get() = scriptMoves.filterValues { !it }.keys

    /** The saved build, or a stand-in guessed from its personality chip. */
    val buildOrGuess: DroidBuild get() = build ?: DroidBuild.forPersonality(personality)
}

data class Roster(val droids: List<SavedDroid> = emptyList(), val activeAddress: String? = null) {
    val active: SavedDroid? get() = droids.firstOrNull { it.address == activeAddress }

    fun find(address: String) = droids.firstOrNull { it.address.equals(address, ignoreCase = true) }

    /** Adds or replaces by address, and makes it active. */
    fun upsert(d: SavedDroid) = copy(droids = droids.filterNot { it.address.equals(d.address, true) } + d, activeAddress = d.address)

    fun update(address: String, f: (SavedDroid) -> SavedDroid) =
        copy(droids = droids.map { if (it.address.equals(address, true)) f(it) else it })

    fun remove(address: String): Roster {
        val left = droids.filterNot { it.address.equals(address, true) }
        val active = if (activeAddress.equals(address, true)) left.maxByOrNull { it.lastConnectedAt }?.address else activeAddress
        return Roster(left, active)
    }

    fun setActive(address: String) = if (find(address) != null) copy(activeAddress = find(address)!!.address) else this
}

object RosterCodec {
    fun encode(r: Roster): String = JSONObject().apply {
        put("version", 1)
        put("active", r.activeAddress ?: JSONObject.NULL)
        put("droids", JSONArray().apply {
            r.droids.forEach { d ->
                put(JSONObject().apply {
                    put("address", d.address)
                    put("name", d.name)
                    put("personality", d.personality)
                    put("affiliation", d.affiliation)
                    put("claimedAt", d.claimedAt)
                    put("lastConnectedAt", d.lastConnectedAt)
                    if (d.parked) put("parked", true)
                    if (d.scriptMoves.isNotEmpty()) put("scriptMoves", JSONObject().apply { d.scriptMoves.forEach { (id, m) -> put(id.toString(), m) } })
                    put("calibration", JSONObject().apply {
                        val c = d.calibration
                        put("driveStart", c.driveStart); put("domeStart", c.domeStart)
                        put("swapWheels", c.swapWheels); put("invertDome", c.invertDome)
                        put("domeViaMotor2", c.domeViaMotor2); put("volume", c.volume)
                    })
                    d.build?.let { put("build", BuildCodec.encode(it)) }
                })
            }
        })
    }.toString()

    /** Bad or missing data decodes to an empty roster rather than crashing the app. */
    fun decode(json: String?): Roster {
        if (json.isNullOrBlank()) return Roster()
        return runCatching {
            val o = JSONObject(json)
            val arr = o.optJSONArray("droids") ?: JSONArray()
            val droids = (0 until arr.length()).mapNotNull { i ->
                val d = arr.optJSONObject(i) ?: return@mapNotNull null
                val address = d.optString("address").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val c = d.optJSONObject("calibration") ?: JSONObject()
                val def = Calibration()
                SavedDroid(
                    address = address,
                    name = d.optString("name").ifBlank { address },
                    personality = d.optInt("personality", 0),
                    affiliation = d.optInt("affiliation", -1),
                    claimedAt = d.optLong("claimedAt", 0L),
                    lastConnectedAt = d.optLong("lastConnectedAt", 0L),
                    parked = d.optBoolean("parked", false),
                    scriptMoves = d.optJSONObject("scriptMoves")?.let { o ->
                        o.keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { it to o.optBoolean(k) } }.toMap()
                    } ?: emptyMap(),
                    calibration = Calibration(
                        driveStart = c.optInt("driveStart", def.driveStart),
                        domeStart = c.optInt("domeStart", def.domeStart),
                        swapWheels = c.optBoolean("swapWheels", def.swapWheels),
                        invertDome = c.optBoolean("invertDome", def.invertDome),
                        domeViaMotor2 = c.optBoolean("domeViaMotor2", def.domeViaMotor2),
                        volume = c.optInt("volume", def.volume),
                    ),
                    build = BuildCodec.decode(d.optJSONObject("build")),
                )
            }
            val active = if (o.isNull("active")) null else o.optString("active").takeIf { a -> droids.any { it.address == a } }
            Roster(droids, active)
        }.getOrDefault(Roster())
    }

    /**
     * Versions before the roster kept one droid's address and calibration as loose prefs.
     * Turn that into a single saved droid so nobody loses their tuning on update.
     */
    fun migrate(lastAddress: String?, legacy: Calibration?, now: Long): Roster {
        if (lastAddress.isNullOrBlank()) return Roster()
        val d = SavedDroid(
            address = lastAddress,
            name = "My droid",
            calibration = legacy ?: Calibration(),
            claimedAt = now,
            lastConnectedAt = now,
        )
        return Roster(listOf(d), d.address)
    }
}

/** Designation suggestions in the style of each droid line, avoiding well-known canon droids. */
object Designations {
    private val CANON = setOf(
        "R2-D2", "R5-D4", "R2-Q5", "R4-P17", "R3-S6", "R2-KT", "R4-G9", "R5-J2", "R4-M9", "R4-P44",
        "BB-8", "BB-9E", "C1-10P", "BD-1", "CB-23", "D-O", "R3-A2", "R2-SHP", "R1-J5",
    )
    private const val LETTERS = "ABCDEFGHJKLMNPQRSTVWXZ" // no I, O, U, Y: reads cleaner as stencil

    fun suggest(personality: Int, rnd: Random = Random.Default): String {
        repeat(50) {
            val s = build(personality, rnd)
            if (s !in CANON) return s
        }
        return build(personality, rnd)
    }

    private fun build(p: Int, rnd: Random): String {
        fun d(from: Int = 1) = (from + rnd.nextInt(10 - from)).toString()
        fun l() = LETTERS[rnd.nextInt(LETTERS.length)].toString()
        return when (p) {
            0x02 -> "BB-${d()}${l()}"
            0x09 -> "CB-${d()}${d(0)}"
            0x0B -> "C1-${d()}${l()}"
            0x0C -> "D-${l()}${d()}"
            0x0E -> "BD-${d()}${l()}"
            0x0F -> "AL-${d()}${l()}"
            else -> { // R-series and its colour personalities
                val series = listOf("2", "3", "4", "5", "7", "9").random(rnd)
                when (rnd.nextInt(3)) {
                    0 -> "R$series-${l()}${d()}"
                    1 -> "R$series-${d()}${l()}"
                    else -> "R$series-${l()}${l()}${d()}"
                }
            }
        }
    }
}

/** Map BLE signal strength to scanner radius, 0 = centre (close), 1 = rim (barely heard). */
fun rssiToRadius(rssi: Int): Float = ((-rssi - 40).toFloat() / 60f).coerceIn(0.22f, 1f)
