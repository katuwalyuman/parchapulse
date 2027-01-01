package com.example.data

/**
 * Strictly synthetic, unmistakably labeled DEMO records.
 * Never invent real hospitals, doctors, or real available ambulances.
 */
object DemoFixtures {
    val demoHospitals: List<Hospital> = listOf(
        Hospital(
            id = "demo_hosp_1",
            ownerUid = "demo_sandbox",
            name = "DEMO Valley Care Hospital",
            licenseNumber = "DEMO-LIC-001",
            city = "Kathmandu (Sample)",
            address = "Sample Ring Road, Ward 10 (Synthetic Address)",
            phone = "102",
            emergencyPhone = "102",
            departments = listOf("General Medicine", "Emergency (Sample)", "Pediatrics"),
            hours = "24/7 (Sample)",
            description = "Synthetic demo listing used to test search, details, call, and map navigation intents. Not a real partner hospital.",
            latitude = 27.7000,
            longitude = 85.3300,
            status = VerificationStatus.VERIFIED.name,
            demoData = true,
        ),
        Hospital(
            id = "demo_hosp_2",
            ownerUid = "demo_sandbox",
            name = "DEMO Himalayan Health Clinic",
            licenseNumber = "DEMO-LIC-002",
            city = "Lalitpur (Sample)",
            address = "Sample Pulchowk Lane (Synthetic Address)",
            phone = "102",
            emergencyPhone = "102",
            departments = listOf("Cardiology", "Pharmacy", "Diagnostics"),
            hours = "07:00 - 21:00 (Sample)",
            description = "Synthetic demo clinic record illustrating multi-department filtering and card layout. Not a real medical facility.",
            latitude = 27.6766,
            longitude = 85.3142,
            status = VerificationStatus.VERIFIED.name,
            demoData = true,
        ),
    )

    val demoPendingHospitals: List<Hospital> = listOf(
        Hospital(
            id = "demo_pending_hosp_1",
            ownerUid = "demo_sandbox",
            name = "DEMO Pokhara Community Hospital",
            licenseNumber = "DEMO-LIC-PENDING-09",
            city = "Pokhara (Sample)",
            address = "Sample Lakeside Road (Synthetic)",
            phone = "102",
            emergencyPhone = "102",
            departments = listOf("General Medicine", "Maternity"),
            hours = "24/7 (Sample)",
            description = "Synthetic pending registration to preview admin review controls inside the isolated demo sandbox.",
            status = VerificationStatus.PENDING.name,
            demoData = true,
        )
    )

    val demoPendingProviders: List<AmbulanceProvider> = listOf(
        AmbulanceProvider(
            id = "demo_pending_amb_1",
            ownerUid = "demo_sandbox",
            serviceName = "DEMO Lifeline Rescue Service",
            licenseNumber = "DEMO-AMB-PENDING-04",
            contactPhone = "102",
            serviceArea = "Kathmandu Valley (Sample)",
            vehicleCount = 2,
            status = VerificationStatus.PENDING.name,
            demoData = true,
        )
    )

    fun demoAmbulances(nowMs: Long = System.currentTimeMillis()): List<DemoAmbulanceItem> = listOf(
        DemoAmbulanceItem(
            id = "demo_amb_1",
            serviceName = "DEMO Rapid Care Unit",
            vehicleReg = "DEMO-BA-01-A",
            ambulanceType = "ADVANCED",
            driverName = "Demo Operator A (Synthetic)",
            demoPhone = "102",
            serviceArea = "Kathmandu Demo Zone",
            lastUpdatedMillis = nowMs - 90_000L,
        ),
        DemoAmbulanceItem(
            id = "demo_amb_2",
            serviceName = "DEMO Community Transport",
            vehicleReg = "DEMO-BA-02-B",
            ambulanceType = "BASIC",
            driverName = "Demo Operator B (Synthetic)",
            demoPhone = "102",
            serviceArea = "Lalitpur Demo Zone",
            lastUpdatedMillis = nowMs - 8 * 60_000L, // Intentionally stale to illustrate freshness warning
        ),
    )
}
