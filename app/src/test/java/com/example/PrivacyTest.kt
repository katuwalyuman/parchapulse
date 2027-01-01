package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParser

/** What may leave the app's private storage. */
@RunWith(RobolectricTestRunner::class)
class PrivacyTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `a phone backup holds the language choice and nothing else`() {
        val language = "include file:datastore/parchapulse_settings.preferences_pb"
        assertEquals(mapOf("full-backup-content" to listOf(language)), rules(R.xml.backup_rules))
        assertEquals(
            mapOf("cloud-backup" to listOf(language), "device-transfer" to listOf(language)),
            rules(R.xml.data_extraction_rules),
        )
    }

    /** FileProvider itself cannot be asked here: it does not understand Windows paths. */
    @Test
    fun `only the photo being taken can be shared with the camera`() {
        assertEquals(mapOf("paths" to listOf("cache-path camera_captures:camera_captures/")), rules(R.xml.file_paths))
    }

    /** Each section with its lines. Android copies everything when a backup section has no include line. */
    private fun rules(file: Int): Map<String, List<String>> {
        val sections = linkedMapOf<String, MutableList<String>>()
        context.resources.getXml(file).use { xml ->
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType != XmlPullParser.START_TAG) continue
                val path = xml.getAttributeValue(null, "path")
                if (path == null) {
                    if (xml.name != "data-extraction-rules") sections[xml.name] = mutableListOf()
                } else {
                    val place = xml.getAttributeValue(null, "domain") ?: xml.getAttributeValue(null, "name")
                    sections.values.last() += "${xml.name} $place:$path"
                }
            }
        }
        return sections
    }
}
