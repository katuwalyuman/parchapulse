package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ParchaPulseRepository(private val db: FirebaseFirestore) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to continue.")

    private fun <T> Flow<T>.logFirestoreErrors(
        op: OperationType,
        path: String,
        expectedUid: String?,
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && (expectedUid == null || auth.currentUser?.uid == expectedUid)) {
            handleFirestoreError(exceptionToLog, op, path)
        }
        throw error
    }

    // --- User Profile & Admin Allowlist Check ---
    suspend fun ensureUserProfile(preferredLanguage: String): Result<UserProfile> {
        var path = "users"
        return try {
            val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in"))
            val uid = user.uid
            val ref = db.collection("users").document(uid)
            path = ref.path
            val existing = ref.get().await()
            if (existing.exists()) {
                val parsed = existing.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                Result.success(parsed ?: UserProfile(id = uid, userId = uid))
            } else {
                val displayName = (user.displayName?.takeIf { it.isNotBlank() } ?: "ParchaPulse Patient").take(120)
                val email = (user.email.orEmpty()).take(200)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName,
                    "email" to email,
                    "preferredLanguage" to if (preferredLanguage == "ne") "ne" else "en",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                ref.set(payload).await()
                Result.success(
                    UserProfile(
                        id = uid,
                        userId = uid,
                        displayName = displayName,
                        email = email,
                        preferredLanguage = if (preferredLanguage == "ne") "ne" else "en",
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateDisplayName(name: String): Result<Unit> {
        var path = "users"
        return try {
            require(name.trim().length >= 2) { "Name must be at least 2 characters." }
            val ref = db.collection("users").document(requireUserId())
            path = ref.path
            ref.update(
                mapOf(
                    "displayName" to name.trim().take(120),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePreferredLanguage(langCode: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            path = ref.path
            val safe = if (langCode == "ne") "ne" else "en"
            ref.update(
                mapOf(
                    "preferredLanguage" to safe,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun checkIsAllowlistedAdmin(): Boolean {
        val uid = auth.currentUser?.uid ?: return false
        return try {
            val snap = db.collection("admins").document(uid).get().await()
            snap.exists()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    // --- Prescriptions (Patient-private; zero image bytes) ---
    fun observePrescriptions(): Flow<List<Prescription>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("prescriptions")
                .whereEqualTo("patientUid", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Prescription::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, "prescriptions", uid)
        )
    }

    suspend fun saveConfirmedPrescription(
        doctorName: String,
        prescriptionDate: String,
        localImageName: String,
        rawNotes: String,
        medicines: List<PrescriptionMedicine>,
    ): Result<String> {
        var path = "prescriptions"
        return try {
            val uid = requireUserId()
            require(medicines.isNotEmpty()) { "Add at least one confirmed medicine." }
            val ref = db.collection("prescriptions").document()
            path = ref.path
            val payload = mapOf(
                "patientUid" to uid,
                "doctorName" to doctorName.trim().take(120),
                "prescriptionDate" to prescriptionDate.trim().take(40),
                "localImageName" to localImageName.trim().take(160).ifEmpty { null },
                "rawNotes" to rawNotes.trim().take(2000).ifEmpty { null },
                "medicines" to medicines.take(30).map { it.toMap() },
                "confirmedByUser" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /** Replaces a saved slip's medicine list, for example to add the pack photo of one of them. */
    suspend fun updateMedicines(prescriptionId: String, medicines: List<PrescriptionMedicine>): Result<Unit> {
        val path = "prescriptions/$prescriptionId"
        return try {
            requireUserId()
            require(medicines.isNotEmpty()) { "A slip needs at least one medicine." }
            db.collection("prescriptions").document(prescriptionId).update(
                mapOf(
                    "medicines" to medicines.take(30).map { it.toMap() },
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /** One write, so the pack cannot end up in both places or in neither. */
    suspend fun movePackToSlip(packEntryId: String, slipId: String, medicines: List<PrescriptionMedicine>): Result<Unit> {
        val path = "prescriptions/$slipId"
        return try {
            requireUserId()
            val entries = db.collection("prescriptions")
            db.batch()
                .update(
                    entries.document(slipId),
                    mapOf("medicines" to medicines.map { it.toMap() }, "updatedAt" to FieldValue.serverTimestamp()),
                )
                .delete(entries.document(packEntryId))
                .commit()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePrescription(prescriptionId: String): Result<Unit> {
        var path = "prescriptions/$prescriptionId"
        return try {
            requireUserId()
            require(prescriptionId.isNotBlank())
            val ref = db.collection("prescriptions").document(prescriptionId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Medication Schedules (Explicit user-chosen slots only) ---
    fun observeMedicationSchedules(): Flow<List<MedicationSchedule>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("medicationSchedules")
                .whereEqualTo("patientUid", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(MedicationSchedule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, "medicationSchedules", uid)
        )
    }

    suspend fun saveMedicationSchedule(
        prescriptionId: String,
        medicineName: String,
        activeIngredient: String,
        dosage: String,
        timeSlots: List<String>,
        instructions: String,
    ): Result<Unit> {
        var path = "medicationSchedules"
        return try {
            val uid = requireUserId()
            val allowedSlots = setOf("MORNING", "AFTERNOON", "EVENING", "NIGHT")
            val cleanSlots = timeSlots.filter { it in allowedSlots }.distinct().take(4)
            val ref = db.collection("medicationSchedules").document()
            path = ref.path
            val payload = mapOf(
                "patientUid" to uid,
                "prescriptionId" to prescriptionId.trim().take(128).ifEmpty { "manual" },
                "medicineName" to medicineName.trim().take(160),
                "activeIngredient" to activeIngredient.trim().take(200),
                "dosage" to dosage.trim().take(100),
                "timeSlots" to cleanSlots,
                "instructions" to instructions.trim().take(600),
                "activeStatus" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSchedule(scheduleId: String): Result<Unit> {
        var path = "medicationSchedules/$scheduleId"
        return try {
            requireUserId()
            db.collection("medicationSchedules").document(scheduleId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Hospitals (Verified source of truth + Owner PENDING applications) ---
    fun observeVerifiedHospitals(): Flow<List<Hospital>> =
        db.collection("hospitals")
            .whereEqualTo("status", VerificationStatus.VERIFIED.name)
            .snapshots()
            .map { snap ->
                snap.toObjects(Hospital::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.name.lowercase() }
            }
            .logFirestoreErrors(OperationType.LIST, "hospitals", expectedUid = null)

    fun observeMyHospitals(): Flow<List<Hospital>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("hospitals")
                .whereEqualTo("ownerUid", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Hospital::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, "hospitals", uid)
        )
    }

    fun observeAllHospitalsForAdmin(): Flow<List<Hospital>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("hospitals")
                .snapshots()
                .map { snap ->
                    snap.toObjects(Hospital::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, "hospitals", uid)
        )
    }

    suspend fun submitHospitalApplication(
        name: String,
        licenseNumber: String,
        city: String,
        address: String,
        phone: String,
        emergencyPhone: String,
        departmentsText: String,
        hours: String,
        description: String,
        docReference: String,
    ): Result<Unit> {
        var path = "hospitals"
        return try {
            val uid = requireUserId()
            require(name.trim().length >= 2) { "Hospital name must be at least 2 characters." }
            require(licenseNumber.trim().length >= 2) { "License number is required." }
            require(city.trim().length >= 2) { "City is required." }
            require(address.trim().length >= 2) { "Address is required." }
            require(phone.trim().length >= 3) { "Phone number is required." }
            val departments = departmentsText.split(",").map { it.trim() }.filter { it.isNotEmpty() }.take(20)
            val ref = db.collection("hospitals").document()
            path = ref.path
            val payload = mapOf(
                "ownerUid" to uid,
                "name" to name.trim().take(160),
                "licenseNumber" to licenseNumber.trim().take(80),
                "city" to city.trim().take(80),
                "address" to address.trim().take(240),
                "phone" to phone.trim().take(40),
                "emergencyPhone" to emergencyPhone.trim().take(40),
                "departments" to departments,
                "hours" to hours.trim().take(120),
                "description" to description.trim().take(800),
                "docReference" to docReference.trim().take(200).ifEmpty { null },
                "status" to VerificationStatus.PENDING.name,
                "demoData" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun reviewHospital(hospitalId: String, newStatus: VerificationStatus, note: String): Result<Unit> {
        var path = "hospitals/$hospitalId"
        return try {
            requireUserId()
            db.collection("hospitals").document(hospitalId).update(
                mapOf(
                    "status" to newStatus.name,
                    "reviewNote" to note.trim().take(400),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Ambulance Providers ---
    fun observeMyAmbulanceProviders(): Flow<List<AmbulanceProvider>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("ambulanceProviders")
                .whereEqualTo("ownerUid", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(AmbulanceProvider::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, "ambulanceProviders", uid)
        )
    }

    fun observeAllAmbulanceProvidersForAdmin(): Flow<List<AmbulanceProvider>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("ambulanceProviders")
                .snapshots()
                .map { snap ->
                    snap.toObjects(AmbulanceProvider::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, "ambulanceProviders", uid)
        )
    }

    suspend fun submitAmbulanceProviderApplication(
        serviceName: String,
        licenseNumber: String,
        contactPhone: String,
        serviceArea: String,
        vehicleCount: Long,
        docReference: String,
    ): Result<Unit> {
        var path = "ambulanceProviders"
        return try {
            val uid = requireUserId()
            require(serviceName.trim().length >= 2) { "Service name must be at least 2 characters." }
            require(licenseNumber.trim().length >= 2) { "License number is required." }
            require(contactPhone.trim().length >= 3) { "Contact phone is required." }
            require(serviceArea.trim().length >= 2) { "Service area is required." }
            val safeCount = vehicleCount.coerceIn(1L, 200L)
            val ref = db.collection("ambulanceProviders").document()
            path = ref.path
            val payload = mapOf(
                "ownerUid" to uid,
                "serviceName" to serviceName.trim().take(160),
                "licenseNumber" to licenseNumber.trim().take(80),
                "contactPhone" to contactPhone.trim().take(40),
                "serviceArea" to serviceArea.trim().take(160),
                "vehicleCount" to safeCount,
                "docReference" to docReference.trim().take(200).ifEmpty { null },
                "status" to VerificationStatus.PENDING.name,
                "demoData" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun reviewAmbulanceProvider(providerId: String, newStatus: VerificationStatus, note: String): Result<Unit> {
        var path = "ambulanceProviders/$providerId"
        return try {
            requireUserId()
            val units = db.collection("ambulances").whereEqualTo("providerId", providerId).get().await()
            db.runBatch { batch ->
                batch.update(
                    db.collection("ambulanceProviders").document(providerId),
                    mapOf(
                        "status" to newStatus.name,
                        "reviewNote" to note.trim().take(400),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                // Off duty until the driver says otherwise, so a review never puts an unaware driver on the list.
                units.forEach { unit ->
                    batch.update(
                        unit.reference,
                        mapOf(
                            "providerVerified" to (newStatus == VerificationStatus.VERIFIED),
                            "availability" to "OFFLINE",
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /** A driver who signs up is a provider with one ambulance, and both wait for the same review. */
    suspend fun submitDriverApplication(
        driverName: String,
        phone: String,
        licenseNumber: String,
        vehicleReg: String,
        serviceArea: String,
        ambulanceType: String,
    ): Result<Unit> {
        var path = "ambulanceProviders"
        return try {
            val uid = requireUserId()
            require(driverName.trim().length >= 2) { "Driver name must be at least 2 characters." }
            require(phone.trim().length >= 3) { "Phone is required." }
            require(licenseNumber.trim().length >= 2) { "License number is required." }
            require(vehicleReg.trim().length >= 2) { "Vehicle registration is required." }
            require(serviceArea.trim().length >= 2) { "Service area is required." }
            val provider = db.collection("ambulanceProviders").document()
            val ambulance = db.collection("ambulances").document()
            path = "${provider.path}, ${ambulance.path}"
            // Two writes and not a batch: the rules want the provider to exist before its ambulance.
            // Firestore sends them in this order, also when they have waited offline.
            val first = provider.set(
                mapOf(
                    "ownerUid" to uid,
                    "serviceName" to driverName.trim().take(100),
                    "licenseNumber" to licenseNumber.trim().take(80),
                    "contactPhone" to phone.trim().take(40),
                    "serviceArea" to serviceArea.trim().take(160),
                    "vehicleCount" to 1L,
                    "status" to VerificationStatus.PENDING.name,
                    "demoData" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            val second = ambulance.set(
                mapOf(
                    "providerId" to provider.id,
                    "ownerUid" to uid,
                    "vehicleReg" to vehicleReg.trim().take(40),
                    "ambulanceType" to ambulanceType,
                    "driverName" to driverName.trim().take(100),
                    "driverPhone" to phone.trim().take(40),
                    "availability" to "OFFLINE",
                    "providerVerified" to false,
                    "demoData" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            first.await()
            second.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeMyAmbulances(): Flow<List<Ambulance>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("ambulances")
                .whereEqualTo("ownerUid", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Ambulance::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, "ambulances", uid)
        )
    }

    suspend fun setAvailability(ambulanceId: String, availability: String): Result<Unit> =
        updateAmbulance(ambulanceId, mapOf("availability" to availability))

    /** Only moves the time of the last report, so a late write cannot undo what the driver chose since. */
    suspend fun confirmAmbulance(ambulanceId: String): Result<Unit> = updateAmbulance(ambulanceId, emptyMap())

    private suspend fun updateAmbulance(ambulanceId: String, changes: Map<String, Any>): Result<Unit> {
        val path = "ambulances/$ambulanceId"
        return try {
            requireUserId()
            db.document(path).update(changes + ("updatedAt" to FieldValue.serverTimestamp())).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Real Verified Available Ambulances ---
    fun observeVerifiedAvailableAmbulances(): Flow<List<Ambulance>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("ambulances")
                .whereEqualTo("providerVerified", true)
                .whereEqualTo("availability", "AVAILABLE")
                .snapshots()
                .map { snap ->
                    snap.toObjects(Ambulance::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { !it.demoData }
                }
                .logFirestoreErrors(OperationType.LIST, "ambulances", uid)
        )
    }

    // --- In-app Live Notifications (NOT background push notifications) ---
    fun observeNotifications(): Flow<List<NotificationItem>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("notifications")
                .whereEqualTo("recipientUid", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(NotificationItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, "notifications", uid)
        )
    }

    suspend fun createInAppNotification(
        recipientUid: String,
        title: String,
        body: String,
        category: String = "SYSTEM",
    ): Result<Unit> {
        var path = "notifications"
        return try {
            requireUserId()
            val ref = db.collection("notifications").document()
            path = ref.path
            val safeCategory = if (category in setOf("VERIFICATION", "SAFETY", "EMERGENCY_SIM", "SYSTEM")) category else "SYSTEM"
            ref.set(
                mapOf(
                    "recipientUid" to recipientUid,
                    "title" to title.trim().take(120),
                    "body" to body.trim().take(400),
                    "category" to safeCategory,
                    "readStatus" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> {
        var path = "notifications/$notificationId"
        return try {
            requireUserId()
            db.collection("notifications").document(notificationId)
                .update(mapOf("readStatus" to true))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
