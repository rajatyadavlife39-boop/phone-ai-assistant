package com.example.phoneai

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.widget.FrameLayout
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.animation.DecelerateInterpolator
import android.animation.ValueAnimator
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.io.ByteArrayOutputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

class RjAiActivity : Activity() {
    private lateinit var page: LinearLayout
    private lateinit var welcome: LinearLayout
    private lateinit var messages: LinearLayout
    private lateinit var scroller: ScrollView
    private lateinit var rootFrame: FrameLayout
    private lateinit var historyItems: LinearLayout
    private lateinit var composer: EditText
    private lateinit var status: TextView
    private lateinit var photoStatus: TextView
    private lateinit var handsFreeButton: TextView
    private var apiKey = ""
    private var profileName = "Friend"
    private var chatHistory = mutableListOf<ChatEntry>()
    private val chatSessions = mutableListOf<ChatSession>()
    private var activeChatId: String? = null
    private val preferences by lazy { getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE) }
    private var imageUri: Uri? = null
    private var recognizer: SpeechRecognizer? = null
    private var handsFreeEnabled = false
    private var waitingForCommand = false
    private var waitingForResponse = false
    private var waitingForSpeech = false
    private var ttsReady = false
    private var homeAnimationIndex = 0
    private var selectedVoiceName: String? = null
    private var visible = false
    private var tts: TextToSpeech? = null
    private var answerAnimator: ValueAnimator? = null
    private val worker = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val restartListening = Runnable {
        if (handsFreeEnabled && visible && !waitingForResponse && !waitingForSpeech) beginListening()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(247, 248, 252)
        window.navigationBarColor = Color.WHITE
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        tts = TextToSpeech(this) { result ->
            if (result == TextToSpeech.SUCCESS) {
                selectedVoiceName = preferences.getString(TTS_VOICE_KEY, null)
                val languageResult = tts?.setLanguage(Locale.getDefault()) ?: TextToSpeech.LANG_NOT_SUPPORTED
                ttsReady = languageResult >= TextToSpeech.LANG_AVAILABLE
                if (!applySavedVoice() && ::status.isInitialized) {
                    status.text = "Your saved voice is unavailable. Choose another voice in Settings."
                }
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) = resumeAfterSpeech()
                    @Deprecated("Required by platform API")
                    override fun onError(utteranceId: String?) = resumeAfterSpeech()
                    override fun onError(utteranceId: String?, errorCode: Int) = resumeAfterSpeech()
                })
            }
        }
        profileName = preferences.getString(PROFILE_NAME_KEY, "Friend") ?: "Friend"
        try {
            apiKey = readApiKey()
        } catch (error: Exception) {
            apiKey = ""
            window.decorView.post {
                if (::status.isInitialized) status.text = "Saved API key couldn't be opened. Please add it again in Settings."
            }
        }
        readChatHistory()
        buildUi()
        restoreChatHistory()
    }

    override fun onResume() {
        super.onResume()
        visible = true
        if (handsFreeEnabled && hasAudioPermission()) beginListening()
    }

    override fun onPause() {
        visible = false
        stopRecognizer()
        super.onPause()
    }

    private fun buildUi() {
        rootFrame = FrameLayout(this).apply {
            setBackgroundColor(hex("#F6F7FC"))
        }
        addAnimatedBackground()
        val main = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.TRANSPARENT)
        }
        main.addView(buildTopBar())
        scroller = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setPadding(0, 0, 0, dp(12))
        }
        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), 0, dp(20), dp(12))
        }
        welcome = buildHome()
        messages = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(8), 0, dp(15))
        }
        page.addView(welcome)
        page.addView(messages)
        scroller.addView(page)
        main.addView(scroller, LinearLayout.LayoutParams(-1, 0, 1f))
        main.addView(buildComposer())
        rootFrame.addView(main)
        rootFrame.addView(buildHistoryDrawer())
        setContentView(rootFrame)
    }

    private fun addAnimatedBackground() {
        val colors = listOf(
            Triple("#A9B9FF", 240, Gravity.TOP or Gravity.END),
            Triple("#D2B9FF", 300, Gravity.BOTTOM or Gravity.START)
        )
        colors.forEachIndexed { index, (color, size, gravity) ->
            val orb = View(this).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(hex(color), hex("#F6F7FC"))
                ).apply { shape = GradientDrawable.OVAL }
                alpha = 0.22f
                isClickable = false
            }
            rootFrame.addView(
                orb,
                FrameLayout.LayoutParams(dp(size), dp(size), gravity).apply {
                    val margin = dp(-70)
                    setMargins(margin, margin, margin, margin)
                }
            )
            orb.post { animateBackgroundOrb(orb, index) }
        }
    }

    private fun animateBackgroundOrb(orb: View, index: Int) {
        orb.animate()
            .translationX(if (index == 0) -dp(28).toFloat() else dp(32).toFloat())
            .translationY(if (index == 0) dp(42).toFloat() else -dp(35).toFloat())
            .alpha(0.35f)
            .setDuration(5200L + index * 700L)
            .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
            .withEndAction {
                if (!isFinishing && !isDestroyed) {
                    orb.animate()
                        .translationX(if (index == 0) dp(20).toFloat() else -dp(22).toFloat())
                        .translationY(if (index == 0) -dp(28).toFloat() else dp(30).toFloat())
                        .alpha(0.18f)
                        .setDuration(5600L + index * 700L)
                        .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
                        .withEndAction { if (!isFinishing && !isDestroyed) animateBackgroundOrb(orb, index) }
                        .start()
                }
            }
            .start()
    }

    private fun selectChats() {
        welcome.visibility = if (chatHistory.isEmpty()) View.VISIBLE else View.GONE
        messages.visibility = if (chatHistory.isEmpty()) View.GONE else View.VISIBLE
        status.text = if (chatHistory.isEmpty()) "Start a new chat by typing below." else ""
        if (chatHistory.isNotEmpty()) scroller.post { scroller.fullScroll(View.FOCUS_DOWN) }
    }

    private fun buildTopBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(12), dp(18), dp(14))
            setBackgroundColor(hex("#F6F7FC"))
        }
        bar.addView(button("☰", "#FFFFFF", "#4E5BC8", 19f) {
            refreshHistoryDrawer()
            findViewById<View>(DRAWER_OVERLAY_ID)?.visibility = View.VISIBLE
        }, LinearLayout.LayoutParams(dp(42), dp(42)).apply { rightMargin = dp(8) })
        val logo = TextView(this).apply {
            text = "RJ"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded("#5368F7", 15)
        }
        bar.addView(logo, LinearLayout.LayoutParams(dp(40), dp(40)))
        animateEntrance(logo)
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), 0, 0, 0)
        }
        heading.addView(text("RJ AI", 17f, "#18213D", true))
        heading.addView(text("YOUR PERSONAL ASSISTANT", 9f, "#8189A3", true).apply {
            letterSpacing = 0.1f
            setPadding(0, dp(2), 0, 0)
        })
        bar.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        animateEntrance(heading, 45L)
        handsFreeButton = button("◉  Hey RJ", "#E9ECFF", "#4E5BC8", 12f) { toggleHandsFree() }
        bar.addView(handsFreeButton, LinearLayout.LayoutParams(-2, dp(40)).apply { rightMargin = dp(8) })
        bar.addView(button("⚙", "#FFFFFF", "#4E5BC8", 20f) { showSettings() }, LinearLayout.LayoutParams(dp(40), dp(40)))
        animateEntrance(bar)
        return bar
    }

    private fun buildHome(): LinearLayout {
        homeAnimationIndex = 0
        val home = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        home.gravity = Gravity.CENTER_HORIZONTAL
        home.setPadding(0, dp(70), 0, dp(24))
        home.addView(text("✦", 42f, "#5368F7", true).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(18))
        })
        home.addView(text("What can I help with?", 25f, "#18213D", true).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(8))
        })
        home.addView(text("Start a new conversation with RJ AI.", 14f, "#737C96").apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(22))
        })
        home.addView(button("＋   New chat", "#5368F7", "#FFFFFF", 15f) {
            composer.requestFocus()
            status.text = "Type your message below"
        }, LinearLayout.LayoutParams(-1, dp(52)))
        home.addView(button("▧   Ask about a photo", "#FFFFFF", "#4E5BC8", 14f) {
            pickImage()
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) })
        home.addView(text("Your previous chats are in the ☰ menu.", 12f, "#8991A7").apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(25), 0, 0)
        })
        return home
    }

    private fun buildHistoryDrawer(): View {
        val overlay = FrameLayout(this).apply {
            id = DRAWER_OVERLAY_ID
            visibility = View.GONE
            setBackgroundColor(0x66000000)
        }
        overlay.setOnClickListener { overlay.visibility = View.GONE }
        val drawer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(12), dp(12))
            background = rounded("#FFFFFF", 0)
            isClickable = true
        }
        drawer.setOnClickListener { }
        val drawerWidth = min(dp(320), (resources.displayMetrics.widthPixels * 0.84f).toInt())
        overlay.addView(drawer, FrameLayout.LayoutParams(drawerWidth, -1, Gravity.START))
        val heading = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }
        heading.addView(text("RJ AI", 20f, "#18213D", true), LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(button("×", "#F1F2F8", "#68718B", 22f) {
            overlay.visibility = View.GONE
        }, LinearLayout.LayoutParams(dp(38), dp(38)))
        drawer.addView(heading)
        drawer.addView(button("＋   New chat", "#EEF0FF", "#4E5BC8", 14f) {
            overlay.visibility = View.GONE
            startNewChat()
            composer.requestFocus()
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(18); bottomMargin = dp(18) })
        drawer.addView(text("RECENT CHATS", 11f, "#8991A7", true).apply {
            letterSpacing = 0.08f
            setPadding(dp(4), 0, 0, dp(8))
        })
        val listScroll = ScrollView(this)
        historyItems = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listScroll.addView(historyItems)
        drawer.addView(listScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        refreshHistoryDrawer()
        return overlay
    }

    private fun refreshHistoryDrawer() {
        if (!::historyItems.isInitialized) return
        historyItems.removeAllViews()
        val savedChats = chatSessions.filter { it.messages.isNotEmpty() }.asReversed()
        if (savedChats.isEmpty()) {
            historyItems.addView(text("Your chats will show up here.", 13f, "#8991A7").apply {
                setPadding(dp(5), dp(12), dp(5), dp(12))
            })
            return
        }
        savedChats.forEach { session ->
            val row = button("◷   ${session.title}", "#FFFFFF", "#303A56", 14f) {
                findViewById<View>(DRAWER_OVERLAY_ID)?.visibility = View.GONE
                openChat(session.id)
            }
            row.gravity = Gravity.CENTER_VERTICAL
            row.maxLines = 2
            row.setPadding(dp(10), 0, dp(8), 0)
            historyItems.addView(row, LinearLayout.LayoutParams(-1, dp(48)))
        }
    }

    private fun startNewChat() {
        activeChatId = null
        chatHistory = mutableListOf()
        messages.removeAllViews()
        welcome.visibility = View.VISIBLE
        messages.visibility = View.GONE
        status.text = ""
        imageUri = null
        photoStatus.visibility = View.GONE
        composer.text.clear()
        scroller.smoothScrollTo(0, 0)
    }

    private fun openChat(id: String) {
        val session = chatSessions.firstOrNull { it.id == id } ?: return
        activeChatId = session.id
        chatHistory = session.messages
        composer.text.clear()
        imageUri = null
        photoStatus.visibility = View.GONE
        welcome.visibility = View.GONE
        messages.visibility = View.VISIBLE
        messages.removeAllViews()
        chatHistory.forEach { addMessage(it.text, it.fromUser, it.hasPhoto, persist = false) }
        status.text = ""
    }

    private fun buildComposer(): View {
        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(9), dp(14), dp(10))
            setBackgroundColor(Color.WHITE)
            elevation = dp(8).toFloat()
        }
        photoStatus = text("", 12f, "#5368F7", true).apply { visibility = View.GONE }
        shell.addView(photoStatus)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded("#F1F2F8", 22)
            setPadding(dp(6), dp(5), dp(6), dp(5))
        }
        row.addView(button("+", "#E7EAF7", "#5368F7", 22f) { pickImage() }, LinearLayout.LayoutParams(dp(41), dp(41)))
        composer = EditText(this).apply {
            hint = "Message RJ AI..."
            textSize = 15f
            setTextColor(hex("#202945"))
            setHintTextColor(hex("#9AA1B5"))
            setPadding(dp(11), dp(8), dp(6), dp(8))
            minLines = 1
            maxLines = 4
            background = null
            imeOptions = EditorInfo.IME_ACTION_SEND
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        composer.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) { sendMessage(); true } else false
        }
        row.addView(composer, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(button("●", "#F1F2F8", "#56617E", 15f) { quickVoice() }, LinearLayout.LayoutParams(dp(37), dp(41)))
        row.addView(button("↑", "#5368F7", "#FFFFFF", 22f) { sendMessage() }, LinearLayout.LayoutParams(dp(41), dp(41)))
        shell.addView(row)
        status = text("", 11f, "#737C96").apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, 0)
        }
        shell.addView(status)
        animateEntrance(shell, 100L)
        return shell
    }

    private fun cardParams() = LinearLayout.LayoutParams(0, dp(126), 1f)

    private fun action(icon: String, title: String, subtitle: String, onClick: () -> Unit): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(13), dp(8), dp(12))
            background = rounded("#FFFFFF", 19).apply { setStroke(dp(1), hex("#ECEEF5")) }
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        card.addView(text(icon, 19f, "#5368F7", true).apply {
            gravity = Gravity.CENTER
            background = rounded("#EEF0FF", 12)
        }, LinearLayout.LayoutParams(dp(36), dp(36)))
        card.addView(text(title, 14f, "#202945", true).apply { setPadding(0, dp(10), 0, dp(3)) })
        card.addView(text(subtitle, 11f, "#858DA3"))
        animateEntrance(card, (homeAnimationIndex++ * 55L))
        card.setOnTouchListener { view, event ->
            when (event.action) {
                android.view.MotionEvent.ACTION_DOWN -> view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start()
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                    view.animate().scaleX(1f).scaleY(1f).setDuration(150).setInterpolator(DecelerateInterpolator()).start()
            }
            false
        }
        return card
    }

    private fun showSettings() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), dp(4))
        }
        val nameInput = EditText(this).apply {
            hint = "Your name"
            setSingleLine(true)
            setText(profileName)
        }
        panel.addView(text("PROFILE", 11f, "#77809D", true).apply { letterSpacing = 0.08f })
        panel.addView(nameInput)

        panel.addView(text("GEMINI API KEY", 11f, "#77809D", true).apply {
            letterSpacing = 0.08f
            setPadding(0, dp(17), 0, dp(3))
        })
        val keyInput = EditText(this).apply {
            hint = if (apiKey.isBlank()) "Paste your Google Gemini API key" else "Saved securely on this device"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            setText(apiKey)
        }
        panel.addView(keyInput)
        panel.addView(text("Encrypted on this device; it stays saved until you change or clear it.", 12f, "#8991A7").apply {
            setPadding(0, dp(4), 0, dp(10))
        })
        panel.addView(button("Remove saved API key", "#FFF0F0", "#B44545", 13f) {
            AlertDialog.Builder(this)
                .setTitle("Remove saved API key?")
                .setMessage("RJ AI will ask for a Gemini API key next time you request an AI answer.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove") { _, _ -> clearSavedApiKey() }
                .show()
        }, LinearLayout.LayoutParams(-1, dp(40)))

        panel.addView(text("CHAT HISTORY", 11f, "#77809D", true).apply {
            letterSpacing = 0.08f
            setPadding(0, dp(7), 0, dp(7))
        })
        panel.addView(button("View saved conversation", "#EEF0FF", "#4E5BC8", 14f) {
            showChatHistory()
        }, LinearLayout.LayoutParams(-1, dp(44)))
        panel.addView(text("${chatSessions.count { it.messages.isNotEmpty() }} saved chats", 12f, "#8991A7").apply {
            setPadding(0, dp(5), 0, dp(7))
        })
        panel.addView(text("VOICE", 11f, "#77809D", true).apply {
            letterSpacing = 0.08f
            setPadding(0, dp(15), 0, dp(7))
        })
        panel.addView(button("Choose a free voice", "#EEF0FF", "#4E5BC8", 14f) {
            showVoicePicker()
        }, LinearLayout.LayoutParams(-1, dp(44)))
        panel.addView(text(currentVoiceLabel(), 12f, "#8991A7").apply {
            setPadding(0, dp(5), 0, dp(4))
        })
        panel.addView(button("Get more voice packs", "#F5F6FA", "#4E5BC8", 13f) {
            openTtsVoiceSettings()
        }, LinearLayout.LayoutParams(-1, dp(40)))

        val dialog = AlertDialog.Builder(this)
            .setTitle("Settings")
            .setView(panel)
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Clear history") { _, _ -> confirmClearHistory() }
            .setPositiveButton("Save", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val newName = nameInput.text.toString().trim().ifBlank { "Friend" }
                val newKey = keyInput.text.toString().trim()
                try {
                    if (newKey.isNotBlank() && newKey != apiKey) {
                        writeApiKey(newKey)
                        apiKey = newKey
                    }
                    profileName = newName
                    if (!preferences.edit().putString(PROFILE_NAME_KEY, profileName).commit()) {
                        error("Could not save your profile on this device")
                    }
                    status.text = if (apiKey.isBlank()) "Add a Gemini API key in Settings to get AI answers" else "Settings saved on this device"
                    dialog.dismiss()
                    if (handsFreeEnabled) scheduleListening(350L)
                } catch (error: Exception) {
                    status.text = "Couldn't save settings: ${error.message ?: "storage error"}"
                }
            }
        }
        dialog.show()
    }

    private fun availableVoices(): List<Voice> {
        return tts?.voices.orEmpty()
            .filter { it.locale != null }
            .sortedWith(
                compareBy<Voice> { it.locale.language != Locale.getDefault().language }
                    .thenBy { it.locale.country != Locale.getDefault().country }
                    .thenBy { it.isNetworkConnectionRequired }
                    .thenBy { it.name.lowercase(Locale.ROOT) }
            )
    }

    private fun currentVoiceLabel(): String {
        val selected = selectedVoiceName?.let { name -> availableVoices().firstOrNull { it.name == name } }
        if (selectedVoiceName != null && selected == null) return "Saved voice is not installed; using phone default"
        return selected?.let {
            "${it.locale.displayName} · ${it.name}${if (it.isNetworkConnectionRequired) " · online" else " · offline"}"
        } ?: "Using your phone's default voice"
    }

    private fun showVoicePicker() {
        val voices = availableVoices()
        if (voices.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("No voice packs found")
                .setMessage("Install a text-to-speech voice in Android settings, then return here to choose it.")
                .setPositiveButton("Open voice settings") { _, _ -> openTtsVoiceSettings() }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }
        val labels = voices.map { voice ->
            val quality = if (voice.isNetworkConnectionRequired) "Online" else "Offline"
            "${voice.locale.displayName} · ${voice.name} ($quality)"
        }.toTypedArray()
        val currentIndex = voices.indexOfFirst { it.name == selectedVoiceName }.coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Free voices on this phone")
            .setSingleChoiceItems(labels, currentIndex) { dialog, index ->
                if (selectVoice(voices[index])) dialog.dismiss()
            }
            .setNeutralButton("Preview current voice") { _, _ ->
                speak("Hello, I'm RJ AI. How can I help you today?", "rj-ai-voice-preview")
            }
            .setNegativeButton("Done", null)
            .show()
    }

    private fun selectVoice(voice: Voice): Boolean {
        val engine = tts
        if (engine == null || !ttsReady) {
            status.text = "Text-to-speech is still loading. Try selecting the voice again."
            return false
        }
        val result = engine.setVoice(voice)
        if (result != TextToSpeech.SUCCESS || engine.voice?.name != voice.name) {
            status.text = "Your phone's speech engine couldn't activate this voice. Try another installed voice."
            return false
        }
        val previousVoiceName = selectedVoiceName
        if (!preferences.edit().putString(TTS_VOICE_KEY, voice.name).commit()) {
            previousVoiceName?.let { tts?.voices?.firstOrNull { saved -> saved.name == it }?.let(engine::setVoice) }
            status.text = "Couldn't save the selected voice on this device."
            return false
        }
        selectedVoiceName = voice.name
        status.text = "Voice changed to ${voice.locale.displayName}"
        speak("Hello, I'm RJ AI. How can I help you today?", "rj-ai-voice-preview")
        return true
    }

    private fun applySavedVoice(): Boolean {
        val savedName = selectedVoiceName ?: return true
        val engine = tts ?: return false
        val savedVoice = engine.voices?.firstOrNull { it.name == savedName } ?: return false
        return engine.setVoice(savedVoice) == TextToSpeech.SUCCESS && engine.voice?.name == savedName
    }

    private fun openTtsVoiceSettings() {
        try {
            startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
        } catch (_: ActivityNotFoundException) {
            status.text = "Open Android Settings → Text-to-speech output to install voice packs."
        }
    }

    private fun showChatHistory() {
        val sessions = chatSessions.filter { it.messages.isNotEmpty() }.asReversed()
        if (sessions.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Chat history")
                .setMessage("Your conversations will appear here after you chat with RJ AI.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Previous chats")
            .setItems(sessions.map { it.title }.toTypedArray()) { _, index ->
                openChat(sessions[index].id)
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun confirmClearHistory() {
        AlertDialog.Builder(this)
            .setTitle("Clear chat history?")
            .setMessage("This removes the saved conversation from this device.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Clear") { _, _ -> clearChatHistory() }
            .show()
    }

    private fun clearChatHistory() {
        chatHistory.clear()
        chatSessions.clear()
        activeChatId = null
        messages.removeAllViews()
        welcome.visibility = View.VISIBLE
        messages.visibility = View.GONE
        preferences.edit().remove(CHAT_HISTORY_KEY).apply()
        refreshHistoryDrawer()
        status.text = "Chat history cleared"
    }

    private fun readApiKey(): String {
        val ivValue = preferences.getString(API_KEY_IV, null) ?: return ""
        val encryptedValue = preferences.getString(API_KEY_CIPHERTEXT, null) ?: return ""
        val iv = android.util.Base64.decode(ivValue, android.util.Base64.NO_WRAP)
        val ciphertext = android.util.Base64.decode(encryptedValue, android.util.Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateEncryptionKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    private fun writeApiKey(value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateEncryptionKey())
        val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val saved = preferences.edit()
            .putString(API_KEY_IV, android.util.Base64.encodeToString(cipher.iv, android.util.Base64.NO_WRAP))
            .putString(API_KEY_CIPHERTEXT, android.util.Base64.encodeToString(ciphertext, android.util.Base64.NO_WRAP))
            .commit()
        if (!saved) error("Could not save the encrypted API key")
        if (readApiKey() != value) error("The saved API key could not be verified")
    }

    private fun clearSavedApiKey() {
        val saved = preferences.edit().remove(API_KEY_IV).remove(API_KEY_CIPHERTEXT).commit()
        if (!saved) {
            status.text = "Couldn't remove the saved API key"
            return
        }
        apiKey = ""
        status.text = "Saved API key removed"
    }

    private fun getOrCreateEncryptionKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun readChatHistory() {
        val saved = preferences.getString(CHAT_HISTORY_KEY, null) ?: return
        try {
            if (saved.trimStart().startsWith("[")) {
                val oldEntries = parseChatEntries(JSONArray(saved))
                if (oldEntries.isNotEmpty()) {
                    chatSessions.add(ChatSession(UUID.randomUUID().toString(), titleFor(oldEntries), oldEntries))
                    persistChatHistory()
                }
            } else {
                val root = JSONObject(saved)
                val savedSessions = root.optJSONArray("sessions") ?: JSONArray()
                for (index in 0 until savedSessions.length()) {
                    val item = savedSessions.optJSONObject(index) ?: continue
                    val entries = parseChatEntries(item.optJSONArray("messages") ?: JSONArray())
                    if (entries.isNotEmpty()) {
                        chatSessions.add(
                            ChatSession(
                                item.optString("id", UUID.randomUUID().toString()),
                                item.optString("title").ifBlank { titleFor(entries) },
                                entries
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            chatSessions.clear()
            preferences.edit().remove(CHAT_HISTORY_KEY).apply()
        }
    }

    private fun restoreChatHistory() {
        refreshHistoryDrawer()
    }

    private fun parseChatEntries(entries: JSONArray): MutableList<ChatEntry> =
        MutableList(entries.length()) { index ->
            val entry = entries.getJSONObject(index)
            ChatEntry(
                text = entry.getString("text"),
                fromUser = entry.getBoolean("fromUser"),
                hasPhoto = entry.optBoolean("hasPhoto")
            )
        }

    private fun titleFor(entries: List<ChatEntry>): String {
        val firstMessage = entries.firstOrNull { it.fromUser }?.text.orEmpty()
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (firstMessage.length > 36) "${firstMessage.take(33).trimEnd()}..." else firstMessage.ifBlank { "New chat" }
    }

    private fun persistChatHistory() {
        val savedChats = chatSessions.filter { it.messages.isNotEmpty() }.takeLast(MAX_SAVED_CHATS)
        val sessionsJson = JSONArray()
        savedChats.forEach { session ->
            val messagesJson = JSONArray()
            session.messages.takeLast(MAX_HISTORY_ENTRIES).forEach { entry ->
                messagesJson.put(
                    JSONObject()
                        .put("text", entry.text)
                        .put("fromUser", entry.fromUser)
                        .put("hasPhoto", entry.hasPhoto)
                )
            }
            sessionsJson.put(
                JSONObject()
                    .put("id", session.id)
                    .put("title", session.title)
                    .put("messages", messagesJson)
            )
        }
        preferences.edit().putString(CHAT_HISTORY_KEY, JSONObject().put("sessions", sessionsJson).toString()).apply()
        refreshHistoryDrawer()
    }

    private fun toggleHandsFree() {
        if (handsFreeEnabled) {
            handsFreeEnabled = false
            waitingForCommand = false
            stopRecognizer()
            waitingForCommand = false
            waitingForResponse = false
            waitingForSpeech = false
            handsFreeButton.text = "◉  Hey RJ"
            handsFreeButton.background = rounded("#E9ECFF", 20)
            handsFreeButton.setTextColor(hex("#4E5BC8"))
            status.text = "Hands-free mode is off"
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "Speech recognition is not available on this phone"
            return
        }
        if (!hasAudioPermission()) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_AUDIO)
            status.text = "Allow microphone access to use Hey RJ"
            return
        }
        handsFreeEnabled = true
        waitingForCommand = false
        handsFreeButton.text = "● Listening"
        handsFreeButton.background = rounded("#E4F6ED", 20)
        handsFreeButton.setTextColor(hex("#18834E"))
        status.text = "Say “Hey RJ” to wake me. Listening only while this app is open."
        beginListening()
    }

    private fun quickVoice() {
        if (handsFreeEnabled) {
            status.text = "Say “Hey RJ” followed by your question"
            return
        }
        if (!hasAudioPermission()) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_AUDIO)
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your question")
        }
        try {
            startActivityForResult(intent, REQUEST_VOICE)
        } catch (_: ActivityNotFoundException) {
            status.text = "No speech recognition app is available"
        }
    }

    private fun hasAudioPermission() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun beginListening() {
        if (!handsFreeEnabled || !visible || !hasAudioPermission() || waitingForResponse || waitingForSpeech) return
        try {
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            if (handsFreeEnabled) status.text = if (waitingForCommand) "I'm listening for your question..." else "Listening for “Hey RJ”..."
                        }
                        override fun onBeginningOfSpeech() { }
                        override fun onRmsChanged(rmsdB: Float) { }
                        override fun onBufferReceived(buffer: ByteArray?) { }
                        override fun onEndOfSpeech() { }
                        override fun onError(error: Int) {
                            if (!handsFreeEnabled) return
                            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                                handsFreeEnabled = false
                                status.text = "Microphone permission is needed for hands-free mode"
                                updateHandsFreeButton(false)
                                return
                            }
                            scheduleListening(if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) 350L else 1000L)
                        }
                        override fun onResults(results: Bundle?) {
                            if (!handsFreeEnabled) return
                            val heardOptions = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                            val heard = heardOptions.firstOrNull { containsWakePhrase(it) } ?: heardOptions.firstOrNull().orEmpty()
                            handleHandsFreeResult(heard)
                        }
                        override fun onPartialResults(partialResults: Bundle?) { }
                        override fun onEvent(eventType: Int, params: Bundle?) { }
                    })
                }
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            recognizer?.startListening(intent)
        } catch (_: SecurityException) {
            status.text = "Microphone permission is required for hands-free mode"
            handsFreeEnabled = false
            updateHandsFreeButton(false)
        } catch (_: IllegalStateException) {
            scheduleListening(700L)
        }
    }

    private fun handleHandsFreeResult(heard: String) {
        val normalized = heard.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        if (waitingForCommand) {
            waitingForCommand = false
            if (heard.isNotBlank()) {
                composer.setText(heard)
                sendMessage(fromHandsFree = true)
            } else {
                speakHandsFree("Sorry, I didn't catch that. Say Hey RJ to try again.")
            }
            return
        }
        val wake = Regex("\\bhey\\s+(?:r\\s*j|rj|are\\s+jay)\\b", RegexOption.IGNORE_CASE).find(normalized)
        if (wake != null) {
            val request = normalized.substring(wake.range.last + 1).trim()
            if (request.isNotBlank()) {
                composer.setText(request)
                sendMessage(fromHandsFree = true)
            } else {
                waitingForCommand = true
                speakHandsFree("Yes? I'm listening.")
            }
        } else {
            status.text = "Listening for “Hey RJ”..."
            scheduleListening(250L)
        }
    }

    private fun containsWakePhrase(value: String): Boolean {
        val normalized = value.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        return Regex("\\bhey\\s+(?:r\\s*j|rj|are\\s+jay)\\b").containsMatchIn(normalized)
    }

    private fun speakHandsFree(message: String) {
        waitingForResponse = false
        if (!handsFreeEnabled || !visible) return
        waitingForSpeech = true
        handler.removeCallbacks(restartListening)
        stopRecognizer()
        if (!ttsReady || !applySavedVoice() ||
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "rj-ai-hands-free") != TextToSpeech.SUCCESS
        ) {
            waitingForSpeech = false
            status.text = if (!applySavedVoice()) {
                "The selected voice is unavailable. Choose another voice in Settings."
            } else {
                "Couldn't play the selected voice. Choose another voice in Settings."
            }
            scheduleListening(500L)
        }
    }

    private fun resumeAfterSpeech() {
        handler.post {
            waitingForSpeech = false
            if (handsFreeEnabled && visible) scheduleListening(350L)
        }
    }

    private fun scheduleListening(delay: Long) {
        handler.removeCallbacks(restartListening)
        handler.postDelayed(restartListening, delay)
    }

    private fun stopRecognizer() {
        handler.removeCallbacks(restartListening)
        recognizer?.let {
            it.cancel()
            it.destroy()
        }
        recognizer = null
    }

    private fun updateHandsFreeButton(enabled: Boolean) {
        handsFreeButton.text = if (enabled) "● Listening" else "◉  Hey RJ"
        handsFreeButton.background = rounded(if (enabled) "#E4F6ED" else "#E9ECFF", 20)
        handsFreeButton.setTextColor(hex(if (enabled) "#18834E" else "#4E5BC8"))
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_AUDIO && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            if (visible) {
                handsFreeEnabled = true
                waitingForCommand = false
                updateHandsFreeButton(true)
                beginListening()
            }
        } else if (requestCode == REQUEST_AUDIO) {
            status.text = "Microphone permission was denied"
        }
    }

    @Deprecated("Uses the platform activity result API for this starter app")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_VOICE && resultCode == RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                composer.setText(spoken)
                composer.setSelection(composer.text.length)
            }
        } else if (requestCode == REQUEST_IMAGE && resultCode == RESULT_OK) {
            imageUri = data?.data
            photoStatus.text = "▧  Photo attached  ·  tap + to change"
            photoStatus.visibility = if (imageUri == null) View.GONE else View.VISIBLE
        }
    }

    private fun pickImage() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        startActivityForResult(intent, REQUEST_IMAGE)
    }

    private fun composeSms() {
        val fields = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(4), dp(24), 0)
        }
        val number = EditText(this).apply { hint = "Phone number"; inputType = InputType.TYPE_CLASS_PHONE; setSingleLine(true) }
        val message = EditText(this).apply { hint = "Your message"; minLines = 2; maxLines = 4 }
        fields.addView(number)
        fields.addView(message)
        AlertDialog.Builder(this)
            .setTitle("Write a message")
            .setMessage("You will review the SMS in your messaging app before sending.")
            .setView(fields)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Review SMS") { _, _ ->
                val recipient = number.text.toString().trim()
                val body = message.text.toString().trim()
                if (recipient.isBlank() || body.isBlank()) {
                    status.text = "Enter a phone number and a message"
                } else openSms(recipient, body)
            }
            .show()
    }

    private fun openSms(number: String, body: String) {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).putExtra("sms_body", body)
        try { startActivity(intent) } catch (_: ActivityNotFoundException) { status.text = "No SMS app is available" }
    }

    private fun sendMessage(fromHandsFree: Boolean = false) {
        val prompt = composer.text.toString().trim()
        val attached = imageUri
        if (prompt.isBlank() && attached == null) {
            status.text = "Type a question or attach a photo first"
            return
        }
        if (attached == null && handleLocalCommand(prompt)) {
            composer.text.clear()
            return
        }
        if (apiKey.isBlank()) {
            status.text = "Add your Google Gemini API key in Settings to get AI answers"
            waitingForResponse = false
            stopRecognizer()
            showSettings()
            return
        }
        val speakAnswer = handsFreeEnabled || fromHandsFree
        waitingForResponse = speakAnswer
        if (speakAnswer) stopRecognizer()
        selectChats()
        welcome.visibility = View.GONE
        messages.visibility = View.VISIBLE
        addMessage(prompt.ifBlank { "What is in this photo?" }, true, attached != null)
        val responseChatId = activeChatId ?: return
        composer.text.clear()
        imageUri = null
        photoStatus.visibility = View.GONE
        status.text = "RJ AI is thinking..."
        startAnswerAnimation()
        worker.execute {
            try {
                val bytes = attached?.let { loadPhoto(it) }
                val answer = askGemini(apiKey, prompt, bytes)
                runOnUiThread {
                    stopAnswerAnimation()
                    addMessage(answer, false, chatId = responseChatId)
                    if (speakAnswer && handsFreeEnabled) {
                        waitingForResponse = false
                        status.text = "RJ AI is replying..."
                        speakHandsFree(answer)
                    } else {
                        waitingForResponse = false
                        status.text = if (handsFreeEnabled) "Say “Hey RJ” when you need me." else ""
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    stopAnswerAnimation()
                    val message = error.message ?: "Couldn't reach Gemini. Check your connection and API key."
                    status.text = message
                    if (speakAnswer && handsFreeEnabled) {
                        waitingForResponse = false
                        speakHandsFree("Sorry, I couldn't get an answer. Please check the app.")
                    }
                    else waitingForResponse = false
                }
            }
        }
    }

    private fun handleLocalCommand(prompt: String): Boolean {
        val open = Regex("(?i)^open app\\s*:\\s*(.+)$").matchEntire(prompt)
        if (open != null) {
            val requested = open.groupValues[1].trim()
            val apps = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            val item = apps.firstOrNull { it.loadLabel(packageManager).toString().contains(requested, true) }
            val launch = item?.let { packageManager.getLaunchIntentForPackage(it.activityInfo.packageName) }
            if (launch == null) status.text = "Couldn't find an installed app named $requested" else startActivity(launch)
            return true
        }
        val sms = Regex("(?i)^send sms to\\s+(\\+?[0-9][0-9 -]{5,})\\s*:\\s*(.+)$", RegexOption.DOT_MATCHES_ALL).matchEntire(prompt)
        if (sms != null) {
            openSms(sms.groupValues[1].replace(" ", "").replace("-", ""), sms.groupValues[2].trim())
            return true
        }
        return false
    }

    private fun addMessage(
        value: String,
        fromUser: Boolean,
        hasPhoto: Boolean = false,
        persist: Boolean = true,
        chatId: String? = null
    ) {
        if (persist) {
            var activeSession = chatId?.let { id -> chatSessions.firstOrNull { it.id == id } }
            if (activeSession == null && chatId == null && activeChatId != null) {
                activeSession = chatSessions.firstOrNull { it.id == activeChatId }
            }
            if (activeSession == null && chatId == null) {
                val session = ChatSession(UUID.randomUUID().toString(), "New chat", mutableListOf())
                chatSessions.add(session)
                activeChatId = session.id
                chatHistory = session.messages
                activeSession = session
            }
            if (activeSession == null) return
            activeSession.messages.add(ChatEntry(value, fromUser, hasPhoto))
            if (activeSession.messages.size > MAX_HISTORY_ENTRIES) {
                activeSession.messages.removeAt(0)
            }
            if (activeSession.title == "New chat") {
                activeSession.title = titleFor(activeSession.messages)
            }
            persistChatHistory()
            if (activeChatId != activeSession.id) return
            chatHistory = activeSession.messages
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (fromUser) Gravity.END else Gravity.START
            setPadding(0, dp(5), 0, dp(5))
        }
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(12), dp(15), dp(12))
            background = if (fromUser) rounded("#5368F7", 20) else rounded("#FFFFFF", 20).apply {
                setStroke(dp(1), hex("#ECEEF5"))
            }
        }
        if (!fromUser) bubble.addView(text("✦  RJ AI", 10f, "#5368F7", true).apply { setPadding(0, 0, 0, dp(6)) })
        if (hasPhoto) bubble.addView(text("▧  Photo attached", 12f, if (fromUser) "#E7E9FF" else "#68718B").apply {
            setPadding(0, 0, 0, dp(5))
        })
        val messageText = text(value, 15f, if (fromUser) "#FFFFFF" else "#26304C")
        if (!fromUser) messageText.text = formatAssistantMessage(value)
        bubble.addView(messageText)
        if (!fromUser) bubble.addView(button("▶  Listen", "#EEF0FF", "#5368F7", 12f) {
            speak(value, "rj-ai-answer")
        }, LinearLayout.LayoutParams(-2, dp(34)).apply { topMargin = dp(8) })
        row.addView(bubble, LinearLayout.LayoutParams(if (fromUser) dp(300) else dp(320), -2))
        messages.addView(row)
        if (fromUser) {
            animateEntrance(row)
        } else {
            row.alpha = 0f
            row.scaleX = 0.97f
            row.scaleY = 0.97f
            row.translationY = dp(8).toFloat()
            row.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(320)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
        scroller.post { scroller.fullScroll(View.FOCUS_DOWN) }
    }

    private fun startAnswerAnimation() {
        stopAnswerAnimation()
        answerAnimator = ValueAnimator.ofInt(0, 3).apply {
            duration = 900L
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { animator ->
                val dots = ".".repeat(animator.animatedValue as Int)
                status.text = "RJ AI is thinking$dots"
            }
            start()
        }
    }

    private fun stopAnswerAnimation() {
        answerAnimator?.cancel()
        answerAnimator = null
    }

    private fun formatAssistantMessage(source: String): CharSequence {
        val output = SpannableStringBuilder()
        var mathBlock = false
        var renderedLines = 0
        source.replace("\r", "").lines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed == "\$\$") {
                mathBlock = !mathBlock
                return@forEach
            }
            if (trimmed.startsWith("```") || trimmed.matches(Regex("^(---+|___+|\\*\\*\\*+)$"))) {
                return@forEach
            }
            if (renderedLines > 0) output.append('\n')
            renderedLines++
            if (mathBlock) {
                output.append(formatLatex(line))
                return@forEach
            }
            val indentation = line.length - line.trimStart().length
            val content = line.substring(indentation)
            val heading = Regex("^#{1,3}\\s+").find(content)
            val bullet = Regex("^(?:[-*+]\\s+|•\\s+)").find(content)
            val numbered = Regex("^\\d+[.)]\\s+").find(content)
            val prefixEnd = heading?.range?.last?.plus(1)
                ?: bullet?.range?.last?.plus(1)
                ?: numbered?.range?.last?.plus(1)
                ?: 0
            val lineStart = output.length
            if (bullet != null) output.append("• ")
            if (numbered != null) {
                output.append(content.substring(0, prefixEnd).replace(Regex("[.)]\\s*$"), ". "))
            }
            appendInlineMarkdown(output, content.substring(prefixEnd))
            val lineEnd = output.length
            if (heading != null && lineEnd > lineStart) {
                output.setSpan(StyleSpan(Typeface.BOLD), lineStart, lineEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                output.setSpan(RelativeSizeSpan(1.12f), lineStart, lineEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                output.setSpan(ForegroundColorSpan(hex("#18213D")), lineStart, lineEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return output
    }

    private fun appendInlineMarkdown(output: SpannableStringBuilder, line: String) {
        val markers = listOf("**", "__", "~~", "`", "*")
        var index = 0
        while (index < line.length) {
            if (line[index] == '$') {
                val delimiter = if (line.startsWith("\$\$", index)) "\$\$" else "\$"
                val closing = line.indexOf(delimiter, index + delimiter.length)
                if (closing >= index + delimiter.length) {
                    output.append(formatLatex(line.substring(index + delimiter.length, closing)))
                    index = closing + delimiter.length
                    continue
                }
                output.append(delimiter)
                index += delimiter.length
                continue
            }
            val marker = markers.firstOrNull { line.startsWith(it, index) }
            val closing = marker?.let { line.indexOf(it, index + it.length) } ?: -1
            if (marker == null || closing <= index + marker.length) {
                if (line.startsWith("\\$", index)) {
                    output.append('$')
                    index += 2
                } else {
                    output.append(line[index])
                    index++
                }
                continue
            }
            val content = line.substring(index + marker.length, closing)
            if (content.isBlank()) {
                output.append(line[index])
                index++
                continue
            }
            val start = output.length
            output.append(content)
            val end = output.length
            when (marker) {
                "**", "__" -> output.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                "~~" -> output.setSpan(StrikethroughSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                "`" -> {
                    output.setSpan(TypefaceSpan("monospace"), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    output.setSpan(BackgroundColorSpan(hex("#EEF0F6")), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    output.setSpan(ForegroundColorSpan(hex("#374151")), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                else -> output.setSpan(StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            index = closing + marker.length
        }
    }

    private fun formatLatex(source: String): String {
        val symbols = mapOf(
            "Delta" to "Δ", "alpha" to "α", "beta" to "β", "gamma" to "γ",
            "theta" to "θ", "pi" to "π", "mu" to "μ", "lambda" to "λ",
            "times" to "×", "cdot" to "·", "pm" to "±", "le" to "≤",
            "ge" to "≥", "neq" to "≠", "infty" to "∞", "degree" to "°",
            "circ" to "°"
        )
        var result = source
            .replace(Regex("""\\+frac\s*\{([^{}]+)}\s*\{([^{}]+)}"""), "($1/$2)")
            .replace(Regex("""\\+(left|right|,|;|!|quad|qquad)"""), "")
            .replace(Regex("""\\+([A-Za-z]+)""")) { match ->
                symbols[match.groupValues[1]] ?: match.groupValues[1]
            }
        result = result.replace(Regex("""\\+([_{}%#$&])""")) { it.groupValues[1] }
        result = result.replace(Regex("""_\{?([0-9]+)\}?""")) { match ->
            match.groupValues[1].map { subscriptDigit(it) }.joinToString("")
        }
        result = result.replace(Regex("""\^\{?([0-9+-]+)\}?""")) { match ->
            match.groupValues[1].map { superscriptChar(it) }.joinToString("")
        }
        return result.replace("{", "").replace("}", "").replace(Regex("\\s+"), " ").trim()
    }

    private fun subscriptDigit(value: Char): Char = when (value) {
        '0' -> '₀'; '1' -> '₁'; '2' -> '₂'; '3' -> '₃'; '4' -> '₄'
        '5' -> '₅'; '6' -> '₆'; '7' -> '₇'; '8' -> '₈'; '9' -> '₉'
        else -> value
    }

    private fun superscriptChar(value: Char): Char = when (value) {
        '0' -> '⁰'; '1' -> '¹'; '2' -> '²'; '3' -> '³'; '4' -> '⁴'
        '5' -> '⁵'; '6' -> '⁶'; '7' -> '⁷'; '8' -> '⁸'; '9' -> '⁹'
        '+' -> '⁺'; '-' -> '⁻'; else -> value
    }

    private fun speak(value: String, utteranceId: String) {
        if (!ttsReady || !applySavedVoice() ||
            tts?.speak(value, TextToSpeech.QUEUE_FLUSH, null, utteranceId) != TextToSpeech.SUCCESS
        ) {
            status.text = if (!applySavedVoice()) {
                "The selected voice is unavailable. Choose another voice in Settings."
            } else {
                "Couldn't play the selected voice. Check your phone's text-to-speech settings."
            }
        }
    }

    private fun animateEntrance(view: View, delay: Long = 0L) {
        view.alpha = 0f
        view.translationY = dp(12).toFloat()
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(delay)
            .setDuration(360)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun loadPhoto(uri: Uri): ByteArray {
        val bitmap = contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Couldn't open the selected photo" }
            android.graphics.BitmapFactory.decodeStream(input)
        } ?: error("Couldn't read the selected photo")
        val longest = max(bitmap.width, bitmap.height)
        val scale = min(1f, 1600f / longest)
        val scaled = if (scale < 1f) android.graphics.Bitmap.createScaledBitmap(bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true) else bitmap
        val output = ByteArrayOutputStream()
        scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, output)
        if (scaled !== bitmap) scaled.recycle()
        bitmap.recycle()
        return output.toByteArray()
    }

    private fun askGemini(key: String, prompt: String, photo: ByteArray?): String {
        val parts = JSONArray().put(JSONObject().put("text",
            "You are a helpful, accurate assistant. Answer clearly and state uncertainty when needed. User question: ${prompt.ifBlank { "Describe the attached photo." }}"))
        if (photo != null) parts.put(JSONObject().put("inline_data", JSONObject()
            .put("mime_type", "image/jpeg")
            .put("data", android.util.Base64.encodeToString(photo, android.util.Base64.NO_WRAP))))
        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts))).toString()
        val encoded = URLEncoder.encode(key, "UTF-8")
        val connection = (URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$encoded").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = try { JSONObject(response).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                val reason = when (code) {
                    400 -> "Request rejected (400). Check the API key and request."
                    401, 403 -> "Google rejected this API key ($code). Check that it is valid and Gemini API access is enabled."
                    404 -> "Gemini model/API endpoint wasn't found (404)."
                    429 -> "Gemini rate limit or free quota reached (429). Try again later or check your Google AI quota."
                    in 500..599 -> "Google Gemini is temporarily unavailable ($code). Try again shortly."
                    else -> "Google Gemini returned HTTP $code."
                }
                error(if (!detail.isNullOrBlank()) "$reason\n$detail" else reason)
            }
            val candidates = JSONObject(response).optJSONArray("candidates") ?: error("Gemini returned no answer. Check your API access and try again.")
            val answerParts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                ?: error("Gemini returned no answer text. Try rephrasing your question.")
            return (0 until answerParts.length()).mapNotNull { answerParts.optJSONObject(it)?.optString("text") }
                .filter { it.isNotBlank() }.joinToString("\n").ifBlank { "Gemini returned an empty answer. Please try again." }
        } finally {
            connection.disconnect()
        }
    }

    private fun button(caption: String, fill: String, foreground: String, size: Float, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = caption
            textSize = size
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(hex(foreground))
            background = rounded(fill, 16)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                animate().cancel()
                scaleX = 0.96f
                scaleY = 0.96f
                animate().scaleX(1f).scaleY(1f).setDuration(160).setInterpolator(DecelerateInterpolator()).start()
                onClick()
            }
        }

    private fun text(value: String, size: Float, foreground: String, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(hex(foreground))
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun rounded(fill: String, radius: Int) = GradientDrawable().apply {
        setColor(hex(fill))
        cornerRadius = dp(radius).toFloat()
    }

    private fun hex(value: String) = Color.parseColor(value)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun gap(width: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(width, 1) }

    override fun onDestroy() {
        handsFreeEnabled = false
        waitingForResponse = false
        waitingForSpeech = false
        stopRecognizer()
        handler.removeCallbacksAndMessages(null)
        stopAnswerAnimation()
        if (::rootFrame.isInitialized) {
            for (index in 0 until rootFrame.childCount) rootFrame.getChildAt(index).animate().cancel()
        }
        worker.shutdownNow()
        tts?.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val PREFERENCES_NAME = "rj_ai_preferences"
        private const val PROFILE_NAME_KEY = "profile_name"
        private const val API_KEY_IV = "api_key_iv"
        private const val API_KEY_CIPHERTEXT = "api_key_ciphertext"
        private const val CHAT_HISTORY_KEY = "chat_history"
        private const val TTS_VOICE_KEY = "tts_voice_name"
        private const val KEY_ALIAS = "rj_ai_gemini_api_key"
        private const val MAX_HISTORY_ENTRIES = 100
        private const val MAX_SAVED_CHATS = 50
        private const val DRAWER_OVERLAY_ID = 0x524A01
        private const val REQUEST_AUDIO = 103
        private const val REQUEST_IMAGE = 101
        private const val REQUEST_VOICE = 102
    }

    private data class ChatEntry(
        val text: String,
        val fromUser: Boolean,
        val hasPhoto: Boolean
    )

    private data class ChatSession(
        val id: String,
        var title: String,
        val messages: MutableList<ChatEntry>
    )
}
