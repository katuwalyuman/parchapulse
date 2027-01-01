package com.example.viewmodel

import androidx.lifecycle.ViewModel
import com.example.data.DemoAmbulanceItem
import com.example.data.DemoFixtures
import com.example.data.DemoSimulatedDispatch
import com.example.data.VerificationStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** All made-up data lives here, in memory. It works without an account and never reaches Firestore. */
class PracticeViewModel : ViewModel() {
    val hospitals = DemoFixtures.demoHospitals
    val ambulances = DemoFixtures.demoAmbulances()

    private val _dispatch = MutableStateFlow<DemoSimulatedDispatch?>(null)
    val dispatch = _dispatch.asStateFlow()

    private val _pendingHospitals = MutableStateFlow(DemoFixtures.demoPendingHospitals)
    val pendingHospitals = _pendingHospitals.asStateFlow()

    private val _pendingProviders = MutableStateFlow(DemoFixtures.demoPendingProviders)
    val pendingProviders = _pendingProviders.asStateFlow()

    fun request(ambulance: DemoAmbulanceItem, note: String) {
        val now = System.currentTimeMillis()
        _dispatch.value = DemoSimulatedDispatch(
            requestId = "sim_$now",
            ambulance = ambulance,
            note = note.trim(),
            status = "REQUESTED",
            updatedMillis = now,
        )
    }

    fun setDispatchStatus(status: String) {
        _dispatch.update { it?.copy(status = status, updatedMillis = System.currentTimeMillis()) }
    }

    fun clearDispatch() {
        _dispatch.value = null
    }

    fun reviewHospital(id: String, status: VerificationStatus) {
        _pendingHospitals.update { list -> list.map { if (it.id == id) it.copy(status = status.name) else it } }
    }

    fun reviewProvider(id: String, status: VerificationStatus) {
        _pendingProviders.update { list -> list.map { if (it.id == id) it.copy(status = status.name) else it } }
    }
}
