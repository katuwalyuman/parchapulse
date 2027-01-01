package com.example

import com.example.data.DuplicateIngredientChecker
import com.example.data.Prescription
import com.example.data.PrescriptionMedicine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateIngredientCheckerTest {

    @Test
    fun emptyInputsReturnNoWarnings() {
        assertTrue(DuplicateIngredientChecker.findDuplicates(emptyList(), emptyList()).isEmpty())
        assertTrue(DuplicateIngredientChecker.findDuplicatesAcrossSaved(emptyList()).isEmpty())
    }

    @Test
    fun singleMedicineReturnsNoWarnings() {
        val candidate = listOf(
            PrescriptionMedicine(name = "Cetamol", activeIngredient = "Paracetamol 500mg"),
        )
        assertTrue(DuplicateIngredientChecker.findDuplicates(candidate, emptyList()).isEmpty())
    }

    @Test
    fun comboDrugAndDosageSuffixesDetectDuplicate() {
        val saved = listOf(
            Prescription(
                id = "rx_1",
                confirmedByUser = true,
                medicines = listOf(
                    PrescriptionMedicine(name = "Flexon", activeIngredient = "Ibuprofen 400mg + Paracetamol 325 mg"),
                ),
            ),
        )
        val candidate = listOf(
            PrescriptionMedicine(name = "Niko", activeIngredient = "paracetamol 500mg"),
        )
        val warnings = DuplicateIngredientChecker.findDuplicates(candidate, saved)
        assertEquals(1, warnings.size)
        assertEquals("Paracetamol", warnings[0].normalizedIngredient)
        assertEquals(listOf("Flexon", "Niko"), warnings[0].medicineNames)
    }

    @Test
    fun unconfirmedPrescriptionsAreIgnored() {
        val saved = listOf(
            Prescription(
                id = "rx_draft",
                confirmedByUser = false,
                medicines = listOf(
                    PrescriptionMedicine(name = "DraftMed", activeIngredient = "Amoxicillin 500mg"),
                ),
            ),
        )
        val candidate = listOf(
            PrescriptionMedicine(name = "Amox", activeIngredient = "Amoxicillin 250mg"),
        )
        assertTrue(DuplicateIngredientChecker.findDuplicates(candidate, saved).isEmpty())
    }

    @Test
    fun duplicateWithinSameBrandOrCandidateListIsFlagged() {
        val candidate = listOf(
            PrescriptionMedicine(name = "Cetamol", activeIngredient = "Paracetamol 500mg"),
            PrescriptionMedicine(name = "Cetamol", activeIngredient = "Paracetamol 650mg"),
        )
        val warnings = DuplicateIngredientChecker.findDuplicates(candidate, emptyList())
        assertEquals(1, warnings.size)
        assertEquals("Paracetamol", warnings[0].normalizedIngredient)
    }

    @Test
    fun specialCharactersAndDelimitersAreNormalizedSafely() {
        val tokens = DuplicateIngredientChecker.normalizeTokens("  Paracetamol (500mg) / Caffeine, 65mg & Vitamin-C 100mg and Zinc 10mg ")
        assertEquals(listOf("paracetamol", "caffeine", "vitamin c", "zinc"), tokens)
    }

    @Test
    fun veryLongStringsDoNotCrashOrDropTokens() {
        val longIngredient = ("acetaminophen " + "x".repeat(500))
        val tokens = DuplicateIngredientChecker.normalizeTokens(longIngredient)
        assertEquals(1, tokens.size)
        assertTrue(tokens[0].startsWith("acetaminophen"))
    }

    @Test
    fun handlesOneThousandMedicinesQuickly() {
        val meds = (1..1000).map { i ->
            PrescriptionMedicine(
                name = "Med$i",
                activeIngredient = if (i % 500 == 0) "Paracetamol 500mg" else "Compound${i} 10mg",
            )
        }
        val warnings = DuplicateIngredientChecker.findDuplicates(meds, emptyList())
        assertEquals(1, warnings.size)
        assertEquals("Paracetamol", warnings[0].normalizedIngredient)
        assertEquals(listOf("Med500", "Med1000"), warnings[0].medicineNames)
    }
}
