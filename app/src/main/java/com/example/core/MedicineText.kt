package com.example.core

import com.example.data.DuplicateIngredientChecker
import com.example.data.MedicineGuide
import com.example.data.PrescriptionMedicine

/**
 * Ingredient and use, for the screens and the PDF. An ingredient missing from the guide is named as
 * missing, so that the uses shown never look complete when they are not.
 */
internal fun useLines(medicine: PrescriptionMedicine, strings: AppStrings, language: AppLanguage): List<Pair<String, String>> {
    val uses = MedicineGuide.usesOf(medicine)
    if (uses.isEmpty()) return listOf("" to strings.pack.notListed)
    val missing = DuplicateIngredientChecker.normalizeTokens(medicine.activeIngredient)
        .filter { MedicineGuide.usesIn(it).isEmpty() }
    return uses.map { it.ingredient to if (language == AppLanguage.NEPALI) it.nepali else it.english } +
        missing.map { token -> token.replaceFirstChar { it.titlecase() } to strings.pack.partNotListed }
}

/** The printed details of a medicine's pack that are known, each with its label. */
internal fun packLines(medicine: PrescriptionMedicine, strings: AppStrings): List<Pair<String, String>> {
    val pack = medicine.pack ?: return emptyList()
    return listOf(
        // The dose above it often says the same.
        strings.pack.strength to pack.strength.takeIf { it != medicine.dosage }.orEmpty(),
        strings.pack.form.substringBefore(',') to pack.form,
        strings.pack.maker to pack.maker,
        strings.pack.batch to pack.batch,
        strings.pack.expiry to pack.expiry,
    ).filter { (_, value) -> value.isNotBlank() }
}

/** Everything known about a medicine, as sentences for the reading voice. Nothing is said about what is missing. */
internal fun medicineSpeech(medicine: PrescriptionMedicine, strings: AppStrings, language: AppLanguage): String = spoken(
    listOf(
        medicine.name,
        medicine.activeIngredient.takeIf { !it.equals(medicine.name, ignoreCase = true) },
        medicine.dosage,
        medicine.frequency,
        medicine.duration,
        medicine.instructions,
        usesSpeech(medicine, strings, language),
    ) + packLines(medicine, strings).map { (label, value) -> "$label: $value" }
)

internal fun usesSpeech(medicine: PrescriptionMedicine, strings: AppStrings, language: AppLanguage): String {
    val lines = useLines(medicine, strings, language)
    // One line without an ingredient only says that the medicine is not in the list.
    lines.singleOrNull { it.first.isEmpty() }?.let { return it.second }
    return spoken(listOf(strings.pack.usedFor + ":") + lines.map { (ingredient, use) -> "$ingredient: $use" })
}
