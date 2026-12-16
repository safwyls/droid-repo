package io.droidremote

import android.graphics.Bitmap
import android.net.Uri
import io.droidremote.art.BackdropStore
import io.droidremote.art.Backdrops
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class BackdropTest : VmHarness() {
    private fun photo(name: String = "pick.png"): Uri {
        val f = File(app.cacheDir, name)
        f.outputStream().use { Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(f)
    }

    private fun waitFor(done: () -> Boolean) = repeat(200) { if (!done()) { Thread.sleep(10); settle() } }

    @Test fun everyBundledPhotoIsThere() {
        val store = BackdropStore(app)
        Backdrops.PHOTOS.forEach { assertNotNull(it.id, store.load(it.id, 200)) }
        assertNull(store.load(Backdrops.NONE))
        assertNull(store.load(Backdrops.OWN))
        assertEquals(0.5f, Backdrops.focusX(Backdrops.OWN))
    }

    @Test fun defaultsToTheCorridorAndRemembersAChoice() {
        make()
        assertEquals(Backdrops.DEFAULT, vm.backdrop.value.id)
        vm.setBackdrop("falcon")
        assertEquals("falcon", make(null).backdrop.value.id)
        vm.setBackdrop(Backdrops.NONE)
        assertEquals(Backdrops.NONE, make(null).backdrop.value.id)
    }

    @Test fun unknownChoicesAreIgnored() {
        make()
        vm.setBackdrop("tatooine")
        vm.setBackdrop(Backdrops.OWN) // no photo of your own yet
        assertEquals(Backdrops.DEFAULT, vm.backdrop.value.id)
        make(null) { putString("backdrop", Backdrops.OWN) }
        assertEquals(Backdrops.DEFAULT, vm.backdrop.value.id)
        make(null) { putString("backdrop", "gone") }
        assertEquals(Backdrops.DEFAULT, vm.backdrop.value.id)
    }

    @Test fun yourOwnPhoto() {
        make()
        vm.importBackdrop(null)
        vm.importBackdrop(photo())
        waitFor { vm.hasOwnBackdrop.value }
        assertTrue(vm.hasOwnBackdrop.value)
        assertEquals(Backdrops.OWN, vm.backdrop.value.id)
        assertEquals(1, vm.backdrop.value.version)
        assertNotNull(BackdropStore(app).load(Backdrops.OWN))
        assertEquals(Backdrops.OWN, make(null).backdrop.value.id)
        vm.setBackdrop("workshop"); vm.setBackdrop(Backdrops.OWN)
        assertEquals(Backdrops.OWN, vm.backdrop.value.id)
        vm.removeOwnBackdrop()
        assertFalse(vm.hasOwnBackdrop.value)
        assertEquals(Backdrops.DEFAULT, vm.backdrop.value.id)
        vm.setBackdrop("falcon"); vm.importBackdrop(photo("b.png")); waitFor { vm.hasOwnBackdrop.value }
        vm.setBackdrop("falcon"); vm.removeOwnBackdrop()
        assertEquals("falcon", vm.backdrop.value.id)
    }

    @Test fun aPhotoThatCantBeRead() {
        // (Robolectric's legacy decoder takes any bytes as a picture, so a missing file stands in for a bad one)
        make()
        vm.importBackdrop(Uri.fromFile(File(app.cacheDir, "missing.jpg")))
        waitFor { vm.backdropNote.value != null }
        assertTrue(vm.backdropNote.value!!.startsWith("Couldn't read"))
        assertFalse(vm.hasOwnBackdrop.value)
        assertEquals(Backdrops.DEFAULT, vm.backdrop.value.id)
        vm.setBackdrop("falcon")
        assertNull(vm.backdropNote.value)
    }

    @Test fun bigPhotosAreScaledDown() {
        val f = File(app.cacheDir, "big.png")
        f.outputStream().use { Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val store = BackdropStore(app)
        assertTrue(store.import(Uri.fromFile(f)))
        val b = store.load(Backdrops.OWN, 1000)!!
        assertTrue(maxOf(b.width, b.height) <= 2000)
        store.clearOwn()
        assertFalse(store.hasOwn)
    }
}
