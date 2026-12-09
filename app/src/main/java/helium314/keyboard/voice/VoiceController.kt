package helium314.keyboard.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.widget.PopupMenu
import android.widget.Toast
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.RichInputMethodManager
import java.util.concurrent.Executors

/**
 * Mic logic. Tap mic: Google speech recognition (free) listens; pause or tap again to finish.
 * The text then goes to Claude for cleanup / translation and is typed into the field.
 * Long-press mic: menu with ✨ command mode, output language and settings.
 */
object VoiceController {
    val LANGUAGES = linkedMapOf(
        "same" to "Same as spoken", "English" to "English", "Turkish" to "Türkçe",
        "Russian" to "Русский", "Ukrainian" to "Українська", "Spanish" to "Español",
    )

    var ime: LatinIME? = null
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private val parts = StringBuilder()
    private var listening = false
    private var silences = 0
    private var commandMode = false
    private var busy = false

    fun prefs(c: Context) = c.getSharedPreferences("voice_keyboard", Context.MODE_PRIVATE)

    /** Normal mic tap. */
    fun onMicTap(ime: LatinIME) {
        when {
            busy -> toast(ime, "Still working on the last message…")
            recognizer != null -> stopListening(ime)
            else -> start(ime, command = false)
        }
    }

    /** Long-press: small menu. */
    fun showMenu(ime: LatinIME, anchor: View) {
        val p = prefs(ime)
        val menu = PopupMenu(anchor.context, anchor)
        menu.menu.add(0, 1, 0, "✨ Command mode (speak an instruction)")
        val current = p.getString("target", "same")
        LANGUAGES.entries.forEachIndexed { i, (k, label) ->
            menu.menu.add(1, 100 + i, 1, (if (k == current) "● " else "○ ") + "Output: $label")
        }
        menu.menu.add(2, 2, 2, "Voice settings…")
        menu.setOnMenuItemClickListener { item ->
            when {
                item.itemId == 1 -> if (recognizer == null && !busy) start(ime, command = true)
                item.itemId == 2 -> openSettings(ime)
                item.itemId >= 100 -> {
                    val k = LANGUAGES.keys.elementAt(item.itemId - 100)
                    p.edit().putString("target", k).apply()
                    toast(ime, "Output: ${LANGUAGES[k]}")
                }
            }
            true
        }
        menu.show()
    }

    private fun start(ime: LatinIME, command: Boolean) {
        val ei = ime.currentInputEditorInfo
        if (ei != null && isPassword(ei.inputType)) return toast(ime, "Voice is off in password fields.")
        if (ime.micMissing()) {
            toast(ime, "Allow the microphone in Voice settings first.")
            return openSettings(ime)
        }
        if (!SpeechRecognizer.isRecognitionAvailable(ime)) return toast(ime, "Google speech recognition is not available. Install or update the Google app.")
        // listen in the language of the current keyboard layout (Turkish layout -> Turkish speech)
        val lang = RichInputMethodManager.getInstance().currentSubtypeLocale.toLanguageTag()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 5000L)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 5000L)
        val r = SpeechRecognizer.createSpeechRecognizer(ime)
        // Google stops after every short pause. We keep restarting it and collect the pieces
        // until the user taps the mic again (or stays silent for a long time).
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (heard.isNotBlank()) { parts.append(heard).append(' '); silences = 0 }
                if (listening) r.startListening(intent) else done(ime, r)
            }
            override fun onError(error: Int) {
                val silence = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                if (listening && silence && ++silences < 4) return r.startListening(intent)
                if (!silence && parts.isEmpty()) toast(ime, when (error) {
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "No internet for speech recognition."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Allow the microphone in Voice settings."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The microphone is busy. Close other voice apps and try again."
                    else -> "Speech recognition error $error."
                }, long = true)
                listening = false
                done(ime, r)
            }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        parts.clear(); silences = 0; listening = true
        recognizer = r; commandMode = command
        r.startListening(intent)
        toast(ime, (if (command) "✨ Say your instruction" else "🎙 Listening") + " ($lang). Tap 🎙 when you're done.", long = true)
    }

    /** Second mic tap: stop. Google delivers the last piece to onResults, then done() runs. */
    private fun stopListening(ime: LatinIME) {
        val r = recognizer ?: return
        listening = false
        r.stopListening()
        main.postDelayed({ if (recognizer === r) done(ime, r) }, 2500) // safety net if Google sends nothing
    }

    private fun done(ime: LatinIME, r: SpeechRecognizer) {
        if (recognizer !== r) return
        recognizer = null
        r.destroy()
        val text = parts.toString().trim()
        if (text.isBlank()) toast(ime, "Didn't catch any speech.") else process(ime, text)
    }

    /** Google's text goes to Haiku (or Sonnet) for cleanup / translation / command, then into the text field. */
    private fun process(ime: LatinIME, heard: String) {
        val p = prefs(ime)
        val key = p.getString("key", "").orEmpty()
        val chatModel = if (p.getBoolean("sonnet", false)) VoiceClient.SONNET else VoiceClient.HAIKU
        val target = p.getString("target", "same").takeIf { it != "same" }
        val glossary = p.getString("glossary", Prompts.DEFAULT_GLOSSARY).orEmpty()
        val app = appName(ime.currentInputEditorInfo?.packageName)
        val selected = ime.currentInputConnection?.getSelectedText(0)?.toString().orEmpty()
        val command = commandMode
        busy = true
        worker.execute {
            try {
                val system = if (command) Prompts.command(target, glossary, app, selected) else Prompts.dictation(target, glossary, app)
                val out = VoiceClient(key).chat(chatModel, system, heard)
                main.post {
                    busy = false
                    ime.currentInputConnection?.commitText(out.text, 1)
                    p.edit().putFloat("spent", p.getFloat("spent", 0f) + out.cost.toFloat()).remove("lastError").apply()
                }
            } catch (e: Exception) {
                // no key / no internet: still type what Google heard, so nothing is lost
                main.post {
                    busy = false
                    ime.currentInputConnection?.commitText(heard, 1)
                    toast(ime, "⚠️ Claude not used: " + (e.message ?: "error") + " (typed Google's text instead)", long = true)
                    p.edit().putString("lastError", e.message).apply()
                }
            }
        }
    }

    private fun isPassword(type: Int): Boolean {
        val v = type and InputType.TYPE_MASK_VARIATION
        return v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || v == InputType.TYPE_NUMBER_VARIATION_PASSWORD
    }

    private fun appName(pkg: String?) = when {
        pkg == null -> "other"
        "whatsapp" in pkg || "telegram" in pkg || "messag" in pkg || "viber" in pkg -> "whatsapp"
        "gm" in pkg || "mail" in pkg || "outlook" in pkg -> "gmail"
        "note" in pkg || "keep" in pkg -> "notes"
        else -> "other"
    }

    private fun LatinIME.micMissing() =
        Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED

    private fun openSettings(c: Context) =
        c.startActivity(Intent(c, VoiceSettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    private fun toast(c: Context, msg: String, long: Boolean = false) =
        Toast.makeText(c, msg, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
}
