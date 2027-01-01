package com.example

import android.os.Looper
import android.speech.tts.TextToSpeech
import com.example.core.AppLanguage
import com.example.core.EnglishStrings
import com.example.core.TtsHelper
import com.example.core.cutForVoice
import com.example.core.spoken
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowTextToSpeech

@RunWith(RobolectricTestRunner::class)
class VoiceTest {
    private val problems = mutableListOf<String>()
    private val voice = TtsHelper(RuntimeEnvironment.getApplication()) { problems += it(EnglishStrings) }
    private val engine: TextToSpeech = ShadowTextToSpeech.getLastTextToSpeechInstance()

    private fun settle() = shadowOf(Looper.getMainLooper()).idle()

    private fun start(status: Int = TextToSpeech.SUCCESS) {
        shadowOf(engine).onInitListener.onInit(status)
        settle()
    }

    @Test
    fun partsAreJoinedAsSentences() {
        assertEquals("Flexon. 1 tablet", spoken("Flexon", null, " ", "1 tablet"))
        assertEquals("दिनको दुई पटक। खाना पछि", spoken("दिनको दुई पटक।", "खाना पछि"))
        assertEquals("", spoken(null, ""))
    }

    @Test
    fun longTextIsCutWithoutLosingWords() {
        val text = "Take one tablet after food. ".repeat(40).trim()
        val pieces = cutForVoice(text, 100)
        assertTrue(pieces.all { it.length <= 100 })
        assertEquals(text, pieces.joinToString(" "))
        assertEquals("x".repeat(250), cutForVoice("x".repeat(250), 100).joinToString(""))
        assertEquals(emptyList<String>(), cutForVoice("  ", 100))
    }

    @Test
    fun eachLanguageIsReadInItsOwnVoice() {
        ShadowTextToSpeech.addLanguageAvailability(Locale.US)
        ShadowTextToSpeech.addLanguageAvailability(Locale.forLanguageTag("ne-NP"))
        // Tapped before the voice is ready, so it waits.
        voice.toggle("Expiry date. 08/2027")
        assertEquals("Expiry date. 08/2027", voice.reading)
        start()
        assertEquals("Expiry date. 08/2027", shadowOf(engine).lastSpokenText)
        assertEquals(Locale.US, shadowOf(engine).currentLanguage)

        voice.stop()
        voice.language = AppLanguage.NEPALI
        voice.toggle("म्याद सकिने मिति")
        assertEquals("म्याद सकिने मिति", shadowOf(engine).lastSpokenText)
        assertEquals(Locale.forLanguageTag("ne-NP"), shadowOf(engine).currentLanguage)
        voice.toggle("अर्को")
        voice.toggle("अर्को")
        assertEquals(null, voice.reading)
        assertEquals(emptyList<String>(), problems)
    }

    @Test
    fun aVoiceThatDoesNotStartIsReported() {
        voice.toggle("Flexon")
        start(TextToSpeech.ERROR)
        assertEquals(listOf(EnglishStrings.voiceNotReady), problems)
        assertEquals(null, voice.reading)
        // The next tap starts a new one.
        voice.toggle("Flexon")
        assertTrue(ShadowTextToSpeech.getLastTextToSpeechInstance() !== engine)
    }
}
