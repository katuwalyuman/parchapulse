package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runAndroidComposeUiTest
import androidx.lifecycle.SavedStateHandle
import com.example.core.AccountKind
import com.example.core.AppLanguage
import com.example.core.EnglishStrings
import com.example.core.LocalAppLanguage
import com.example.core.LocalAppStrings
import com.example.core.LocalVoice
import com.example.core.NepaliStrings
import com.example.core.UiState
import com.example.core.Voice
import com.example.data.Ambulance
import com.example.data.DuplicateIngredientWarning
import com.example.data.Hospital
import com.example.data.LocalPrescriptionScanner
import com.example.data.MedicationSchedule
import com.example.data.MedicineFile
import com.example.data.MedicinePack
import com.example.data.NotificationItem
import com.example.data.ParchaPulseRepository
import com.example.data.PhotoKind
import com.example.data.Prescription
import com.example.data.PrescriptionMedicine
import com.example.data.UserProfile
import com.example.data.VerificationStatus
import com.example.ui.screens.AmbulanceCard
import com.example.ui.screens.AppFrame
import com.example.ui.screens.AppTab
import com.example.ui.screens.AuthContent
import com.example.ui.screens.EmergencyScreen
import com.example.ui.screens.HospitalCard
import com.example.ui.screens.HospitalDirectoryScreen
import com.example.ui.screens.PackActions
import com.example.ui.screens.PatientDashboardScreen
import com.example.ui.screens.PrescriptionScannerScreen
import com.example.ui.screens.PrescriptionsVaultScreen
import com.example.ui.screens.ProviderAndAdminScreen
import com.example.ui.screens.ScanActions
import com.example.ui.screens.ScanContent
import com.example.ui.screens.SignUpActions
import com.example.ui.screens.SignUpScreen
import com.example.ui.screens.UpdatesSheet
import com.example.ui.components.pageWidth
import com.example.ui.theme.ParchaPulseTheme
import com.example.viewmodel.DriverForm
import com.example.viewmodel.HospitalForm
import com.example.viewmodel.PracticeViewModel
import com.example.viewmodel.ReviewDraft
import com.example.viewmodel.SLIP_CARD
import com.example.viewmodel.ScannerViewModel
import com.example.viewmodel.UserForm
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import java.io.File
import java.time.Duration
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

@OptIn(ExperimentalTestApi::class)
private typealias Ui = AndroidComposeUiTest<ComponentActivity>

private enum class Fill { EMPTY, LOADING, FAILED, ONE, LONG, THOUSAND }

/** Remembers what it was asked to read. */
private class FakeVoice : Voice {
    val said = mutableListOf<String>()
    override var reading: String? by mutableStateOf(null)

    override fun toggle(text: String) {
        if (reading == text) return stop()
        reading = text
        said += text
    }

    override fun stop() {
        reading = null
    }
}

