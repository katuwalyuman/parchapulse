package com.example

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import com.example.core.UiState
import com.example.data.CandidateExtraction
import com.example.data.LocalPrescriptionScanner
import com.example.data.MedicineGuide
import com.example.data.ParchaPulseRepository
import com.example.data.PhotoKind
import com.example.data.ScanFailure
import com.example.data.ScanException
import com.example.viewmodel.SLIP_CARD
import com.example.viewmodel.ScannerViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

private fun completion(content: String, finishReason: String = "stop"): String = JSONObject().put(
    "choices",
    JSONArray().put(
        JSONObject().put("finish_reason", finishReason).put("message", JSONObject().put("content", content)),
    ),
).toString()

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LocalPrescriptionScannerTest {

    private val amoxicillin = medicine("Amoxicillin", dosage = "500mg", frequency = "1-0-1", duration = "5 days")

    @Test
    fun `supported medicine is kept but never rated LOW`() {
        val result = parse("Tab. AMOXICILLIN 500 mg 1-0-1 x 5 days", amoxicillin)

        val medicine = result.medicines.single()
        assertEquals("Amoxicillin", medicine.name)
        assertEquals("500mg", medicine.dosage)
        assertEquals("1-0-1", medicine.frequency)
        assertEquals("MEDIUM", medicine.uncertainty)
        assertEquals("", result.rawNotes)
    }

    @Test
    fun `reworded frequency is left blank`() {
        // The model really does turn 1-0-1 into "Once daily".
        val result = parse("Amoxicillin 500mg 1-0-1 5 days", medicine("Amoxicillin", "500mg", "Once daily", "5 days"))

        val medicine = result.medicines.single()
        assertEquals("", medicine.frequency)
        assertEquals("500mg", medicine.dosage)
        assertEquals("5 days", medicine.duration)
        assertEquals("HIGH", medicine.uncertainty)
        assertEquals("Amoxicillin: copy frequency from the slip.", result.rawNotes)
    }

    @Test
    fun `name missing from the transcript is flagged`() {
        val result = parse("Cetamol 500mg", medicine("Paracetamol", "500mg"))
        assertEquals("HIGH", result.medicines.single().uncertainty)
        assertEquals("Check the name \"Paracetamol\".", result.rawNotes)
    }

    @Test
    fun `an ingredient that belongs to another medicine is not shown`() {
        // name, ingredient the model claims, ingredient to show, use to show
        val cases = listOf(
            // The model really did this: an antibiotic for a misspelled thyroid medicine.
            listOf("Levothroxine", "Levofloxacin", "", ""),
            listOf("Levothyroxine", "Levofloxacin", "Levothyroxine", "Levothyroxine"),
            listOf("Cetamol", "Cetamol", "Paracetamol", "Paracetamol"),
            listOf("Flexon 400", "Diclofenac", "Ibuprofen + Paracetamol", "Ibuprofen + Paracetamol"),
            listOf("Cetirizine 10mg", "Cetirizine", "Cetirizine", "Cetirizine"),
            listOf("Unlistedbrand", "Amlodipine", "", ""),
        )
        for ((name, claimed, ingredient, use) in cases) {
            val result = parse("Rx 1. Tab. $name", medicine(name, ingredient = claimed))
            val medicine = result.medicines.single()
            assertEquals(name, ingredient, medicine.activeIngredient)
            assertEquals(name, use, MedicineGuide.usesOf(medicine).joinToString(" + ") { it.ingredient })
            val isMismatch = claimed !in listOf(name, ingredient)
            assertEquals(name, if (isMismatch) "Check the ingredient of \"$name\"." else "", result.rawNotes)
            assertEquals(name, if (isMismatch) "HIGH" else "MEDIUM", medicine.uncertainty)
        }
    }

    @Test
    fun `an ingredient written on the slip is kept unless it is the next medicine`() {
        val written = parse("Unlistedbrand (Amlodipine) 5mg", medicine("Unlistedbrand", ingredient = "Amlodipine"))
        assertEquals("Amlodipine", written.medicines.single().activeIngredient)

        val next = parse(
            "1. Levothroxine 50mcg 2. Levofloxacin 500mg",
            medicine("Levothroxine", ingredient = "Levofloxacin"), medicine("Levofloxacin", ingredient = "Levofloxacin"),
        )
        assertEquals(listOf("", "Levofloxacin"), next.medicines.map { it.activeIngredient })
    }

    @Test
    fun `dose must match whole numbers`() {
        for ((dose, written) in listOf("50mg" to "250mg", "25mg" to "2.5mg", "5mg" to "2.5mg")) {
            val result = parse("Amoxicillin $written", medicine("Amoxicillin", dosage = dose))
            assertEquals("$dose vs $written", "", result.medicines.single().dosage)
        }
    }

    @Test
    fun `model HIGH rating is kept`() {
        val result = parse("Amoxicillin", medicine("Amoxicillin", uncertainty = "HIGH"))
        assertEquals("HIGH", result.medicines.single().uncertainty)
    }

    @Test
    fun `patient details in the transcript stay out of the saved notes`() {
        val result = parse("Patient: Test Person. Amoxicillin 250mg", medicine("Amoxicillin", "500mg"))
        assertFalse(result.rawNotes.contains("Test Person"))
    }

    @Test
    fun `invented medicine with no transcript is rejected`() {
        // What the model really returned for a blank page.
        assertThrows(ScanException::class.java) {
            parse("", medicine("Amoxicillin", "250mg", "Twice daily", "10 days", "HIGH"))
        }
    }

    @Test
    fun `no medicines gives one empty row to fill in`() {
        val medicine = parse("Illegible").medicines.single()
        assertEquals("", medicine.name)
        assertEquals("HIGH", medicine.uncertainty)
    }

    @Test
    fun `blank and shaded pages are blank, writing is not`() {
        assertTrue(LocalPrescriptionScanner.looksBlank(page()))

        val shaded = page()
        for (y in 0 until shaded.height) {
            val level = 250 - y * 120 / shaded.height
            Canvas(shaded).drawLine(0f, y.toFloat(), shaded.width.toFloat(), y.toFloat(), Paint().apply { color = Color.rgb(level, level, level) })
        }
        assertTrue(LocalPrescriptionScanner.looksBlank(shaded))

        assertFalse(LocalPrescriptionScanner.looksBlank(writtenPage()))
    }

    @Test
    fun `sends image and schema to the server and reads the answer`() {
        val content = output("Amoxicillin 500mg 1-0-1 5 days", amoxicillin)
        FakeServer(200, completion(content)).use { server ->
            val result = scan(server.url, writtenPage())

            assertEquals("Amoxicillin", result.getOrThrow().medicines.single().name)
            val request = JSONObject(server.requestBody())
            assertEquals("json_schema", request.getJSONObject("response_format").getString("type"))
            val image = request.getJSONArray("messages").getJSONObject(1).getJSONArray("content").getJSONObject(0)
            assertTrue(image.getJSONObject("image_url").getString("url").startsWith("data:image/png;base64,iVBOR"))
        }
    }

    @Test
    fun `failures give a clear message`() {
        val cases = listOf(
            Triple(503, "{}", "still loading"),
            Triple(500, "{}", "HTTP 500"),
            Triple(200, completion("{", finishReason = "length"), "cut off"),
            Triple(200, completion("not json"), "could not be read"),
            // An answer that is not the model's at all must not close the app.
            Triple(200, "{}", "does not understand"),
            Triple(200, "", "does not understand"),
        )
        for ((status, body, expected) in cases) {
            FakeServer(status, body).use { server ->
                val message = scan(server.url, writtenPage()).exceptionOrNull()?.message.orEmpty()
                assertTrue("$status: $message", message.contains(expected))
            }
        }
        val closedPort = ServerSocket(0).use { it.localPort }
        val message = scan("http://127.0.0.1:$closedPort", writtenPage(), reconnectWaitMs = 1_000).exceptionOrNull()?.message.orEmpty()
        assertTrue(message, message.contains("Cannot reach the model"))
    }

    @Test
    fun `a dropped connection is retried once the laptop is back`() {
        val answer = completion(output("Amoxicillin 500mg 1-0-1 5 days", amoxicillin))
        // Scan dropped, still gone, back (health), scan answered.
        FakeServer(200, answer, dropFirst = 2).use { server ->
            assertEquals("Amoxicillin", scan(server.url, writtenPage()).getOrThrow().medicines.single().name)
        }
        FakeServer(200, "{}", dropScans = true).use { server ->
            val message = scan(server.url, writtenPage()).exceptionOrNull()?.message.orEmpty()
            assertTrue(message, message.contains("keeps dropping"))
        }
    }

    @Test
    fun `blank photo is never sent`() {
        // Nothing listens here, so reaching the network would give the "Cannot reach" message.
        val message = scan("http://127.0.0.1:1", page()).exceptionOrNull()?.message.orEmpty()
        assertTrue(message, message.contains("No writing was found"))
    }

    private val flexon = pack(
        "FLEXON Ibuprofen and Paracetamol Tablets IP Aristo Pharmaceuticals B.No. A123 EXP 08/2027",
        brand = "FLEXON", ingredients = "Ibuprofen, Paracetamol", maker = "Aristo Pharmaceuticals", batch = "A123", expiry = "08/2027",
    )

    @Test
    fun `a sideways photo is turned until it can be read`() {
        FakeServer(200, completion(flexon), firstBodies = listOf(completion(pack("")))).use { server ->
            val turns = mutableListOf<Int>()
            val found = scan(server.url, writtenPage(), kind = PhotoKind.PACK) { turns += it }.getOrThrow()

            assertEquals(90, found.turnedDegrees)
            assertEquals(listOf(1), turns)
            assertEquals("FLEXON", found.medicines.single().name)
            // The page is 900 by 1000, so the second try must have been sent lying down.
            assertEquals(listOf(900 to 1000, 1000 to 900), server.scans.map(::sentSize))
        }
    }

    @Test
    fun `a photo that never reads is tried all four ways, then reported`() {
        FakeServer(200, completion(pack("Masala Noodles Net wt 75 g", brand = "Masala Noodles"))).use { server ->
            val error = scan(server.url, writtenPage(), kind = PhotoKind.PACK).exceptionOrNull() as ScanException
            assertEquals(ScanFailure.NO_MEDICINE, error.reason)
            assertEquals(4, server.scans.size)
        }
        // A server fault is not about the photo, so turning it would only waste time.
        FakeServer(500, "{}").use { server ->
            assertEquals(ScanFailure.SERVER_ERROR, (scan(server.url, writtenPage()).exceptionOrNull() as ScanException).reason)
            assertEquals(1, server.scans.size)
        }
    }

    @Test
    fun `a slip is never read upside down`() {
        val answer = completion(output("Amoxicillin 500mg 1-0-1 5 days", amoxicillin))
        FakeServer(200, answer, pages = listOf("upside down", "upright")).use { server ->
            assertEquals(180, scan(server.url, writtenPage()).getOrThrow().turnedDegrees)
            assertEquals(1, server.scans.size)
        }
        // When no view looks upright, the photo is read the way it was taken.
        FakeServer(200, answer, pages = listOf("upside down")).use { server ->
            assertEquals(0, scan(server.url, writtenPage()).getOrThrow().turnedDegrees)
            assertEquals(listOf(900 to 1000), server.scans.map(::sentSize))
        }
    }

    @Test
    fun `a copy that repeats itself is not trusted`() {
        val repeating = completion(output("Amoxicillin 500mg ".repeat(83), amoxicillin))
        val good = completion(output("Amoxicillin 500mg 1-0-1 5 days", amoxicillin))
        FakeServer(200, good, firstBodies = listOf(repeating)).use { server ->
            val found = scan(server.url, writtenPage()).getOrThrow()
            assertEquals(2, server.scans.size)
            assertEquals("1-0-1", found.medicines.single().frequency)
        }
    }

    @Test
    fun `a pack photographed as a slip is still read as a pack`() {
        FakeServer(200, completion(flexon), firstBodies = listOf(completion(output("", medicine("Flexon"))))).use { server ->
            val found = scan(server.url, writtenPage()).getOrThrow()
            assertTrue(found.isPack)
            assertEquals(2, server.scans.size)
        }
    }

    @Test
    fun `a slip photographed as a pack is still read as a slip`() {
        val slip = completion(output("Dr. Example OPD Amoxicillin 500mg 1-0-1 5 days", amoxicillin))
        FakeServer(200, slip, firstBodies = listOf(completion(pack("Dr. Example OPD Amoxicillin 500mg", brand = "Amoxicillin")))).use { server ->
            val found = scan(server.url, writtenPage(), kind = PhotoKind.PACK).getOrThrow()
            assertFalse(found.isPack)
            assertEquals("1-0-1", found.medicines.single().frequency)
        }
    }

    @Test
    fun `a pack keeps only what is printed on it`() {
        val medicine = LocalPrescriptionScanner.parsePackOutput(
            pack(
                "PANTOP 40 Pantoprazole Gastro-Resistant Tablets IP 40 mg", brand = "PANTOP", ingredients = "Pantoprazole",
                strength = "40 mg", maker = "Invented Pharma", batch = "ZZ99", expiry = "01/2031",
            ),
        ).medicines.single()
        assertEquals("Pantoprazole", medicine.activeIngredient)
        assertEquals("40 mg", medicine.dosage)
        assertEquals(listOf("", "", ""), medicine.pack!!.let { listOf(it.maker, it.batch, it.expiry) })
        assertEquals("MEDIUM", medicine.uncertainty)
        assertEquals(listOf("Pantoprazole"), MedicineGuide.usesOf(medicine).map { it.ingredient })
    }

    /** From the photo to the review: what was not printed is marked to be left out. */
    @Test
    fun `a scan leaves out what the photo did not show`() {
        val app = RuntimeEnvironment.getApplication()
        FirebaseApp.getApps(app).forEach { it.delete() }
        FirebaseApp.initializeApp(
            app, FirebaseOptions.Builder().setApplicationId("1:1:android:1").setApiKey("test").setProjectId("test").build(),
        )
        File(app.filesDir, "prescriptions").apply { mkdirs() }.resolve("strip.png").outputStream()
            .use { writtenPage().compress(Bitmap.CompressFormat.PNG, 100, it) }
        val printed = pack("PANTOP 40 Pantoprazole Tablets IP 40 mg", brand = "PANTOP", ingredients = "Pantoprazole", strength = "40 mg")
        FakeServer(200, completion(printed)).use { server ->
            val state = SavedStateHandle(mapOf("image" to "strip.png", "kind" to PhotoKind.PACK))
            val model = ScannerViewModel(ParchaPulseRepository(FirebaseFirestore.getInstance()), LocalPrescriptionScanner(server.url), "", state)
            model.readPhoto(app, emptyList())
            val end = System.currentTimeMillis() + 15_000
            while (model.scanState.value is UiState.Loading && System.currentTimeMillis() < end) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(20)
            }
            assertEquals(UiState.Success(Unit), model.scanState.value)
            val draft = model.draft.value!!
            assertEquals(setOf(SLIP_CARD, 0), draft.foundOnly)
            assertEquals("PANTOP", draft.medicines.single().name)
            assertEquals(listOf("", "", ""), draft.medicines.single().pack!!.let { listOf(it.maker, it.batch, it.expiry) })
        }
    }

    @Test
    fun `things that are not medicine are refused`() {
        for (printed in listOf("", "HIMAL Chicken Noodles 75 g", "Notebook 200 pages")) {
            assertThrows(printed, ScanException::class.java) {
                LocalPrescriptionScanner.parsePackOutput(pack(printed, brand = "HIMAL", ingredients = "Chicken"))
            }
        }
    }

    /** Runs only with PARCHA_LIVE_URL and PARCHA_LIVE_PACKS (a folder of made-up packs, each in four directions). */
    @Test
    fun `live model reads packs from every side`() {
        val url = System.getenv("PARCHA_LIVE_URL")
        val folder = System.getenv("PARCHA_LIVE_PACKS")
        assumeTrue(!url.isNullOrEmpty() && !folder.isNullOrEmpty())

        val expected = mapOf(
            "flexon" to setOf("Ibuprofen", "Paracetamol"), "pantop" to setOf("Pantoprazole"), "azithral" to setOf("Azithromycin"),
        )
        for ((name, ingredients) in expected) for (degrees in listOf(0, 90, 180, 270)) {
            val photo = BitmapFactory.decodeFile("$folder/$name-$degrees.png")
            val found = scan(url!!, photo, kind = PhotoKind.PACK).getOrThrow()
            println("LIVE PACK $name-$degrees: turned ${found.turnedDegrees}, ${found.medicines}")
            assertEquals("$name-$degrees", ingredients, MedicineGuide.usesOf(found.medicines.single()).map { it.ingredient }.toSet())
        }
        val noodles = scan(url!!, BitmapFactory.decodeFile("$folder/noodles.png"), kind = PhotoKind.PACK)
        println("LIVE NOODLES: $noodles")
        assertTrue(noodles.isFailure)
    }

    /** The slip and pack photos people take with the wrong choice selected, or lying down. */
    @Test
    fun `live model copes with sideways slips and the wrong kind`() {
        val url = System.getenv("PARCHA_LIVE_URL")
        val folder = System.getenv("PARCHA_LIVE_PACKS")
        assumeTrue(!url.isNullOrEmpty() && !folder.isNullOrEmpty())

        for (degrees in listOf(90, 180, 270)) {
            val found = scan(url!!, BitmapFactory.decodeFile("$folder/slip-$degrees.png")).getOrThrow()
            println("LIVE SLIP $degrees: turned ${found.turnedDegrees}, ${found.medicines}")
            assertTrue("slip-$degrees", found.medicines.any { it.name.isNotEmpty() })
            // Read upside down, this slip gives wrong days that look right.
            if (degrees == 180) assertSampleSlip(found)
        }
        val pack = scan(url!!, BitmapFactory.decodeFile("$folder/flexon-90.png"), kind = PhotoKind.SLIP).getOrThrow()
        println("LIVE PACK AS SLIP: $pack")
        assertTrue(pack.isPack)
    }

    /** Runs only when PARCHA_LIVE_URL and PARCHA_LIVE_IMAGE (the made-up sample slip) are set. */
    @Test
    fun `live model reads the sample slip`() {
        val url = System.getenv("PARCHA_LIVE_URL")
        val image = System.getenv("PARCHA_LIVE_IMAGE")
        assumeTrue(!url.isNullOrEmpty() && !image.isNullOrEmpty())

        val bytes = File(image!!).readBytes()
        val result = scan(url!!, BitmapFactory.decodeByteArray(bytes, 0, bytes.size)).getOrThrow()
        println("LIVE RESULT: $result")
        assertSampleSlip(result)
    }

    private fun assertSampleSlip(result: CandidateExtraction) {
        assertEquals(listOf("Cetamol", "Amoxicillin", "Pantoprazole"), result.medicines.map { it.name })
        // A value may be blank for the user to fill in, but must never differ from the slip.
        val written = listOf(listOf("500mg", "1-0-1", "5 days"), listOf("250mg", "TDS", "7 days"), listOf("40mg", "OD", "10 days"))
        result.medicines.zip(written).forEach { (medicine, expected) ->
            listOf(medicine.dosage, medicine.frequency, medicine.duration).zip(expected).forEach { (got, want) ->
                assertTrue("${medicine.name}: got $got, slip says $want", got.isEmpty() || got == want)
            }
            assertTrue(medicine.uncertainty != "LOW")
        }
    }

    /** Runs only with PARCHA_LIVE_URL set: ruled paper can make the model invent a medicine. */
    @Test
    fun `live model never offers a medicine for empty ruled paper`() {
        val url = System.getenv("PARCHA_LIVE_URL")
        assumeTrue(!url.isNullOrEmpty())

        val ruled = page()
        val line = Paint().apply { color = Color.rgb(120, 140, 190); strokeWidth = 3f }
        for (y in 120 until 1000 step 60) Canvas(ruled).drawLine(40f, y.toFloat(), 860f, y.toFloat(), line)
        // Level ruling alone is caught before sending; a margin line gets the page to the model.
        assertTrue(LocalPrescriptionScanner.looksBlank(ruled))
        Canvas(ruled).drawLine(110f, 0f, 110f, 1000f, Paint().apply { color = Color.rgb(200, 90, 90); strokeWidth = 3f })
        assertFalse(LocalPrescriptionScanner.looksBlank(ruled))
        val result = scan(url!!, ruled)
        println("LIVE RULED: $result")
        // Either the answer is discarded or there is only the empty row; never an invented medicine.
        result.onSuccess { found -> assertTrue(found.medicines.all { it.name.isEmpty() && it.activeIngredient.isEmpty() }) }
            .onFailure { assertTrue("$it", it.message.orEmpty().contains("discarded")) }
    }

    /** Runs only with PARCHA_LIVE_URL set: the model rewords these timings. */
    @Test
    fun `live model never shows reworded timing`() {
        val url = System.getenv("PARCHA_LIVE_URL")
        assumeTrue(!url.isNullOrEmpty())

        val slip = page()
        val ink = Paint().apply { color = Color.rgb(25, 25, 70); textSize = 32f; isAntiAlias = true }
        listOf(
            "Demo Health Post", "Dr. Example Person", "Date: 2026-11-02", "Rx", "1. Tab. Metformin 500mg",
            "   1-0-1  x 30 days", "2. Tab. Amlodipine 5mg", "   0-0-1  x 30 days",
        ).forEachIndexed { i, text -> Canvas(slip).drawText(text, 60f, 80f + i * 75, ink) }
        val result = scan(url!!, slip).getOrThrow()
        println("LIVE PRINTED: $result")
        assertTrue(result.medicines.all { it.frequency in setOf("", "1-0-1", "0-0-1") })
    }

    private fun scan(
        url: String,
        bitmap: Bitmap,
        reconnectWaitMs: Long = 5_000,
        kind: PhotoKind = PhotoKind.SLIP,
        onTurn: (Int) -> Unit = {},
    ): Result<CandidateExtraction> =
        runBlocking { LocalPrescriptionScanner(url, reconnectWaitMs).extractCandidates(bitmap, kind, onTurn) }

    private fun pack(
        printed: String,
        brand: String = "",
        ingredients: String = "",
        strength: String = "",
        maker: String = "",
        batch: String = "",
        expiry: String = "",
    ): String = JSONObject().put("printedText", printed).put("brandName", brand).put("activeIngredients", ingredients)
        .put("strength", strength).put("form", "").put("maker", maker).put("batch", batch).put("expiry", expiry).toString()

    /** Width and height of the picture in a request. */
    private fun sentSize(request: String): Pair<Int, Int> {
        val content = JSONObject(request).getJSONArray("messages").getJSONObject(1).getJSONArray("content").getJSONObject(0)
        val bytes = Base64.getDecoder().decode(content.getJSONObject("image_url").getString("url").substringAfter(','))
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size).let { it.width to it.height }
    }

    private fun parse(transcript: String, vararg medicines: JSONObject) =
        LocalPrescriptionScanner.parseModelOutput(output(transcript, *medicines))

    private fun output(transcript: String, vararg medicines: JSONObject): String = JSONObject()
        .put("doctorName", "").put("prescriptionDate", "").put("rawNotes", transcript)
        .put("medicines", JSONArray(medicines.toList())).toString()

    private fun medicine(
        name: String,
        dosage: String = "",
        frequency: String = "",
        duration: String = "",
        uncertainty: String = "LOW",
        ingredient: String = "",
    ) = JSONObject().put("name", name).put("activeIngredient", ingredient).put("dosage", dosage)
        .put("frequency", frequency).put("duration", duration).put("instructions", "").put("uncertainty", uncertainty)


    private fun page(): Bitmap =
        Bitmap.createBitmap(900, 1000, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(250, 248, 240)) }

    private fun writtenPage(): Bitmap = page().also { bitmap ->
        val ink = Paint().apply { color = Color.rgb(30, 30, 90); textSize = 36f }
        Canvas(bitmap).drawText("Amoxicillin 500mg 1-0-1", 80f, 200f, ink)
    }

    /**
     * Answers on localhost, hanging up on the first [dropFirst] requests or on every scan. The first scans get
     * [firstBodies], one each, and the rest get [body]. The question if a page is upright is not a scan here; it
     * gets [pages] in turn, and then the last of them again.
     */
    private class FakeServer(
        private val status: Int,
        private val body: String,
        private val dropFirst: Int = 0,
        private val dropScans: Boolean = false,
        private val firstBodies: List<String> = emptyList(),
        private val pages: List<String> = listOf("upright"),
    ) : AutoCloseable {
        private var pagesAsked = 0
        private val socket = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val scans = CopyOnWriteArrayList<String>()
        val url = "http://127.0.0.1:${socket.localPort}"

        init {
            thread(isDaemon = true) {
                var count = 0
                while (true) {
                    val client = try { socket.accept() } catch (_: IOException) { return@thread }
                    client.use { answer(it, count++) }
                }
            }
        }

        private fun answer(client: Socket, index: Int) {
                val input = client.getInputStream().buffered()
                val isScan = readLine(input).startsWith("POST")
                var length = 0
                while (true) {
                    val line = readLine(input)
                    if (line.isEmpty()) break
                    if (line.startsWith("Content-Length:", ignoreCase = true)) length = line.substringAfter(":").trim().toInt()
                }
                val bytes = ByteArray(length)
                var read = 0
                while (read < length) {
                    val count = input.read(bytes, read, length - read)
                    if (count < 0) break
                    read += count
                }
                val request = bytes.toString(Charsets.UTF_8)
                val asksPage = status == 200 && request.contains("upside down")
                if (isScan && !asksPage) scans += request
                if (index < dropFirst || (dropScans && isScan)) return
                val answer = when {
                    asksPage -> completion(JSONObject().put("page", pages.getOrElse(pagesAsked++) { pages.last() }).toString())
                    isScan -> firstBodies.getOrNull(scans.size - 1) ?: body
                    else -> body
                }.toByteArray()
                client.getOutputStream().apply {
                    write("HTTP/1.1 $status X\r\nContent-Length: ${answer.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    write(answer)
                    flush()
                }
        }

        fun requestBody(): String = scans.last()

        override fun close() = socket.close()

        private fun readLine(input: InputStream): String {
            val line = StringBuilder()
            while (true) {
                val c = input.read()
                if (c < 0 || c == '\n'.code) return line.toString().trimEnd('\r')
                line.append(c.toChar())
            }
        }
    }
}
