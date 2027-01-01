package com.example.data

import android.location.Location

enum class HospitalKind { GENERAL, EYE, CHILDREN, KIDNEY, TUBERCULOSIS, BRAIN }

/** One card on the hospital page. [joined] is false for the hospitals that come with the app. */
data class HospitalListing(
    val hospital: Hospital,
    val kind: HospitalKind = HospitalKind.GENERAL,
    val emergency24h: Boolean = false,
    val joined: Boolean = true,
)

/** A hospital and its distance in a straight line, or null when either position is not known. */
data class NearbyHospital(val listing: HospitalListing, val meters: Float?)

/** Nearest first. Hospitals without a distance keep their order and come last. */
fun List<HospitalListing>.nearestFirst(latitude: Double?, longitude: Double?): List<NearbyHospital> =
    map { NearbyHospital(it, it.hospital.metersFrom(latitude, longitude)) }.sortedBy { it.meters ?: Float.MAX_VALUE }

/** The one to suggest. An eye or children's hospital cannot help with every emergency, so only general ones count. */
fun List<NearbyHospital>.toSuggest(): NearbyHospital? =
    firstOrNull { it.meters != null && it.listing.kind == HospitalKind.GENERAL }

private fun Hospital.metersFrom(fromLatitude: Double?, fromLongitude: Double?): Float? {
    val toLatitude = latitude ?: return null
    val toLongitude = longitude ?: return null
    if (fromLatitude == null || fromLongitude == null) return null
    return FloatArray(1).also { Location.distanceBetween(fromLatitude, fromLongitude, toLatitude, toLongitude, it) }[0]
}

/**
 * The hospitals of Biratnagar, kept in the app so that names, numbers and distances work without internet.
 *
 * Collected on 2 January 2027. Positions: OpenStreetMap contributors, Open Database License. Phone numbers: the
 * hospitals' own sites, the private hospitals association (APHIN) and, for landlines only, OpenStreetMap.
 * A number or position that could not be found is left out, never guessed. Mobile numbers that only OpenStreetMap
 * had are left out too, because they may belong to a person. 24-hour emergency is set only where the hospital's
 * own site says so.
 */
