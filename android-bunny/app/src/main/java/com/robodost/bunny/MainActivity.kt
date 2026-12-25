package com.robodost.bunny

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {
    private var testTts: TextToSpeech? = null
    private var ttsReady = false

    private lateinit var overlayStatus: TextView
    private lateinit var micStatus: TextView
    private lateinit var startStopBtn: Button

    private val providerValues = listOf(
        Prefs.PROVIDER_AUTO,
        Prefs.PROVIDER_GEMINI,
        Prefs.PROVIDER_OPENROUTER,
        Prefs.PROVIDER_GROQ
    )
    private val providerLabels = listOf(
        "Auto (Termux Proxy + Fallback)",
        "Google Gemini Direct",
        "OpenRouter Direct",
        "Groq Direct"
    )
    private val langValues = listOf("hi-IN", "en-IN", "en-US")

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        testTts = TextToSpeech(this, this)
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        updateStatuses()
    }

    override fun onDestroy() {
        try { testTts?.shutdown() } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            testTts?.setLanguage(Locale.forLanguageTag(Prefs.getLang(this)))
            ttsReady = true
        }
    }

    private fun cardBg(): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor("#0D1829"))
        setStroke(dp(1), Color.parseColor("#4000F0FF"))
        cornerRadius = dp(16).toFloat()
    }

    private fun inputBg(): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor("#081220"))
        setStroke(dp(1), Color.parseColor("#4D00F0FF"))
        cornerRadius = dp(10).toFloat()
    }

    private fun btnBg(primary: Boolean): GradientDrawable = GradientDrawable().apply {
        setColor(if (primary) Color.parseColor("#00F0FF") else Color.parseColor("#1D00F0FF"))
        setStroke(dp(1), Color.parseColor("#00F0FF"))
        cornerRadius = dp(12).toFloat()
    }

    private fun buildUi(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#070B14"))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(36))
        }
        scroll.addView(root)

        // Header with live Bunny preview
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val preview = BunnyView(this).apply {
            setMood(BunnyView.Mood.HAPPY)
            setOnClickListener {
                triggerHop()
                speakTest()
            }
        }
        header.addView(preview, LinearLayout.LayoutParams(dp(72), dp(72)))

        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        titleBox.addView(TextView(this).apply {
            text = "Robo Bunny"
            textSize = 24f
            setTextColor(Color.parseColor("#00F0FF"))
        })
        titleBox.addView(TextView(this).apply {
            text = "Floating AI pet — tap karke Hi suno & baat karo!"
            textSize = 13f
            setTextColor(Color.parseColor("#7DA9C7"))
        })
        header.addView(titleBox)
        root.addView(header)

        // Start / Stop big button
        startStopBtn = Button(this).apply {
            text = "Start Floating Bunny"
            textSize = 16f
            setTextColor(Color.parseColor("#04101C"))
            background = btnBg(true)
            setAllCaps(false)
            setOnClickListener { toggleBunnyService() }
        }
        root.addView(startStopBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(52)
        ).apply { topMargin = dp(18); bottomMargin = dp(14) })

        // Permissions Card
        val permCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg()
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        permCard.addView(sectionTitle("1. Permissions"))
        overlayStatus = statusLine()
        permCard.addView(overlayStatus)
        permCard.addView(smallBtn("Grant Floating Overlay Permission") {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivity(intent)
        })

        micStatus = statusLine()
        permCard.addView(micStatus)
        permCard.addView(smallBtn("Grant Mic & Notification Permission") {
            val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            ActivityCompat.requestPermissions(this, perms.toTypedArray(), 200)
        })

        permCard.addView(smallBtn("Test Voice (\"Hi!\")") { speakTest() })
        root.addView(permCard, cardParams())

        // AI Settings Card
        val aiCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg()
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        aiCard.addView(sectionTitle("2. AI Settings (Termux / API Keys)"))

        aiCard.addView(label("AI Provider"))
        val providerSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, providerLabels)
            setSelection(providerValues.indexOf(Prefs.getProvider(this@MainActivity)).coerceAtLeast(0))
            background = inputBg()
        }
        aiCard.addView(providerSpinner, fieldParams())

        aiCard.addView(label("Termux Proxy URL (Auto mode ke liye)"))
        val serverUrlInput = editText(Prefs.getServerUrl(this), "http://127.0.0.1:8000")
        aiCard.addView(serverUrlInput, fieldParams())

        aiCard.addView(label("Direct API Key (optional agar Termux server chal raha ho)"))
        val apiKeyInput = editText(Prefs.getApiKey(this), "Paste Gemini / OpenRouter / Groq key...").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        aiCard.addView(apiKeyInput, fieldParams())

        aiCard.addView(label("Model Name (optional override)"))
        val modelInput = editText(Prefs.getModel(this), "Auto default model")
        aiCard.addView(modelInput, fieldParams())

        providerSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                val p = providerValues[pos]
                modelInput.hint = Prefs.defaultModelFor(p).ifEmpty { "Termux proxy default" }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        aiCard.addView(label("Tap karne par pehla Hi message"))
        val greetInput = editText(Prefs.getGreeting(this), "Hi dost! Bolo kya haal hai?")
        aiCard.addView(greetInput, fieldParams())

        aiCard.addView(label("Voice Language"))
        val langSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, langValues)
            setSelection(langValues.indexOf(Prefs.getLang(this@MainActivity)).coerceAtLeast(0))
            background = inputBg()
        }
        aiCard.addView(langSpinner, fieldParams())

        val pitchLabel = label("Voice Pitch: ${String.format(Locale.US, "%.2f", Prefs.getPitch(this))}")
        aiCard.addView(pitchLabel)
        val pitchSeek = SeekBar(this).apply {
            max = 100
            progress = (((Prefs.getPitch(this@MainActivity) - 0.7f) / 1.0f) * 100).toInt().coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = 0.7f + (p / 100f) * 1.0f
                    pitchLabel.text = "Voice Pitch: ${String.format(Locale.US, "%.2f", v)}"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        aiCard.addView(pitchSeek, fieldParams())

        val autoListenBox = CheckBox(this).apply {
            text = "Reply ke baad automatically suno (hands-free)"
            setTextColor(Color.parseColor("#E2F5FF"))
            isChecked = Prefs.getAutoListen(this@MainActivity)
        }
        aiCard.addView(autoListenBox)

        val saveBtn = Button(this).apply {
            text = "Save Settings"
            setTextColor(Color.parseColor("#04101C"))
            background = btnBg(true)
            setAllCaps(false)
            setOnClickListener {
                val p = providerValues[providerSpinner.selectedItemPosition]
                Prefs.setProvider(this@MainActivity, p)
                Prefs.setServerUrl(this@MainActivity, serverUrlInput.text.toString())
                Prefs.setApiKey(this@MainActivity, apiKeyInput.text.toString())
                Prefs.setModel(this@MainActivity, modelInput.text.toString())
                Prefs.setGreeting(this@MainActivity, greetInput.text.toString())
                Prefs.setLang(this@MainActivity, langValues[langSpinner.selectedItemPosition])
                Prefs.setPitch(this@MainActivity, 0.7f + (pitchSeek.progress / 100f) * 1.0f)
                Prefs.setAutoListen(this@MainActivity, autoListenBox.isChecked)
                Toast.makeText(this@MainActivity, "Settings saved!", Toast.LENGTH_SHORT).show()
            }
        }
        aiCard.addView(saveBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(46)
        ).apply { topMargin = dp(10) })

        aiCard.addView(TextView(this).apply {
            text = "Tip: Long-press floating bunny to reopen this screen anytime."
            textSize = 12f
            setTextColor(Color.parseColor("#7DA9C7"))
            setPadding(0, dp(10), 0, 0)
        })

        root.addView(aiCard, cardParams())
        return scroll
    }

    private fun toggleBunnyService() {
        if (FloatingBunnyService.isRunning) {
            startService(Intent(this, FloatingBunnyService::class.java).apply { action = FloatingBunnyService.ACTION_STOP })
            startStopBtn.text = "Start Floating Bunny"
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Pehle Floating Overlay permission Allow karo!", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        val intent = Intent(this, FloatingBunnyService::class.java).apply { action = FloatingBunnyService.ACTION_START }
        ContextCompat.startForegroundService(this, intent)
        startStopBtn.text = "Stop Floating Bunny"
        Toast.makeText(this, "Bunny home screen par aa gaya! Home dabao aur tap karo.", Toast.LENGTH_SHORT).show()
    }

    private fun speakTest() {
        if (!ttsReady) {
            Toast.makeText(this, "TTS loading... 1 second baad try karo", Toast.LENGTH_SHORT).show()
            return
        }
        testTts?.setLanguage(Locale.forLanguageTag(Prefs.getLang(this)))
        testTts?.setPitch(Prefs.getPitch(this))
        testTts?.speak(Prefs.getGreeting(this), TextToSpeech.QUEUE_FLUSH, null, "test")
    }

    private fun updateStatuses() {
        val overlayOk = Settings.canDrawOverlays(this)
        val micOk = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        overlayStatus.text = if (overlayOk) "✅ Floating Overlay: Allowed" else "⚠️ Floating Overlay: Permission chahiye"
        micStatus.text = if (micOk) "✅ Microphone: Allowed" else "⚠️ Microphone: Permission chahiye"
        startStopBtn.text = if (FloatingBunnyService.isRunning) "Stop Floating Bunny" else "Start Floating Bunny"
    }

    private fun sectionTitle(t: String) = TextView(this).apply {
        text = t
        textSize = 16f
        setTextColor(Color.parseColor("#00F0FF"))
        setPadding(0, 0, 0, dp(8))
    }

    private fun label(t: String) = TextView(this).apply {
        text = t
        textSize = 12.5f
        setTextColor(Color.parseColor("#9BD6F5"))
        setPadding(0, dp(8), 0, dp(4))
    }

    private fun statusLine() = TextView(this).apply {
        textSize = 13f
        setTextColor(Color.parseColor("#E2F5FF"))
        setPadding(0, dp(6), 0, dp(4))
    }

    private fun editText(value: String, hintText: String) = EditText(this).apply {
        setText(value)
        hint = hintText
        setTextColor(Color.parseColor("#E2F5FF"))
        setHintTextColor(Color.parseColor("#547A96"))
        background = inputBg()
        setPadding(dp(12), dp(10), dp(12), dp(10))
        textSize = 14f
        setSingleLine(true)
    }

    private fun smallBtn(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t
        textSize = 13f
        setTextColor(Color.parseColor("#00F0FF"))
        background = btnBg(false)
        setAllCaps(false)
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(42)
        ).apply { topMargin = dp(4); bottomMargin = dp(4) }
    }

    private fun cardParams() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(14) }

    private fun fieldParams() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )
}
