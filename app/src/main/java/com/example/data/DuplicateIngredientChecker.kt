package com.example.data

/**
 * Pure Kotlin active-ingredient duplicate detector.
 * Runs ONLY on user-confirmed active ingredients and returns informational warnings only.
 */
object DuplicateIngredientChecker {
    private val splitRegex = Regex("[+,/&]|\\band\\b", RegexOption.IGNORE_CASE)
    private val whitespaceRegex = Regex("\\s+")
    private val dosageSuffixRegex = Regex("\\b\\d+(\\.\\d+)?\\s*(mg|mcg|g|ml|iu|%)\\b", RegexOption.IGNORE_CASE)

    fun normalizeTokens(activeIngredient: String): List<String> {
        if (activeIngredient.isBlank()) return emptyList()
        return activeIngredient
            .lowercase()
            .replace(dosageSuffixRegex, " ")
            .split(splitRegex)
            .map { token ->
                token.replace(Regex("[^a-z0-9 ]"), " ")
                    .replace(whitespaceRegex, " ")
                    .trim()
            }
            .filter { it.length >= 3 }
            .distinct()
    }

    /**
     * Checks a list of candidate/confirmed medicines against already-saved confirmed prescriptions
     * (and within the candidate list itself).
     */
    fun findDuplicates(
        candidateMedicines: List<PrescriptionMedicine>,
        existingPrescriptions: List<Prescription>,
    ): List<DuplicateIngredientWarning> {
        val ingredientToMeds = linkedMapOf<String, LinkedHashSet<String>>()

        val countByIngredient = mutableMapOf<String, Int>()
        fun recordWithCount(med: PrescriptionMedicine) {
            val label = med.name.trim().ifBlank { med.activeIngredient.trim() }
            if (label.isBlank()) return
            for (token in normalizeTokens(med.activeIngredient)) {
                val bucket = ingredientToMeds.getOrPut(token) { linkedSetOf() }
                bucket.add(label)
                countByIngredient[token] = (countByIngredient[token] ?: 0) + 1
            }
        }

        existingPrescriptions
            .filter { it.confirmedByUser }
            .flatMap { it.medicines }
            .forEach(::recordWithCount)

        candidateMedicines.forEach(::recordWithCount)

        return ingredientToMeds.entries
            .filter { (token, _) -> (countByIngredient[token] ?: 0) >= 2 }
            .map { (token, meds) ->
                DuplicateIngredientWarning(
                    normalizedIngredient = token.replaceFirstChar { it.titlecase() },
                    medicineNames = meds.toList(),
                )
            }
    }

    fun findDuplicatesAcrossSaved(prescriptions: List<Prescription>): List<DuplicateIngredientWarning> =
        findDuplicates(candidateMedicines = emptyList(), existingPrescriptions = prescriptions)
}
