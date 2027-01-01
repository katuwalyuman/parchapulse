package com.example.viewmodel

import java.io.Serializable

// The limits below match ParchaPulseRepository, which checks them again before writing.

internal fun String.isFilled() = trim().length >= 2
internal fun String.isPhone() = count(Char::isDigit) >= 3

data class UserForm(val name: String = "", val phone: String = "", val city: String = "") : Serializable {
    val isComplete get() = name.isFilled() && phone.isPhone() && city.isFilled()
}

/** One driver with one ambulance. */
data class DriverForm(
    val name: String = "",
    val phone: String = "",
    val licence: String = "",
    val plate: String = "",
    val area: String = "",
    val type: String = "BASIC",
) : Serializable {
    val isComplete get() = name.isFilled() && phone.isPhone() && licence.isFilled() && plate.isFilled() && area.isFilled()
}

data class HospitalForm(
    val name: String = "",
    val licence: String = "",
    val city: String = "",
    val address: String = "",
    val phone: String = "",
    val emergencyPhone: String = "",
    val departments: String = "",
    val hours: String = "",
    val about: String = "",
    val document: String = "",
) : Serializable {
    val isComplete get() = name.isFilled() && licence.isFilled() && city.isFilled() && address.isFilled() && phone.isPhone()
}

data class AmbulanceForm(
    val name: String = "",
    val licence: String = "",
    val phone: String = "",
    val area: String = "",
    val vehicles: String = "1",
    val document: String = "",
) : Serializable {
    val isComplete get() = name.isFilled() && licence.isFilled() && area.isFilled() && phone.isPhone()
}
