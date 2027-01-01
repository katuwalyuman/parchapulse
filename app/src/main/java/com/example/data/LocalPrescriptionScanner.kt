package com.example.data

import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import kotlin.math.abs

private const val TAG = "LocalRxScanner"
private const val CONNECT_TIMEOUT_MS = 4_000
// A full-length answer takes about 50 s on mains power and 150 s with the laptop on battery.
private const val READ_TIMEOUT_MS = 240_000
private const val MAX_ATTEMPTS = 3

/** Clockwise turns to try. Phones held sideways are far more common than upside-down photos. */
private val TURNS = listOf(0, 90, 270, 180)

/** For slips. The model mostly calls a sideways page "upside down" too, so the opposite turn comes second. */
private val SLIP_TURNS = listOf(0, 180, 90, 270)

/** The copy of a slip may have 1,500 characters. One this close to that is the model repeating itself. */
private const val REPEATING_LENGTH = 1_400

private const val SYSTEM_PROMPT =
    "You are a careful medical prescription transcription assistant. " +
        "Extract ONLY candidate readable text from the provided image. " +
        "NEVER diagnose, prescribe, change dosages, recommend starting or stopping any medication, " +
        "or infer morning/afternoon/evening/night timing from ambiguous instructions. " +
        "If text is illegible or uncertain, leave the field empty or mark uncertainty as HIGH."

// Without the last two sentences the model often left rawNotes empty on printed slips. The check in
// parseModelOutput then hid doses and days that were right.
private const val USER_PROMPT =
    "Transcribe candidate fields from this prescription image into the required JSON schema. " +
        "Do not guess unreadable text; mark handwritten or unclear items MEDIUM or HIGH uncertainty. " +
        "First copy every line of the page, word for word, into rawNotes. " +
        "rawNotes must never be empty when the page has writing."

private const val UPRIGHT_PROMPT = "Is the writing on this page upright, upside down or sideways?"

private const val PACK_SYSTEM_PROMPT =
    "You copy the text printed on medicine packs. Copy only words that are printed on the pack in the photo. " +
        "Leave a field empty when it is not printed or not readable. Never guess."

private const val PACK_USER_PROMPT = "Copy the printed details of the medicine pack in this photo into the JSON schema."

enum class PhotoKind { SLIP, PACK }

enum class ScanFailure {
    NO_WRITING, UNREACHABLE, CABLE_DROPS, TIMEOUT, MODEL_LOADING, SERVER_ERROR, UNRELIABLE, NO_MEDICINE, BAD_PHOTO;

    /** True when another view of the same photo could still work, unlike a lost connection. */
    val isAboutTheView: Boolean get() = this == UNRELIABLE || this == NO_MEDICINE
}