/**
 * Draws every screen and uses its controls. Set PARCHA_SHOTS to a folder to keep a picture of each one.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreensTest {
    private val now = System.currentTimeMillis()
    private val long = "Amoxicillin/Clavulanate <b>\"625\"</b> & सिटामोल 😷 ".repeat(6).trim()

    private fun <T> Fill.of(row: (Int, String?) -> T): UiState<List<T>> = when (this) {
        Fill.EMPTY -> UiState.Success(emptyList())
        Fill.LOADING -> UiState.Loading
        Fill.FAILED -> UiState.Error { it.errorOffline }
        Fill.ONE -> UiState.Success(listOf(row(0, null)))
        Fill.LONG -> UiState.Success(List(2) { row(it, long) })
        Fill.THOUSAND -> UiState.Success(List(1000) { row(it, null) })
    }

    private fun medicine(text: String? = null, uncertainty: String = "LOW") = PrescriptionMedicine(
        text ?: "Flexon", text ?: "Ibuprofen + Paracetamol", text ?: "400/325 mg", text ?: "1-0-1", text ?: "5 days",
        text ?: "After food", uncertainty,
    )

    private fun pack(text: String? = null) = medicine(text, "MEDIUM").copy(
        frequency = "", duration = "", instructions = "",
        pack = MedicinePack(
            photo, text ?: "Flexon", text ?: "400/325 mg", text ?: "Tablet", text ?: "Aristo", text ?: "A123", text ?: "08/2027",
        ),
    )

    /** A drawn strip, lying where the app keeps its photos. */
    private val photo: String by lazy {
        val bitmap = Bitmap.createBitmap(1200, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF9FB4C7.toInt()) }
        val ink = android.graphics.Paint().apply { color = 0xFF14315C.toInt(); textSize = 120f }
        Canvas(bitmap).drawText("FLEXON", 90f, 220f, ink)
        val folder = File(RuntimeEnvironment.getApplication().filesDir, "prescriptions").apply { mkdirs() }
        File(folder, "pack.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        "pack.png"
    }

    /** A slip with a photographed pack, and every other entry a pack without a slip. */
    private fun medicineFile(fill: Fill) = fill.of { i, text ->
        val slip = Prescription(id = "s$i", doctorName = text ?: "Dr. S. Karki", prescriptionDate = "2083-09-14", confirmedByUser = true)
        if (i % 2 == 0) slip.copy(medicines = listOf(medicine(text).copy(pack = pack(text).pack), medicine(text).copy(name = text ?: "Cetamol", activeIngredient = "")))
        else slip.copy(doctorName = "", prescriptionDate = "", medicines = listOf(pack(text)))
    }

    private fun slips(fill: Fill) = fill.of { i, text ->
        Prescription(
            id = "s$i", doctorName = text ?: "Dr. S. Karki", prescriptionDate = text ?: "2083-09-14", confirmedByUser = true,
            medicines = listOf(medicine(text), medicine(text).copy(name = text ?: "Pantop 40", activeIngredient = text ?: "Pantoprazole")),
            rawNotes = text.orEmpty(),
        )
    }

    private fun schedules(fill: Fill) = fill.of { i, text ->
        MedicationSchedule(
            id = "m$i", medicineName = text ?: "Flexon", activeIngredient = text ?: "Ibuprofen + Paracetamol",
            dosage = text ?: "1 tablet", timeSlots = listOf("NIGHT", "MORNING"), instructions = text ?: "After food",
        )
    }

    private fun hospitals(fill: Fill) = fill.of { i, text ->
        Hospital(
            id = "h$i", name = text ?: "Bagmati Test Hospital $i", licenseNumber = text ?: "L-$i", city = text ?: "Lalitpur",
            address = text ?: "Pulchowk", phone = "01-000000", departments = listOf(text ?: "Orthopaedics"), hours = text.orEmpty(),
            status = "VERIFIED", reviewNote = text.orEmpty(), docReference = text.orEmpty(),
        )
    }

    private fun ambulances(fill: Fill) = fill.of { i, text ->
        Ambulance(
            id = "a$i", vehicleReg = text ?: "BA 1 CHA $i", driverName = text ?: "Test Driver", driverPhone = "000",
            availability = "AVAILABLE", providerVerified = true, lastLocationUpdatedAt = Timestamp(Date(now - 60_000)),
        )
    }

    private val duplicate = listOf(DuplicateIngredientWarning("paracetamol", listOf("Flexon", "Cetamol")))
    private val draft = ReviewDraft(
        "", "Dr. S. Karki", "2083-09-14", "",
        listOf(medicine(uncertainty = "HIGH"), medicine(uncertainty = "MEDIUM")),
    )
    private val noActions = ScanActions({}, {}, {}, {}, { _, _, _ -> }, { _, _ -> }, {}, {}, {})

    @Composable
    private fun App(
        nepali: Boolean = false,
        dark: Boolean = false,
        voice: Voice = remember { FakeVoice() },
        content: @Composable () -> Unit,
    ) {
        ParchaPulseTheme(darkTheme = dark, isNepali = nepali) {
            CompositionLocalProvider(
                LocalAppLanguage provides if (nepali) AppLanguage.NEPALI else AppLanguage.ENGLISH,
                LocalAppStrings provides if (nepali) NepaliStrings else EnglishStrings,
                LocalVoice provides voice,
                content = content,
            )
        }
    }

    @Composable
    private fun Framed(tab: AppTab, content: @Composable () -> Unit) =
        AppFrame(tab, {}, remember { SnackbarHostState() }, 3, {}, {}) { content() }

    @Composable
    private fun Home(
        fill: Fill,
        onOpen: (AppTab) -> Unit = {},
        accountCard: (@Composable () -> Unit)? = null,
    ) = PatientDashboardScreen(
        profile = when (fill) {
            Fill.FAILED -> UiState.Error { it.errorOffline }
            Fill.LONG -> UiState.Success(UserProfile(displayName = long))
            else -> UiState.Success(UserProfile(displayName = "Prabesh"))
        },
        prescriptions = slips(fill), schedules = schedules(fill),
        duplicates = if (fill == Fill.ONE) duplicate else emptyList(),
        onRetryProfile = {}, onRetryLists = {}, onOpen = onOpen, onSeeAmbulances = {},
        accountCard = accountCard,
    )

    private val noSignUp = SignUpActions({}, {}, {}, {}, {}, {}, {})

    @Composable
    private fun SignUp(
        kind: AccountKind,
        fill: Fill = Fill.EMPTY,
        actions: SignUpActions = noSignUp,
        hospitals: List<Hospital> = emptyList(),
    ) = SignUpScreen(
        initialKind = kind,
        accountName = if (fill == Fill.LONG) long else "Prabesh",
        account = if (fill == Fill.LONG) com.example.core.Account(kind, long, long) else com.example.core.Account(),
        myHospitals = hospitals,
        myAmbulances = emptyList(),
        busy = fill == Fill.LOADING,
        snackbar = remember { SnackbarHostState() },
        actions = actions,
    )

    @Composable
    private fun PackScan(fill: Fill) = ScanContent(
        imageName = if (fill == Fill.EMPTY) "" else photo,
        draft = when (fill) {
            Fill.ONE -> ReviewDraft(photo, medicines = listOf(pack()))
            Fill.LONG -> ReviewDraft(photo, medicines = listOf(pack(long)))
            else -> null
        },
        scanState = when (fill) {
            Fill.LOADING -> UiState.Loading
            Fill.FAILED -> UiState.Error { it.pack.noMedicine }
            else -> UiState.Idle
        },
        saveState = UiState.Idle,
        duplicates = emptyList(),
        actions = noActions,
        kind = PhotoKind.PACK,
        turn = if (fill == Fill.LOADING) 2 else 0,
        packLink = if (fill == Fill.ONE) MedicineFile.findSlipFor(pack(), slipList) else null,
    )

    private val slipList get() = (slips(Fill.ONE) as UiState.Success).data

    @Composable
    private fun Scan(fill: Fill) = ScanContent(
        imageName = "",
        draft = when (fill) {
            Fill.ONE -> draft
            Fill.LONG -> ReviewDraft("", long, long, long, List(3) { medicine(long, "HIGH") })
            Fill.THOUSAND -> ReviewDraft("", "", "", "", List(30) { medicine() })
            else -> null
        },
        scanState = when (fill) {
            Fill.LOADING -> UiState.Loading
            Fill.FAILED -> UiState.Error { it.scanUnreachable }
            else -> UiState.Idle
        },
        saveState = if (fill == Fill.LONG) UiState.Error { it.errorOffline } else UiState.Idle,
        duplicates = if (fill == Fill.ONE) duplicate else emptyList(),
        actions = noActions,
    )

    @Composable
    private fun Medicines(
        fill: Fill,
        onDelete: (Prescription) -> Unit = {},
        onAdd: (String, PrescriptionMedicine, List<String>) -> Unit = { _, _, _ -> },
        onDeleteSchedule: (String) -> Unit = {},
        packs: Boolean = false,
        packActions: PackActions = PackActions({ _, _ -> }, { _, _ -> }, { _, _, _ -> }, {}),
    ) = PrescriptionsVaultScreen(
        if (packs) medicineFile(fill) else slips(fill), schedules(fill), emptyList(), {}, onDelete, onAdd, onDeleteSchedule, {}, packActions,
    )

    @Composable
    private fun Account(
        fill: Fill,
        admin: Boolean = true,
        onHospital: (HospitalForm, () -> Unit) -> Unit = { _, _ -> },
        onReview: (Hospital, VerificationStatus) -> Unit = { _, _ -> },
    ) = ProviderAndAdminScreen(
        com.example.core.Account(AccountKind.HOSPITAL, "9800000000", if (fill == Fill.LONG) long else "Lalitpur"), {},
        if (fill == Fill.LONG) long else "Prabesh", admin, false, emptySet(), hospitals(fill), UiState.Success(emptyList()),
        hospitals(fill).let { s -> if (s is UiState.Success) UiState.Success(s.data.map { it.copy(status = "PENDING", emergencyPhone = "102") }) else s },
        UiState.Success(emptyList()), emptyList(), emptyList(), onHospital, { _, _ -> }, onReview, { _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {},
    )

    private fun screens(fill: Fill): Map<String, @Composable () -> Unit> {
        val practice = PracticeViewModel()
        return linkedMapOf(
            "auth" to { AuthContent(false, if (fill == Fill.FAILED) ({ it.signInFailed }) else null, AccountKind.USER, {}, {}, {}, {}) },
            "signup-user" to { SignUp(AccountKind.USER, fill) },
            "signup-hospital" to { SignUp(AccountKind.HOSPITAL, fill) },
            "signup-driver" to { SignUp(AccountKind.DRIVER, fill) },
            "home" to { Framed(AppTab.HOME) { Home(fill) } },
            "home-driver" to {
                Framed(AppTab.HOME) {
                    Home(Fill.EMPTY) { ambulances(fill).let { s -> (s as? UiState.Success)?.data?.firstOrNull()?.let { AmbulanceCard(it, null, Modifier.pageWidth()) {} } } }
                }
            },
            "home-hospital" to {
                Framed(AppTab.HOME) {
                    Home(Fill.EMPTY) { hospitals(fill).let { s -> (s as? UiState.Success)?.data?.firstOrNull()?.let { HospitalCard(it.copy(status = "PENDING"), Modifier.pageWidth()) } } }
                }
            },
            "scan" to { Framed(AppTab.SCAN) { Scan(fill) } },
            "pack" to { Framed(AppTab.SCAN) { PackScan(fill) } },
            "medicine-file" to { Framed(AppTab.MEDICINES) { Medicines(fill, packs = true) } },
            "hospitals" to { Framed(AppTab.HOSPITALS) { HospitalDirectoryScreen(hospitals(fill), practice.hospitals) {} } },
            "medicines" to { Framed(AppTab.MEDICINES) { Medicines(fill) } },
            "account" to { Framed(AppTab.ACCOUNT) { Account(fill) } },
            "ambulance" to { EmergencyScreen(ambulances(fill), practice, {}, {}, {}) },
        )
    }

    private fun Ui.shoot(name: String) {
        waitForIdle()
        val folder = System.getenv("PARCHA_SHOTS") ?: return
        runOnUiThread {
            val view = activity!!.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(folder).mkdirs()
            File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** Every control has a name, is at least 48 dp each way, and lies inside the window. */
    private fun Ui.audit(name: String): List<String> {
        waitForIdle()
        val width = activity!!.window.decorView.width
        val minimum = 48 * activity!!.resources.displayMetrics.density - 1
        val lists = onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).fetchSemanticsNodes().map { it.boundsInRoot }
        return onAllNodes(hasClickAction()).fetchSemanticsNodes().flatMap { node ->
            val label = (
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
                ).joinToString().ifBlank { node.config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty() }
            val touch = node.touchBoundsInRoot
            // Where the list has scrolled a control half away, its height says nothing. Another stop shows it whole.
            val cutOff = lists.any { touch.top <= it.top + 1 || touch.bottom >= it.bottom - 1 }
            if (touch.isEmpty) return@flatMap emptyList() // scrolled out of view
            listOfNotNull(
                "no name ${node.config.getOrNull(SemanticsProperties.TestTag)}".takeIf {
                    label.isBlank() && node.config.getOrNull(SemanticsActions.SetText) == null
                },
                "small $touch in $lists: $label".takeIf { touch.width < minimum || touch.height < minimum && !cutOff },
                "outside $touch: $label".takeIf { node.positionInRoot.x < -1 && !isTab(node) || node.positionInRoot.x + node.size.width > width + 1 && !isTab(node) },
            ).map { "$name: $it" }
        }
    }

    private fun isTab(node: androidx.compose.ui.semantics.SemanticsNode) =
        node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("account_tab_") == true

    /** Draws each screen from top to bottom at one window size and returns what the audit found. */
    private fun sweep(qualifiers: String, prefix: String, fill: Fill, nepali: Boolean = false, dark: Boolean = false, scale: Float = 1f) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        RuntimeEnvironment.setFontScale(scale)
        val problems = mutableListOf<String>()
        runAndroidComposeUiTest<ComponentActivity> {
            val all = screens(fill)
            var shown by mutableStateOf(all.keys.first())
            setContent { App(nepali, dark) { androidx.compose.runtime.key(shown) { all.getValue(shown)() } } }
            all.keys.forEach { name ->
                shown = name
                mainClock.advanceTimeBy(1500)
                shoot("$prefix-$name-1")
                problems += audit("$prefix-$name")
                if (name != "auth") {
                    val list = onAllNodes(hasScrollAction()).fetchSemanticsNodes()
                        .first { it.config.getOrNull(SemanticsActions.ScrollToIndex) != null }
                    val count = list.config[SemanticsProperties.CollectionInfo].rowCount.takeIf { it > 0 } ?: 12
                    val node = onAllNodes(hasScrollAction() and androidx.compose.ui.test.hasScrollToIndexAction()).onFirst()
                    val stops = if (count > 60) listOf(count / 2, count - 1) else (2 until count step 3).toList()
                    stops.forEachIndexed { i, index ->
                        runCatching { node.performScrollToIndex(index) }.getOrElse { return@forEachIndexed }
                        mainClock.advanceTimeBy(600)
                        shoot("$prefix-$name-${i + 2}")
                        problems += audit("$prefix-$name@$index")
                    }
                }
            }
        }
        assertEquals("", problems.distinct().joinToString("\n"))
    }

    private val phone = "w360dp-h800dp-port-notnight-xhdpi"
    private val tablet = "w768dp-h1024dp-port-notnight-mdpi"
    private val desktop = "w1440dp-h900dp-land-notnight-mdpi"

    @Test fun phoneOneItem() = sweep(phone, "phone", Fill.ONE)
    @Test fun phoneNepali() = sweep(phone, "nepali", Fill.ONE, nepali = true)
    @Test fun phoneDark() = sweep(phone, "dark", Fill.ONE, dark = true)
    @Test fun phoneEmpty() = sweep(phone, "empty", Fill.EMPTY)
    @Test fun phoneLoading() = sweep(phone, "loading", Fill.LOADING)
    @Test fun phoneFailed() = sweep(phone, "failed", Fill.FAILED)
    @Test fun phoneLongText() = sweep(phone, "long", Fill.LONG)
    @Test fun phoneThousandItems() = sweep(phone, "thousand", Fill.THOUSAND)
    @Test fun phoneLargeText() = sweep(phone, "large", Fill.ONE, scale = 1.8f)
    @Test fun tabletOneItem() = sweep(tablet, "tablet", Fill.ONE)
    @Test fun desktopOneItem() = sweep(desktop, "desktop", Fill.ONE)

    private fun use(block: Ui.() -> Unit) {
        RuntimeEnvironment.setQualifiers(phone)
        runAndroidComposeUiTest<ComponentActivity> { block() }
    }

    private fun Ui.scrollTo(tag: String) {
        onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst().performScrollToNode(hasTestTag(tag))
        waitForIdle()
    }

    @Test
    fun homeControlsOpenTheRightPlace() = use {
        val opened = mutableListOf<AppTab>()
        val voice = FakeVoice()
        setContent { App(voice = voice) { Home(Fill.ONE, { opened += it }) } }
        listOf("quick_scan_button", "quick_hospitals_button", "quick_meds_button", "quick_portal_button").forEach {
            scrollTo(it)
            onNodeWithTag(it).performClick()
        }
        assertEquals(listOf(AppTab.SCAN, AppTab.HOSPITALS, AppTab.MEDICINES, AppTab.ACCOUNT), opened)
        scrollTo("call_102_button")
        onNodeWithTag("call_102_button").performClick()
        val call = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals(Intent.ACTION_DIAL, call.action)
        assertEquals("tel:102", call.dataString)
        val listen = EnglishStrings.listenTo("Flexon")
        onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst()
            .performScrollToNode(androidx.compose.ui.test.hasContentDescription(listen))
        onNodeWithContentDescription(listen).performClick()
        assertEquals("Flexon. 1 tablet. ${EnglishStrings.morning}, ${EnglishStrings.night}. After food", voice.said.single())
    }

    @Test
    fun timesAreSavedInDayOrderAndDeletesAskFirst() = use {
        val added = mutableListOf<List<String>>()
        val deletedSlips = mutableListOf<String>()
        val deletedSchedules = mutableListOf<String>()
        setContent { App { Medicines(Fill.ONE, { deletedSlips += it.id }, { _, _, slots -> added += slots }, { deletedSchedules += it }) } }
        val list = onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst()
        repeat(2) {
            list.performScrollToNode(hasText(EnglishStrings.setTimes))
            onAllNodesWithText(EnglishStrings.setTimes).onFirst().performClick()
            onNodeWithTag("slot_night").performClick()
            onNodeWithTag("slot_morning").performClick()
            onNodeWithTag("slot_evening").performClick()
            onNodeWithTag("slot_evening").performClick()
            onNodeWithTag("save_schedule_button").performClick()
        }
        assertEquals(List(2) { listOf("MORNING", "NIGHT") }, added)

        val removeSlip = androidx.compose.ui.test.hasContentDescription(EnglishStrings.removeSlipTitle)
        list.performScrollToNode(removeSlip)
        onNode(removeSlip).performClick()
        onNodeWithText(EnglishStrings.cancel).performClick()
        assertTrue(deletedSlips.isEmpty())
        onNode(removeSlip).performClick()
        onNodeWithTag("confirm_removal_button").performClick()
        assertEquals(listOf("s0"), deletedSlips)

        val removeSchedule = androidx.compose.ui.test.hasContentDescription(EnglishStrings.removeScheduleTitle("Flexon"))
        list.performScrollToNode(removeSchedule)
        onNode(removeSchedule).performClick()
        onNodeWithTag("confirm_removal_button").performClick()
        assertEquals(listOf("m0"), deletedSchedules)
    }

    /** The real view model and repository, on a made-up Firebase project with nobody signed in, so nothing can be stored. */
    private fun scanner(state: SavedStateHandle): ScannerViewModel {
        val app = RuntimeEnvironment.getApplication()
        FirebaseApp.getApps(app).forEach { it.delete() }
        FirebaseApp.initializeApp(
            app, FirebaseOptions.Builder().setApplicationId("1:1:android:1").setApiKey("test").setProjectId("test").build(),
        )
        return ScannerViewModel(ParchaPulseRepository(FirebaseFirestore.getInstance()), LocalPrescriptionScanner(), "", state)
    }

    @Test
    fun typedSlipSurvivesErrorsRepeatedTapsAndRestarts() = use {
        var state = SavedStateHandle()
        var model by mutableStateOf(scanner(state))
        val saved = mutableListOf<Any>()
        setContent { App { androidx.compose.runtime.key(model) { PrescriptionScannerScreen(model, emptyList(), { saved += it }, {}) } } }
        repeat(2) { round ->
            state = SavedStateHandle()
            model = scanner(state)
            waitForIdle()
            scrollTo("manual_rx_button")
            onNodeWithTag("manual_rx_button").performClick()
            waitForIdle()
            assertEquals(1, model.draft.value?.medicines?.size)

            repeat(5) {
                scrollTo("confirm_save_rx_button")
                onNodeWithTag("confirm_save_rx_button").performClick()
            }
            waitForIdle()
            assertEquals(EnglishStrings.needOneMedicine, (model.saveState.value as UiState.Error).message(EnglishStrings))

            val list = onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst()
            list.performScrollToNode(hasText(EnglishStrings.medicineName))
            onNodeWithText(EnglishStrings.medicineName).performTextInput("Flexon $round & <b>सिटामोल</b>")
            repeat(5) {
                scrollTo("confirm_save_rx_button")
                onNodeWithTag("confirm_save_rx_button").performClick()
            }
            waitUntil(timeoutMillis = 10_000) {
                (model.saveState.value as? UiState.Error)?.message?.invoke(EnglishStrings).let { it != null && it != EnglishStrings.needOneMedicine }
            }

            // Android closed the app and opened it again: the typed text is still there.
            val before = model.draft.value
            model = scanner(state)
            waitForIdle()
            assertEquals(before, model.draft.value)
            assertEquals("Flexon $round & <b>सिटामोल</b>", model.draft.value!!.medicines.single().name)
        }
        assertTrue(saved.isEmpty())
    }

    private fun Ui.scrollToText(text: String) {
        onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst().performScrollToNode(hasText(text))
        waitForIdle()
    }

    /** The review of [draft], with the changes kept as the real view model keeps them. */
    @Composable
    private fun Review(draft: ReviewDraft, onDraft: (ReviewDraft) -> Unit) = ScanContent(
        imageName = photo, draft = draft, scanState = UiState.Success(Unit), saveState = UiState.Idle, duplicates = emptyList(),
        actions = ScanActions(
            {}, {}, {}, {}, { _, _, _ -> }, { i, changed -> onDraft(draft.copy(medicines = draft.medicines.mapIndexed { at, old -> if (at == i) changed else old })) },
            {}, {}, {}, onShowAll = { onDraft(draft.copy(foundOnly = draft.foundOnly - it)) },
        ),
    )

    @Test
    fun everyBoxAndTheResultCanBeHeardInTheChosenLanguage() = use {
        val voice = FakeVoice()
        var nepali by mutableStateOf(false)
        setContent { App(nepali, voice = voice) { PackScan(Fill.ONE) } }
        for (strings in listOf(EnglishStrings, NepaliStrings)) {
            nepali = strings === NepaliStrings
            voice.said.clear()
            voice.stop()
            scrollToText(strings.medicineName)
            val boxes = listOf(
                strings.medicineName to "Flexon", strings.activeIngredient to "Ibuprofen + Paracetamol", strings.pack.strength to "400/325 mg",
                strings.pack.form to "Tablet", strings.pack.maker to "Aristo", strings.pack.batch to "A123", strings.pack.expiry to "08/2027",
            )
            boxes.forEach { (label, _) ->
                onNodeWithContentDescription(strings.listenTo(label), useUnmergedTree = true).performScrollTo().performClick()
            }
            assertEquals(boxes.map { (label, value) -> "$label. $value" }, voice.said)

            // The same button stops it, and the next tap reads it again.
            onNodeWithContentDescription(strings.pack.stopVoice, useUnmergedTree = true).performClick()
            assertEquals(null, voice.reading)

            onNodeWithContentDescription(strings.listenTo(strings.pack.kindPack), useUnmergedTree = true).performScrollTo().performClick()
            val whole = voice.said.last()
            listOf("Flexon", strings.pack.usedFor, strings.pack.batch, "A123", strings.pack.expiry, "08/2027").forEach {
                assertTrue("$it is missing in: $whole", it in whole)
            }
        }
    }

    @Test
    fun thePhotoButtonsAreInViewWithoutScrolling() = use {
        var kind by mutableStateOf(PhotoKind.SLIP)
        var nepali by mutableStateOf(false)
        setContent { App(nepali) { Framed(AppTab.SCAN) { ScanContent("", null, UiState.Idle, UiState.Idle, emptyList(), noActions, kind) } } }
        for (inNepali in listOf(false, true)) for (photoOf in PhotoKind.entries) {
            nepali = inNepali
            kind = photoOf
            shoot("first-${if (inNepali) "nepali" else "english"}-${photoOf.name.lowercase()}")
            for (tag in listOf("camera_capture_button", "gallery_pick_button")) {
                val button = onNodeWithTag(tag).fetchSemanticsNode()
                assertEquals("$tag is cut off, Nepali: $inNepali, $photoOf", button.size.height.toFloat(), button.boundsInRoot.height, 1f)
            }
        }
    }

    @Test
    fun theResultOfAScanScrollsIntoView() = use {
        var reading by mutableStateOf(true)
        var found by mutableStateOf<ReviewDraft?>(null)
        setContent {
            App {
                Framed(AppTab.SCAN) {
                    ScanContent(photo, found, if (reading) UiState.Loading else UiState.Success(Unit), UiState.Idle, emptyList(), noActions)
                }
            }
        }
        for (result in listOf(draft to EnglishStrings.reviewTitle, ReviewDraft(medicines = listOf(pack())) to EnglishStrings.pack.checkTitle)) {
            reading = true
            waitForIdle()
            scrollToText(EnglishStrings.readingSlip)
            found = result.first
            reading = false
            waitForIdle()
            val title = onNodeWithText(result.second).fetchSemanticsNode()
            val list = onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst().fetchSemanticsNode().boundsInRoot
            assertTrue("${result.second} is at ${title.boundsInRoot} in $list", title.boundsInRoot.height > 0 && title.boundsInRoot.top < list.top + list.height / 4)
        }
    }

    @Test
    fun whatThePhotoDidNotShowIsNotDrawn() = use {
        val strip = pack().let { it.copy(pack = it.pack!!.copy(maker = "", batch = "", expiry = "")) }
        var draft by mutableStateOf(ReviewDraft(medicines = listOf(strip), foundOnly = setOf(SLIP_CARD, 0)))
        setContent { App { Review(draft) { draft = it } } }
        scrollToText(EnglishStrings.medicineName)
        val missing = listOf(EnglishStrings.pack.maker, EnglishStrings.pack.batch, EnglishStrings.pack.expiry)
        missing.forEach { onNodeWithText(it).assertDoesNotExist() }
        onNodeWithText(EnglishStrings.pack.strength).assertExists()
        onNodeWithText(EnglishStrings.pack.form).assertExists()

        onNodeWithText(EnglishStrings.pack.addMissing).performScrollTo()
        shoot("found-only")
        assertEquals(emptyList<String>(), audit("found-only"))

        // A box that was found stays while its text is being replaced.
        onNodeWithText(EnglishStrings.pack.form).performTextClearance()
        waitForIdle()
        assertEquals("", draft.medicines.single().pack!!.form)
        onNodeWithText(EnglishStrings.pack.form).performTextInput("Capsule")
        assertEquals("Capsule", draft.medicines.single().pack!!.form)

        onNodeWithText(EnglishStrings.pack.addMissing).performScrollTo().performClick()
        waitForIdle()
        missing.forEach { onNodeWithText(it).assertExists() }
        onNodeWithText(EnglishStrings.pack.addMissing).assertDoesNotExist()
    }

    @Test
    fun aSlipShowsOnlyWhatWasReadAndARemovedCardLeavesNothingBehind() = use {
        val named = PrescriptionMedicine("Cetamol", uncertainty = "HIGH")
        var draft by mutableStateOf(ReviewDraft(medicines = listOf(medicine(), named), foundOnly = setOf(SLIP_CARD, 0, 1)))
        setContent { App { Review(draft) { draft = it } } }
        scrollToText(EnglishStrings.pack.addSlipDetails)
        listOf(EnglishStrings.doctorName, EnglishStrings.slipDate, EnglishStrings.notes).forEach { onNodeWithText(it).assertDoesNotExist() }
        scrollToText(EnglishStrings.dose)
        onNodeWithText(EnglishStrings.dose).assertExists()

        draft = ReviewDraft(medicines = listOf(named), foundOnly = setOf(SLIP_CARD, 0))
        waitForIdle()
        scrollToText(EnglishStrings.medicineName)
        listOf(EnglishStrings.activeIngredient, EnglishStrings.dose, EnglishStrings.howOften, EnglishStrings.howLong, EnglishStrings.instructions)
            .forEach { onNodeWithText(it).assertDoesNotExist() }
        scrollToText(EnglishStrings.pack.addMissing)
        onNodeWithText(EnglishStrings.pack.addMissing).performClick()
        waitForIdle()
        onNodeWithText(EnglishStrings.dose).assertExists()
    }

    @Test
    fun hiddenDetailsAreRememberedAndMoveUpWithTheirCard() {
        val draft = ReviewDraft("", medicines = listOf(medicine(), medicine(), pack()), foundOnly = setOf(SLIP_CARD, 0, 2))
        assertEquals(draft, ReviewDraft.fromSaved(draft.toSaved()))
        val model = scanner(SavedStateHandle(mapOf("draft" to draft.toSaved())))
        model.removeMedicine(1, emptyList())
        assertEquals(setOf(SLIP_CARD, 0, 1), model.draft.value?.foundOnly)
        model.removeMedicine(0, emptyList())
        assertEquals(setOf(SLIP_CARD, 0), model.draft.value?.foundOnly)
        model.showAllFields(0)
        assertEquals(setOf(SLIP_CARD), model.draft.value?.foundOnly)
    }

    @Test
    fun nearestHospitalsOpenInGoogleMaps() = use {
        val app = shadowOf(RuntimeEnvironment.getApplication())
        val practice = PracticeViewModel()
        var ambulance by mutableStateOf(false)
        setContent { App { if (ambulance) EmergencyScreen(null, practice, {}, {}, {}) else HospitalDirectoryScreen(hospitals(Fill.ONE), practice.hospitals) {} } }
        repeat(2) {
            ambulance = it == 1
            waitForIdle()
            scrollTo("nearest_hospitals_button")
            onNodeWithTag("nearest_hospitals_button").performClick()
            val maps = app.nextStartedActivity
            assertEquals("geo:0,0?q=hospital", maps.dataString)
            assertEquals("com.google.android.apps.maps", maps.`package`)
        }
        // With no maps app and no browser on the phone, the user is told.
        app.checkActivities(true)
        onNodeWithTag("nearest_hospitals_button").performClick()
        assertEquals(EnglishStrings.noMapsApp, ShadowToast.getTextOfLatestToast())
        app.checkActivities(false)
    }

    private val locations get() = RuntimeEnvironment.getApplication().getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private fun setGps(allowed: Boolean = true, on: Boolean = true) {
        val app = shadowOf(RuntimeEnvironment.getApplication())
        if (allowed) app.grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        shadowOf(locations).setProviderEnabled(LocationManager.GPS_PROVIDER, on)
    }

    private fun Ui.standAt(latitude: Double, longitude: Double) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6)) // The app asks for a place every 5 seconds.
        shadowOf(locations).simulateLocation(
            Location(LocationManager.GPS_PROVIDER).also {
                it.latitude = latitude
                it.longitude = longitude
                it.accuracy = 8f
                it.time = System.currentTimeMillis()
                it.elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
        shadowOf(Looper.getMainLooper()).idle()
        waitForIdle()
    }

    private fun Ui.scrollToWords(text: String) {
        onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst().performScrollToNode(hasText(text, substring = true))
        waitForIdle()
    }

    @Test fun gpsSuggestsTheNearestHospital() = gpsSuggests(nepali = false)
    @Test fun gpsSuggestsTheNearestHospitalInNepali() = gpsSuggests(nepali = true)

    private fun gpsSuggests(nepali: Boolean) = use {
        val app = shadowOf(RuntimeEnvironment.getApplication())
        val words = if (nepali) NepaliStrings else EnglishStrings
        val name = if (nepali) "nepali" else "english"
        val voice = FakeVoice()
        val practice = PracticeViewModel()
        setGps()
        setContent { App(nepali, voice = voice) { Framed(AppTab.HOSPITALS) { HospitalDirectoryScreen(hospitals(Fill.ONE), practice.hospitals) {} } } }
        waitForIdle()
        onNodeWithText(words.pack.gpsFinding).assertExists()

        // Beside Birat Nursing Home.
        standAt(26.4660, 87.2780)
        onNodeWithTag("nearest_hospital_name").assertIsDisplayed()
        onNode(hasTestTag("nearest_hospital_name") and hasText("Birat Nursing Home")).assertExists()
        onNode(hasTestTag("nearest_hospital_distance") and hasText(words.pack.metersAway("50"))).assertExists()
        shoot("gps-$name-1")
        val found = audit("gps-$name")
        onNodeWithContentDescription(words.listenTo(words.pack.nearestTitle)).performClick()
        assertTrue(voice.said.single(), "Birat Nursing Home. ${words.pack.metersAway("50")}" in voice.said.single())
        onNodeWithTag("open_nearest_button").performClick()
        app.nextStartedActivity.let {
            assertEquals("geo:26.4666099,87.2782934?q=26.4666099,87.2782934(Birat Nursing Home)", android.net.Uri.decode(it.dataString))
            assertEquals("com.google.android.apps.maps", it.`package`)
        }

        // A card in the list opens that hospital, and its button the way to it.
        scrollToWords("Lifeguard Hospital")
        mainClock.advanceTimeBy(1500)
        shoot("gps-$name-2")
        onNodeWithText("Lifeguard Hospital", substring = true).performClick()
        assertTrue(app.nextStartedActivity.dataString!!.startsWith("geo:26.4728365,87.2755094?q="))
        scrollToWords("Golden Hospital")
        mainClock.advanceTimeBy(1500)
        shoot("gps-$name-3")
        onAllNodesWithText(words.pack.distanceUnknown, substring = true).onFirst().assertExists()
        onNodeWithText("Golden Hospital", substring = true).performClick()
        assertEquals("geo:0,0?q=Golden Hospital, Janpath Tole, Biratnagar-11", android.net.Uri.decode(app.nextStartedActivity.dataString))

        // Moving changes the suggestion, and the app says so when the list does not fit the place.
        onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst().performScrollToIndex(0)
        standAt(26.4901, 87.2704)
        onNode(hasTestTag("nearest_hospital_name") and hasText("Nobel", substring = true)).assertExists()
        standAt(27.7172, 85.3240)
        onNodeWithTag("nearest_hospital_name").assertDoesNotExist()
        onNodeWithText(words.pack.farAway).assertExists()
        assertEquals("", found.joinToString("\n"))
    }

    @Test
    fun directionsStartFromThePhone() = use {
        val practice = PracticeViewModel()
        setContent { App { HospitalDirectoryScreen(hospitals(Fill.EMPTY), practice.hospitals) {} } }
        onNodeWithTag("hospital_search_input").performTextInput("prime")
        scrollToWords(EnglishStrings.directions)
        onNodeWithText(EnglishStrings.directions).performClick()
        val route = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals("https://www.google.com/maps/dir/?api=1&destination=26.4582486,87.2843481", route.dataString)
        assertEquals("com.google.android.apps.maps", route.`package`)
        onNodeWithText(EnglishStrings.call).performClick()
        assertEquals("tel:021517777", shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity.dataString)
    }

    @Test
    fun locationIsOnlyAskedForOnTap() = use {
        val app = shadowOf(RuntimeEnvironment.getApplication())
        val practice = PracticeViewModel()
        setGps(allowed = false)
        setContent { App { HospitalDirectoryScreen(hospitals(Fill.EMPTY), practice.hospitals) {} } }
        waitForIdle()
        val phone = shadowOf(activity!!)
        assertEquals(null, phone.lastRequestedPermission)
        onNodeWithText(EnglishStrings.pack.gpsAsk).assertExists()
        onNodeWithTag("use_location_button").performClick()
        val asked = phone.lastRequestedPermission
        assertEquals(
            setOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            asked.requestedPermissions.toSet(),
        )
        // Only the rough area was allowed, which is not enough for a distance.
        runOnUiThread {
            activity!!.onRequestPermissionsResult(
                asked.requestCode, asked.requestedPermissions,
                asked.requestedPermissions.map {
                    if (it == Manifest.permission.ACCESS_FINE_LOCATION) PackageManager.PERMISSION_DENIED else PackageManager.PERMISSION_GRANTED
                }.toIntArray(),
            )
        }
        waitForIdle()
        onNodeWithText(EnglishStrings.pack.gpsRefused).assertExists()
        shoot("gps-refused")
        // Android will not show the question again here, so the button leads to the app's settings.
        onNodeWithText(EnglishStrings.pack.gpsAllow).performClick()
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app.nextStartedActivity.action)
        // The list is there without any location.
        scrollToWords("Koshi Hospital")
        onNodeWithText(EnglishStrings.pack.listSaved).assertExists()
    }

    @Test
    fun gpsSaysWhatToDoWhileItFindsNothing() = use {
        val app = shadowOf(RuntimeEnvironment.getApplication())
        val practice = PracticeViewModel()
        setGps(on = false)
        setContent { App { HospitalDirectoryScreen(hospitals(Fill.EMPTY), practice.hospitals) {} } }
        waitForIdle()
        onNodeWithText(EnglishStrings.pack.gpsOff).assertExists()
        onNodeWithText(EnglishStrings.pack.gpsTurnOn).performClick()
        assertEquals(Settings.ACTION_LOCATION_SOURCE_SETTINGS, app.nextStartedActivity.action)
        setGps()
        shadowOf(Looper.getMainLooper()).idle()
        waitForIdle()
        onNodeWithText(EnglishStrings.pack.gpsFinding).assertExists()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(41))
        waitForIdle()
        onNodeWithText(EnglishStrings.pack.gpsNotFound).assertExists()
        standAt(26.4596, 87.2851)
        onNode(hasTestTag("nearest_hospital_name") and hasText("Koshi Hospital")).assertExists()
        shadowOf(locations).setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        shadowOf(Looper.getMainLooper()).idle()
        waitForIdle()
        onNodeWithText(EnglishStrings.pack.gpsOff).assertExists()
    }

    @Test
    fun noHospitalCarriesAVerifiedTag() = use {
        val practice = PracticeViewModel()
        setContent { App { HospitalDirectoryScreen(hospitals(Fill.ONE), practice.hospitals) {} } }
        listOf("Koshi Hospital", "Bagmati Test Hospital 0", EnglishStrings.demoHospitals).forEach {
            scrollToWords(it)
            onAllNodesWithText(EnglishStrings.statusVerified, substring = true, ignoreCase = true).assertCountEquals(0)
        }
    }

    @Test
    fun savedListStaysWhenTheOnlineListFails() = use {
        val practice = PracticeViewModel()
        var retried = 0
        setContent { App { HospitalDirectoryScreen(hospitals(Fill.FAILED), practice.hospitals) { retried++ } } }
        scrollToWords("Koshi Hospital")
        scrollToWords(EnglishStrings.pack.joinedFailed)
        scrollToWords(EnglishStrings.tryAgain)
        onNodeWithText(EnglishStrings.tryAgain).performClick()
        assertEquals(1, retried)
    }

    @Test
    fun updatesCanBeMarkedRead() = use {
        val read = mutableListOf<String>()
        val updates = List(2) {
            NotificationItem("n$it", title = "Hospital approved", body = long, readStatus = it == 1, createdAt = Timestamp(Date(now)))
        }
        setContent { App { UpdatesSheet(UiState.Success(updates), {}, { read += it }, {}) } }
        waitForIdle()
        onAllNodesWithText(EnglishStrings.markRead).assertCountEquals(1)
        onNodeWithText(EnglishStrings.markRead).performClick()
        assertEquals(listOf("n0"), read)
    }

    @Test
    fun practiceRequestRunsTwice() = use {
        val practice = PracticeViewModel()
        setContent { App { EmergencyScreen(null, practice, {}, {}, {}) } }
        val unit = practice.ambulances.first { now - it.lastUpdatedMillis < 4 * 60_000 }
        repeat(2) {
            scrollTo("request_sim_${unit.id}")
            onNodeWithTag("request_sim_${unit.id}").assertIsEnabled().performClick()
            waitForIdle()
            assertEquals("REQUESTED", practice.dispatch.value?.status)
            onNodeWithTag("request_sim_${unit.id}").assertIsNotEnabled()
            scrollTo("accept_sim_button")
            onNodeWithTag("accept_sim_button").performClick()
            waitForIdle()
            assertEquals("ACCEPTED", practice.dispatch.value?.status)
            onNodeWithContentDescription(EnglishStrings.close).performClick()
            waitForIdle()
            assertEquals(null, practice.dispatch.value)
        }
        practice.ambulances.filter { now - it.lastUpdatedMillis > 5 * 60_000 }.forEach {
            scrollTo("request_sim_${it.id}")
            onNodeWithTag("request_sim_${it.id}").assertIsNotEnabled()
        }
    }

    @Test
    fun hospitalSearchFindsNothingThenRecovers() = use {
        val practice = PracticeViewModel()
        setContent { App { HospitalDirectoryScreen(hospitals(Fill.THOUSAND), practice.hospitals) {} } }
        onNodeWithTag("hospital_search_input").performTextInput("zzz%_\\")
        onNodeWithText(EnglishStrings.noHospitalMatch("zzz%_\\")).assertIsDisplayed()
        onNodeWithText(EnglishStrings.clearSearch).performClick()
        onNodeWithTag("hospital_search_input").performTextInput("hospital 999")
        onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst()
            .performScrollToNode(hasText("Bagmati Test Hospital 999", substring = true))
        onNodeWithText("Bagmati Test Hospital 999").performClick()
        val maps = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals("com.google.android.apps.maps", maps.`package`)
        assertEquals("geo:0,0?q=Bagmati Test Hospital 999, Pulchowk, Lalitpur", android.net.Uri.decode(maps.dataString))
        onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst().performScrollToNode(hasText(EnglishStrings.pack.details))
        onNodeWithText(EnglishStrings.pack.details).performClick()
        onNodeWithText(EnglishStrings.openingHours).assertExists()
        onAllNodesWithText(EnglishStrings.notListed).onFirst().assertExists()
    }

    @Test
    fun incompleteApplicationIsNotSent() = use {
        val sent = mutableListOf<HospitalForm>()
        setContent { App { Account(Fill.EMPTY, onHospital = { form, _ -> sent += form }) } }
        scrollTo("submit_hospital_button")
        onNodeWithTag("submit_hospital_button").performClick()
        assertTrue(sent.isEmpty())
        scrollTo("hospital_name_input")
        onAllNodesWithText(EnglishStrings.fillAtLeast2, useUnmergedTree = true).onFirst().assertExists()
    }

    private fun Ui.type(label: String, text: String) {
        onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst().performScrollToNode(hasText(label))
        onNode(hasText(label) and hasSetTextAction()).performTextInput(text)
    }

    @Test
    fun eachKindOfAccountAsksForItsOwnDetails() = use {
        val users = mutableListOf<UserForm>()
        val sentHospitals = mutableListOf<HospitalForm>()
        val drivers = mutableListOf<DriverForm>()
        val actions = SignUpActions({ users += it }, { sentHospitals += it }, { drivers += it }, {}, {}, {}, {})
        setContent { App { SignUp(AccountKind.USER, actions = actions) } }
        val finish = {
            scrollTo("finish_sign_up_button")
            onNodeWithTag("finish_sign_up_button").performClick()
            waitForIdle()
        }
        finish()
        assertTrue(users.isEmpty())
        type(EnglishStrings.phone, "9800000000")
        type(EnglishStrings.city, "Patan")
        finish()
        assertEquals(listOf(UserForm("Prabesh", "9800000000", "Patan")), users)

        scrollTo("account_kind_hospital")
        onNodeWithTag("account_kind_hospital").performClick()
        finish()
        assertTrue(sentHospitals.isEmpty())

        scrollTo("account_kind_driver")
        onNodeWithTag("account_kind_driver").performClick()
        finish()
        assertTrue(drivers.isEmpty())
        type(EnglishStrings.phone, "9811111111")
        type(EnglishStrings.licenceNumber, "D-1")
        type(EnglishStrings.signUp.vehiclePlate, "BA 1 CHA 22")
        type(EnglishStrings.serviceArea, "Lalitpur")
        onNodeWithText(EnglishStrings.signUp.typeAdvanced).performClick()
        finish()
        assertEquals(listOf(DriverForm("Prabesh", "9811111111", "D-1", "BA 1 CHA 22", "Lalitpur", "ADVANCED")), drivers)
    }

    @Test
    fun aHospitalSentBeforeIsNotAskedForAgain() = use {
        val known = mutableListOf<AccountKind>()
        val sent = mutableListOf<HospitalForm>()
        val actions = SignUpActions({}, { sent += it }, {}, { known += it }, {}, {}, {})
        setContent { App { SignUp(AccountKind.HOSPITAL, actions = actions, hospitals = listOf(Hospital(id = "h", name = "Patan Test", status = "PENDING"))) } }
        scrollTo("finish_sign_up_button")
        onNodeWithTag("finish_sign_up_button").performClick()
        assertEquals(listOf(AccountKind.HOSPITAL), known)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun onlyAnApprovedDriverCanGoFree() = use {
        val chosen = mutableListOf<String>()
        var unit by mutableStateOf(Ambulance(id = "a", vehicleReg = "BA 1", driverName = "Test", availability = "OFFLINE"))
        setContent { App { AmbulanceCard(unit, null) { chosen += it } } }
        onNodeWithTag("availability_available").assertDoesNotExist()
        unit = unit.copy(providerVerified = true)
        waitForIdle()
        onNodeWithTag("availability_available").performClick()
        onNodeWithTag("availability_busy").performClick()
        assertEquals(listOf("AVAILABLE", "BUSY"), chosen)
    }

    @Test
    fun medicineFileIsSearchedByUseAndKeepsPackPhotos() = use {
        val added = mutableListOf<Pair<String, Int>>()
        var pdfs = 0
        val actions = PackActions({ slip, index -> added += slip.id to index }, { _, _ -> }, { _, _, _ -> }, { pdfs++ })
        setContent { App { Medicines(Fill.ONE, packs = true, packActions = actions) } }
        scrollTo("save_pdf_button")
        onNodeWithTag("save_pdf_button").performClick()
        assertEquals(1, pdfs)
        scrollTo("add_pack_s0_1")
        onNodeWithTag("add_pack_s0_1").performClick()
        assertEquals(listOf("s0" to 1), added)
        scrollTo("medicine_search")
        onNodeWithTag("medicine_search").performTextInput("fever")
        waitForIdle()
        scrollTo("add_pack_s0_1")
        scrollTo("medicine_search")
        onNodeWithTag("medicine_search").performTextInput(" zzz")
        waitForIdle()
        onNodeWithText(EnglishStrings.pack.noMatch("fever zzz")).assertExists()
    }

    @Test
    fun onlyReviewersSeeTheQueue() = use {
        val reviewed = mutableListOf<VerificationStatus>()
        var admin by mutableStateOf(false)
        setContent { App { Account(Fill.ONE, admin = admin, onReview = { _, status -> reviewed += status }) } }
        onNodeWithTag("account_tab_review").performClick()
        onNodeWithText(EnglishStrings.reviewersOnly).assertExists()
        admin = true
        scrollTo("approve_h0")
        // Patients are given this number, so the person who approves it must see it.
        onNodeWithText("${EnglishStrings.emergencyPhone}: 102").assertExists()
        onNodeWithTag("approve_h0").performClick()
        onNodeWithTag("decline_h0").performClick()
        assertEquals(listOf(VerificationStatus.VERIFIED, VerificationStatus.REJECTED), reviewed)
    }

    @Test
    fun rotationKeepsWhatWasTyped() = use {
        val restore = mutableStateOf(0)
        setContent {
            App {
                val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                if (restore.value != 1) holder.SaveableStateProvider("account") { Account(Fill.EMPTY) }
            }
        }
        scrollTo("hospital_name_input")
        onNodeWithTag("hospital_name_input").performTextInput("Patan")
        restore.value = 1
        waitForIdle()
        restore.value = 2
        scrollTo("hospital_name_input")
        onNodeWithTag("hospital_name_input").assert(hasText("Patan"))
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.assert(matcher: androidx.compose.ui.test.SemanticsMatcher) =
    assertTrue(matcher.matches(fetchSemanticsNode()))
