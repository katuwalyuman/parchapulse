package com.example

import com.example.core.EnglishStrings
import com.example.core.NepaliStrings
import com.example.data.BiratnagarHospitals
import com.example.data.Hospital
import com.example.data.HospitalKind
import com.example.data.nearestFirst
import com.example.data.toSuggest
import com.example.ui.screens.distanceText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BiratnagarHospitalsTest {
    private val all = BiratnagarHospitals.all
    private fun named(name: String) = all.single { it.hospital.name == name }.hospital

    @Test
    fun everyEntryIsPlausible() {
        assertEquals(32, all.size)
        assertEquals(all.size, all.distinctBy { it.hospital.id }.size)
        assertEquals(all.size, all.distinctBy { it.hospital.name.lowercase() }.size)
        all.forEach { (hospital, _, emergency24h, joined) ->
            assertTrue(hospital.name, hospital.address.isNotBlank())
            assertTrue("${hospital.name} ${hospital.phone}", hospital.phone.isEmpty() || hospital.phone.matches(Regex("021-\\d{6}|9[78]\\d{8}")))
            assertEquals(hospital.name, hospital.latitude == null, hospital.longitude == null)
            hospital.latitude?.let { assertTrue(hospital.name, it in 26.40..26.53) }
            hospital.longitude?.let { assertTrue(hospital.name, it in 87.25..87.31) }
            assertFalse(hospital.name, hospital.demoData || joined)
            if (emergency24h) assertTrue(hospital.name, hospital.phone.isNotEmpty())
        }
        val placed = all.mapNotNull { it.hospital.latitude }
        assertEquals("two hospitals at one position", placed.size, placed.distinct().size)
    }

    @Test
    fun nearestComesFirstAndUnknownPositionsLast() {
        val koshi = named("Koshi Hospital")
        val list = all.nearestFirst(koshi.latitude, koshi.longitude)
        assertEquals(koshi, list.first().listing.hospital)
        assertEquals(0f, list.first().meters!!, 1f)
        val known = list.mapNotNull { it.meters }
        assertEquals(known.sorted(), known)
        assertEquals(all.count { it.hospital.latitude == null }, list.takeLastWhile { it.meters == null }.size)
        // Worked out by hand: 3.37 km north and 1.48 km west make 3.68 km.
        val nobel = list.single { it.listing.hospital.name.startsWith("Nobel") }
        assertEquals(3_680f, nobel.meters!!, 30f)
    }

    @Test
    fun withoutGpsTheListKeepsItsOrder() {
        val list = all.nearestFirst(null, null)
        assertEquals(all, list.map { it.listing })
        assertTrue(list.all { it.meters == null })
        assertNull(list.toSuggest())
    }

    @Test
    fun onlyAGeneralHospitalIsSuggested() {
        all.filter { it.kind != HospitalKind.GENERAL && it.hospital.latitude != null }.forEach { special ->
            val list = all.nearestFirst(special.hospital.latitude, special.hospital.longitude)
            assertEquals(special, list.first().listing)
            val suggested = list.toSuggest()!!
            assertEquals(HospitalKind.GENERAL, suggested.listing.kind)
            assertEquals(list.first { it.listing.kind == HospitalKind.GENERAL }, suggested)
        }
    }

    @Test
    fun aHospitalThatJoinsIsShownOnce() {
        val golden = Hospital(id = "x", name = "GOLDEN  Hospital", phone = "021-000000", status = "VERIFIED", latitude = 26.45, longitude = 87.27)
        val koshi = Hospital(id = "y", name = "Koshi Hospital", phone = "021-111111", status = "VERIFIED")
        val other = Hospital(id = "z", name = "Dharan Test Hospital", status = "VERIFIED")
        val list = BiratnagarHospitals.withJoined(listOf(golden, koshi, other))
        assertEquals(all.size + 1, list.size)
        assertEquals(golden, list.single { it.hospital.name.contains("golden", ignoreCase = true) }.hospital)
        val joined = list.single { it.hospital.id == "y" }
        assertTrue(joined.joined)
        assertEquals("021-111111", joined.hospital.phone)
        assertEquals(named("Koshi Hospital").latitude, joined.hospital.latitude)
        assertEquals("z", list.last().hospital.id)
        assertEquals(all, BiratnagarHospitals.withJoined(emptyList()))
    }

    @Test
    fun distancesAreRounded() {
        val pack = EnglishStrings.pack
        assertEquals("about 50 metres", distanceText(3f, pack))
        assertEquals("about 350 metres", distanceText(340f, pack))
        assertEquals("about 950 metres", distanceText(974f, pack))
        assertEquals("about 1.0 km", distanceText(980f, pack))
        assertEquals("about 1.3 km", distanceText(1_340f, pack))
        assertEquals("about 10 km", distanceText(9_960f, pack))
        assertEquals("करिब 1.3 किलोमिटर", distanceText(1_340f, NepaliStrings.pack))
    }
}
