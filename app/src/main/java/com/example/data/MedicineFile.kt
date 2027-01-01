package com.example.data

/** A pack saved by itself, without a doctor's slip. */
val Prescription.isPackOnly: Boolean
    get() = doctorName.isBlank() && localImageName.isBlank() && medicines.singleOrNull()?.pack != null

/** The medicine on a saved slip that a pack belongs to. */
data class PackLink(
    val prescriptionId: String,
    val index: Int,
    val medicine: PrescriptionMedicine,
    val doctorName: String,
    val date: String,
    /** False when the pack names something else, for example another brand or a wrong box. */
    val isSameMedicine: Boolean,
)

/** Finds which saved slip a medicine pack belongs to. Packs and slips both live in the user's own list. */
object MedicineFile {

    fun isSameMedicine(a: PrescriptionMedicine, b: PrescriptionMedicine): Boolean {
        val ingredients = ingredientsOf(a)
        if (ingredients.isNotEmpty() && ingredients == ingredientsOf(b)) return true
        val name = medicineWords(a.name)
        return name.isNotEmpty() && name == medicineWords(b.name)
    }

    /** The newest slip medicine that matches [pack] and has no pack of its own yet. */
    fun findSlipFor(pack: PrescriptionMedicine, saved: List<Prescription>): PackLink? =
        saved.filterNot { it.isPackOnly }.firstNotNullOfOrNull { slip ->
            val index = slip.medicines.indexOfFirst { it.pack == null && isSameMedicine(it, pack) }
            if (index >= 0) linkTo(slip, index, pack) else null
        }

    fun linkTo(slip: Prescription, index: Int, pack: PrescriptionMedicine?): PackLink? {
        val medicine = slip.medicines.getOrNull(index) ?: return null
        return PackLink(
            prescriptionId = slip.id,
            index = index,
            medicine = medicine,
            doctorName = slip.doctorName,
            date = slip.prescriptionDate,
            isSameMedicine = pack == null || isSameMedicine(medicine, pack),
        )
    }

    /** The slip's medicines with [packMedicine]'s pack added. What the doctor wrote is never changed. */
    fun withPack(slip: Prescription, link: PackLink, packMedicine: PrescriptionMedicine): List<PrescriptionMedicine> =
        slip.medicines.mapIndexed { index, medicine ->
            if (index != link.index) return@mapIndexed medicine
            val ingredient = medicine.activeIngredient.ifBlank { if (link.isSameMedicine) packMedicine.activeIngredient else "" }
            medicine.copy(activeIngredient = ingredient, pack = packMedicine.pack?.copy(brand = packMedicine.name))
        }

    /** True when every word of [query] is in the entry, including what its medicines are used for. */
    fun matches(entry: Prescription, query: String): Boolean {
        val text = buildString {
            append(entry.doctorName).append(' ').append(entry.prescriptionDate)
            entry.medicines.forEach { medicine ->
                append(' ').append(medicine.name).append(' ').append(medicine.activeIngredient)
                append(' ').append(medicine.pack?.brand.orEmpty())
                MedicineGuide.usesOf(medicine).forEach { use ->
                    append(' ').append(use.ingredient).append(' ').append(use.english).append(' ').append(use.nepali)
                }
            }
        }
        return query.trim().split(Regex("\\s+")).all { text.contains(it, ignoreCase = true) }
    }

    private fun ingredientsOf(medicine: PrescriptionMedicine): Set<String> {
        val written = medicine.activeIngredient.ifBlank { MedicineGuide.ingredientsOfBrand(medicine.name) }
        val named = DuplicateIngredientChecker.normalizeTokens(written).map { token ->
            // One name for both spellings of the same ingredient, such as amoxycillin and amoxicillin.
            MedicineGuide.usesIn(token).singleOrNull()?.ingredient?.lowercase() ?: token
        }
        return named.ifEmpty { MedicineGuide.usesIn(medicine.name).map { it.ingredient.lowercase() } }.toSet()
    }
}