/** Screens word the failure from [reason]; the message is for logs and tests. */
class ScanException(val reason: ScanFailure, message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Reads doctor's slips and medicine packs with the fine-tuned ParchaPulse model, served by llama.cpp on
 * the connected laptop (see tools/start-model-server.ps1). No cloud AI service is used.
 *
 * The phone reaches the laptop at 127.0.0.1 through `adb reverse`, so photos travel over that link
 * only. Debug builds alone allow this unencrypted localhost connection.
 *
 * Safety scope:
 *  - Candidate text extraction only; a person must review every field before saving.
 *  - Never infers morning/afternoon/night timing.
 *  - The model often rewords timing wrongly ("1-0-1" becomes "Once daily") and rates it LOW. So a
 *    dose, frequency, duration or instruction that is not in its own transcription is left blank
 *    for the user to copy from the slip, and its LOW rating is shown as MEDIUM.
 *  - The model can also claim the wrong active ingredient, so that is checked against the medicine's name.
 *  - From an upside-down page the model copies doses and days that look right but are not, and its own copy
 *    agrees with them. So it is first asked if a slip is upright, and the other views are not read.
 *  - The same goes for a pack: only what the model also copied from the pack is kept. What a
 *    medicine is for comes from [MedicineGuide], never from the model.
 */
class LocalPrescriptionScanner(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val reconnectWaitMs: Long = 15_000,
) {

    /**
     * Reads the photo as [kind], and as the other kind when it is clearly that instead. A view that
     * cannot be read is turned and tried again; [onTurn] gets the number of each extra try.
     */
    suspend fun extractCandidates(
        bitmap: Bitmap,
        kind: PhotoKind = PhotoKind.SLIP,
        onTurn: (Int) -> Unit = {},
    ): Result<CandidateExtraction> =
        withContext(Dispatchers.IO) {
            try {
                if (looksBlank(bitmap)) {
                    throw ScanException(ScanFailure.NO_WRITING, "No writing was found in this photo. Retake it closer and in good light, or enter the fields manually.")
                }
                Result.success(readTurning(bitmap, kind, onTurn))
            } catch (e: CancellationException) {
                throw e
            } catch (e: ScanException) {
                Log.w(TAG, "Extraction failed", e)
                Result.failure(e)
            } catch (e: SocketTimeoutException) {
                Log.e(TAG, "Model server timed out", e)
                Result.failure(ScanException(ScanFailure.TIMEOUT, "The model on the laptop took too long to answer. Check that it is running and try again, or enter the fields manually.", e))
            } catch (e: IOException) {
                Log.e(TAG, "Model server unreachable", e)
                Result.failure(ScanException(ScanFailure.UNREACHABLE, "Cannot reach the model on the laptop. Start the model server, connect this phone by USB, and try again. You can also enter the fields manually.", e))
            }
        }

    /** Stops at the first view with a believable medicine name, or else returns the best of all. */
    private suspend fun readTurning(bitmap: Bitmap, kind: PhotoKind, onTurn: (Int) -> Unit): CandidateExtraction {
        var best: CandidateExtraction? = null
        var failure: ScanException? = null
        val turns = if (kind == PhotoKind.SLIP) SLIP_TURNS else TURNS
        turns.forEachIndexed { turn, degrees ->
            currentCoroutineContext().ensureActive()
            if (turn > 0) onTurn(turn)
            try {
                val png = pngOf(bitmap, degrees)
                if (kind == PhotoKind.SLIP && !isUpright(png)) return@forEachIndexed
                val reading = readOnce(png, kind).copy(turnedDegrees = degrees)
                if (reading.confirmedNames * 2 >= reading.medicines.size) return reading
                if (reading.confirmedNames > (best?.confirmedNames ?: -1)) best = reading
            } catch (e: IOException) {
                return best ?: throw e
            } catch (e: ScanException) {
                if (!e.reason.isAboutTheView) return best ?: throw e
                failure = failure ?: e
            }
        }
        best?.let { return it }
        failure?.let { throw it }
        // No view looked upright, so trust the way the photo was taken.
        return readOnce(pngOf(bitmap, 0), kind)
    }

    private suspend fun isUpright(png: String): Boolean {
        val json = requestWithReconnect(buildRequest(png, SYSTEM_PROMPT, UPRIGHT_PROMPT, UPRIGHT_SCHEMA))
        return parsed { JSONObject(json).optString("page") == "upright" }
    }

    private suspend fun readOnce(png: String, kind: PhotoKind): CandidateExtraction {
        if (kind == PhotoKind.PACK) {
            val json = requestWithReconnect(png, PhotoKind.PACK)
            return if (looksLikeSlip(json)) readSlip(png) else parsed { parsePackOutput(json) }
        }
        val slipFailure = try {
            val json = requestWithReconnect(png, PhotoKind.SLIP)
            val slip = parsed { parseModelOutput(json) }
            if (slip.doctorName.isNotEmpty() || !hasPackMarks(json)) return slip
            null
        } catch (e: ScanException) {
            if (!e.reason.isAboutTheView) throw e
            e
        }
        // A pack read as a slip gives an empty page or the pack's own small print.
        val json = requestWithReconnect(png, PhotoKind.PACK)
        if (slipFailure != null && !hasPackMarks(json)) throw slipFailure
        return parsed { parsePackOutput(json) }
    }

    private suspend fun readSlip(png: String): CandidateExtraction {
        val json = requestWithReconnect(png, PhotoKind.SLIP)
        return parsed { parseModelOutput(json) }
    }

    private fun <T> parsed(parse: () -> T): T = try {
        parse()
    } catch (_: JSONException) {
        // The exception text can quote prescription content, so it is not logged.
        Log.e(TAG, "Model returned unreadable JSON")
        throw ScanException(ScanFailure.UNRELIABLE, "The model's answer could not be read. Retake the photo or enter the fields manually.")
    }

    private suspend fun requestWithReconnect(png: String, kind: PhotoKind): String = requestWithReconnect(
        when (kind) {
            PhotoKind.SLIP -> buildRequest(png, SYSTEM_PROMPT, USER_PROMPT, OUTPUT_SCHEMA)
            PhotoKind.PACK -> buildRequest(png, PACK_SYSTEM_PROMPT, PACK_USER_PROMPT, PACK_SCHEMA)
        },
    )

    /** USB links drop for a few seconds at a time, so wait for the laptop and ask again. */
    private suspend fun requestWithReconnect(request: JSONObject): String {
        val body = request.toString().toByteArray(Charsets.UTF_8)
        repeat(MAX_ATTEMPTS - 1) {
            try {
                return requestModel(body)
            } catch (e: SocketTimeoutException) {
                throw e
            } catch (e: IOException) {
                Log.w(TAG, "Lost the model server, waiting for it to come back", e)
                if (!awaitServer()) throw e
            }
        }
        try {
            return requestModel(body)
        } catch (e: SocketTimeoutException) {
            throw e
        } catch (e: IOException) {
            throw ScanException(ScanFailure.CABLE_DROPS, "The USB connection to the laptop keeps dropping. Push the cable in firmly or try another cable or port, then scan again. You can also enter the fields manually.", e)
        }
    }

    private suspend fun awaitServer(): Boolean {
        val deadline = System.nanoTime() + reconnectWaitMs * 1_000_000
        while (System.nanoTime() < deadline) {
            delay(500)
            if (isServerUp()) return true
        }
        return false
    }

    private fun isServerUp(): Boolean {
        val connection = URL("$baseUrl/health").openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 2_000
            connection.readTimeout = 2_000
            connection.responseCode == 200
        } catch (_: IOException) {
            false
        } finally {
            connection.disconnect()
        }
    }

    private fun requestModel(body: ByteArray): String {
        val connection = URL("$baseUrl/v1/chat/completions").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }

            when (val status = connection.responseCode) {
                200 -> Unit
                503 -> throw ScanException(ScanFailure.MODEL_LOADING, "The model is still loading on the laptop. Wait a few seconds and try again.")
                else -> throw ScanException(ScanFailure.SERVER_ERROR, "The model server reported an error (HTTP $status). Restart it and try again, or enter the fields manually.")
            }
            val response = connection.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
            val choice = JSONObject(response).getJSONArray("choices").getJSONObject(0)
            if (choice.optString("finish_reason") == "length") {
                throw ScanException(ScanFailure.UNRELIABLE, "The model's answer was cut off, so it was discarded. Retake the photo or enter the fields manually.")
            }
            return choice.getJSONObject("message").getString("content")
        } catch (_: JSONException) {
            // Not logged, like in parsed: the exception text can quote the answer.
            throw ScanException(ScanFailure.SERVER_ERROR, "The model server sent an answer the app does not understand. Restart it and try again, or enter the fields manually.")
        } finally {
            connection.disconnect()
        }
    }

    /** The turned photo in base64. Lossless: compressing the JPEG again can change what is read. */
    private fun pngOf(bitmap: Bitmap, degrees: Int): String {
        val view = if (degrees == 0) bitmap else {
            val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }
        val png = ByteArrayOutputStream().use { out ->
            val done = view.compress(Bitmap.CompressFormat.PNG, 100, out)
            if (view !== bitmap) view.recycle()
            if (!done) {
                throw ScanException(ScanFailure.BAD_PHOTO, "This photo could not be prepared for reading. Please try another photo.")
            }
            out.toByteArray()
        }
        return Base64.encodeToString(png, Base64.NO_WRAP)
    }

    private fun buildRequest(png: String, systemPrompt: String, userPrompt: String, schema: String): JSONObject {
        val userContent = JSONArray()
            .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/png;base64,$png")))
            .put(JSONObject().put("type", "text").put("text", userPrompt))
        return JSONObject()
            .put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", userContent)),
            )
            .put("temperature", 0)
            .put("max_tokens", 2048)
            .put("chat_template_kwargs", JSONObject().put("enable_thinking", false))
            .put(
                "response_format",
                JSONObject()
                    .put("type", "json_schema")
                    .put("json_schema", JSONObject().put("name", "rx").put("schema", JSONObject(schema))),
            )
    }

    companion object {
        const val DEFAULT_BASE_URL = "http://127.0.0.1:8177"

        private const val OUTPUT_SCHEMA = """
            {"type":"object","additionalProperties":false,
             "required":["doctorName","prescriptionDate","rawNotes","medicines"],
             "properties":{
               "doctorName":{"type":"string","maxLength":120},
               "prescriptionDate":{"type":"string","maxLength":40},
               "rawNotes":{"type":"string","maxLength":1500},
               "medicines":{"type":"array","maxItems":20,"items":{
                 "type":"object","additionalProperties":false,
                 "required":["name","activeIngredient","dosage","frequency","duration","instructions","uncertainty"],
                 "properties":{
                   "name":{"type":"string","maxLength":120},
                   "activeIngredient":{"type":"string","maxLength":160},
                   "dosage":{"type":"string","maxLength":80},
                   "frequency":{"type":"string","maxLength":120},
                   "duration":{"type":"string","maxLength":80},
                   "instructions":{"type":"string","maxLength":200},
                   "uncertainty":{"type":"string","enum":["LOW","MEDIUM","HIGH"]}}}}}}"""

        private const val UPRIGHT_SCHEMA = """
            {"type":"object","additionalProperties":false,"required":["page"],
             "properties":{"page":{"type":"string","enum":["upright","upside down","sideways"]}}}"""

        // The length limits stop the model when a strip repeats the same words over and over.
        private const val PACK_SCHEMA = """
            {"type":"object","additionalProperties":false,
             "required":["printedText","brandName","activeIngredients","strength","form","maker","batch","expiry"],
             "properties":{
               "printedText":{"type":"string","maxLength":600},
               "brandName":{"type":"string","maxLength":60},
               "activeIngredients":{"type":"string","maxLength":160},
               "strength":{"type":"string","maxLength":80},
               "form":{"type":"string","maxLength":40},
               "maker":{"type":"string","maxLength":80},
               "batch":{"type":"string","maxLength":30},
               "expiry":{"type":"string","maxLength":20}}}"""

        /** Words that medicine makers print and doctors do not write. */
        private val packMarks = Regex(
            "\\b(b no|batch|exp|expiry|mfg|mfd|mrp|composition|pharmaceuticals?|laboratories|film coated|" +
                "gastro resistant|each [\\p{L} ]{0,40}contains|(tablets?|capsules?|syrup|suspension|injection|cream) (ip|bp|usp))\\b",
        )
        private val slipMarks = Regex("\\b(dr|rx|patient|clinic|hospital|opd)\\b")

        private fun copiedText(json: String): String = try {
            val root = JSONObject(json)
            medicineWords(root.optString("printedText") + " " + root.optString("rawNotes"))
        } catch (_: JSONException) {
            ""
        }

        private fun hasPackMarks(json: String): Boolean = packMarks.containsMatchIn(copiedText(json))

        private fun looksLikeSlip(json: String): Boolean = !hasPackMarks(json) && slipMarks.containsMatchIn(copiedText(json))

        /** Turns a pack reading into one medicine, without values the model did not also copy out. */
        internal fun parsePackOutput(json: String): CandidateExtraction {
            val root = JSONObject(json)
            val printed = root.optString("printedText").trim()
            fun copied(key: String): String = root.optString(key).trim().takeIf { isWrittenIn(it, printed) }.orEmpty()

            val maker = copied("maker")
            val brand = copied("brandName").takeUnless { it.equals(maker, ignoreCase = true) }.orEmpty()
                .ifEmpty { MedicineGuide.brandIn(printed) }
            val ingredients = root.optString("activeIngredients").split(Regex("[;,+&/]|\\band\\b", RegexOption.IGNORE_CASE))
                .map { it.trim() }
                .filter { isWrittenIn(it, printed) }
                .joinToString(" + ") { withoutCapitals(it) }
                .ifEmpty { MedicineGuide.ingredientsOfBrand(brand) }
            val strength = root.optString("strength").trim().takeIf { value ->
                val amounts = Regex("\\d+(\\.\\d+)?( \\p{L}+)?").findAll(medicineWords(value)).map { it.value }.toList()
                amounts.isNotEmpty() && amounts.all { isWrittenIn(it, printed) }
            }.orEmpty()
            // "Tablet" counts as copied when the pack says "Tablets".
            val form = root.optString("form").trim()
                .takeIf { it.isNotEmpty() && " ${medicineWords(printed)}".contains(" ${medicineWords(it)}") }.orEmpty()

            val medicine = PrescriptionMedicine(
                name = brand.ifEmpty { ingredients },
                activeIngredient = ingredients,
                dosage = strength,
                uncertainty = if (brand.isEmpty() || ingredients.isEmpty()) "HIGH" else "MEDIUM",
                pack = MedicinePack(
                    brand = brand,
                    strength = strength,
                    form = withoutCapitals(form),
                    maker = withoutCapitals(maker),
                    batch = copied("batch"),
                    expiry = copied("expiry"),
                ),
            )
            val isListed = MedicineGuide.usesOf(medicine).isNotEmpty()
            val isPack = hasPackMarks(json)
            if (medicine.name.isEmpty() || (!isListed && !isPack)) {
                throw ScanException(ScanFailure.NO_MEDICINE, "No medicine name was found in this photo. Photograph the side of the pack with the printed name, or enter the fields manually.")
            }
            return CandidateExtraction(
                doctorName = "",
                prescriptionDate = "",
                rawNotes = "",
                medicines = listOf(medicine),
                confirmedNames = if (isListed || ingredients.isNotEmpty()) 1 else 0,
            )
        }

        /** "ALEMBIC LTD" to "Alembic Ltd". Short names such as "GSK" stay as they are. */
        private fun withoutCapitals(text: String): String =
            if (text.length <= 4 || text != text.uppercase()) text
            else text.lowercase().split(" ").joinToString(" ") { word -> word.replaceFirstChar { it.titlecase() } }

        /** Turns the model's JSON into review candidates, without values it cannot back up. */
        internal fun parseModelOutput(json: String): CandidateExtraction {
            val root = JSONObject(json)
            val doctorName = root.optString("doctorName").trim()
            val prescriptionDate = root.optString("prescriptionDate").trim()
            val transcript = root.optString("rawNotes").trim()
            val array = root.optJSONArray("medicines") ?: JSONArray()
            val items = (0 until array.length()).mapNotNull { array.optJSONObject(it) }
            val names = items.map { it.optString("name").trim() }

            val notes = mutableListOf<String>()
            var confirmedNames = 0
            val medicines = items.mapIndexedNotNull { index, item ->
                val name = names[index]
                val claimed = item.optString("activeIngredient").trim()
                if (name.isEmpty() && claimed.isEmpty()) return@mapIndexedNotNull null
                val activeIngredient = ingredientFor(name, claimed, transcript, names.filterIndexed { i, _ -> i != index })
                // The name and the ingredient name two different medicines, so one of them was misread.
                val ingredientDropped = claimed.isNotEmpty() && !isWrittenIn(claimed, name) &&
                    medicineWords(claimed) != medicineWords(activeIngredient)

                val leftBlank = mutableListOf<String>()
                fun written(key: String, label: String): String {
                    val value = item.optString(key).trim()
                    if (value.isEmpty() || isWrittenIn(value, transcript)) return value
                    leftBlank += label
                    return ""
                }
                val dosage = written("dosage", "dose")
                val frequency = written("frequency", "frequency")
                val duration = written("duration", "duration")
                val instructions = written("instructions", "instructions")

                val label = name.ifEmpty { activeIngredient }
                val nameConfirmed = name.isNotEmpty() && isWrittenIn(name, transcript)
                if (nameConfirmed) confirmedNames++ else notes += "Check the name \"$label\"."
                if (ingredientDropped) notes += "Check the ingredient of \"$label\"."
                if (leftBlank.isNotEmpty()) notes += "$label: copy ${leftBlank.joinToString()} from the slip."

                val modelSaysHigh = item.optString("uncertainty").equals("HIGH", ignoreCase = true)
                PrescriptionMedicine(
                    name = name,
                    activeIngredient = activeIngredient,
                    dosage = dosage,
                    frequency = frequency,
                    duration = duration,
                    instructions = instructions,
                    uncertainty = if (modelSaysHigh || !nameConfirmed || ingredientDropped || leftBlank.isNotEmpty()) "HIGH" else "MEDIUM",
                )
            }

            // Medicines with nothing else read from the page is how this model fails on unreadable
            // photos: it makes them up. Discard them rather than offer them for review.
            if (medicines.isNotEmpty() && transcript.isEmpty() && doctorName.isEmpty() && prescriptionDate.isEmpty()) {
                throw ScanException(ScanFailure.UNRELIABLE, "The model could not read this photo reliably, so its answer was discarded. Retake the photo or enter the fields manually.")
            }

            return CandidateExtraction(
                doctorName = doctorName,
                prescriptionDate = prescriptionDate,
                // Saved notes go to Firestore. The transcript can hold the patient's name and other
                // details, so it is used for the checks above and left out of the draft.
                rawNotes = notes.joinToString(" "),
                medicines = medicines.ifEmpty { listOf(PrescriptionMedicine(uncertainty = "HIGH")) },
                confirmedNames = if (transcript.length < REPEATING_LENGTH) confirmedNames else 0,
            )
        }

        /**
         * The active ingredient to show for a medicine on a slip. The model can claim another medicine's
         * ingredient (Levofloxacin for Levothyroxine), and the app picks the use to show by it. So the
         * name decides when the guide knows it. Otherwise the ingredient must be written on the slip,
         * and not as the name of one of the [otherNames]. Anything else is left blank.
         */
        private fun ingredientFor(name: String, claimed: String, transcript: String, otherNames: List<String>): String {
            val fromBrand = MedicineGuide.ingredientsOfBrand(name)
            return when {
                name.isEmpty() -> claimed
                fromBrand.isNotEmpty() -> fromBrand
                isWrittenIn(claimed, name) -> claimed
                else -> MedicineGuide.usesIn(name).joinToString(" + ") { it.ingredient }.ifEmpty {
                    claimed.takeIf { isWrittenIn(it, transcript) && otherNames.none { other -> isWrittenIn(it, other) } }.orEmpty()
                }
            }
        }

        /** True when [value] appears in [transcript] as whole words, ignoring case and spacing. */
        private fun isWrittenIn(value: String, transcript: String): Boolean {
            val wanted = medicineWords(value)
            return wanted.isNotEmpty() && " ${medicineWords(transcript)} ".contains(" $wanted ")
        }

        /**
         * True when the image has almost no sharp light/dark changes, so there is no writing to read.
         * A blank page with a visible desk or page edge can pass; [parseModelOutput] is the next check.
         */
        internal fun looksBlank(bitmap: Bitmap): Boolean {
            val scale = minOf(1f, 800f / maxOf(bitmap.width, bitmap.height))
            val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
            val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
            val small = Bitmap.createScaledBitmap(bitmap, width, height, true)
            val pixels = IntArray(width * height)
            small.getPixels(pixels, 0, width, 0, 0, width, height)
            if (small !== bitmap) small.recycle()

            var edges = 0
            for (y in 0 until height) {
                for (x in 2 until width) {
                    val i = y * width + x
                    if (abs(luminance(pixels[i]) - luminance(pixels[i - 2])) > 24) edges++
                }
            }
            return edges < pixels.size * 0.0005
        }

        private fun luminance(color: Int): Int =
            ((color shr 16 and 0xFF) * 299 + (color shr 8 and 0xFF) * 587 + (color and 0xFF) * 114) / 1000
    }
}