object BiratnagarHospitals {
    val all: List<HospitalListing> = listOf(
        place("koshi", "Koshi Hospital", "Rangeli Road, Biratnagar", "021-570103", 26.4595842, 87.2851487, emergency24h = true),
        place("nobel", "Nobel Medical College Teaching Hospital", "Kanchanbari, Biratnagar-4", "021-460736", 26.4900007, 87.2703514, emergency24h = true),
        place("birat-medical", "Birat Medical College Teaching Hospital", "Tankisinuwari, Budhiganga-2", "021-422601", 26.5233782, 87.2789202, emergency24h = true),
        place("neuro", "Neuro Cardio & Multispeciality Hospital", "Jahada Road, Biratnagar-10", "021-417484", 26.4532278, 87.2843963, emergency24h = true),
        place("golden", "Golden Hospital", "Janpath Tole, Biratnagar-11", "021-511809"),
        place("birat-nursing", "Birat Nursing Home", "Kamal Pokhari Marg, Biratnagar-2", "021-571042", 26.4666099, 87.2782934, emergency24h = true),
        place("prime", "Prime Hospital", "Hospital Chowk, Rangeli Road, Biratnagar-7", "021-517777", 26.4582486, 87.2843481, emergency24h = true),
        place("lifeguard", "Lifeguard Hospital", "Bargachhi, Biratnagar-5", "021-464177", 26.4728365, 87.2755094),
        place("hamro", "Hamro Hospital", "Airport Mod, Biratnagar-5", "021-463668", 26.4842437, 87.2769783),
        place("green-cross", "Green Cross Hospital", "Rangeli Road, Biratnagar-9", "021-527106", 26.4580277, 87.2827448),
        place("saptakoshi", "Saptakoshi Hospital", "Binayak Marg, Biratnagar-9", "021-475292", 26.4474466, 87.2774670),
        place("sahakari", "Morang Sahakari (Co-operative) Hospital", "Sombare Hatiya Marg, Biratnagar-2", "021-513230", 26.4706422, 87.2806956),
        place("city", "Biratnagar City Hospital", "Rangeli Road, Biratnagar-7", "021-573369", 26.4593237, 87.2827613),
        place("max", "Max International Hospital & Trauma Center", "Mahendra Chowk, Biratnagar-11", "021-521155", 26.4540202, 87.2770255),
        place("suraksha", "Suraksha Hospital", "Bank Road, Biratnagar-7", "9802782609", 26.4613882, 87.2845785),
        place("sanjeevani", "Sanjeevani Hospital & IVF Center", "Rangeli Road, Biratnagar-7", "021-570110", 26.4582881, 87.2847376),
        place("koshi-nursing", "Koshi Nursing Home", "Gyanodaya Marg, Biratnagar-10", "021-416188", 26.4532350, 87.2848794),
        place("abadh", "Abadh Narayan Nursing Home", "Bank Road, Biratnagar-7", "021-522811", 26.4609734, 87.2835040),
        place("trauma-care", "General Hospital and Trauma Care Center", "Jahada Marg, Biratnagar-9", "", 26.4537187, 87.2844097),
        place("get-well", "Get Well Hospital", "Rangeli Road, Biratnagar-7", "", 26.4582971, 87.2835727),
        place("aims", "AIMS Hospital and Cancer Center", "Rangeli Road, Biratnagar-7", "", 26.4584028, 87.2838734),
        place("shree", "Shree Hospital", "Hospital Chowk, Biratnagar-9", "021-590055"),
        place("divya-jyoti", "Divya Jyoti Aspatal", "Malaya Road, Biratnagar-14", "021-474050"),
        place("biratnagar-eye", "Biratnagar Eye Hospital", "Rani Mills area, Biratnagar", "021-436360", 26.4224836, 87.2712073, HospitalKind.EYE, true),
        place("birat-eye", "Birat Eye Hospital", "Dharan Marg, Biratnagar-14", "021-474102", 26.4376468, 87.2796634, HospitalKind.EYE),
        place("golchha-eye", "Ramlal Golchha Eye Hospital", "Goswara Road, Biratnagar-7", "", 26.4637236, 87.2845735, HospitalKind.EYE),
        place("taparia-eye", "Taparia Eye Care", "Banjara Chowk, Biratnagar-2", "021-514489", kind = HospitalKind.EYE),
        place("rk-children", "R.K. Children's Hospital", "Madhumara, Rangeli Road, Biratnagar-7", "021-442177", 26.4590078, 87.2908758, HospitalKind.CHILDREN),
        place("green-cross-children", "New Green Cross Children Hospital", "Rangeli Road, Biratnagar", "021-527106", kind = HospitalKind.CHILDREN),
        place("kidney", "National Kidney Hospital", "Bhrikuti Chowk, Biratnagar", "9803455823", kind = HospitalKind.KIDNEY),
        place("aarya", "Aarya Hospital of Neurosurgical & Allied Science", "Kanchanbari, Biratnagar", "", kind = HospitalKind.BRAIN),
        place("nata", "NATA Morang (Nepal Anti Tuberculosis Association)", "Bank Road, Biratnagar-7", "", 26.4589524, 87.2845691, HospitalKind.TUBERCULOSIS),
    )

    /**
     * The list with the hospitals that joined through the app. One that is already in the list is shown once,
     * with its own newer details, and keeps the known position if it gave none.
     */
    fun withJoined(joined: List<Hospital>): List<HospitalListing> {
        val own = joined.associateBy { it.name.plain() }
        val known = all.map { listing ->
            val same = own[listing.hospital.name.plain()] ?: return@map listing
            val placed = same.latitude != null && same.longitude != null
            listing.copy(
                hospital = if (placed) same else same.copy(latitude = listing.hospital.latitude, longitude = listing.hospital.longitude),
                joined = true,
            )
        }
        val names = all.mapTo(HashSet()) { it.hospital.name.plain() }
        return known + joined.filter { it.name.plain() !in names }.map { HospitalListing(it) }
    }

    private fun String.plain() = lowercase().filter(Char::isLetterOrDigit)

    private fun place(
        id: String,
        name: String,
        address: String,
        phone: String,
        latitude: Double? = null,
        longitude: Double? = null,
        kind: HospitalKind = HospitalKind.GENERAL,
        emergency24h: Boolean = false,
    ) = HospitalListing(
        Hospital(id = "biratnagar-$id", name = name, address = address, phone = phone, latitude = latitude, longitude = longitude),
        kind,
        emergency24h,
        joined = false,
    )
}
