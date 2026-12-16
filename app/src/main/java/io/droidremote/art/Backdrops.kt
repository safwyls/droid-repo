package io.droidremote.art

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.InputStream
import io.droidremote.roster.DroidLine

/**
 * A photo behind the droid, with where a droid would stand in it. [anchorX]/[anchorY] is that spot on the floor
 * (0..1 of the picture), [perInch] how tall an inch is there (a share of the picture's height, from the horizon
 * and things of known size around it), and [viewX] where a thumbnail of it centres.
 */
data class BackdropPhoto(
    val id: String,
    val label: String,
    val anchorX: Float,
    val anchorY: Float,
    val perInch: Float,
    val viewX: Float,
)

object Backdrops {
    const val NONE = "none"
    const val OWN = "own"
    const val DEFAULT = "corridor"

    /**
     * Sam's photos from Galaxy's Edge, bundled in assets/backdrops. Scales come from the horizon line and objects of
     * known size (crate, barriers, landing-gear chocks, stormtroopers), so a droid drawn at that spot is life-size against the scene.
     */
    val PHOTOS = listOf(
        BackdropPhoto("corridor", "Falcon corridor", anchorX = 0.52f, anchorY = 0.93f, perInch = 0.00773f, viewX = 0.50f),
        BackdropPhoto("workshop", "Speeder workshop", anchorX = 0.55f, anchorY = 0.88f, perInch = 0.00604f, viewX = 0.55f),
        BackdropPhoto("falcon", "Millennium Falcon", anchorX = 0.58f, anchorY = 0.94f, perInch = 0.00700f, viewX = 0.50f),
        BackdropPhoto("xwing-side", "X-wing, side", anchorX = 0.74f, anchorY = 0.88f, perInch = 0.00822f, viewX = 0.62f),
        BackdropPhoto("xwing-front", "X-wing, front", anchorX = 0.26f, anchorY = 0.86f, perInch = 0.00800f, viewX = 0.40f),
        // portrait; scaled from the stormtroopers (6 ft, heads just above the horizon, so the camera's about 5 ft up)
        BackdropPhoto("hangar", "Star Destroyer hangar", anchorX = 0.40f, anchorY = 0.76f, perInch = 0.00470f, viewX = 0.42f),
    )

    /**
     * How tall a real droid of each line is (starwars.com databank and dimensions.com): an astromech like R2-D2
     * 1.09 m, Chopper 1.04 m, BB-8 67 cm. The droid in the scene is drawn at that height, not the Droid Depot toy's.
     */
    fun realInches(line: DroidLine): Float = when (line) {
        DroidLine.R, DroidLine.ALT -> 42.9f
        DroidLine.C -> 40.9f
        DroidLine.BB -> 26.5f
    }

    fun photo(id: String) = PHOTOS.firstOrNull { it.id == id }
    fun focusX(id: String) = photo(id)?.viewX ?: 0.5f
    fun isBundled(id: String) = photo(id) != null

    /** The largest edge an owner's photo is kept at: plenty for a phone screen, small on disk. */
    const val MAX_EDGE = 2048

}

/** A photo drawn at [zoom] screen pixels per photo pixel, with its top-left at (-[left], -[top]) in the view. */
data class PhotoLayout(val zoom: Float, val left: Float, val top: Float)

/**
 * Fits a photo to a droid already laid out in a [boxW] x [boxH] view: its feet at ([feetX], [feetY]) and
 * [pxPerInch] screen pixels to the real droid's inch. The photo is zoomed so an inch at its anchor matches and
 * moved so the anchor is under the feet; if that would leave a gap at an edge, it zooms or slides just enough to fill the view.
 */
fun photoLayout(p: BackdropPhoto, imgW: Int, imgH: Int, boxW: Float, boxH: Float, feetX: Float, feetY: Float, pxPerInch: Float): PhotoLayout {
    val zoom = maxOf(pxPerInch / (p.perInch * imgH), boxW / imgW, boxH / imgH)
    val w = imgW * zoom
    val h = imgH * zoom
    return PhotoLayout(zoom, (p.anchorX * w - feetX).coerceIn(0f, w - boxW), (p.anchorY * h - feetY).coerceIn(0f, h - boxH))
}

/** Loads the bundled backdrops and keeps the owner's own photo in the app's private files. */
class BackdropStore(private val context: Context) {
    private val own = File(context.filesDir, "backdrop.jpg")

    val hasOwn: Boolean get() = own.isFile && own.length() > 0

    /** The picture for [id], scaled down so its longer edge is near [maxEdge]; null for none or a missing photo. */
    fun load(id: String, maxEdge: Int = Backdrops.MAX_EDGE): Bitmap? = when {
        Backdrops.isBundled(id) -> decode(maxEdge) { context.assets.open("backdrops/$id.webp") }
        id == Backdrops.OWN && hasOwn -> decode(maxEdge) { own.inputStream() }
        else -> null
    }

    /** Copy a photo the owner picked, scaled down and saved as JPEG. False if it isn't a readable image. */
    fun import(uri: Uri): Boolean {
        val bmp = decode(Backdrops.MAX_EDGE) { context.contentResolver.openInputStream(uri) ?: error("no stream") } ?: return false
        own.parentFile?.mkdirs()
        val tmp = File(own.parentFile, "backdrop.tmp")
        tmp.outputStream().use { if (!bmp.compress(Bitmap.CompressFormat.JPEG, 85, it)) return false }
        return tmp.renameTo(own)
    }

    fun clearOwn() { own.delete() }

    private fun decode(maxEdge: Int, open: () -> InputStream): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
        open().use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
    }.getOrNull()
}
