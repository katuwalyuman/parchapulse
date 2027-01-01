package com.example.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AppStrings
import com.example.core.UiState
import com.example.core.UserMessage
import com.example.core.friendlyFirestoreMessage
import com.example.data.DuplicateIngredientChecker
import com.example.data.DuplicateIngredientWarning
import com.example.data.LocalImageStore
import com.example.data.LocalPrescriptionScanner
import com.example.data.MedicineFile
import com.example.data.MedicinePack
import com.example.data.PackLink
import com.example.data.ParchaPulseRepository
import com.example.data.PhotoKind
import com.example.data.Prescription
import com.example.data.PrescriptionMedicine
import com.example.data.ScanException
import com.example.data.ScanFailure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val KEY_IMAGE = "image"
private const val KEY_DRAFT = "draft"
private const val KEY_KIND = "kind"
private const val KEY_TARGET = "target"
private const val KEY_TARGET_INDEX = "target_index"
private const val KEY_KEEP = "keep_with_slip"
private const val FIELDS_PER_SLIP = 5
private const val FIELDS_PER_MEDICINE = 15

/** The card with the doctor, date and notes, in [ReviewDraft.foundOnly]. */
const val SLIP_CARD = -1

data class ReviewDraft(
    val localImageName: String = "",
    val doctorName: String = "",
    val prescriptionDate: String = "",
    val rawNotes: String = "",
    val medicines: List<PrescriptionMedicine> = emptyList(),
    /** Cards that leave out what the photo did not show: a place in [medicines], or [SLIP_CARD]. */
    val foundOnly: Set<Int> = emptySet(),
) {
    val isPack: Boolean get() = medicines.singleOrNull()?.pack != null

    /** Flat text, so Android can keep an unsaved review if it closes the app. */
    internal fun toSaved(): ArrayList<String> = ArrayList(
        listOf(localImageName, doctorName, prescriptionDate, rawNotes, foundOnly.joinToString(",")) + medicines.flatMap {
            val pack = it.pack ?: MedicinePack()
            listOf(it.name, it.activeIngredient, it.dosage, it.frequency, it.duration, it.instructions, it.uncertainty) +
                listOf(pack.imageName, pack.brand, pack.strength, pack.form, pack.maker, pack.batch, pack.expiry) +
                (if (it.pack == null) "" else "pack")
        }
    )

    companion object {
        internal fun fromSaved(saved: List<String>): ReviewDraft = ReviewDraft(
            localImageName = saved[0],
            doctorName = saved[1],
            prescriptionDate = saved[2],
            rawNotes = saved[3],
            medicines = saved.drop(FIELDS_PER_SLIP).chunked(FIELDS_PER_MEDICINE) { field ->
                PrescriptionMedicine(
                    name = field[0], activeIngredient = field[1], dosage = field[2], frequency = field[3],
                    duration = field[4], instructions = field[5], uncertainty = field[6],
                    pack = MedicinePack(field[7], field[8], field[9], field[10], field[11], field[12], field[13])
                        .takeIf { field[14].isNotEmpty() },
                )
            },
            foundOnly = saved[4].split(",").mapNotNull(String::toIntOrNull).toSet(),
        )
    }
}

