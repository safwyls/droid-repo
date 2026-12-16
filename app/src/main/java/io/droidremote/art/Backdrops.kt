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
 * and things of known size around it), and [viewX] where the view centres when it can't show the whole width.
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
     * known size (crate, barriers, landing-gear chocks), so a droid drawn at that spot is life-size against the scene.
     */
    val PHOTOS = listOf(
        BackdropPhoto("corridor", "Falcon corridor", anchorX = 0.52f, anchorY = 0.93f, perInch = 0.00773f, viewX = 0.50f),
        BackdropPhoto("workshop", "Speeder workshop", anchorX = 0.55f, anchorY = 0.88f, perInch = 0.00604f, viewX = 0.55f),
        BackdropPhoto("falcon", "Millennium Falcon", anchorX = 0.58f, anchorY = 0.94f, perInch = 0.00700f, viewX = 0.50f),
        BackdropPhoto("xwing-side", "X-wing, side", anchorX = 0.74f, anchorY = 0.88f, perInch = 0.00822f, viewX = 0.62f),
        BackdropPhoto("xwing-front", "X-wing, front", anchorX = 0.26f, anchorY = 0.86f, perInch = 0.00800f, viewX = 0.40f),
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

    /** An R unit's real height: the view zooms so one would fill a share of it, if the photo allows. */
    const val REF_INCHES = 42.9f
    /** The Lights tab shows the scene; the build sheet zooms in so the parts are clear. */
    const val SCENE_SHARE = 0.30f
    const val BUILD_SHARE = 0.50f
    /** Screen pixels per photo pixel at most, so a small photo isn't blown up into mush (the droid gets smaller instead). */
    const val MAX_ZOOM = 3f
    /** Room under the droid's feet, as a share of the view. */
    const val FOOT_ROOM = 0.08f
}

/**
 * How a photo sits in a [boxW] x [boxH] view with the droid at its anchor: the photo is drawn at [zoom] screen
 * pixels per photo pixel (zoomed so an R unit fills [share] of the height) with its top-left at (-[left], -[top]); the droid's feet go at ([footX], [footY]); an inch
 * there is [pxPerInch] screen pixels.
 */
data class SceneLayout(val zoom: Float, val left: Float, val top: Float, val footX: Float, val footY: Float, val pxPerInch: Float)

fun sceneLayout(p: BackdropPhoto, imgW: Int, imgH: Int, boxW: Float, boxH: Float, share: Float = Backdrops.SCENE_SHARE): SceneLayout {
    val refPx = Backdrops.REF_INCHES * p.perInch * imgH
    val zoom = maxOf(minOf(share * boxH / refPx, Backdrops.MAX_ZOOM), boxW / imgW, boxH / imgH)
    val w = imgW * zoom
    val h = imgH * zoom
    val ax = p.anchorX * w
    val ay = p.anchorY * h
    // centre on the composition, but keep the droid well inside the view, and the view inside the photo
    val margin = boxW * 0.2f
    val left = (p.viewX * w - boxW / 2f).coerceIn(ax - boxW + margin, ax - margin).coerceIn(0f, w - boxW)
    val top = (ay - boxH * (1f - Backdrops.FOOT_ROOM)).coerceIn(0f, h - boxH)
    return SceneLayout(zoom, left, top, ax - left, ay - top, p.perInch * imgH * zoom)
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
