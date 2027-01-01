package com.example

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import com.example.core.Account
import com.example.core.AccountKind
import com.example.core.AccountPreferences
import com.example.core.AppLanguage
import com.example.core.EnglishStrings
import com.example.core.MedicineFilePdf
import com.example.core.NepaliStrings
import com.example.core.PAGE_HEIGHT
import com.example.core.PAGE_WIDTH
import com.example.data.Ambulance
import com.example.data.MedicineFile
import com.example.data.MedicineGuide
import com.example.data.MedicinePack
import com.example.data.Prescription
import com.example.data.PrescriptionMedicine
import com.example.data.isPackOnly
import com.example.viewmodel.DriverForm
import com.example.viewmodel.UserForm
import com.google.firebase.Timestamp
import java.io.File
import java.util.Date
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MedicineFileTest {
    private val strip = PrescriptionMedicine(
        name = "FLEXON", activeIngredient = "Ibuprofen + Paracetamol", dosage = "400/325 mg",
        pack = MedicinePack("pack.png", "FLEXON", "400/325 mg", "Tablet", "Aristo", "A123", "08/2027"),
    )
    private val slip = Prescription(
        id = "s1", doctorName = "Dr. Example", prescriptionDate = "2083-09-14",
        medicines = listOf(
            PrescriptionMedicine(name = "Pantop 40", activeIngredient = "Pantoprazole", dosage = "40 mg"),
            PrescriptionMedicine(name = "Tab. Flexon", frequency = "1-0-1", instructions = "After food"),
        ),
    )
    private val loose = Prescription(id = "p1", medicines = listOf(strip))

    private fun usesOf(name: String, ingredient: String = "") =
        MedicineGuide.usesOf(PrescriptionMedicine(name = name, activeIngredient = ingredient)).map { it.ingredient }

    @Test
    fun usesComeFromTheListAndNeverFromAGuess() {
        assertEquals(setOf("Ibuprofen", "Paracetamol"), usesOf("Flexon").toSet())
        assertEquals(listOf("Pantoprazole"), usesOf("Anything", "Pantoprazole"))
        assertTrue(usesOf("Zzyzx 500").isEmpty())
        assertTrue(usesOf("").isEmpty())
        // A name inside a longer word is a different medicine.
        assertTrue(usesOf("Xparacetamolum").isEmpty())
        MedicineGuide.usesOf(strip).forEach { assertTrue(it.english.isNotBlank() && it.nepali.isNotBlank()) }
    }

    @Test
    fun aPackFindsTheSlipItWasBoughtFor() {
        val link = MedicineFile.findSlipFor(strip, listOf(loose, slip))!!
        assertEquals("s1" to 1, link.prescriptionId to link.index)
        assertTrue(link.isSameMedicine)

        val kept = MedicineFile.withPack(slip, link, strip)
        assertEquals(slip.medicines[0], kept[0])
        assertEquals("What the doctor wrote must stay", listOf("Tab. Flexon", "1-0-1", "After food"), kept[1].let { listOf(it.name, it.frequency, it.instructions) })
        assertEquals("A123", kept[1].pack?.batch)
        // That medicine has its pack now, so a second strip is not offered the same place.
        assertNull(MedicineFile.findSlipFor(strip, listOf(slip.copy(medicines = kept))))
        assertFalse(MedicineFile.linkTo(slip, 0, strip)!!.isSameMedicine)
        assertTrue(loose.isPackOnly)
        assertFalse(slip.isPackOnly)
    }

    @Test
    fun theFileIsSearchedByNameDoctorAndUse() {
        assertTrue(MedicineFile.matches(slip, "example flexon"))
        assertTrue(MedicineFile.matches(loose, "fever"))
        assertFalse(MedicineFile.matches(loose, "fever zzz"))
    }

    /** The JVM has no PDF writer, so the pages are drawn as pictures. Set PARCHA_SHOTS to a folder to keep them. */
    @Test
    fun theFileIsDrawnOnAsManyPagesAsItNeeds() {
        val app = RuntimeEnvironment.getApplication()
        val folder = File(app.filesDir, "prescriptions").apply { mkdirs() }
        val picture = System.getenv("PARCHA_LIVE_PACKS")?.let { BitmapFactory.decodeFile("$it/flexon-0.png") }
            ?: Bitmap.createBitmap(1200, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF9FB4C7.toInt()) }
        File(folder, "pack.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val kept = slip.copy(medicines = MedicineFile.withPack(slip, MedicineFile.findSlipFor(strip, listOf(slip))!!, strip))
        for ((name, language) in listOf("english" to AppLanguage.ENGLISH, "nepali" to AppLanguage.NEPALI)) {
            val pages = mutableListOf<Bitmap>()
            val strings = if (language == AppLanguage.NEPALI) NepaliStrings else EnglishStrings
            val note = loose.copy(rawNotes = "A long note. ".repeat(600))
            MedicineFilePdf.draw(app, listOf(kept) + List(4) { loose } + note, strings, language) {
                val sheet = Bitmap.createBitmap(PAGE_WIDTH * 2, PAGE_HEIGHT * 2, Bitmap.Config.ARGB_8888)
                sheet.eraseColor(Color.WHITE)
                pages += sheet
                Canvas(sheet).apply { scale(2f, 2f) }
            }
            assertTrue("$name ${pages.size}", pages.size in 4..8)
            pages.forEachIndexed { i, sheet ->
                val pixels = IntArray(sheet.width * sheet.height)
                sheet.getPixels(pixels, 0, sheet.width, 0, 0, sheet.width, sheet.height)
                val inked = pixels.indices.filter { pixels[it] != Color.WHITE }
                assertTrue("$name page $i is blank", inked.isNotEmpty())
                // Nothing may run into the margins, where it would be cut off in print.
                assertTrue("$name page $i", inked.all { it % sheet.width in 76..sheet.width - 76 && it / sheet.width in 76..sheet.height - 76 })
                System.getenv("PARCHA_SHOTS")?.let { folder ->
                    File(folder).mkdirs()
                    File(folder, "pdf-$name-$i.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
        }
    }

    @Test
    fun eachPersonOnThePhoneKeepsTheirOwnAccountType() = runBlocking {
        val accounts = AccountPreferences(RuntimeEnvironment.getApplication())
        assertEquals(Account(), accounts.account("one").first())
        accounts.save("one", Account(AccountKind.USER, " 9800000000 ", "Patan"))
        accounts.save("two", Account(AccountKind.DRIVER))
        assertEquals(Account(AccountKind.USER, "9800000000", "Patan"), accounts.account("one").first())
        assertEquals(Account(AccountKind.DRIVER), accounts.account("two").first())
    }

    @Test
    fun signUpFormsNeedEveryDetail() {
        assertTrue(UserForm("Test Person", "980", "Patan").isComplete)
        assertFalse(UserForm("Test Person", "phone", "Patan").isComplete)
        assertFalse(UserForm("Test Person", "980", " ").isComplete)
        val driver = DriverForm("Test Driver", "980", "D-1", "BA 1", "Patan")
        assertTrue(driver.isComplete)
        assertFalse(driver.copy(plate = "").isComplete)
    }

    @Test
    fun aDriverIsShownOnlyWhileApprovedFreeAndRecentlyHeardFrom() {
        val now = 1_000_000_000_000L
        fun seen(minutes: Int) = Timestamp(Date(now - minutes * 60_000L))
        val free = Ambulance(providerVerified = true, availability = "AVAILABLE", updatedAt = seen(1))
        assertTrue(free.isFreshForRealEmergency(now))
        assertFalse(free.copy(updatedAt = seen(6)).isFreshForRealEmergency(now))
        assertFalse(free.copy(availability = "BUSY").isFreshForRealEmergency(now))
        assertFalse(free.copy(providerVerified = false).isFreshForRealEmergency(now))
        assertFalse(free.copy(updatedAt = null).isFreshForRealEmergency(now))
    }
}
