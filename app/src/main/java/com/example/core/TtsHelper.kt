package com.example.core

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale

/** What every listen button talks to. */
interface Voice {
    /** The text being read now, so that its own button can show "stop". */
    val reading: String?

    /** Reads [text] in the language chosen in the app, or stops if that text is being read already. */
    fun toggle(text: String)

    fun stop()
}

/** Silent unless a voice is provided, so a screen can be drawn on its own. */
val LocalVoice = staticCompositionLocalOf<Voice> {
    object : Voice {
        override val reading: String? = null
        override fun toggle(text: String) = Unit
        override fun stop() = Unit
    }
}

/** Joins the parts that have text into sentences, with a pause between them. */
fun spoken(vararg parts: String?): String = spoken(parts.asList())

fun spoken(parts: List<String?>): String =
    parts.mapNotNull { it?.trim()?.ifEmpty { null } }.reduceOrNull { said, next ->
        if (said.last() in ".?!:।") "$said $next" else "$said. $next"
    }.orEmpty()

/** Android refuses text over its limit, so long text is cut after a sentence or a word. */
internal fun cutForVoice(text: String, limit: Int): List<String> = buildList {
    var rest = text.trim()
    while (rest.length > limit) {
        val gap = rest.lastIndexOfAny(charArrayOf('.', '।', '\n', ' '), limit - 1)
        val end = if (gap > 0) gap + 1 else limit
        add(rest.take(end).trim())
        rest = rest.drop(end).trim()
    }
    if (rest.isNotEmpty()) add(rest)
}

/** The phone's own reading voice. Needs [shutdown] when it is no longer used. */
class TtsHelper(
    private val context: Context,
    private val onProblem: (UserMessage) -> Unit,
) : Voice {
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var ready = false
    private var turn = 0

    var language = AppLanguage.ENGLISH

    override var reading: String? by mutableStateOf(null)
        private set

    init {
        start()
    }

    override fun toggle(text: String) {
        val stopOnly = text == reading
        stop()
        if (stopOnly || text.isBlank()) return
        reading = text
        when {
            ready -> read(text)
            // Still starting: it is read as soon as the voice is ready.
            engine == null -> start()
        }
    }

    override fun stop() {
        turn++
        reading = null
        engine?.stop()
    }

    fun shutdown() {
        stop()
        engine?.shutdown()
        engine = null
        ready = false
    }

    private fun start() {
        engine = TextToSpeech(context.applicationContext) { status -> main.post { started(status) } }
    }

    private fun started(status: Int) {
        val voice = engine ?: return
        ready = status == TextToSpeech.SUCCESS
        if (ready) {
            voice.setOnUtteranceProgressListener(progress)
            reading?.let(::read)
        } else {
            // Forget the failed one, so that the next tap starts a new one.
            voice.shutdown()
            engine = null
            if (reading != null) problem { it.voiceNotReady }
        }
    }

    private fun read(text: String) {
        val voice = engine ?: return
        val locale = if (language == AppLanguage.NEPALI) Locale.forLanguageTag("ne-NP") else Locale.US
        if (voice.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) {
            problem { it.voiceMissing }
            return
        }
        val pieces = cutForVoice(text, TextToSpeech.getMaxSpeechInputLength() - 1)
        pieces.forEachIndexed { index, piece ->
            val id = if (index == pieces.lastIndex) "$turn:end" else "$turn:$index"
            val queue = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            if (voice.speak(piece, queue, null, id) != TextToSpeech.SUCCESS) {
                problem { it.pack.voiceFailed }
                return
            }
        }
    }

    private fun problem(message: UserMessage) {
        stop()
        onProblem(message)
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) {
            main.post { if (utteranceId == "$turn:end") reading = null }
        }

        @Deprecated("Android still calls this one on old phones", ReplaceWith("onError(utteranceId, errorCode)"))
        override fun onError(utteranceId: String?) {
            main.post { if (utteranceId?.startsWith("$turn:") == true) problem { it.pack.voiceFailed } }
        }

        @Suppress("DEPRECATION")
        override fun onError(utteranceId: String?, errorCode: Int) = onError(utteranceId)
    }
}
