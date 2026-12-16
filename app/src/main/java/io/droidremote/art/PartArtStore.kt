package io.droidremote.art

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.caverock.androidsvg.SVG
import io.droidremote.roster.DroidBuild
import io.droidremote.roster.Slot
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** One loaded drawing. The parsed SVG is kept so rendering doesn't re-parse every frame. */
class ArtPiece(val name: String, val svg: SVG, val marks: ArtMarks)

/**
 * Parse one imported file. Entity expansion is off: these files come from outside the app, and
 * nothing a part drawing needs uses it.
 */
fun parsePiece(name: String, text: String): ArtPiece {
    SVG.setInternalEntitiesEnabled(false)
    val marks = ArtMarks.parse(text) ?: error("no size")
    val svg = SVG.getFromString(text)
    // The app places each drawing by its viewBox. A width and height on the root (Inkscape and Illustrator
    // always write them) would otherwise set the drawing's size and ignore where it's put.
    val vb = marks.viewBox
    svg.setDocumentViewBox(vb.left, vb.top, vb.width, vb.height)
    svg.setDocumentWidth("100%")
    svg.setDocumentHeight("100%")
    return ArtPiece(name, svg, marks)
}

/** Everything loaded, by lower-case file name without the extension. */
class PartArt(val pieces: Map<String, ArtPiece>) {
    /** These drawings, with [over]'s replacing any of the same name. */
    operator fun plus(over: PartArt) = PartArt(pieces + over.pieces)

    val isEmpty: Boolean get() = pieces.isEmpty()

    fun get(key: ArtKey, colourway: String? = null): ArtPiece? =
        colourway?.let { pieces[it.lowercase()] } ?: key.names.firstNotNullOfOrNull { pieces[it.lowercase()] }

    fun forSlot(b: DroidBuild, slot: Slot): Pair<ArtKey, ArtPiece>? {
        val (key, id) = artFor(b, slot)
        return get(key, id)?.let { key to it }
    }

    /** Shapes with a drawing loaded, and the ones still on the built-in art. */
    fun covered(): Set<ArtKey> = ArtKey.entries.filter { k -> k.names.any { it.lowercase() in pieces } }.toSet()
}

data class ImportResult(val added: List<String>, val skipped: List<String>)

/** The drawings that ship with the app, in assets/part-art. */
fun loadBundledArt(context: Context): PartArt {
    val names = context.assets.list(BUNDLED_DIR).orEmpty().filter { it.endsWith(".svg", true) }
    val pieces = names.mapNotNull { n ->
        runCatching { parsePiece(n.dropLast(4), context.assets.open("$BUNDLED_DIR/$n").use { it.readBytes().toString(Charsets.UTF_8) }) }.getOrNull()
    }
    return PartArt(pieces.associateBy { it.name.lowercase() })
}

const val BUNDLED_DIR = "part-art"

/**
 * Keeps imported SVGs in the app's private files. Accepts single SVGs or a ZIP of them; only files
 * named after a part shape or a catalog part id are kept.
 */
class PartArtStore(private val context: Context) {
    private val dir = File(context.filesDir, "part-art")

    fun load(): PartArt {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".svg", true) }.orEmpty()
        val pieces = files.mapNotNull { f -> runCatching { piece(f.nameWithoutExtension, f.readText()) }.getOrNull() }
        return PartArt(pieces.associateBy { it.name.lowercase() })
    }

    fun clear() {
        dir.listFiles().orEmpty().forEach { it.delete() }
    }

    fun import(uris: List<Uri>): ImportResult {
        dir.mkdirs()
        val added = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        fun take(rawName: String, input: InputStream) {
            // Only the file's own name counts, so a ZIP can't write outside the folder.
            val base = rawName.substringAfterLast('/').substringAfterLast('\\')
            if (!base.endsWith(".svg", true) || base.startsWith(".")) return
            val name = base.dropLast(4)
            if (!ArtKey.accepts(name)) { skipped += "$base (not a part name)"; return }
            val bytes = input.readLimited(MAX_BYTES) ?: run { skipped += "$base (over 1 MB)"; return }
            val text = bytes.toString(Charsets.UTF_8)
            if (runCatching { piece(name, text) }.isFailure) { skipped += "$base (not a readable SVG)"; return }
            File(dir, name.lowercase() + ".svg").writeText(text)
            added += base
        }
        uris.take(MAX_FILES).forEach { uri ->
            val name = displayName(uri) ?: uri.lastPathSegment ?: "file"
            context.contentResolver.openInputStream(uri)?.use { input ->
                if (name.endsWith(".zip", true)) {
                    ZipInputStream(input).use { zip ->
                        var count = 0
                        while (true) {
                            val e = zip.nextEntry ?: break
                            if (!e.isDirectory && count++ < MAX_FILES) take(e.name, zip)
                        }
                    }
                } else {
                    take(name, input)
                }
            } ?: run { skipped += "$name (couldn't open)" }
        }
        return ImportResult(added, skipped)
    }

    private fun piece(name: String, text: String): ArtPiece = parsePiece(name, text)

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun InputStream.readLimited(limit: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > limit) return null
        }
        return out.toByteArray()
    }

    companion object {
        const val MAX_BYTES = 1 shl 20
        const val MAX_FILES = 200
    }
}
