package io.droidremote.art

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.InputStream

/** A photo behind the droid. [focusX] (0 left, 1 right) is what stays in view when a wide or tall frame crops it. */
data class BackdropPhoto(val id: String, val label: String, val focusX: Float)

object Backdrops {
    const val NONE = "none"
    const val OWN = "own"
    const val DEFAULT = "corridor"

    /** Sam's photos from Galaxy's Edge, bundled in assets/backdrops. */
    val PHOTOS = listOf(
        BackdropPhoto("corridor", "Falcon corridor", 0.47f),
        BackdropPhoto("workshop", "Speeder workshop", 0.55f),
        BackdropPhoto("falcon", "Millennium Falcon", 0.42f),
        BackdropPhoto("xwing-side", "X-wing, side", 0.55f),
        BackdropPhoto("xwing-front", "X-wing, front", 0.48f),
    )

    fun focusX(id: String) = PHOTOS.firstOrNull { it.id == id }?.focusX ?: 0.5f
    fun isBundled(id: String) = PHOTOS.any { it.id == id }

    /** The largest edge an owner's photo is kept at: plenty for a phone screen, small on disk. */
    const val MAX_EDGE = 1600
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
