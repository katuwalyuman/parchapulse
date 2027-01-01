package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val preferredLanguage: String = "en",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PrescriptionMedicine(
    val name: String = "",
    val activeIngredient: String = "",
    val dosage: String = "",
    val frequency: String = "",
    val duration: String = "",
    val instructions: String = "",
    val uncertainty: String = "MEDIUM",
    val pack: MedicinePack? = null,
) {
    fun toMap(): Map<String, Any> = listOfNotNull(
        "name" to name.trim().take(160),
        "activeIngredient" to activeIngredient.trim().take(200),
        "dosage" to dosage.trim().take(100),
        "frequency" to frequency.trim().take(120),
        "duration" to duration.trim().take(100),
        "instructions" to instructions.trim().take(400),
        "uncertainty" to uncertainty.uppercase().takeIf { it in listOf("LOW", "MEDIUM", "HIGH") }.orEmpty().ifEmpty { "MEDIUM" },
        pack?.let { "pack" to it.toMap() },
    ).toMap()
}

/** What is printed on a medicine's own strip, box or bottle. Its photo stays on the phone. */
@Keep
@IgnoreExtraProperties
data class MedicinePack(
    val imageName: String = "",
    val brand: String = "",
    val strength: String = "",
    val form: String = "",
    val maker: String = "",
    val batch: String = "",
    val expiry: String = "",
) {
    fun toMap(): Map<String, Any> = mapOf(
        "imageName" to imageName.take(160),
        "brand" to brand.trim().take(80),
        "strength" to strength.trim().take(100),
        "form" to form.trim().take(60),
        "maker" to maker.trim().take(100),
        "batch" to batch.trim().take(40),
        "expiry" to expiry.trim().take(30),
    )
}

@Keep
@IgnoreExtraProperties
data class Prescription(
    @DocumentId val id: String = "",
    val patientUid: String = "",
    val doctorName: String = "",
    val prescriptionDate: String = "",
    val localImageName: String = "",
    val rawNotes: String = "",
    val medicines: List<PrescriptionMedicine> = emptyList(),
    val confirmedByUser: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class MedicationSchedule(
    @DocumentId val id: String = "",
    val patientUid: String = "",
    val prescriptionId: String = "",
    val medicineName: String = "",
    val activeIngredient: String = "",
    val dosage: String = "",
    val timeSlots: List<String> = emptyList(),
    val instructions: String = "",
    val activeStatus: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

enum class VerificationStatus {
    PENDING,
    VERIFIED,
    REJECTED,
    SUSPENDED,
}

@Keep
@IgnoreExtraProperties
data class Hospital(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val name: String = "",
    val licenseNumber: String = "",
    val city: String = "",
    val address: String = "",
    val phone: String = "",
    val emergencyPhone: String = "",
    val departments: List<String> = emptyList(),
    val hours: String = "",
    val description: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val docReference: String = "",
    val status: String = VerificationStatus.PENDING.name,
    val demoData: Boolean = false,
    val reviewNote: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AmbulanceProvider(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val serviceName: String = "",
    val licenseNumber: String = "",
    val contactPhone: String = "",
    val serviceArea: String = "",
    val vehicleCount: Long = 1L,
    val docReference: String = "",
    val status: String = VerificationStatus.PENDING.name,
    val demoData: Boolean = false,
    val reviewNote: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Ambulance(
    @DocumentId val id: String = "",
    val providerId: String = "",
    val ownerUid: String = "",
    val vehicleReg: String = "",
    val ambulanceType: String = "BASIC",
    val driverName: String = "",
    val driverPhone: String = "",
    val availability: String = "OFFLINE",
    val providerVerified: Boolean = false,
    val demoData: Boolean = false,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val lastLocationUpdatedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    /** When the unit last reported itself: by its position, or by the driver's phone while the app is open. */
    fun lastReport(): Timestamp? = lastLocationUpdatedAt ?: updatedAt

    fun isFreshForRealEmergency(nowMs: Long = System.currentTimeMillis()): Boolean {
        val ts = lastReport()?.toDate()?.time ?: return false
        return providerVerified && !demoData && availability == "AVAILABLE" && (nowMs - ts) <= 5 * 60_000L
    }
}

@Keep
@IgnoreExtraProperties
data class NotificationItem(
    @DocumentId val id: String = "",
    val recipientUid: String = "",
    val title: String = "",
    val body: String = "",
    val category: String = "SYSTEM",
    val readStatus: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

data class DuplicateIngredientWarning(
    val normalizedIngredient: String,
    val medicineNames: List<String>,
)

data class CandidateExtraction(
    val doctorName: String,
    val prescriptionDate: String,
    val rawNotes: String,
    val medicines: List<PrescriptionMedicine>,
    /** Medicine names that the model also wrote in its own copy of the page. */
    val confirmedNames: Int = 0,
    /** How far the photo had to be turned clockwise before it could be read. */
    val turnedDegrees: Int = 0,
) {
    val isPack: Boolean get() = medicines.singleOrNull()?.pack != null
}

data class DemoAmbulanceItem(
    val id: String,
    val serviceName: String,
    val vehicleReg: String,
    val ambulanceType: String,
    val driverName: String,
    val demoPhone: String,
    val serviceArea: String,
    val lastUpdatedMillis: Long,
)

data class DemoSimulatedDispatch(
    val requestId: String,
    val ambulance: DemoAmbulanceItem,
    val note: String,
    val status: String, // REQUESTED, ACCEPTED, REJECTED, CANCELLED
    val updatedMillis: Long,
)
