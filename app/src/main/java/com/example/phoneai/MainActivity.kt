package com.example.phoneai

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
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
    private lateinit var keyInput: EditText
    private lateinit var promptInput: EditText
    private lateinit var transcript: TextView
    private lateinit var status: TextView
    private var selectedImage: Uri? = null
    private var lastAnswer: String? = null
    private var tts: TextToSpeech? = null
    private val worker = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { result ->
            if (result == TextToSpeech.SUCCESS) tts?.language = Locale.getDefault()
        }
        buildScreen()
        appendLine("Phone AI", "Add your Google Gemini API key, then ask a question. Your key is used only while this app is open and is not saved.")
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(12))
            setBackgroundColor(0xFFF7F8FC.toInt())
        }
        root.addView(TextView(this).apply {
            text = "Phone AI"
            textSize = 26f
            setTextColor(0xFF172554.toInt())
            setPadding(0, 0, 0, dp(8))
        })
        root.addView(TextView(this).apply {
            text = "Gemini API key (kept in memory only)"
            textSize = 14f
        })
        keyInput = EditText(this).apply {
            hint = "Paste your Google AI Studio API key"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        root.addView(keyInput, LinearLayout.LayoutParams(-1, dp(52)))

        val history = ScrollView(this)
        transcript = TextView(this).apply {
            textSize = 16f
            setTextColor(0xFF1F2937.toInt())
            setPadding(0, dp(8), 0, dp(12))
        }
        history.addView(transcript)
        root.addView(history, LinearLayout.LayoutParams(-1, 0, 1f))

        status = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFF475569.toInt())
        }
        root.addView(status)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        actions.addView(button("Image") { chooseImage() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        actions.addView(button("Voice") { startVoiceInput() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        actions.addView(button("Speak") {
            lastAnswer?.let { tts?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "phone-ai-answer") }
                ?: Toast.makeText(this, "Ask a question first", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        root.addView(actions)

        val sendRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        promptInput = EditText(this).apply {
            hint = "Type a question or command"
            minLines = 1
            maxLines = 4
            imeOptions = EditorInfo.IME_ACTION_SEND
        }
        sendRow.addView(promptInput, LinearLayout.LayoutParams(0, dp(58), 1f))
        sendRow.addView(button("Ask") { submit() }, LinearLayout.LayoutParams(dp(76), dp(48)))
        root.addView(sendRow)
        setContentView(root)
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { onClick() }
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
                status.text = "Image attached. Add a question, or tap Ask to describe it."
            }
            REQUEST_VOICE -> {
                val spoken = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                if (!spoken.isNullOrBlank()) promptInput.setText(spoken)
            }
        }
    }

    private fun submit() {
        val message = promptInput.text.toString().trim()
        val imageUri = selectedImage
        if (message.isBlank() && imageUri == null) {
            Toast.makeText(this, "Type or speak a question, or attach an image", Toast.LENGTH_SHORT).show()
            return
        }
        if (imageUri == null && handleLocalCommand(message)) {
            promptInput.text.clear()
            return
        }
        val key = keyInput.text.toString().trim()
        if (key.isBlank()) {
            keyInput.error = "Enter your Gemini API key"
            keyInput.requestFocus()
            return
        }

        appendLine("You", message.ifBlank { "What is in this image?" } + if (imageUri != null) "\n[Image attached]" else "")
        promptInput.text.clear()
        selectedImage = null
        status.text = "Thinking…"
        worker.execute {
            try {
                val image = imageUri?.let { loadImage(it) }
                val answer = askGemini(key, message, image)
                runOnUiThread {
                    lastAnswer = answer
                    appendLine("Phone AI", answer)
                    status.text = ""
                }
            } catch (error: Exception) {
                runOnUiThread {
                    status.text = "Request failed: ${error.message ?: "check your connection and API key"}"
                }
            }
        }
    }

    private fun handleLocalCommand(message: String): Boolean {
        val openMatch = Regex("(?i)^open app\\s*:\\s*(.+)$").matchEntire(message)
        if (openMatch != null) {
            val name = openMatch.groupValues[1].trim()
            val launchable = packageManager.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
            )
            val match = launchable.firstOrNull {
                it.loadLabel(packageManager).toString().contains(name, ignoreCase = true)
            }
            val target = match?.let { packageManager.getLaunchIntentForPackage(it.activityInfo.packageName) }
            if (target == null) {
                status.text = "Could not find an installed app matching ‘$name’."
            } else {
                startActivity(target)
            }
            return true
        }

        val smsMatch = Regex("(?i)^send sms to\\s+(\\+?[0-9][0-9 -]{5,})\\s*:\\s*(.+)$", RegexOption.DOT_MATCHES_ALL).matchEntire(message)
        if (smsMatch != null) {
            val number = smsMatch.groupValues[1].replace(" ", "").replace("-", "")
            val body = smsMatch.groupValues[2].trim()
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).putExtra("sms_body", body)
            try {
                startActivity(intent)
                status.text = "Review the recipient and message in your SMS app, then tap Send."
            } catch (_: ActivityNotFoundException) {
                status.text = "No SMS app is available on this phone."
            }
            return true
        }
        return false
    }

    private fun loadImage(uri: Uri): ByteArray {
        val bitmap = contentResolver.openInputStream(uri).use { stream ->
            requireNotNull(stream) { "Could not open the selected image" }
            BitmapFactory.decodeStream(stream)
        } ?: error("Could not read the selected image")
        val longest = max(bitmap.width, bitmap.height)
        val scale = min(1f, 1600f / longest)
        val resized = if (scale < 1f) Bitmap.createScaledBitmap(
            bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true
        ) else bitmap
        val output = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, 85, output)
        if (resized !== bitmap) resized.recycle()
        bitmap.recycle()
        return output.toByteArray()
    }

    private fun askGemini(apiKey: String, prompt: String, image: ByteArray?): String {
        val parts = JSONArray().put(
            JSONObject().put("text", "You are a helpful, accurate assistant. Answer clearly and state uncertainty when needed. User question: ${prompt.ifBlank { "Describe the attached image." }}")
        )
        if (image != null) {
            parts.put(JSONObject().put("inline_data", JSONObject()
                .put("mime_type", "image/jpeg")
                .put("data", android.util.Base64.encodeToString(image, android.util.Base64.NO_WRAP))))
        }
        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts))).toString()
        val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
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
            if (code !in 200..299) error("Google AI returned HTTP $code. Check the API key and network.")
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

    private fun appendLine(speaker: String, text: String) {
        if (transcript.text.isNotEmpty()) transcript.append("\n\n")
        transcript.append("$speaker\n$text")
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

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
