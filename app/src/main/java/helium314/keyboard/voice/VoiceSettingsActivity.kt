package helium314.keyboard.voice

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

/** Plain settings screen: Anthropic key, microphone permission, Haiku/Sonnet, glossary, money spent. */
class VoiceSettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = VoiceController.prefs(this)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad * 2, pad, pad) }
        fun label(t: String, size: Float = 15f) = TextView(this).apply { text = t; textSize = size; setPadding(0, pad, 0, pad / 3) }

        col.addView(label("Voice settings", 22f))
        col.addView(label("Tap the mic to talk, tap again to finish. Long-press the mic for ✨ command mode and the output language."))

        col.addView(label("1. Microphone"))
        val micBtn = Button(this)
        fun refreshMic() {
            val ok = Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            micBtn.text = if (ok) "Microphone allowed ✓" else "Allow microphone"
            micBtn.isEnabled = !ok
        }
        micBtn.setOnClickListener { if (Build.VERSION.SDK_INT >= 23) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 7) }
        refreshMic(); col.addView(micBtn)
        onMicResult = { refreshMic() }

        col.addView(label("2. Anthropic API key for Claude cleanup (stays on this phone). Get it at console.anthropic.com → API keys. Speech recognition is free (Google). Without a key, the raw Google text is typed."))
        val key = EditText(this).apply {
            hint = "sk-ant-…"; setText(p.getString("key", ""))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        col.addView(key)

        col.addView(label("3. Model"))
        val sonnet = CheckBox(this).apply {
            text = "Use Sonnet (better for long emails, slower, about 2× the price). Off = Haiku."
            isChecked = p.getBoolean("sonnet", false)
        }
        col.addView(sonnet)

        col.addView(label("4. Names and words to spell exactly (comma separated)"))
        val glossary = EditText(this).apply { setText(p.getString("glossary", Prompts.DEFAULT_GLOSSARY)) }
        col.addView(glossary)

        col.addView(Button(this).apply {
            text = "Save"
            setOnClickListener {
                p.edit().putString("key", key.text.toString().trim())
                    .putBoolean("sonnet", sonnet.isChecked)
                    .putString("glossary", glossary.text.toString().trim())
                    .apply()
                Toast.makeText(this@VoiceSettingsActivity, "Saved", Toast.LENGTH_SHORT).show()
                finish()
            }
        })

        val testResult = label("", 14f)
        col.addView(Button(this).apply {
            text = "Test Claude (saves first)"
            setOnClickListener {
                p.edit().putString("key", key.text.toString().trim()).putBoolean("sonnet", sonnet.isChecked)
                    .putString("glossary", glossary.text.toString().trim()).apply()
                testResult.text = "Testing…"
                val model = if (sonnet.isChecked) VoiceClient.SONNET else VoiceClient.HAIKU
                Thread {
                    val msg = try {
                        val r = VoiceClient(key.text.toString().trim()).chat(model,
                            Prompts.dictation("English", Prompts.DEFAULT_GLOSSARY, "whatsapp"),
                            "merhaba bugün biraz geç kalacağım virgül yedide evde olurum")
                        "✅ Claude works.\nTurkish test → \"${r.text}\""
                    } catch (e: Exception) { "❌ ${e.message}" }
                    runOnUiThread { testResult.text = msg }
                }.start()
            }
        })
        col.addView(testResult)
        p.getString("lastError", null)?.let { col.addView(label("Last problem: $it", 13f)) }
        col.addView(label(String.format(Locale.US, "Spent on this phone so far: $%.4f", p.getFloat("spent", 0f)), 13f))
        setContentView(ScrollView(this).apply { addView(col, MATCH_PARENT, WRAP_CONTENT) })
    }

    private var onMicResult: () -> Unit = {}

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        onMicResult()
    }
}