class ScannerViewModel(
    private val repository: ParchaPulseRepository,
    private val scanner: LocalPrescriptionScanner,
    private val currentUserId: String,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    val imageName: StateFlow<String> = savedState.getStateFlow(KEY_IMAGE, "")

    private val _draft = MutableStateFlow(savedState.get<ArrayList<String>>(KEY_DRAFT)?.let(ReviewDraft::fromSaved))
    val draft: StateFlow<ReviewDraft?> = _draft.asStateFlow()

    private val _scanState = MutableStateFlow<UiState<Unit>>(UiState.Idle)
    val scanState: StateFlow<UiState<Unit>> = _scanState.asStateFlow()

    private val _saveState = MutableStateFlow<UiState<Unit>>(UiState.Idle)
    val saveState: StateFlow<UiState<Unit>> = _saveState.asStateFlow()

    private val _duplicates = MutableStateFlow<List<DuplicateIngredientWarning>>(emptyList())
    val duplicates: StateFlow<List<DuplicateIngredientWarning>> = _duplicates.asStateFlow()

    val kind: StateFlow<PhotoKind> = savedState.getStateFlow(KEY_KIND, PhotoKind.SLIP)

    /** How many extra times the photo has been turned and read again. */
    private val _turn = MutableStateFlow(0)
    val turn: StateFlow<Int> = _turn.asStateFlow()

    /** The saved slip medicine this pack goes with: the one the user picked, or one with the same ingredients. */
    private val _packLink = MutableStateFlow<PackLink?>(null)
    val packLink: StateFlow<PackLink?> = _packLink.asStateFlow()

    val keepWithSlip: StateFlow<Boolean> = savedState.getStateFlow(KEY_KEEP, true)

    private var scanJob: Job? = null

    fun chooseKind(kind: PhotoKind, existing: List<Prescription>) {
        savedState[KEY_KIND] = kind
        if (kind == PhotoKind.SLIP) clearTarget()
        refresh(existing)
    }

    /** The user asked for a pack photo of one medicine on a saved slip. */
    fun startPackFor(prescriptionId: String, index: Int, existing: List<Prescription>) {
        savedState[KEY_TARGET] = prescriptionId
        savedState[KEY_TARGET_INDEX] = index
        savedState[KEY_KEEP] = true
        chooseKind(PhotoKind.PACK, existing)
    }

    fun setKeepWithSlip(keep: Boolean, existing: List<Prescription>) {
        savedState[KEY_KEEP] = keep
        refresh(existing)
    }

    private fun clearTarget() {
        savedState[KEY_TARGET] = ""
        savedState[KEY_KEEP] = true
    }

    private fun setDraft(draft: ReviewDraft?) {
        _draft.value = draft
        savedState[KEY_DRAFT] = draft?.toSaved()
    }

    fun savePickedImage(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val previous = imageName.value
            val saved = withContext(Dispatchers.IO) { LocalImageStore.saveUriLocally(appContext, uri) }
            if (saved == null) {
                _scanState.value = UiState.Error { it.photoFailed }
                return@launch
            }
            savedState[KEY_IMAGE] = saved
            setDraft(null)
            _duplicates.value = emptyList()
            _scanState.value = UiState.Idle
            _saveState.value = UiState.Idle
            // No saved slip points at a photo that was replaced before saving.
            withContext(Dispatchers.IO) { LocalImageStore.deleteLocalFile(appContext, previous) }
        }
    }

    fun startManualEntry(existing: List<Prescription>) {
        scanJob?.cancel()
        _scanState.value = UiState.Idle
        _saveState.value = UiState.Idle
        val isPack = kind.value == PhotoKind.PACK
        setDraft(
            ReviewDraft(
                localImageName = if (isPack) "" else imageName.value,
                medicines = listOf(
                    PrescriptionMedicine(
                        uncertainty = "LOW",
                        pack = if (isPack) MedicinePack(imageName = imageName.value) else null,
                    )
                ),
            )
        )
        refresh(existing)
    }

    fun readPhoto(context: Context, existing: List<Prescription>) {
        val appContext = context.applicationContext
        val fileName = imageName.value
        if (fileName.isBlank() || _scanState.value is UiState.Loading) return
        _scanState.value = UiState.Loading
        _turn.value = 0
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                LocalImageStore.loadLocalBitmap(appContext, fileName)
            }
            if (bitmap == null) {
                _scanState.value = UiState.Error { it.photoFailed }
                return@launch
            }
            val result = try {
                scanner.extractCandidates(bitmap, kind.value) { _turn.value = it }
            } finally {
                bitmap.recycle()
            }
            result
                .onSuccess { found ->
                    // Keep the photo the way up that could be read, so the user can compare it.
                    val photo = withContext(Dispatchers.IO) {
                        LocalImageStore.turnLocalFile(appContext, fileName, found.turnedDegrees)
                    }
                    savedState[KEY_IMAGE] = photo
                    savedState[KEY_KIND] = if (found.isPack) PhotoKind.PACK else PhotoKind.SLIP
                    if (!found.isPack) clearTarget()
                    setDraft(
                        ReviewDraft(
                            localImageName = if (found.isPack) "" else photo,
                            doctorName = found.doctorName,
                            prescriptionDate = found.prescriptionDate,
                            rawNotes = found.rawNotes,
                            medicines = found.medicines.map { it.copy(pack = it.pack?.copy(imageName = photo)) },
                            foundOnly = setOf(SLIP_CARD) + found.medicines.indices,
                        )
                    )
                    refresh(existing)
                    _saveState.value = UiState.Idle
                    _scanState.value = UiState.Success(Unit)
                }
                .onFailure { _scanState.value = UiState.Error(scanMessage(it)) }
        }
    }

    fun updateDetails(doctorName: String? = null, prescriptionDate: String? = null, rawNotes: String? = null) {
        val current = _draft.value ?: return
        setDraft(
            current.copy(
                doctorName = doctorName ?: current.doctorName,
                prescriptionDate = prescriptionDate ?: current.prescriptionDate,
                rawNotes = rawNotes ?: current.rawNotes,
            )
        )
    }

    fun updateMedicine(index: Int, updated: PrescriptionMedicine, existing: List<Prescription>) =
        editMedicines(existing) { list -> list.mapIndexed { i, medicine -> if (i == index) updated else medicine } }

    fun addMedicine(existing: List<Prescription>) =
        editMedicines(existing) { it + PrescriptionMedicine(uncertainty = "LOW") }

    fun removeMedicine(index: Int, existing: List<Prescription>) {
        val current = _draft.value?.takeIf { it.medicines.size > 1 } ?: return
        setDraft(
            current.copy(
                medicines = current.medicines.filterIndexed { i, _ -> i != index },
                // The cards after the removed one move up a place.
                foundOnly = (current.foundOnly - index).map { if (it > index) it - 1 else it }.toSet(),
            )
        )
        refresh(existing)
    }

    /** Shows every field of one card, so the user can type what the photo did not show. */
    fun showAllFields(card: Int) {
        val current = _draft.value ?: return
        setDraft(current.copy(foundOnly = current.foundOnly - card))
    }

    private fun editMedicines(
        existing: List<Prescription>,
        edit: (List<PrescriptionMedicine>) -> List<PrescriptionMedicine>,
    ) {
        val current = _draft.value ?: return
        setDraft(current.copy(medicines = edit(current.medicines)))
        refresh(existing)
    }

    /** Works out again which slip a pack goes with, and which ingredients appear twice. */
    fun refresh(existing: List<Prescription>) {
        val draft = _draft.value
        val pack = draft?.takeIf { it.isPack }?.medicines?.single()
        val target = existing.firstOrNull { it.id == savedState.get<String>(KEY_TARGET) }
            ?.let { MedicineFile.linkTo(it, savedState[KEY_TARGET_INDEX] ?: 0, pack) }
        val link = target ?: pack?.let { MedicineFile.findSlipFor(it, existing) }
        _packLink.value = link

        // A pack kept with a slip is the slip's own medicine, not a second one.
        val others = if (link == null || pack == null || !keepWithSlip.value) existing else existing.map { slip ->
            if (slip.id != link.prescriptionId) slip
            else slip.copy(medicines = slip.medicines.filterIndexed { index, _ -> index != link.index })
        }
        _duplicates.value = draft?.let {
            DuplicateIngredientChecker.findDuplicates(candidateMedicines = it.medicines, existingPrescriptions = others)
        }.orEmpty()
    }

    fun confirmAndSave(context: Context, strings: AppStrings, existing: List<Prescription>, onSaved: (UserMessage) -> Unit) {
        val current = _draft.value ?: return
        val link = _packLink.value?.takeIf { current.isPack && keepWithSlip.value }
        val slip = existing.firstOrNull { it.id == link?.prescriptionId }
        if (_saveState.value is UiState.Loading) return
        val medicines = current.medicines.filter { it.name.isNotBlank() || it.activeIngredient.isNotBlank() }
        if (medicines.isEmpty()) {
            _saveState.value = UiState.Error { it.needOneMedicine }
            return
        }
        _saveState.value = UiState.Loading
        viewModelScope.launch {
            val result: Result<*>? = orQueued {
                if (link != null && slip != null) {
                    repository.updateMedicines(slip.id, MedicineFile.withPack(slip, link, medicines.single()))
                } else {
                    repository.saveConfirmedPrescription(
                        doctorName = current.doctorName,
                        prescriptionDate = current.prescriptionDate,
                        localImageName = current.localImageName,
                        rawNotes = current.rawNotes,
                        medicines = medicines.map { it.copy(pack = it.pack?.copy(brand = it.name)) },
                    )
                }
            }
            result?.onFailure { error ->
                _saveState.value = UiState.Error { error.friendlyFirestoreMessage(it) }
                return@launch
            }
            link?.medicine?.pack?.imageName?.let { replaced ->
                withContext(Dispatchers.IO) { LocalImageStore.deleteLocalFile(context.applicationContext, replaced) }
            }
            val warnings = _duplicates.value
            _saveState.value = UiState.Idle
            _scanState.value = UiState.Idle
            _duplicates.value = emptyList()
            setDraft(null)
            savedState[KEY_IMAGE] = ""
            savedState[KEY_KIND] = PhotoKind.SLIP
            clearTarget()
            _packLink.value = null
            onSaved {
                when {
                    result == null -> it.queuedOffline
                    current.isPack -> it.pack.saved
                    else -> it.slipSaved
                }
            }
            if (warnings.isNotEmpty()) {
                repository.createInAppNotification(
                    recipientUid = currentUserId,
                    title = strings.duplicateTitle,
                    body = strings.noticeDuplicateBody(warnings.joinToString { it.normalizedIngredient }),
                    category = "SAFETY",
                )
            }
        }
    }
}

private fun scanMessage(error: Throwable): UserMessage = when ((error as? ScanException)?.reason) {
    ScanFailure.NO_WRITING -> { s -> s.scanNoWriting }
    ScanFailure.UNREACHABLE -> { s -> s.scanUnreachable }
    ScanFailure.CABLE_DROPS -> { s -> s.scanCableDrops }
    ScanFailure.TIMEOUT -> { s -> s.scanTimeout }
    ScanFailure.MODEL_LOADING -> { s -> s.scanModelLoading }
    ScanFailure.SERVER_ERROR -> { s -> s.scanServerError }
    ScanFailure.UNRELIABLE -> { s -> s.scanUnreliable }
    ScanFailure.NO_MEDICINE -> { s -> s.pack.noMedicine }
    ScanFailure.BAD_PHOTO -> { s -> s.photoFailed }
    null -> { s -> s.errorOther }
}
