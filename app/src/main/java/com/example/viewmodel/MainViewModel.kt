package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AppLanguage
import com.example.core.AppStrings
import com.example.core.MedicineFilePdf
import com.example.core.UiState
import com.example.core.UserMessage
import com.example.core.friendlyFirestoreMessage
import com.example.data.Ambulance
import com.example.data.AmbulanceProvider
import com.example.data.DuplicateIngredientChecker
import com.example.data.DuplicateIngredientWarning
import com.example.data.Hospital
import com.example.data.LocalImageStore
import com.example.data.MedicationSchedule
import com.example.data.MedicineFile
import com.example.data.NotificationItem
import com.example.data.PackLink
import com.example.data.ParchaPulseRepository
import com.example.data.Prescription
import com.example.data.PrescriptionMedicine
import com.example.data.UserProfile
import com.example.data.VerificationStatus
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/**
 * Firestore keeps a write on the phone and sends it later, but only reports back once the server has
 * it. A null result means the write is queued, so screens do not wait forever while offline.
 */
internal suspend fun <T> orQueued(write: suspend () -> Result<T>): Result<T>? = withTimeoutOrNull(8_000) { write() }

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val repository: ParchaPulseRepository,
    private val currentUserId: String,
    initialLanguageCode: String,
) : ViewModel() {

    private val _userProfile = MutableStateFlow<UiState<UserProfile>>(UiState.Loading)
    val userProfile: StateFlow<UiState<UserProfile>> = _userProfile.asStateFlow()

    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _messages = Channel<UserMessage>(Channel.BUFFERED)
    val messages: Flow<UserMessage> = _messages.receiveAsFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    private val _reviewingIds = MutableStateFlow<Set<String>>(emptySet())
    val reviewingIds: StateFlow<Set<String>> = _reviewingIds.asStateFlow()

    init {
        loadProfile(initialLanguageCode)
    }

    fun loadProfile(languageCode: String) {
        _userProfile.value = UiState.Loading
        viewModelScope.launch {
            repository.ensureUserProfile(languageCode)
                .onSuccess { _userProfile.value = UiState.Success(it) }
                .onFailure { error -> _userProfile.value = UiState.Error { error.friendlyFirestoreMessage(it) } }
            _isAdmin.value = repository.checkIsAllowlistedAdmin()
        }
    }

    private val retries = MutableStateFlow(0)

    /** A Firestore listener ends when it fails, so a retry has to start new ones. */
    fun retryLists() = retries.update { it + 1 }

    private fun <T> Flow<T>.toUiState(): StateFlow<UiState<T>> =
        retries.flatMapLatest {
            map<T, UiState<T>> { UiState.Success(it) }
                .onStart { emit(UiState.Loading) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    emit(UiState.Error { error.friendlyFirestoreMessage(it) })
                }
        }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    val prescriptions: StateFlow<UiState<List<Prescription>>> = repository.observePrescriptions().toUiState()

    val duplicateWarnings: StateFlow<List<DuplicateIngredientWarning>> = prescriptions
        .map { state ->
            if (state is UiState.Success) DuplicateIngredientChecker.findDuplicatesAcrossSaved(state.data) else emptyList()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val schedules: StateFlow<UiState<List<MedicationSchedule>>> = repository.observeMedicationSchedules().toUiState()
    val verifiedHospitals: StateFlow<UiState<List<Hospital>>> = repository.observeVerifiedHospitals().toUiState()
    val myHospitals: StateFlow<UiState<List<Hospital>>> = repository.observeMyHospitals().toUiState()
    val myProviders: StateFlow<UiState<List<AmbulanceProvider>>> = repository.observeMyAmbulanceProviders().toUiState()
    val myAmbulances: StateFlow<UiState<List<Ambulance>>> = repository.observeMyAmbulances().toUiState()
    val ambulances: StateFlow<UiState<List<Ambulance>>> = repository.observeVerifiedAvailableAmbulances().toUiState()
    val notifications: StateFlow<UiState<List<NotificationItem>>> = repository.observeNotifications().toUiState()

    val adminHospitals: StateFlow<UiState<List<Hospital>>> = _isAdmin
        .flatMapLatest { if (it) repository.observeAllHospitalsForAdmin() else flowOf(emptyList()) }
        .toUiState()

    val adminProviders: StateFlow<UiState<List<AmbulanceProvider>>> = _isAdmin
        .flatMapLatest { if (it) repository.observeAllAmbulanceProvidersForAdmin() else flowOf(emptyList()) }
        .toUiState()

    fun showMessage(message: UserMessage) {
        _messages.trySend(message)
    }

    private fun Result<*>.report(success: UserMessage) {
        onSuccess { showMessage(success) }
        onFailure { error -> showMessage { error.friendlyFirestoreMessage(it) } }
    }

    fun syncLanguageToProfile(languageCode: String) {
        val current = (_userProfile.value as? UiState.Success)?.data ?: return
        if (current.preferredLanguage == languageCode) return
        viewModelScope.launch {
            repository.updatePreferredLanguage(languageCode).onSuccess {
                _userProfile.value = UiState.Success(current.copy(preferredLanguage = languageCode))
            }
        }
    }

    fun deletePrescription(context: Context, prescription: Prescription) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val result = repository.deletePrescription(prescription.id)
            if (result.isSuccess) {
                withContext(Dispatchers.IO) {
                    val photos = prescription.medicines.mapNotNull { it.pack?.imageName } + prescription.localImageName
                    photos.forEach { LocalImageStore.deleteLocalFile(appContext, it) }
                }
            }
            result.report { it.slipRemoved }
        }
    }

    /** Writes the medicine file to the place the user chose. */
    fun saveMedicineFile(context: Context, target: Uri, strings: AppStrings, language: AppLanguage) {
        val appContext = context.applicationContext
        val entries = (prescriptions.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                try {
                    appContext.contentResolver.openOutputStream(target, "wt")?.use {
                        MedicineFilePdf.write(appContext, entries, strings, language, it)
                    } != null
                } catch (e: IOException) {
                    Log.w("MedicineFile", "PDF not written", e)
                    false
                } catch (e: SecurityException) {
                    Log.w("MedicineFile", "PDF not written", e)
                    false
                }
            }
            showMessage { if (saved) it.pack.pdfSaved else it.pack.pdfFailed }
        }
    }

    /** Moves a pack that was saved by itself onto the slip it belongs to. */
    fun movePackToSlip(entry: Prescription, slip: Prescription, link: PackLink) {
        viewModelScope.launch {
            val medicines = MedicineFile.withPack(slip, link, entry.medicines.single())
            val result = orQueued { repository.movePackToSlip(entry.id, slip.id, medicines) }
            if (result == null) showMessage { it.queuedOffline } else result.report { it.pack.saved }
        }
    }

    fun removePack(context: Context, slip: Prescription, index: Int) {
        val appContext = context.applicationContext
        val photo = slip.medicines.getOrNull(index)?.pack?.imageName ?: return
        viewModelScope.launch {
            val medicines = slip.medicines.mapIndexed { i, medicine -> if (i == index) medicine.copy(pack = null) else medicine }
            val result = orQueued { repository.updateMedicines(slip.id, medicines) }
            if (result?.isFailure != true) {
                withContext(Dispatchers.IO) { LocalImageStore.deleteLocalFile(appContext, photo) }
            }
            if (result == null) showMessage { it.queuedOffline } else result.report { it.pack.removed }
        }
    }

    fun addSchedule(prescriptionId: String, medicine: PrescriptionMedicine, timeSlots: List<String>) {
        viewModelScope.launch {
            repository.saveMedicationSchedule(
                prescriptionId = prescriptionId,
                medicineName = medicine.name.ifBlank { medicine.activeIngredient },
                activeIngredient = medicine.activeIngredient,
                dosage = medicine.dosage,
                timeSlots = timeSlots,
                instructions = medicine.instructions,
            ).report { it.addedToSchedule }
        }
    }

    fun deleteSchedule(scheduleId: String) {
        viewModelScope.launch { repository.deleteSchedule(scheduleId).report { it.scheduleRemoved } }
    }

    fun submitHospital(form: HospitalForm, strings: AppStrings, onSent: () -> Unit) =
        submit(form.name, strings, onSent) {
            repository.submitHospitalApplication(
                name = form.name,
                licenseNumber = form.licence,
                city = form.city,
                address = form.address,
                phone = form.phone,
                emergencyPhone = form.emergencyPhone,
                departmentsText = form.departments,
                hours = form.hours,
                description = form.about,
                docReference = form.document,
            )
        }

    fun submitAmbulance(form: AmbulanceForm, strings: AppStrings, onSent: () -> Unit) =
        submit(form.name, strings, onSent) {
            repository.submitAmbulanceProviderApplication(
                serviceName = form.name,
                licenseNumber = form.licence,
                contactPhone = form.phone,
                serviceArea = form.area,
                vehicleCount = form.vehicles.toLongOrNull() ?: 1L,
                docReference = form.document,
            )
        }

    fun signUpDriver(form: DriverForm, strings: AppStrings, onSent: () -> Unit) =
        submit(form.name, strings, onSent) {
            repository.submitDriverApplication(
                driverName = form.name,
                phone = form.phone,
                licenseNumber = form.licence,
                vehicleReg = form.plate,
                serviceArea = form.area,
                ambulanceType = form.type,
            )
        }

    /** The name belongs to the Google account; everything else a user fills in stays on the phone. */
    fun signUpUser(form: UserForm) {
        viewModelScope.launch {
            val result = orQueued { repository.updateDisplayName(form.name) }
            if (result?.isFailure != true) {
                val current = (_userProfile.value as? UiState.Success)?.data
                if (current != null) _userProfile.value = UiState.Success(current.copy(displayName = form.name.trim()))
            }
            if (result == null) showMessage { it.queuedOffline } else result.report { it.signUp.finished }
        }
    }

    fun setAvailability(ambulance: Ambulance, availability: String) {
        viewModelScope.launch {
            val result = orQueued { repository.setAvailability(ambulance.id, availability) }
            if (result == null) showMessage { it.queuedOffline } else result.report { it.signUp.availabilitySaved }
        }
    }

    /** Tells patients that a free driver is still there. Says nothing on screen; the next try follows soon. */
    suspend fun confirmStillFree(ambulanceId: String) {
        orQueued { repository.confirmAmbulance(ambulanceId) }
    }

    private fun submit(name: String, strings: AppStrings, onSent: () -> Unit, send: suspend () -> Result<*>) {
        if (_isSubmitting.value) return
        _isSubmitting.value = true
        viewModelScope.launch {
            try {
                val result = orQueued { send() }
                if (result == null) {
                    showMessage { it.queuedOffline }
                    onSent()
                    return@launch
                }
                result.report { it.sentForReview }
                if (result.isSuccess) {
                    onSent()
                    orQueued {
                        repository.createInAppNotification(
                            recipientUid = currentUserId,
                            title = strings.noticeSentTitle,
                            body = strings.noticeSentBody(name.trim()),
                            category = "VERIFICATION",
                        )
                    }
                }
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    fun reviewHospital(hospital: Hospital, status: VerificationStatus, strings: AppStrings) =
        review(hospital.id, hospital.ownerUid, hospital.name, status, strings) { note ->
            repository.reviewHospital(hospital.id, status, note)
        }

    fun reviewProvider(provider: AmbulanceProvider, status: VerificationStatus, strings: AppStrings) =
        review(provider.id, provider.ownerUid, provider.serviceName, status, strings) { note ->
            repository.reviewAmbulanceProvider(provider.id, status, note)
        }

    private fun review(
        id: String,
        ownerUid: String,
        name: String,
        status: VerificationStatus,
        strings: AppStrings,
        save: suspend (note: String) -> Result<Unit>,
    ) {
        if (!_isAdmin.value) {
            showMessage { it.reviewersOnly }
            return
        }
        if (id in _reviewingIds.value) return
        _reviewingIds.update { it + id }
        viewModelScope.launch {
            try {
                val note = if (status == VerificationStatus.VERIFIED) strings.approvedNote else strings.declinedNote
                val result = save(note)
                result.report { "$name: ${it.statusName(status.name)}" }
                if (result.isSuccess) {
                    repository.createInAppNotification(
                        recipientUid = ownerUid,
                        title = strings.noticeReviewedTitle,
                        body = "$name: ${strings.statusName(status.name)}",
                        category = "VERIFICATION",
                    )
                }
            } finally {
                _reviewingIds.update { it - id }
            }
        }
    }

    fun markNotificationRead(id: String) {
        viewModelScope.launch {
            repository.markNotificationRead(id)
                .onFailure { error -> showMessage { error.friendlyFirestoreMessage(it) } }
        }
    }
}
