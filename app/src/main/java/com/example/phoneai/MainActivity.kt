package com.example.phoneai

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

class MainActivity : Activity() {
    private lateinit var content: LinearLayout
    private lateinit var welcome: LinearLayout
    private lateinit var conversation: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var promptInput: EditText
    private lateinit var status: TextView
    private lateinit var imageStatus: TextView
    private var apiKey = ""
    private var selectedImage: Uri? = null
    private var lastAnswer: String? = null
    private var tts: TextToSpeech? = null
    private val worker = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(247, 248, 252)
        window.navigationBarColor = Color.WHITE
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        tts = TextToSpeech(this) { result ->
            if (result == TextToSpeech.SUCCESS) tts?.language = Locale.getDefault()
        }
        buildScreen()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color("#F7F8FC"))
        }
        root.addView(buildToolbar())

        scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setPadding(0, 0, 0, dp(12))
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), 0, dp(20), dp(12))
        }
        welcome = buildWelcome()
        conversation = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(8), 0, dp(16))
        }
        content.addView(welcome)
        content.addView(conversation)
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(buildComposer())
        setContentView(root)
    }

    private fun buildToolbar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(12), dp(18), dp(14))
            setBackgroundColor(color("#F7F8FC"))
        }
        val mark = TextView(this).apply {
            text = "✦"
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded("#5368F7", 18)
        }
        bar.addView(mark, LinearLayout.LayoutParams(dp(42), dp(42)))
        val titleBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), 0, 0, 0)
        }
        titleBlock.addView(label("PHONE AI", 15f, "#172554", true))
        titleBlock.addView(label("YOUR EVERYDAY ASSISTANT", 9f, "#8189A3", true).apply {
            letterSpacing = 0.12f
            setPadding(0, dp(2), 0, 0)
        })
        bar.addView(titleBlock, LinearLayout.LayoutParams(0, -2, 1f))
        val settings = textButton("⚙", "#EEF0FA", "#4E5BC8", 22f) { showApiKeyDialog() }
        bar.addView(settings, LinearLayout.LayoutParams(dp(42), dp(42)))
        return bar
    }

    private fun buildWelcome(): LinearLayout {
        val section = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val eyebrow = label("YOUR AI COMPANION", 11f, "#77809D", true).apply {
            letterSpacing = 0.12f
            setPadding(0, dp(22), 0, dp(9))
        }
        section.addView(eyebrow)
        section.addView(label("A little help with\nanything today?", 31f, "#18213D", true).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
        })
        section.addView(label("Ask a question, share a photo, or get something done.", 14f, "#737C96").apply {
            setPadding(0, dp(9), 0, dp(20))
        })

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(18), dp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(color("#5368F7"), color("#795AEF"))
            ).apply { cornerRadius = dp(24).toFloat() }
        }
        val badge = TextView(this).apply {
            text = "✦  GEMINI AI"
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
            setTextColor(Color.WHITE)
            setPadding(dp(11), dp(7), dp(11), dp(7))
            background = rounded("#4054D5", 30)
        }
        hero.addView(badge, LinearLayout.LayoutParams(-2, -2))
        hero.addView(label("Curious about something?", 20f, "#FFFFFF", true).apply {
            setPadding(0, dp(17), 0, dp(5))
        })
        hero.addView(label("Get helpful answers in a natural conversation.", 13f, "#E7E9FF").apply {
            setPadding(0, 0, 0, dp(16))
        })
        val start = textButton("Start a conversation   →", "#FFFFFF", "#4258E8", 14f) {
            promptInput.requestFocus()
            scroll.smoothScrollTo(0, scroll.bottom)
        }
        hero.addView(start, LinearLayout.LayoutParams(-1, dp(48)))
        section.addView(hero)

        section.addView(label("QUICK ACTIONS", 11f, "#77809D", true).apply {
            letterSpacing = 0.1f
            setPadding(0, dp(24), 0, dp(11))
        })
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(actionCard("✧", "Ask anything", "Get a clear answer") {
            promptInput.setText("")
            promptInput.hint = "What would you like to know?"
            promptInput.requestFocus()
        }, weightedCardParams())
        row1.addView(space(dp(10)))
        row1.addView(actionCard("▧", "Ask with a photo", "Show me what you see") {
            chooseImage()
        }, weightedCardParams())
        grid.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        row2.addView(actionCard("▦", "Open an app", "Find an app on your phone") {
            showAppPicker()
        }, weightedCardParams())
        row2.addView(space(dp(10)))
        row2.addView(actionCard("↗", "Write a message", "Prepare an SMS to review") {
            showSmsDialog()
        }, weightedCardParams())
        grid.addView(row2)
        section.addView(grid)
        section.addView(label("Your API key is only used for AI answers and stays in memory until you close the app.", 12f, "#8991A7").apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(20), dp(8), dp(12))
        })
        return section
    }

    private fun buildComposer(): View {
        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(9), dp(14), dp(12))
            setBackgroundColor(Color.WHITE)
            elevation = dp(9).toFloat()
        }
        imageStatus = label("", 12f, "#5368F7", true).apply { visibility = View.GONE }
        shell.addView(imageStatus)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded("#F3F4F9", 22)
            setPadding(dp(6), dp(5), dp(6), dp(5))
        }
        val attach = textButton("+", "#E7EAF7", "#5368F7", 24f) { chooseImage() }
        row.addView(attach, LinearLayout.LayoutParams(dp(42), dp(42)))
        promptInput = EditText(this).apply {
            hint = "Ask me anything..."
            textSize = 15f
            setTextColor(color("#202945"))
            setHintTextColor(color("#9AA1B5"))
            setPadding(dp(12), dp(8), dp(8), dp(8))
            minLines = 1
            maxLines = 4
            background = null
            imeOptions = EditorInfo.IME_ACTION_SEND
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        promptInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submit()
                true
            } else false
        }
        row.addView(promptInput, LinearLayout.LayoutParams(0, -2, 1f))
        val voice = textButton("●", "#F3F4F9", "#65708F", 17f) { startVoiceInput() }
        row.addView(voice, LinearLayout.LayoutParams(dp(38), dp(42)))
        val send = textButton("↑", "#5368F7", "#FFFFFF", 23f) { submit() }
        row.addView(send, LinearLayout.LayoutParams(dp(42), dp(42)))
        shell.addView(row)
        status = label("", 11f, "#7F879D").apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, 0)
        }
        shell.addView(status)
        return shell
    }

    private fun actionCard(icon: String, title: String, subtitle: String, onClick: () -> Unit): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(10), dp(14))
            background = rounded("#FFFFFF", 20).apply {
                setStroke(dp(1), color("#ECEEF5"))
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        val iconView = TextView(this).apply {
            text = icon
            textSize = 19f
            gravity = Gravity.CENTER
            setTextColor(color("#5368F7"))
            background = rounded("#EEF0FF", 13)
        }
        card.addView(iconView, LinearLayout.LayoutParams(dp(38), dp(38)))
        card.addView(label(title, 14f, "#202945", true).apply {
            setPadding(0, dp(12), 0, dp(4))
        })
        card.addView(label(subtitle, 11f, "#858DA3"))
        return card
    }

    private fun weightedCardParams() = LinearLayout.LayoutParams(0, dp(132), 1f)

    private fun showApiKeyDialog() {
        val input = EditText(this).apply {
            hint = "Google Gemini API key"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(apiKey)
            setSingleLine(true)
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(label("Your key is used to request AI answers and is not saved to disk.", 14f, "#68718B").apply {
                setPadding(0, 0, 0, dp(10))
            })
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle("Connect Gemini")
            .setView(body)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save for this session") { _, _ ->
                apiKey = input.text.toString().trim()
                Toast.makeText(this, if (apiKey.isBlank()) "API key cleared" else "Gemini is ready", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showAppPicker() {
        val launchable = packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).distinctBy { it.activityInfo.packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase(Locale.getDefault()) }
        if (launchable.isEmpty()) {
            Toast.makeText(this, "No launchable apps were found", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = launchable.map { it.loadLabel(packageManager).toString() }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Choose an app")
            .setItems(labels) { _, index ->
                val packageName = launchable[index].activityInfo.packageName
                val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
                if (launchIntent == null) {
                    Toast.makeText(this, "This app cannot be opened", Toast.LENGTH_SHORT).show()
                } else startActivity(launchIntent)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSmsDialog() {
        val fields = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(4), dp(24), 0)
        }
        val number = EditText(this).apply {
            hint = "Phone number"
            inputType = InputType.TYPE_CLASS_PHONE
            setSingleLine(true)
        }
        val message = EditText(this).apply {
            hint = "Your message"
            minLines = 2
            maxLines = 4
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        fields.addView(number)
        fields.addView(message)
        AlertDialog.Builder(this)
            .setTitle("Prepare a message")
            .setMessage("Your messaging app will open so you can review and send it.")
            .setView(fields)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Review SMS") { _, _ ->
                val phone = number.text.toString().trim()
                val text = message.text.toString().trim()
                if (phone.isBlank() || text.isBlank()) {
                    Toast.makeText(this, "Enter a phone number and message", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                openSms(phone, text)
            }
            .show()
    }

    private fun openSms(number: String, text: String) {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
            .putExtra("sms_body", text)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No SMS app is available on this phone", Toast.LENGTH_LONG).show()
        }
    }

    private fun chooseImage() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        startActivityForResult(intent, REQUEST_IMAGE)
    }

    private fun startVoiceInput() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_AUDIO)
            return
        }
        launchVoiceRecognizer()
    }

    private fun launchVoiceRecognizer() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your question")
        }
        try {
            startActivityForResult(intent, REQUEST_VOICE)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No speech recognition app is available", Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_AUDIO && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            launchVoiceRecognizer()
        } else if (requestCode == REQUEST_AUDIO) {
            Toast.makeText(this, "Microphone permission is needed for voice input", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Uses the platform activity result API for a dependency-free starter app")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        when (requestCode) {
            REQUEST_IMAGE -> {
                selectedImage = data.data
                imageStatus.text = "▧  Photo attached  ·  tap + to change"
                imageStatus.visibility = View.VISIBLE
            }
            REQUEST_VOICE -> {
                val spoken = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                if (!spoken.isNullOrBlank()) {
                    promptInput.setText(spoken)
                    promptInput.setSelection(promptInput.text.length)
                }
            }
        }
    }

    private fun submit() {
        val message = promptInput.text.toString().trim()
        val imageUri = selectedImage
        if (message.isBlank() && imageUri == null) {
            Toast.makeText(this, "Type or speak a question, or attach a photo", Toast.LENGTH_SHORT).show()
            return
        }
        if (imageUri == null && handleLocalCommand(message)) {
            promptInput.text.clear()
            return
        }
        if (apiKey.isBlank()) {
            showApiKeyDialog()
            Toast.makeText(this, "Add your Gemini API key to ask AI", Toast.LENGTH_SHORT).show()
            return
        }

        if (!::conversation.isInitialized) return
        welcome.visibility = View.GONE
        conversation.visibility = View.VISIBLE
        addMessage(message.ifBlank { "What is in this photo?" }, true, imageUri != null)
        promptInput.text.clear()
        selectedImage = null
        imageStatus.visibility = View.GONE
        status.text = "Gemini is thinking..."
        worker.execute {
            try {
                val image = imageUri?.let { loadImage(it) }
                val answer = askGemini(apiKey, message, image)
                runOnUiThread {
                    lastAnswer = answer
                    addMessage(answer, false)
                    status.text = ""
                }
            } catch (error: Exception) {
                runOnUiThread {
                    status.text = "Couldn't get an answer: ${error.message ?: "check your connection and API key"}"
                }
            }
        }
    }

    private fun handleLocalCommand(message: String): Boolean {
        val openMatch = Regex("(?i)^open app\\s*:\\s*(.+)$").matchEntire(message)
        if (openMatch != null) {
            val requested = openMatch.groupValues[1].trim()
            val launchable = packageManager.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
            )
            val match = launchable.firstOrNull {
                it.loadLabel(packageManager).toString().contains(requested, ignoreCase = true)
            }
            val target = match?.let { packageManager.getLaunchIntentForPackage(it.activityInfo.packageName) }
            if (target == null) {
                Toast.makeText(this, "Couldn't find an installed app named $requested", Toast.LENGTH_SHORT).show()
            } else startActivity(target)
            return true
        }

        val smsMatch = Regex("(?i)^send sms to\\s+(\\+?[0-9][0-9 -]{5,})\\s*:\\s*(.+)$", RegexOption.DOT_MATCHES_ALL).matchEntire(message)
        if (smsMatch != null) {
            openSms(smsMatch.groupValues[1].replace(" ", "").replace("-", ""), smsMatch.groupValues[2].trim())
            return true
        }
        return false
    }

    private fun addMessage(text: String, fromUser: Boolean, hasImage: Boolean = false) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (fromUser) Gravity.END else Gravity.START
            setPadding(0, dp(5), 0, dp(5))
        }
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(12), dp(15), dp(12))
            background = if (fromUser) rounded("#5368F7", 20) else rounded("#FFFFFF", 20).apply {
                setStroke(dp(1), color("#ECEEF5"))
            }
        }
        if (!fromUser) {
            bubble.addView(label("✦  PHONE AI", 10f, "#5368F7", true).apply {
                letterSpacing = 0.06f
                setPadding(0, 0, 0, dp(6))
            })
        }
        if (hasImage) bubble.addView(label("▧  Photo attached", 12f, if (fromUser) "#E7E9FF" else "#68718B").apply {
            setPadding(0, 0, 0, dp(5))
        })
        bubble.addView(label(text, 15f, if (fromUser) "#FFFFFF" else "#26304C"))
        if (!fromUser && text.isNotBlank()) {
            val speak = textButton("▶  Listen", "#EEF0FF", "#5368F7", 12f) {
                tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "phone-ai-answer")
            }
            bubble.addView(speak, LinearLayout.LayoutParams(-2, dp(34)).apply { topMargin = dp(8) })
        }
        row.addView(bubble, LinearLayout.LayoutParams(if (fromUser) dp(300) else dp(320), -2))
        conversation.addView(row)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun loadImage(uri: Uri): ByteArray {
        val bitmap = contentResolver.openInputStream(uri).use { stream ->
            requireNotNull(stream) { "Could not open the selected photo" }
            BitmapFactory.decodeStream(stream)
        } ?: error("Could not read the selected photo")
        val longest = max(bitmap.width, bitmap.height)
        val scale = min(1f, 1600f / longest)
        val resized = if (scale < 1f) Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true
        ) else bitmap
        val output = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, 85, output)
        if (resized !== bitmap) resized.recycle()
        bitmap.recycle()
        return output.toByteArray()
    }

    private fun askGemini(key: String, prompt: String, image: ByteArray?): String {
        val parts = JSONArray().put(
            JSONObject().put(
                "text",
                "You are a helpful, accurate assistant. Answer clearly and state uncertainty when needed. User question: ${prompt.ifBlank { "Describe the attached photo." }}"
            )
        )
        if (image != null) {
            parts.put(JSONObject().put("inline_data", JSONObject()
                .put("mime_type", "image/jpeg")
                .put("data", android.util.Base64.encodeToString(image, android.util.Base64.NO_WRAP))))
        }
        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts))).toString()
        val encodedKey = URLEncoder.encode(key, "UTF-8")
        val connection = (URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$encodedKey").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) error("Google AI returned HTTP $code. Check your API key and network.")
            val response = connection.inputStream.bufferedReader().use { it.readText() }
            val candidates = JSONObject(response).optJSONArray("candidates") ?: error("No answer was returned")
            val candidate = candidates.optJSONObject(0) ?: error("No answer was returned")
            val answerParts = candidate.optJSONObject("content")?.optJSONArray("parts") ?: error("No answer was returned")
            val answer = (0 until answerParts.length()).mapNotNull { answerParts.optJSONObject(it)?.optString("text") }
                .filter { it.isNotBlank() }.joinToString("\n")
            return answer.ifBlank { "The AI returned an empty answer. Please try again." }
        } finally {
            connection.disconnect()
        }
    }

    private fun textButton(text: String, backgroundColor: String, textColor: String, size: Float, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = size
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(color(textColor))
            background = rounded(backgroundColor, 16)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
    }

    private fun label(text: String, size: Float, textColor: String, bold: Boolean = false): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color(textColor))
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
    }

    private fun rounded(fill: String, radius: Int): GradientDrawable = GradientDrawable().apply {
        setColor(color(fill))
        cornerRadius = dp(radius).toFloat()
    }

    private fun color(value: String) = Color.parseColor(value)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun space(width: Int): View = View(this).apply { layoutParams = LinearLayout.LayoutParams(width, 1) }

    override fun onDestroy() {
        worker.shutdownNow()
        tts?.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_IMAGE = 101
        private const val REQUEST_VOICE = 102
        private const val REQUEST_AUDIO = 103
    }
}
