package com.robodost.bunny

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs

class FloatingBunnyService : Service(), TextToSpeech.OnInitListener {
    companion object {
        const val ACTION_START = "com.robodost.bunny.START"
        const val ACTION_STOP = "com.robodost.bunny.STOP"
        private const val CHANNEL_ID = "robo_bunny_overlay"
        private const val NOTIF_ID = 1001
        @Volatile
        var isRunning: Boolean = false
    }

    private lateinit var wm: WindowManager
    private lateinit var container: LinearLayout
    private lateinit var bunnyView: BunnyView
    private lateinit var bubbleView: TextView
    private lateinit var params: WindowManager.LayoutParams

    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null

    private var isListening = false
    private var isSpeaking = false
    private var isThinking = false
    private var hasGreeted = false
    private var hideBubbleRunnable: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        tts = TextToSpeech(this, this)
        createOverlay()
        startForeground(NOTIF_ID, buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val lang = Prefs.getLang(this)
            val locale = Locale.forLanguageTag(lang)
            val res = tts?.setLanguage(locale)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale("en", "IN"))
            }
            tts?.setPitch(Prefs.getPitch(this))
            ttsReady = true
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    mainHandler.post { onSpeechFinished(utteranceId) }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post { onSpeechFinished(utteranceId) }
                }
            })
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun createOverlay() {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - dp(104)
            y = (resources.displayMetrics.heightPixels * 0.55f).toInt()
        }

        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        bubbleView = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#E2F5FF"))
            maxWidth = dp(220)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E80D1829"))
                setStroke(dp(1), Color.parseColor("#6600F0FF"))
                cornerRadius = dp(16).toFloat()
            }
            visibility = View.GONE
            setOnClickListener { hideBubble() }
        }

        bunnyView = BunnyView(this)
        val bunnySize = dp(88)
        container.addView(bubbleView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })
        container.addView(bunnyView, LinearLayout.LayoutParams(bunnySize, bunnySize))

        setupTouchHandlers()
        wm.addView(container, params)
    }

    private fun setupTouchHandlers() {
        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        var downTime = 0L
        var longPressed = false

        val longPressRunnable = Runnable {
            longPressed = true
            val i = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(i)
        }

        bunnyView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    longPressed = false
                    downTime = System.currentTimeMillis()
                    mainHandler.postDelayed(longPressRunnable, 650L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > dp(8) || abs(dy) > dp(8)) {
                        moved = true
                        mainHandler.removeCallbacks(longPressRunnable)
                    }
                    if (moved) {
                        params.x = (initX + dx).coerceIn(0, resources.displayMetrics.widthPixels - dp(88))
                        params.y = (initY + dy).coerceIn(dp(24), resources.displayMetrics.heightPixels - dp(120))
                        try { wm.updateViewLayout(container, params) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    if (!moved && !longPressed && System.currentTimeMillis() - downTime < 650L) {
                        onBunnyTap()
                    } else if (moved) {
                        snapToEdge()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    true
                }
                else -> false
            }
        }
    }

    private fun snapToEdge() {
        val screenW = resources.displayMetrics.widthPixels
        val mid = screenW / 2
        params.x = if (params.x + dp(44) < mid) dp(8) else (screenW - dp(96))
        try { wm.updateViewLayout(container, params) } catch (_: Exception) {}
    }

    private fun showBubble(text: String, autoHideMs: Long = 0L) {
        hideBubbleRunnable?.let { mainHandler.removeCallbacks(it) }
        bubbleView.text = text
        bubbleView.visibility = View.VISIBLE
        if (autoHideMs > 0L) {
            hideBubbleRunnable = Runnable { hideBubble() }
            mainHandler.postDelayed(hideBubbleRunnable!!, autoHideMs)
        }
    }

    private fun hideBubble() {
        hideBubbleRunnable?.let { mainHandler.removeCallbacks(it) }
        bubbleView.visibility = View.GONE
    }

    private fun onBunnyTap() {
        bunnyView.triggerHop()
        if (isSpeaking) {
            stopSpeaking()
            bunnyView.setMood(BunnyView.Mood.IDLE)
            showBubble("Chup ho gaya!", 2000L)
            return
        }
        if (isListening) {
            stopListening()
            bunnyView.setMood(BunnyView.Mood.IDLE)
            hideBubble()
            return
        }
        if (isThinking) return

        // First touch greets like a cute bunny pet & then starts listening!
        if (!hasGreeted) {
            hasGreeted = true
            val greet = Prefs.getGreeting(this)
            speak(greet, BunnyView.Mood.HAPPY, utteranceId = "greet_listen")
            return
        }
        startListening()
    }

    private fun speak(text: String, moodAfter: BunnyView.Mood = BunnyView.Mood.IDLE, utteranceId: String = "reply") {
        val clean = AiClient.cleanForSpeech(text)
        showBubble(text)
        if (!ttsReady || clean.isEmpty()) {
            bunnyView.setMood(moodAfter)
            mainHandler.postDelayed({ onSpeechFinished(utteranceId) }, 1200L)
            return
        }
        isSpeaking = true
        bunnyView.setMood(BunnyView.Mood.TALKING)
        tts?.setPitch(Prefs.getPitch(this))
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    private fun onSpeechFinished(utteranceId: String?) {
        isSpeaking = false
        if (utteranceId == "greet_listen") {
            bunnyView.setMood(BunnyView.Mood.HAPPY)
            mainHandler.postDelayed({
                if (!isSpeaking && !isListening && !isThinking) startListening()
            }, 350L)
            return
        }
        bunnyView.setMood(BunnyView.Mood.IDLE)
        if (Prefs.getAutoListen(this) && utteranceId == "reply") {
            mainHandler.postDelayed({
                if (!isSpeaking && !isListening && !isThinking) startListening()
            }, 550L)
        } else {
            hideBubbleRunnable = Runnable { hideBubble() }
            mainHandler.postDelayed(hideBubbleRunnable!!, 4200L)
        }
    }

    private fun stopSpeaking() {
        isSpeaking = false
        try { tts?.stop() } catch (_: Exception) {}
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            bunnyView.setMood(BunnyView.Mood.ERROR)
            showBubble("Mic service nahi mili — Google app check karo.", 4000L)
            return
        }
        stopSpeaking()
        stopListening()

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Prefs.getLang(this@FloatingBunnyService))
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        isListening = true
        bunnyView.setMood(BunnyView.Mood.LISTENING)
        showBubble("Sun raha hoon... Bolo!")

        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!text.isNullOrBlank()) showBubble("\"$text\"")
                }
                override fun onResults(results: Bundle?) {
                    isListening = false
                    val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (heard.isNotBlank()) {
                        askAi(heard)
                    } else {
                        bunnyView.setMood(BunnyView.Mood.IDLE)
                        showBubble("Kuch sunai nahi diya, phir tap karo!", 2800L)
                    }
                }
                override fun onError(error: Int) {
                    isListening = false
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        bunnyView.setMood(BunnyView.Mood.IDLE)
                        showBubble("Phir se tap karke bolo!", 2500L)
                    } else if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        bunnyView.setMood(BunnyView.Mood.ERROR)
                        showBubble("Mic permission app mein Allow karo!", 4000L)
                    } else {
                        bunnyView.setMood(BunnyView.Mood.ERROR)
                        showBubble("Awaaz clear nahi aayi ($error).", 3000L)
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            startListening(intent)
        }
    }

    private fun stopListening() {
        isListening = false
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {}
        recognizer = null
    }

    private fun askAi(userText: String) {
        isThinking = true
        bunnyView.setMood(BunnyView.Mood.THINKING)
        showBubble("Soch raha hoon...")

        thread {
            try {
                val reply = AiClient.ask(this, userText)
                mainHandler.post {
                    isThinking = false
                    speak(reply, BunnyView.Mood.HAPPY, utteranceId = "reply")
                }
            } catch (e: Exception) {
                mainHandler.post {
                    isThinking = false
                    bunnyView.setMood(BunnyView.Mood.ERROR)
                    val msg = e.message?.take(80) ?: "error"
                    speak("Oops! AI se connect nahi ho paya.", BunnyView.Mood.ERROR, utteranceId = "err")
                    showBubble("Error: $msg", 5000L)
                }
            }
        }
    }

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "Robo Bunny", NotificationManager.IMPORTANCE_LOW)
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(ch)
        }
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, FloatingBunnyService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bunny_notif)
            .setContentTitle("Robo Bunny active hai")
            .setContentText("Screen par bunny ko tap karo aur baat karo!")
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        isRunning = false
        mainHandler.removeCallbacksAndMessages(null)
        stopListening()
        stopSpeaking()
        try { tts?.shutdown() } catch (_: Exception) {}
        try { wm.removeView(container) } catch (_: Exception) {}
        super.onDestroy()
    }
}
