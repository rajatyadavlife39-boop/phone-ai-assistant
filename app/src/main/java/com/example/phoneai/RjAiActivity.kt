package com.example.phoneai

import android.Manifest
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.net.Uri
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.ImageView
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
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.launch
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
import java.net.URL
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

class RjAiActivity : ComponentActivity() {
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
    private var networkStatusView: TextView? = null
    private lateinit var coreOrb: AiCoreView
    private var actionStatus: TextView? = null
    private lateinit var drawerItems: LinearLayout
    private lateinit var navigationOverlay: FrameLayout
    private lateinit var navigationDrawer: View
    private var navigationDrawerOpen = false
    private var memoryEnabled = true
    private var selectedStudySubject = "Physics"
    private var studyTopic = ""
    private var studyBoard = "CBSE"
    private var apiKey = ""
    private var profileName = "Friend"
    private var chatHistory = mutableListOf<ChatEntry>()
    private val chatSessions = mutableListOf<ChatSession>()
    private var activeChatId: String? = null
    private val preferences by lazy { getSharedPreferences(PREFERENCES_NAME, MODE_PRIVATE) }
    private val personalMemory by lazy { PersonalMemoryDatabase(this) }
    private var imageUri: Uri? = null
    private var documentUri: Uri? = null
    private var documentName: String? = null
    private var documentMimeType: String? = null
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
    private var currentTab = HomeTab.HOME
    private var assistantUiReady = false
    private var firebaseAuth: FirebaseAuth? = null
    private var loginMessage: TextView? = null
    private var googleSignInInProgress = false
    private var recoveredChatMessages = 0
    private var chatHistoryLoadError = false
    private var historyPersistenceBlocked = false
    private val worker = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val launchScreenTask = Runnable {
        if (isFinishing || isDestroyed) return@Runnable
        if (preferences.getBoolean(GUEST_MODE_KEY, false) || firebaseAuth?.currentUser != null) {
            launchAssistantUi()
        } else {
            showLoginScreen()
        }
    }
    private val restartListening = Runnable {
        if (handsFreeEnabled && visible && !waitingForResponse && !waitingForSpeech) beginListening()
    }

    private fun selectTab(tab: HomeTab) {
        currentTab = tab
        updateDrawerSelection()
        closeNavigationDrawer()
        when (tab) {
            HomeTab.HOME -> startNewChat()
            HomeTab.CHAT -> {
                showChatPage()
                selectChats()
                if (chatHistory.isEmpty()) composer.requestFocus()
            }
            HomeTab.ACTIONS -> showActions()
            HomeTab.STUDY -> showStudy()
            HomeTab.MEMORY -> showMemory()
            HomeTab.SETTINGS -> showSettings()
            HomeTab.ABOUT -> showAbout()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initializeFirebaseAuth()
        window.statusBarColor = Color.rgb(5, 8, 20)
        window.navigationBarColor = Color.rgb(5, 8, 20)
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
        memoryEnabled = preferences.getBoolean(MEMORY_ENABLED_KEY, true)
        try {
            apiKey = readApiKey()
        } catch (error: Exception) {
            apiKey = ""
            window.decorView.post {
                if (::status.isInitialized) status.text = "Saved API key couldn't be opened. Please add it again in Settings."
            }
        }
        readChatHistory()
        showLaunchSplash()
        handler.postDelayed(launchScreenTask, SPLASH_DURATION_MS)
    }

    override fun onResume() {
        super.onResume()
        visible = true
        if (::coreOrb.isInitialized) coreOrb.setActive(true)
        updateNetworkStatus()
        if (::rootFrame.isInitialized) {
            for (index in 0..1) rootFrame.getChildAt(index)?.let { animateBackgroundOrb(it, index) }
        }
        if (handsFreeEnabled && hasAudioPermission()) beginListening()
    }

    override fun onPause() {
        visible = false
        if (::coreOrb.isInitialized) coreOrb.setActive(false)
        if (::rootFrame.isInitialized) {
            for (index in 0..1) rootFrame.getChildAt(index)?.animate()?.cancel()
        }
        stopRecognizer()
        super.onPause()
    }

    private fun buildUi() {
        rootFrame = FrameLayout(this).apply {
            setBackgroundColor(hex("#050814"))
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
        rootFrame.addView(buildNavigationDrawer())
        setContentView(rootFrame)
        assistantUiReady = true
    }

    private fun showLaunchSplash() {
        rootFrame = FrameLayout(this).apply { setBackgroundColor(hex("#050814")) }
        addAnimatedBackground()
        val splash = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
        }
        splash.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_rj_brand)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "RJ AI robot logo"
        }, LinearLayout.LayoutParams(dp(220), dp(220)))
        splash.addView(text("RJ AI", 30f, "#F5FAFF", true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(4))
        })
        splash.addView(text("Your Phone. Your Intelligence. Your RJ.", 14f, "#71E2FF").apply {
            gravity = Gravity.CENTER
        })
        rootFrame.addView(splash, FrameLayout.LayoutParams(-1, -1))
        setContentView(rootFrame)
    }

    private fun showLoginScreen() {
        assistantUiReady = false
        rootFrame = FrameLayout(this).apply { setBackgroundColor(hex("#050814")) }
        addAnimatedBackground()
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(18), dp(22), dp(22))
        }
        content.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_rj_brand)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "RJ AI robot logo"
        }, LinearLayout.LayoutParams(dp(210), dp(210)))
        content.addView(text("RJ AI", 31f, "#F4F8FF", true).apply { gravity = Gravity.CENTER })
        content.addView(text("Your Phone. Your Intelligence. Your RJ.", 14f, "#70E3FF", true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(22))
        })

        val welcomeCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(20), dp(18), dp(20))
            background = rounded("#101A35", 26).apply { setStroke(dp(1), hex("#347DF5")) }
            elevation = dp(8).toFloat()
        }
        welcomeCard.addView(text("Welcome Back!", 25f, "#F7FAFF", true).apply { gravity = Gravity.CENTER })
        welcomeCard.addView(text("Sign in to unlock online AI features", 14f, "#C6D9F5").apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(7), 0, dp(18))
        })
        val googleButton = button("G   Continue with Google", "#F8FAFF", "#17213A", 16f) {
            signInWithGoogle()
        }
        welcomeCard.addView(googleButton, LinearLayout.LayoutParams(-1, dp(54)))
        loginMessage = text(
            if (hasGoogleSignInConfiguration()) "Sign in securely with your Google account." else "Setup needed: add Firebase configuration to enable Google sign-in.",
            12f,
            "#B9C9E2"
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(10), dp(4), dp(8))
            contentDescription = "Google sign-in status"
        }
        welcomeCard.addView(loginMessage)
        welcomeCard.addView(button("View Google sign-in setup", "#14294A", "#72DFFF", 13f) {
            showGoogleSetupInstructions()
        }, LinearLayout.LayoutParams(-1, dp(42)))
        content.addView(welcomeCard, LinearLayout.LayoutParams(-1, -2))

        content.addView(text("OR", 13f, "#46DFFF", true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(15), 0, dp(15))
        })
        content.addView(button("◉   Continue as Guest", "#0A1D48", "#F2F7FF", 16f) {
            enterGuestMode()
        }, LinearLayout.LayoutParams(-1, dp(64)))
        content.addView(text("Use local chats, saved notes, supported phone actions and timers without an account. Online Gemini and document/image AI still require internet and your API key.", 12f, "#B8CBE5").apply {
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(10), dp(6), dp(12))
        })

        val security = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(13), dp(16), dp(13))
            background = rounded("#0C1731", 18).apply { setStroke(dp(1), hex("#324B8D")) }
        }
        security.addView(text("◇", 26f, "#36E2FF", true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(46), dp(48)))
        security.addView(text("Local chats and notes stay on this device. AI requests go to Google Gemini when you choose to use them.", 12f, "#D5E3F8").apply {
            setPadding(dp(9), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(security, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        content.addView(text("RJ AI v2.4", 12f, "#8BA5C8").apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, dp(8))
        })
        scroll.addView(content)
        rootFrame.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        setContentView(rootFrame)
    }

    private fun enterGuestMode() {
        if (!preferences.edit().putBoolean(GUEST_MODE_KEY, true).commit()) {
            Toast.makeText(this, "Couldn't save guest mode on this device.", Toast.LENGTH_LONG).show()
            return
        }
        launchAssistantUi()
    }

    private fun initializeFirebaseAuth() {
        val app = FirebaseApp.initializeApp(this) ?: return
        firebaseAuth = FirebaseAuth.getInstance(app)
    }

    private fun hasGoogleSignInConfiguration(): Boolean =
        firebaseAuth != null && resources.getIdentifier("default_web_client_id", "string", packageName) != 0

    private fun signInWithGoogle() {
        val auth = firebaseAuth
        val webClientIdResource = resources.getIdentifier("default_web_client_id", "string", packageName)
        if (auth == null || webClientIdResource == 0) {
            loginMessage?.text = "Firebase isn't configured in this build. Follow the setup steps below."
            showGoogleSetupInstructions()
            return
        }
        if (googleSignInInProgress) return

        googleSignInInProgress = true
        loginMessage?.text = "Opening Google account selection…"
        lifecycleScope.launch {
            try {
                val googleOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(getString(webClientIdResource))
                    .setAutoSelectEnabled(false)
                    .build()
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleOption)
                    .build()
                val credential = CredentialManager.create(this@RjAiActivity)
                    .getCredential(this@RjAiActivity, request)
                    .credential
                if (credential !is CustomCredential ||
                    credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    googleSignInInProgress = false
                    loginMessage?.text = "Google returned an unsupported sign-in credential. Try again."
                    return@launch
                }

                val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                val firebaseCredential = GoogleAuthProvider.getCredential(idToken, null)
                auth.signInWithCredential(firebaseCredential).addOnCompleteListener(this@RjAiActivity) { task ->
                    googleSignInInProgress = false
                    val user = auth.currentUser
                    if (task.isSuccessful && user != null) {
                        val editor = preferences.edit().putBoolean(GUEST_MODE_KEY, false)
                        user.displayName?.let { editor.putString(PROFILE_NAME_KEY, it) }
                        if (editor.commit()) {
                            profileName = user.displayName ?: profileName
                            launchAssistantUi()
                        } else {
                            auth.signOut()
                            loginMessage?.text = "Sign-in succeeded, but the session couldn't be saved locally. Please try again."
                        }
                    } else {
                        loginMessage?.text = task.exception?.localizedMessage
                            ?: "Google sign-in failed. Check Firebase Authentication setup and try again."
                    }
                }
            } catch (_: GetCredentialCancellationException) {
                googleSignInInProgress = false
                loginMessage?.text = "Sign-in cancelled. You can try again or continue as Guest."
            } catch (error: GetCredentialException) {
                googleSignInInProgress = false
                loginMessage?.text = "Google account selection failed: ${error.message ?: "check Google Play services and try again."}"
            } catch (error: GoogleIdTokenParsingException) {
                googleSignInInProgress = false
                loginMessage?.text = "Google returned an invalid sign-in token: ${error.message ?: "try again."}"
            }
        }
    }

    private fun launchAssistantUi() {
        if (assistantUiReady) return
        buildUi()
        restoreChatHistory()
    }

    private fun logoutGuest() {
        val signedInUser = firebaseAuth?.currentUser
        AlertDialog.Builder(this)
            .setTitle(if (signedInUser != null) "Sign out?" else "Leave guest mode?")
            .setMessage(
                if (signedInUser != null) {
                    "Sign out ${signedInUser.email ?: "of your Google account"}? Local chats and notes will remain on this device."
                } else {
                    "Your locally saved chats and notes will stay on this device. This only returns to the welcome screen."
                }
            )
            .setNegativeButton("Stay", null)
            .setPositiveButton("Continue") { _, _ ->
                if (!preferences.edit().putBoolean(GUEST_MODE_KEY, false).commit()) {
                    status.text = "Couldn't change account mode."
                } else {
                    firebaseAuth?.signOut()
                    assistantUiReady = false
                    showLoginScreen()
                }
            }
            .show()
    }

    private fun showGoogleSetupInstructions() {
        AlertDialog.Builder(this)
            .setTitle("Google sign-in setup required")
            .setMessage(
                    "To turn on real Google sign-in:\n\n" +
                        "1. Create a Firebase project at console.firebase.google.com.\n" +
                        "2. Add an Android app with package name com.example.phoneai.\n" +
                        "3. Add the SHA-1 and SHA-256 fingerprints for the APK signing key in Project settings → Your apps.\n" +
                        "4. Open Authentication → Sign-in method and enable Google.\n" +
                        "5. Download google-services.json and place it at the project path app/google-services.json.\n" +
                        "6. Rebuild and install the APK signed with the matching key.\n\n" +
                        "For a GitHub Actions build, add the JSON file contents as the repository Actions secret GOOGLE_SERVICES_JSON. Never add service-account keys or private OAuth secrets to the Android app or public repository."
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun addAnimatedBackground() {
        val colors = listOf(
            Triple("#155CFF", 260, Gravity.TOP or Gravity.END),
            Triple("#7B26FF", 320, Gravity.BOTTOM or Gravity.START)
        )
        colors.forEachIndexed { index, (color, size, gravity) ->
            val orb = View(this).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(hex(color), hex("#050814"))
                ).apply { shape = GradientDrawable.OVAL }
                alpha = 0.16f
                isClickable = false
            }
            rootFrame.addView(
                orb,
                FrameLayout.LayoutParams(dp(size), dp(size), gravity).apply {
                    val margin = dp(-70)
                    setMargins(margin, margin, margin, margin)
                }
            )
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
                if (visible && !isFinishing && !isDestroyed) {
                    orb.animate()
                        .translationX(if (index == 0) dp(20).toFloat() else -dp(22).toFloat())
                        .translationY(if (index == 0) -dp(28).toFloat() else dp(30).toFloat())
                        .alpha(0.18f)
                        .setDuration(5600L + index * 700L)
                        .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
                        .withEndAction { if (visible && !isFinishing && !isDestroyed) animateBackgroundOrb(orb, index) }
                        .start()
                }
            }
            .start()
    }

    private fun selectChats() {
        welcome.visibility = if (chatHistory.isEmpty()) View.VISIBLE else View.GONE
        messages.visibility = if (chatHistory.isEmpty()) View.GONE else View.VISIBLE
        if (welcome.parent !== page || messages.parent !== page) showChatPage()
        status.text = if (chatHistory.isEmpty()) "Start a new chat by typing below." else ""
        if (chatHistory.isNotEmpty()) scroller.post { scroller.fullScroll(View.FOCUS_DOWN) }
    }

    private fun showChatPage() {
        page.removeAllViews()
        page.addView(welcome)
        page.addView(messages)
    }

    private fun buildTopBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(12), dp(18), dp(14))
            setBackgroundColor(Color.TRANSPARENT)
        }
        bar.addView(button("☰", "#101B30", "#72DFFF", 19f) {
            openNavigationDrawer()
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
        heading.addView(text("RJ AI", 17f, "#F2F6FF", true))
        networkStatusView = text("", 8f, "#68DFFF", true).apply {
            letterSpacing = 0.1f
            setPadding(0, dp(2), 0, 0)
        }
        networkStatusView?.let { heading.addView(it) }
        updateNetworkStatus()
        bar.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        animateEntrance(heading, 45L)
        handsFreeButton = button("◉  Hello RJ", "#112442", "#69DFFF", 12f) { toggleHandsFree() }
        bar.addView(handsFreeButton, LinearLayout.LayoutParams(-2, dp(40)).apply { rightMargin = dp(8) })
        bar.addView(button("⚙", "#101B30", "#72DFFF", 20f) { selectTab(HomeTab.SETTINGS) }, LinearLayout.LayoutParams(dp(40), dp(40)))
        animateEntrance(bar)
        return bar
    }

    private fun buildHome(): LinearLayout {
        homeAnimationIndex = 0
        val home = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(24))
        }
        home.gravity = Gravity.CENTER_HORIZONTAL
        home.addView(text("PERSONAL AI PHONE OPERATOR", 10f, "#66D9FF", true).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.16f
            setPadding(0, dp(10), 0, 0)
        })
        coreOrb = AiCoreView(this)
        home.addView(coreOrb, LinearLayout.LayoutParams(-1, dp(240)))
        home.addView(text("Hello! I'm RJ.", 25f, "#F2F6FF", true).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(8))
        })
        home.addView(text("Your Phone. Your Intelligence. Your RJ.", 13f, "#A9B8D5").apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(6))
        })
        home.addView(text(
            "Namaste! Main RJ hoon. Bataiye, aaj main aapki kya help kar sakta hoon?",
            12f, "#A9B8D5"
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(6), 0, dp(6), dp(6))
        })
        home.addView(text(greetingForTime(), 12f, "#9CAACA").apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(12))
        })
        home.addView(button("◉    Tap to speak", "#10244A", "#78DEFF", 14f) {
            quickVoice()
        }, LinearLayout.LayoutParams(dp(210), dp(46)))
        home.addView(text("QUICK COMMANDS", 10f, "#66D9FF", true).apply {
            letterSpacing = 0.12f
            setPadding(0, dp(20), 0, dp(9))
        })
        val firstRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        firstRow.addView(action("▦", "Apps", "Open installed apps") { showInstalledApps() },
            LinearLayout.LayoutParams(0, dp(106), 1f))
        firstRow.addView(gap(dp(8)))
        firstRow.addView(action("⌕", "Research", "Search the web") { startWebSearch() },
            LinearLayout.LayoutParams(0, dp(106), 1f))
        home.addView(firstRow)
        val secondRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        secondRow.addView(action("◷", "Study timer", "Set a focus timer") { setTimer() },
            LinearLayout.LayoutParams(0, dp(106), 1f))
        secondRow.addView(gap(dp(8)))
        secondRow.addView(action("▧", "Ask with photo", "Analyze a picture") {
            pickImage()
        }, LinearLayout.LayoutParams(0, dp(106), 1f))
        home.addView(secondRow)
        val thirdRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        thirdRow.addView(action("▤", "Documents", "Ask about PDF or TXT") { pickDocument() },
            LinearLayout.LayoutParams(0, dp(106), 1f))
        thirdRow.addView(gap(dp(8)))
        thirdRow.addView(action("✎", "Study Mode", "Class 11 PCM + CS") { selectTab(HomeTab.STUDY) },
            LinearLayout.LayoutParams(0, dp(106), 1f))
        home.addView(thirdRow)
        home.addView(text("Enable hands-free mode and say “Hello RJ” to wake me.", 11f, "#8190AD").apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        })
        return home
    }

    private fun greetingForTime(): String {
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val greeting = when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Namaste"
        }
        return "$greeting, ${profileName.ifBlank { "Friend" }}. What should we do?"
    }

    private fun showActions() {
        val panel = pagePanel()
        panel.addView(text("ACTION CENTER", 11f, "#69DFFF", true).apply { letterSpacing = 0.12f })
        panel.addView(text("Plan supported phone actions before launching them. Sensitive actions always open a review step.", 14f, "#CDD9EF").apply {
            setPadding(0, dp(7), 0, dp(12))
        })
        actionStatus = text("Ready. Type a command below, then preview it.", 12f, "#88A0C3").apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded("#101A2D", 14).apply { setStroke(dp(1), hex("#27436A")) }
        }
        panel.addView(actionStatus)
        panel.addView(button("Preview command in message box", "#152C50", "#74DEFF", 14f) {
            val plan = ActionPlanner.parse(composer.text.toString())
            if (plan == null) {
                actionStatus?.text = "No supported command found. Try “Open YouTube and set a 20-minute timer”."
            } else {
                actionStatus?.text = plan.summary()
                confirmAndExecutePlan(plan)
            }
        }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(12) })
        panel.addView(text("QUICK ACTIONS", 11f, "#69DFFF", true).apply {
            letterSpacing = 0.12f
            setPadding(0, dp(20), 0, dp(8))
        })
        listOf(
            Triple("▦", "Installed apps", "Choose an app to open") to { showInstalledApps() },
            Triple("⚙", "Android Settings", "Open device settings") to { openAndroidSettings() },
            Triple("⌕", "Web search", "Open browser search") to { startWebSearch() },
            Triple("◷", "25-minute timer", "Open the clock app") to { setTimer() },
            Triple("▧", "Camera", "Open the camera app") to { openCamera() },
            Triple("⌖", "Maps", "Open a maps app") to { openMaps() }
        ).forEach { (item, onClick) ->
            val (icon, title, caption) = item
            panel.addView(action(icon, title, caption, onClick), LinearLayout.LayoutParams(-1, dp(90)).apply {
                bottomMargin = dp(7)
            })
        }
        panel.addView(text("Try: “Open YouTube and search Class 11 thermodynamics, then set a 45-minute timer.”", 12f, "#94A6C4").apply {
            setPadding(dp(3), dp(8), dp(3), 0)
        })
        setPageContent(panel)
    }

    private fun showStudy() {
        val panel = pagePanel()
        panel.addView(text("CLASS 11 STUDY MODE", 11f, "#69DFFF", true).apply { letterSpacing = 0.12f })
        panel.addView(text("PCM + Computer Science. Choose a subject and ask RJ for notes, practice, or revision.", 14f, "#CDD9EF").apply {
            setPadding(0, dp(7), 0, dp(11))
        })
        panel.addView(button("Board / syllabus: $studyBoard  ▾", "#101A2D", "#70DFFF", 13f) {
            val boards = arrayOf("CBSE", "ISC", "State board", "Other / not sure")
            AlertDialog.Builder(this)
                .setTitle("Choose board context")
                .setItems(boards) { _, selected ->
                    studyBoard = boards[selected]
                    showStudy()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }, LinearLayout.LayoutParams(-1, dp(44)).apply { bottomMargin = dp(8) })
        val topic = EditText(this).apply {
            hint = "Chapter or topic (optional)"
            setSingleLine(true)
            setText(studyTopic)
            setTextColor(hex("#F2F6FF"))
            setHintTextColor(hex("#8592AD"))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded("#101A2D", 14).apply { setStroke(dp(1), hex("#27436A")) }
        }
        panel.addView(topic, LinearLayout.LayoutParams(-1, dp(48)))
        val subjects = listOf("Physics", "Chemistry", "Mathematics", "Computer Science")
        val subjectRows = listOf(subjects.take(2), subjects.drop(2))
        subjectRows.forEach { rowSubjects ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(8), 0, 0)
            }
            rowSubjects.forEachIndexed { index, subject ->
                if (index > 0) row.addView(gap(dp(8)))
                row.addView(button(subject, if (selectedStudySubject == subject) "#173657" else "#101A2D",
                    if (selectedStudySubject == subject) "#71DEFF" else "#C7D3E8", 12f) {
                    studyTopic = topic.text.toString()
                    selectedStudySubject = subject
                    showStudy()
                }, LinearLayout.LayoutParams(0, dp(44), 1f))
            }
            panel.addView(row)
        }
        panel.addView(text("LEARNING TOOLS", 11f, "#69DFFF", true).apply {
            letterSpacing = 0.12f
            setPadding(0, dp(18), 0, dp(8))
        })
        val tools = listOf(
            "Chapter notes" to "Create clear chapter-wise notes",
            "Formula sheet & derivations" to "List key formulas and explain derivations",
            "Solve a numerical" to "Guide me through a numerical step by step",
            "Practice questions" to "Create practice questions with answers",
            "Mock test" to "Create a timed mock test and answer key",
            "Revision planner" to "Build a practical revision plan",
            "Review weak topics" to "Help me identify weak topics through a short self-check"
        )
        tools.forEach { (title, description) ->
            panel.addView(action("✦", title, description) {
                val selectedTopic = topic.text.toString().trim().ifBlank { "ask me which chapter" }
                studyTopic = topic.text.toString()
                sendStudyPrompt(selectedStudySubject, selectedTopic, title)
            }, LinearLayout.LayoutParams(-1, dp(90)).apply { bottomMargin = dp(7) })
        }
        panel.addView(text("AI-generated study help needs internet and your Gemini API key. Saved notes and chat history are available offline. RJ does not yet track test scores automatically.", 12f, "#94A6C4").apply {
            setPadding(dp(2), dp(9), dp(2), 0)
        })
        setPageContent(panel)
    }

    private fun sendStudyPrompt(subject: String, topic: String, task: String) {
        val prompt = "I am studying Class 11 $subject ($studyBoard context). Topic: $topic. " +
            "Please help with: $task. Explain in simple language, ask a clarifying question if the topic is unclear, " +
            "and do not invent facts or syllabus details."
        composer.setText(prompt)
        composer.setSelection(composer.text.length)
        selectTab(HomeTab.CHAT)
        sendMessage()
    }

    private fun showSettings() {
        val panel = pagePanel()
        panel.addView(text("SETTINGS & PRIVACY", 11f, "#69DFFF", true).apply { letterSpacing = 0.12f })
        panel.addView(text("RJ AI · Your Phone. Your Intelligence. Your RJ.", 15f, "#E4ECFB", true).apply {
            setPadding(0, dp(8), 0, dp(16))
        })
        panel.addView(action("◉", "Profile and Account", accountDescription()) {
            AlertDialog.Builder(this)
                .setTitle("Account")
                .setMessage("${accountDescription()}. Local chats and notes remain on this device.")
                .setPositiveButton(if (firebaseAuth?.currentUser != null) "Sign out" else "Google setup") { _, _ ->
                    if (firebaseAuth?.currentUser != null) logoutGuest() else showGoogleSetupInstructions()
                }
                .setNegativeButton("Close", null)
                .show()
        }, LinearLayout.LayoutParams(-1, dp(90)).apply { bottomMargin = dp(8) })
        panel.addView(action("⇄", "Google Sign-In", if (firebaseAuth?.currentUser != null) "Switch account or sign out" else "Set up Firebase to enable sign-in") {
            if (firebaseAuth?.currentUser != null) logoutGuest() else showGoogleSetupInstructions()
        }, LinearLayout.LayoutParams(-1, dp(90)).apply { bottomMargin = dp(8) })
        panel.addView(action("◉", "Profile and Gemini API key", "Edit profile or change the encrypted local key") {
            showSettingsDialog()
        }, LinearLayout.LayoutParams(-1, dp(90)).apply { bottomMargin = dp(8) })
        panel.addView(action("◷", "Conversation history", "${chatSessions.count { it.messages.isNotEmpty() }} chats saved on this device") {
            showChatHistory()
        }, LinearLayout.LayoutParams(-1, dp(90)).apply { bottomMargin = dp(8) })
        panel.addView(action("♫", "Voice and speech", currentVoiceLabel()) { showVoicePicker() },
            LinearLayout.LayoutParams(-1, dp(90)).apply { bottomMargin = dp(8) })
        panel.addView(action("◇", "Memory privacy", if (memoryEnabled) "Approved notes may be used when relevant" else "Memory context is off") {
            selectTab(HomeTab.MEMORY)
        }, LinearLayout.LayoutParams(-1, dp(90)).apply { bottomMargin = dp(14) })
        panel.addView(text("Google sign-in uses Firebase Authentication when a project config is supplied. No password is stored by RJ AI.", 12f, "#94A6C4"))
        panel.addView(text("Offline: saved chats, notes, app/settings shortcuts, and Android timer handoff. Online: Gemini replies, images/documents, web search, and generated study help.", 12f, "#94A6C4").apply {
            setPadding(0, dp(12), 0, 0)
        })
        panel.addView(action("↪", "Logout / leave Guest Mode", "Returns to Welcome Back; local data is kept") {
            logoutGuest()
        }, LinearLayout.LayoutParams(-1, dp(90)).apply { topMargin = dp(14) })
        setPageContent(panel)
    }

    private fun showAbout() {
        val panel = pagePanel()
        panel.gravity = Gravity.CENTER_HORIZONTAL
        panel.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_rj_brand)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "RJ AI robot logo"
        }, LinearLayout.LayoutParams(dp(190), dp(190)))
        panel.addView(text("RJ AI", 28f, "#F3F8FF", true).apply { gravity = Gravity.CENTER })
        panel.addView(text("Your Phone. Your Intelligence. Your RJ.", 14f, "#70E3FF", true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(18))
        })
        panel.addView(action("✦", "Personal AI Phone Assistant", "RJ AI · version 2.4") {}, LinearLayout.LayoutParams(-1, dp(90)))
        panel.addView(text("This app can prepare supported Android actions and uses Google Gemini for online answers when you configure your own API key. Phone actions are handed to Android; RJ cannot verify what another app completes.", 13f, "#D1DEF2").apply {
            setPadding(dp(6), dp(16), dp(6), 0)
        })
        panel.addView(text(if (hasGoogleSignInConfiguration()) "Firebase Google sign-in is configured for this build." else "Firebase Google sign-in needs the app owner's project configuration.", 12f, "#AFC7E4").apply {
            setPadding(dp(6), dp(12), dp(6), 0)
        })
        setPageContent(panel)
    }

    private fun pagePanel() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(4), dp(10), dp(4), dp(18))
    }

    private fun accountDescription(): String {
        val user = firebaseAuth?.currentUser
        return when {
            user != null -> "Signed in as ${user.displayName ?: user.email ?: "Google account"}"
            preferences.getBoolean(GUEST_MODE_KEY, false) -> "Guest Mode · local data remains on this device"
            else -> "Not signed in"
        }
    }

    private fun setPageContent(content: View) {
        page.removeAllViews()
        page.addView(content)
        scroller.smoothScrollTo(0, 0)
    }

    private fun updateMemoryPreference(button: android.widget.CompoundButton, enabled: Boolean) {
        if (!preferences.edit().putBoolean(MEMORY_ENABLED_KEY, enabled).commit()) {
            button.setOnCheckedChangeListener(null)
            button.isChecked = memoryEnabled
            button.setOnCheckedChangeListener { _, retryChecked ->
                updateMemoryPreference(button, retryChecked)
            }
            status.text = "Couldn't save the memory privacy setting."
            return
        }
        memoryEnabled = enabled
        status.text = if (enabled) "Approved notes may be sent with online AI requests when relevant." else "Memory context is off; saved notes remain on this phone."
    }

    private fun showMemory() {
        val panel = pagePanel()
        panel.addView(text("PERSONAL MEMORY", 11f, "#69DFFF", true).apply { letterSpacing = 0.12f })
        panel.addView(text("Only details you type here are saved. They stay in local SQLite on this phone.", 13f, "#A9B8D5").apply {
            setPadding(0, dp(7), 0, dp(8))
        })
        val memorySwitch = Switch(this).apply {
            text = "Use approved memories in AI replies"
            setTextColor(hex("#E3ECFF"))
            isChecked = memoryEnabled
        }
        memorySwitch.setOnCheckedChangeListener { button, checked ->
            if (!preferences.edit().putBoolean(MEMORY_ENABLED_KEY, checked).commit()) {
                button.setOnCheckedChangeListener(null)
                button.isChecked = memoryEnabled
                button.setOnCheckedChangeListener { _, retryChecked ->
                    updateMemoryPreference(button, retryChecked)
                }
                status.text = "Couldn't save the memory privacy setting."
            } else {
                memoryEnabled = checked
                status.text = if (checked) "Approved notes may be sent with online AI requests when relevant." else "Memory context is off; saved notes remain on this phone."
            }
        }
        panel.addView(memorySwitch, LinearLayout.LayoutParams(-1, dp(54)))
        val input = EditText(this).apply {
            hint = "One approved preference or study note per line"
            setTextColor(hex("#F2F6FF"))
            setHintTextColor(hex("#8592AD"))
            setText(personalMemory.readAll().joinToString("\n"))
            minLines = 6
            gravity = Gravity.TOP
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded("#101A2D", 14).apply { setStroke(dp(1), hex("#27436A")) }
        }
        panel.addView(input, LinearLayout.LayoutParams(-1, dp(170)).apply { topMargin = dp(8) })
        panel.addView(button("Save approved notes", "#152C50", "#74DEFF", 14f) {
            try {
                personalMemory.replaceAll(input.text.toString().lines())
                status.text = "Saved ${personalMemory.readAll().size} notes on this phone."
            } catch (error: Exception) {
                status.text = "Couldn't save memory: ${error.message ?: "storage error"}"
            }
        }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(10) })
        panel.addView(button("Delete all saved memory", "#301423", "#FF9BB2", 14f) {
            AlertDialog.Builder(this)
                .setTitle("Delete all personal memory?")
                .setMessage("This permanently removes the saved notes from this device.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete") { _, _ ->
                    personalMemory.clear()
                    input.text.clear()
                    status.text = "Personal memory deleted from this device."
                }
                .show()
        }, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(8) })
        panel.addView(text("Saved chats remain available offline from the history drawer. Turning memory off prevents notes from being added to AI prompts; it does not delete them.", 12f, "#94A6C4").apply {
            setPadding(0, dp(14), 0, 0)
        })
        setPageContent(panel)
    }

    private fun showInstalledApps() {
        val apps = packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).distinctBy { it.activityInfo.packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase(Locale.ROOT) }
        if (apps.isEmpty()) {
            status.text = "No launchable apps were found."
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Open an application")
            .setItems(apps.map { it.loadLabel(packageManager).toString() }.toTypedArray()) { _, index ->
                try {
                    val launch = packageManager.getLaunchIntentForPackage(apps[index].activityInfo.packageName)
                    if (launch != null) {
                        startActivity(launch)
                        status.text = "Opened ${apps[index].loadLabel(packageManager)}."
                    } else {
                        status.text = "Could not open that app."
                    }
                } catch (_: ActivityNotFoundException) {
                    status.text = "That app is no longer available."
                } catch (_: SecurityException) {
                    status.text = "Android did not allow opening that app."
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun startWebSearch() {
        val query = composer.text.toString().trim()
        if (query.isBlank()) {
            composer.hint = "Type a web search, then tap Research"
            composer.requestFocus()
            return
        }
        if (!hasValidatedInternet()) {
            status.text = "No validated internet connection. Search needs internet; saved chats and local actions remain available."
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}")))
            status.text = "Opened live Google results in your browser. RJ AI does not fetch or summarize those pages in-app."
        } catch (_: ActivityNotFoundException) {
            status.text = "No browser is available on this phone."
        }
    }

    private fun hasValidatedInternet(): Boolean {
        val connectivity = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = connectivity.activeNetwork ?: return false
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun updateNetworkStatus() {
        val online = hasValidatedInternet()
        networkStatusView?.apply {
            text = if (online) "● ONLINE" else "● OFFLINE · LOCAL TOOLS"
            setTextColor(hex(if (online) "#68DFFF" else "#FFC56E"))
        }
    }

    private fun openAndroidSettings() {
        try {
            startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
            status.text = "Opened Android Settings."
        } catch (_: ActivityNotFoundException) {
            status.text = "Android Settings could not be opened."
        }
    }

    private fun openCamera() {
        try {
            startActivity(Intent("android.media.action.IMAGE_CAPTURE"))
        } catch (_: ActivityNotFoundException) {
            status.text = "No camera app is available."
        }
    }

    private fun openMaps() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=")))
        } catch (_: ActivityNotFoundException) {
            status.text = "No maps app is available."
        }
    }

    private fun setTimer() {
        try {
            startActivity(Intent(android.provider.AlarmClock.ACTION_SET_TIMER)
                .putExtra(android.provider.AlarmClock.EXTRA_LENGTH, 25 * 60)
                .putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, "RJ AI Study Session")
                .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, false))
        } catch (_: ActivityNotFoundException) {
            status.text = "No clock app supports setting a timer."
        }
    }

    private fun sendSuggestedPrompt(prompt: String) {
        selectTab(HomeTab.CHAT)
        composer.setText(prompt)
        composer.setSelection(composer.text.length)
    }

    private fun buildNavigationDrawer(): View {
        val overlay = FrameLayout(this).apply {
            id = DRAWER_OVERLAY_ID
            visibility = View.GONE
            setBackgroundColor(0x66000000)
        }
        navigationOverlay = overlay
        overlay.setOnClickListener { closeNavigationDrawer() }
        val drawer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(12))
            background = rounded("#091020", 0)
            isClickable = true
        }
        drawer.setOnClickListener { }
        navigationDrawer = drawer
        val drawerWidth = min(dp(320), (resources.displayMetrics.widthPixels * 0.84f).toInt())
        overlay.addView(drawer, FrameLayout.LayoutParams(drawerWidth, -1, Gravity.START))
        val heading = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }
        heading.addView(text("RJ AI  •  v2.4", 19f, "#F2F6FF", true), LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(button("×", "#142039", "#9BAAC5", 22f) {
            closeNavigationDrawer()
        }, LinearLayout.LayoutParams(dp(38), dp(38)))
        drawer.addView(heading)
        drawer.addView(text("Your Phone. Your Intelligence. Your RJ.", 11f, "#70DFFF").apply {
            setPadding(0, dp(4), 0, dp(14))
        })
        drawer.addView(text("NAVIGATION", 10f, "#71DFFF", true).apply {
            letterSpacing = 0.12f
            setPadding(dp(3), dp(5), 0, dp(7))
        })
        drawerItems = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listOf(
            Triple("⌂", "Home", HomeTab.HOME),
            Triple("▤", "Chat", HomeTab.CHAT),
            Triple("✦", "Actions", HomeTab.ACTIONS),
            Triple("✎", "Study", HomeTab.STUDY),
            Triple("◇", "Memory", HomeTab.MEMORY),
            Triple("⚙", "Settings", HomeTab.SETTINGS),
            Triple("ⓘ", "About RJ AI", HomeTab.ABOUT)
        ).forEach { (icon, label, tab) ->
            drawerItems.addView(drawerNavigationItem(icon, label, tab), LinearLayout.LayoutParams(-1, dp(48)).apply {
                bottomMargin = dp(4)
            })
        }
        drawer.addView(drawerItems)
        drawer.addView(button("＋   New chat", "#10294B", "#73DCFF", 14f) {
            startNewChat()
            closeNavigationDrawer()
            composer.requestFocus()
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10); bottomMargin = dp(16) })
        drawer.addView(text("RECENT CHATS", 11f, "#71DFFF", true).apply {
            letterSpacing = 0.08f
            setPadding(dp(4), 0, 0, dp(8))
        })
        val listScroll = ScrollView(this)
        historyItems = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listScroll.addView(historyItems)
        drawer.addView(listScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        refreshHistoryDrawer()
        updateDrawerSelection()
        return overlay
    }

    private fun drawerNavigationItem(icon: String, label: String, tab: HomeTab): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13), 0, dp(10), 0)
            background = rounded(if (tab == currentTab) "#153050" else "#0D1729", 14).apply {
                setStroke(dp(1), hex(if (tab == currentTab) "#287BB0" else "#14223A"))
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { selectTab(tab) }
            addView(text(icon, 19f, "#6ADFFF", true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(34), -1))
            addView(text(label, 15f, if (tab == currentTab) "#FFFFFF" else "#D6E3F8", true).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, -1, 1f))
        }

    private fun updateDrawerSelection() {
        if (!::drawerItems.isInitialized) return
        val tabs = listOf(HomeTab.HOME, HomeTab.CHAT, HomeTab.ACTIONS, HomeTab.STUDY, HomeTab.MEMORY, HomeTab.SETTINGS, HomeTab.ABOUT)
        tabs.forEachIndexed { index, tab ->
            val item = drawerItems.getChildAt(index) as? LinearLayout ?: return@forEachIndexed
            item.background = rounded(if (tab == currentTab) "#153050" else "#0D1729", 14).apply {
                setStroke(dp(1), hex(if (tab == currentTab) "#287BB0" else "#14223A"))
            }
            (item.getChildAt(1) as? TextView)?.setTextColor(hex(if (tab == currentTab) "#FFFFFF" else "#D6E3F8"))
        }
    }

    private fun openNavigationDrawer() {
        if (navigationDrawerOpen) return
        refreshHistoryDrawer()
        updateDrawerSelection()
        navigationDrawerOpen = true
        navigationOverlay.visibility = View.VISIBLE
        navigationOverlay.alpha = 0f
        navigationDrawer.translationX = -dp(320).toFloat()
        navigationOverlay.animate().alpha(1f).setDuration(180L).start()
        navigationDrawer.animate().translationX(0f).setDuration(220L)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    private fun closeNavigationDrawer() {
        if (!::navigationOverlay.isInitialized || !navigationDrawerOpen) return
        navigationDrawerOpen = false
        navigationOverlay.animate().alpha(0f).setDuration(160L).withEndAction {
            if (!navigationDrawerOpen) navigationOverlay.visibility = View.GONE
        }.start()
        navigationDrawer.animate()
            .translationX(-navigationDrawer.width.toFloat())
            .setDuration(180L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    @Deprecated("Use system back dispatcher in newer Android versions")
    override fun onBackPressed() {
        if (navigationDrawerOpen) {
            closeNavigationDrawer()
            return
        }
        if (currentTab != HomeTab.HOME) {
            selectTab(HomeTab.HOME)
            return
        }
        super.onBackPressed()
    }

    private fun refreshHistoryDrawer() {
        if (!::historyItems.isInitialized) return
        historyItems.removeAllViews()
        val savedChats = chatSessions.filter { it.messages.isNotEmpty() }.asReversed()
        if (savedChats.isEmpty()) {
            historyItems.addView(text("Your chats will show up here.", 13f, "#8999B6").apply {
                setPadding(dp(5), dp(12), dp(5), dp(12))
            })
            return
        }
        savedChats.forEach { session ->
            val row = button("◷   ${session.title}", "#0D1729", "#DDE8FF", 14f) {
                closeNavigationDrawer()
                openChat(session.id)
            }
            row.gravity = Gravity.CENTER_VERTICAL
            row.maxLines = 2
            row.setPadding(dp(10), 0, dp(8), 0)
            row.setOnLongClickListener {
                showChatActions(session)
                true
            }
            historyItems.addView(row, LinearLayout.LayoutParams(-1, dp(48)))
        }
    }

    private fun showChatActions(session: ChatSession) {
        AlertDialog.Builder(this)
            .setTitle(session.title)
            .setItems(arrayOf("Rename conversation", "Delete conversation")) { _, choice ->
                when (choice) {
                    0 -> renameChat(session)
                    1 -> confirmDeleteChat(session)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun renameChat(session: ChatSession) {
        val name = EditText(this).apply {
            setText(session.title)
            setSingleLine(true)
            setTextColor(hex("#F2F6FF"))
            setHintTextColor(hex("#8592AD"))
            hint = "Conversation title"
        }
        AlertDialog.Builder(this)
            .setTitle("Rename conversation")
            .setView(name)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val value = name.text.toString().trim()
                if (value.isBlank()) {
                    status.text = "Conversation title cannot be empty."
                } else {
                    session.title = value.take(80)
                    persistChatHistory()
                    refreshHistoryDrawer()
                    status.text = "Conversation renamed."
                }
            }
            .show()
    }

    private fun confirmDeleteChat(session: ChatSession) {
        AlertDialog.Builder(this)
            .setTitle("Delete conversation?")
            .setMessage("“${session.title}” will be removed from this device.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                val wasOpen = activeChatId == session.id
                chatSessions.remove(session)
                if (!preferences.edit().putString(CHAT_HISTORY_KEY, serializeChatHistory()).commit()) {
                    chatSessions.add(session)
                    status.text = "Couldn't delete this conversation from storage."
                    return@setPositiveButton
                }
                if (wasOpen) startNewChat()
                refreshHistoryDrawer()
                status.text = "Conversation deleted."
            }
            .show()
    }

    private fun startNewChat() {
        currentTab = HomeTab.HOME
        updateDrawerSelection()
        activeChatId = null
        chatHistory = mutableListOf()
        showChatPage()
        messages.removeAllViews()
        welcome.visibility = View.VISIBLE
        messages.visibility = View.GONE
        status.text = ""
        clearAttachment()
        photoStatus.visibility = View.GONE
        composer.text.clear()
        scroller.smoothScrollTo(0, 0)
    }

    private fun openChat(id: String) {
        val session = chatSessions.firstOrNull { it.id == id } ?: return
        currentTab = HomeTab.CHAT
        updateDrawerSelection()
        showChatPage()
        activeChatId = session.id
        chatHistory = session.messages
        composer.text.clear()
        clearAttachment()
        welcome.visibility = View.GONE
        messages.visibility = View.VISIBLE
        messages.removeAllViews()
        chatHistory.forEachIndexed { index, entry ->
            try {
                addMessage(
                    entry.text,
                    entry.fromUser,
                    entry.hasPhoto,
                    persist = false,
                    attachmentLabel = entry.attachmentLabel
                )
            } catch (error: Exception) {
                Log.e(TAG, "Failed to render saved message $index in conversation ${session.id}", error)
                try {
                    addMessage("This saved message couldn't be displayed. The rest of the conversation is available.", false, persist = false)
                } catch (renderError: Exception) {
                    Log.e(TAG, "Failed to render recovery notice for saved message $index", renderError)
                }
            }
        }
        status.text = ""
    }

    private fun buildComposer(): View {
        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(9), dp(14), dp(10))
            setBackgroundColor(hex("#080E1D"))
            elevation = dp(8).toFloat()
        }
        photoStatus = text("", 12f, "#68DFFF", true).apply { visibility = View.GONE }
        shell.addView(photoStatus)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded("#111A2C", 22).apply { setStroke(dp(1), hex("#314B76")) }
            setPadding(dp(6), dp(5), dp(6), dp(5))
        }
        row.addView(button("+", "#14294A", "#72DFFF", 22f) {
            AlertDialog.Builder(this)
                .setTitle("Add to RJ")
                .setItems(arrayOf("Photo or image", "PDF or text document")) { _, choice ->
                    if (choice == 0) pickImage() else pickDocument()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }, LinearLayout.LayoutParams(dp(41), dp(41)))
        composer = EditText(this).apply {
            hint = "Message RJ AI..."
            textSize = 15f
            setTextColor(hex("#F2F6FF"))
            setHintTextColor(hex("#899AB7"))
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
        row.addView(button("●", "#142039", "#72DFFF", 15f) { quickVoice() }, LinearLayout.LayoutParams(dp(37), dp(41)))
        row.addView(button("↑", "#1676C9", "#FFFFFF", 22f) { sendMessage() }, LinearLayout.LayoutParams(dp(41), dp(41)))
        shell.addView(row)
        status = text("", 11f, "#9CAACA").apply {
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
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded("#0D1729", 19).apply { setStroke(dp(1), hex("#27436A")) }
            isClickable = true
            isFocusable = true
            minimumHeight = dp(72)
            setOnClickListener { onClick() }
        }
        card.addView(text(icon, 19f, "#68DFFF", true).apply {
            gravity = Gravity.CENTER
            background = rounded("#14294A", 12)
        }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { rightMargin = dp(12) })
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        copy.addView(text(title, 14f, "#F2F6FF", true).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(-1, -2))
        copy.addView(text(subtitle, 12f, "#AFC7E4").apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(3), 0, 0)
        }, LinearLayout.LayoutParams(-1, -2))
        card.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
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

    private fun showSettingsDialog() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), dp(4))
        }
        val nameInput = EditText(this).apply {
            hint = "Your name"
            setSingleLine(true)
            setText(profileName)
        }
        panel.addView(text("PROFILE", 11f, "#92A5C3", true).apply { letterSpacing = 0.08f })
        panel.addView(nameInput)

        panel.addView(text("GEMINI API KEY", 11f, "#92A5C3", true).apply {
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
        panel.addView(text("Encrypted on this device; it stays saved until you change or clear it.", 12f, "#A0AEC5").apply {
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

        panel.addView(text("CHAT HISTORY", 11f, "#92A5C3", true).apply {
            letterSpacing = 0.08f
            setPadding(0, dp(7), 0, dp(7))
        })
        panel.addView(button("View saved conversation", "#EEF0FF", "#4E5BC8", 14f) {
            showChatHistory()
        }, LinearLayout.LayoutParams(-1, dp(44)))
        panel.addView(text("${chatSessions.count { it.messages.isNotEmpty() }} saved chats", 12f, "#A0AEC5").apply {
            setPadding(0, dp(5), 0, dp(7))
        })
        panel.addView(text("VOICE", 11f, "#92A5C3", true).apply {
            letterSpacing = 0.08f
            setPadding(0, dp(15), 0, dp(7))
        })
        panel.addView(button("Choose a free voice", "#EEF0FF", "#4E5BC8", 14f) {
            showVoicePicker()
        }, LinearLayout.LayoutParams(-1, dp(44)))
        panel.addView(text(currentVoiceLabel(), 12f, "#A0AEC5").apply {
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
        if (saved.length > MAX_CHAT_HISTORY_JSON_CHARS) {
            chatHistoryLoadError = true
            historyPersistenceBlocked = true
            Log.e(TAG, "Saved chat history exceeds safe parsing limit; preserving it without loading")
            return
        }
        try {
            if (saved.trimStart().startsWith("[")) {
                val oldEntries = parseChatEntries(JSONArray(saved))
                if (oldEntries.isNotEmpty()) {
                    chatSessions.add(ChatSession(UUID.randomUUID().toString(), titleFor(oldEntries), oldEntries))
                    persistChatHistory()
                }
            } else {
                val root = JSONObject(saved)
                val savedSessions = root.optJSONArray("sessions")
                if (savedSessions == null) {
                    chatHistoryLoadError = true
                    historyPersistenceBlocked = true
                    Log.e(TAG, "Saved history has no sessions array; preserving the unrecognized data")
                    return
                }
                for (index in 0 until savedSessions.length()) {
                    val item = savedSessions.optJSONObject(index)
                    if (item == null) {
                        chatHistoryLoadError = true
                        historyPersistenceBlocked = true
                        Log.w(TAG, "Preserving history because session $index is not a JSON object")
                        continue
                    }
                    try {
                        val entriesJson = item.optJSONArray("messages")
                        if (entriesJson == null) {
                            chatHistoryLoadError = true
                            historyPersistenceBlocked = true
                            Log.w(TAG, "Preserving history because session $index has no messages array")
                            continue
                        }
                        val entries = parseChatEntries(entriesJson)
                        if (entries.isNotEmpty()) {
                            val storedId = item.optString("id").takeIf(String::isNotBlank)
                            val id = storedId?.takeIf { candidate -> chatSessions.none { it.id == candidate } }
                                ?: UUID.randomUUID().toString()
                            val title = item.optString("title").take(80).ifBlank { titleFor(entries) }
                            chatSessions.add(ChatSession(id, title, entries))
                        }
                    } catch (error: Exception) {
                        chatHistoryLoadError = true
                        historyPersistenceBlocked = true
                        Log.e(TAG, "Skipping unreadable saved chat session at index $index", error)
                    }
                }
            }
        } catch (error: Exception) {
            chatHistoryLoadError = true
            historyPersistenceBlocked = true
            Log.e(TAG, "Saved chat history could not be parsed; preserving the stored data", error)
        }
    }

    private fun restoreChatHistory() {
        refreshHistoryDrawer()
        if (chatHistoryLoadError || recoveredChatMessages > 0) {
            status.text = "Some saved chat content was damaged. Other conversations are still available; see Android logs for details."
        }
    }

    private fun parseChatEntries(entries: JSONArray): MutableList<ChatEntry> {
        val parsed = mutableListOf<ChatEntry>()
        for (index in 0 until entries.length()) {
            val rawEntry = entries.opt(index)
            val entry = rawEntry as? JSONObject
            val messageText = entry?.opt("text") as? String
            val fromUserValue = entry?.opt("fromUser") as? Boolean
            if (messageText == null || fromUserValue == null) {
                recoveredChatMessages++
                Log.w(TAG, "Replacing malformed saved message at index $index with a visible recovery notice")
                parsed.add(ChatEntry("This saved message couldn't be read because its data is incomplete.", false, false))
                continue
            }
            parsed.add(
                ChatEntry(
                    text = messageText.take(MAX_SAVED_MESSAGE_CHARS),
                    fromUser = fromUserValue,
                    hasPhoto = entry.optBoolean("hasPhoto", false),
                    attachmentLabel = entry.optString("attachmentLabel").takeIf(String::isNotBlank)?.take(120)
                )
            )
        }
        return parsed
    }

    private fun titleFor(entries: List<ChatEntry>): String {
        val firstMessage = entries.firstOrNull { it.fromUser }?.text.orEmpty()
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (firstMessage.length > 36) "${firstMessage.take(33).trimEnd()}..." else firstMessage.ifBlank { "New chat" }
    }

    private fun persistChatHistory() {
        if (historyPersistenceBlocked) {
            if (::status.isInitialized) {
                status.text = "Saved history is damaged and was preserved unchanged. New messages can't be saved until it is recovered."
            }
            return
        }
        try {
            preferences.edit().putString(CHAT_HISTORY_KEY, serializeChatHistory()).apply()
        } catch (error: Exception) {
            Log.e(TAG, "Unable to serialize chat history; previous saved history remains intact", error)
            if (::status.isInitialized) status.text = "Couldn't save this chat. Older saved conversations were left unchanged."
            return
        }
        refreshHistoryDrawer()
    }

    private fun serializeChatHistory(): String {
        var remainingTextBudget = MAX_SAVED_HISTORY_CHARS
        val selectedMessages = mutableMapOf<String, List<ChatEntry>>()
        chatSessions.asReversed().asSequence()
            .filter { it.messages.isNotEmpty() }
            .take(MAX_SAVED_CHATS)
            .forEach { session ->
                val recentEntries = mutableListOf<ChatEntry>()
                for (entry in session.messages.asReversed().take(MAX_HISTORY_ENTRIES)) {
                    if (remainingTextBudget <= 0) break
                    val retainedText = entry.text.take(min(entry.text.length, min(MAX_SAVED_MESSAGE_CHARS, remainingTextBudget)))
                    if (retainedText.isEmpty() && entry.text.isNotEmpty()) break
                    recentEntries.add(entry.copy(text = retainedText))
                    remainingTextBudget -= retainedText.length
                }
                if (recentEntries.isNotEmpty()) selectedMessages[session.id] = recentEntries.asReversed()
            }
        val savedChats = chatSessions.filter { selectedMessages.containsKey(it.id) }
        val sessionsJson = JSONArray()
        savedChats.forEach { session ->
            val messagesJson = JSONArray()
            selectedMessages[session.id].orEmpty().forEach { entry ->
                messagesJson.put(
                    JSONObject()
                        .put("text", entry.text)
                        .put("fromUser", entry.fromUser)
                        .put("hasPhoto", entry.hasPhoto)
                        .put("attachmentLabel", entry.attachmentLabel)
                )
            }
            sessionsJson.put(
                JSONObject()
                    .put("id", session.id)
                    .put("title", session.title)
                    .put("messages", messagesJson)
            )
        }
        return JSONObject().put("sessions", sessionsJson).toString()
    }

    private fun toggleHandsFree() {
        if (handsFreeEnabled) {
            handsFreeEnabled = false
            waitingForCommand = false
            stopRecognizer()
            waitingForCommand = false
            waitingForResponse = false
            waitingForSpeech = false
            handsFreeButton.text = "◉  Hello RJ"
            handsFreeButton.background = rounded("#112442", 20)
            handsFreeButton.setTextColor(hex("#69DFFF"))
            if (::coreOrb.isInitialized) coreOrb.setState(AiCoreView.State.IDLE)
            status.text = "Hands-free mode is off"
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "Speech recognition is not available on this phone"
            return
        }
        if (!hasAudioPermission()) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_AUDIO)
            status.text = "Allow microphone access to use Hello RJ"
            return
        }
        handsFreeEnabled = true
        waitingForCommand = false
        handsFreeButton.text = "● Listening"
        handsFreeButton.background = rounded("#123F5A", 20)
        handsFreeButton.setTextColor(hex("#6BE8FF"))
        status.text = "Say “Hello RJ” to wake me. Listening only while this app is open."
        if (::coreOrb.isInitialized) coreOrb.setState(AiCoreView.State.LISTENING)
        beginListening()
    }

    private fun quickVoice() {
        if (handsFreeEnabled) {
            if (waitingForSpeech) {
                waitingForSpeech = false
                tts?.stop()
                handler.removeCallbacks(restartListening)
                status.text = "Speech interrupted. Returning to listening..."
            } else {
                status.text = if (waitingForResponse) {
                    "RJ is waiting for its answer; tap again after speech starts to interrupt."
                } else {
                    "Say “Hello RJ” followed by your question."
                }
            }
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
            if (::coreOrb.isInitialized) coreOrb.setState(AiCoreView.State.LISTENING)
            startActivityForResult(intent, REQUEST_VOICE)
        } catch (_: ActivityNotFoundException) {
            if (::coreOrb.isInitialized) coreOrb.setState(AiCoreView.State.ERROR)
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
                            if (handsFreeEnabled) status.text = if (waitingForCommand) "I'm listening for your question..." else "Listening for “Hello RJ”..."
                        }
                        override fun onBeginningOfSpeech() { }
                        override fun onRmsChanged(rmsdB: Float) {
                            if (::coreOrb.isInitialized) coreOrb.setAmplitude((rmsdB / 12f).coerceIn(0f, 1f))
                        }
                        override fun onBufferReceived(buffer: ByteArray?) { }
                        override fun onEndOfSpeech() { }
                        override fun onError(error: Int) {
                            if (!handsFreeEnabled) return
                            if (::coreOrb.isInitialized) coreOrb.setState(AiCoreView.State.LISTENING)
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
                speakHandsFree("Sorry, I didn't catch that. Say Hello RJ to try again.")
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
            if (::coreOrb.isInitialized) coreOrb.setState(AiCoreView.State.IDLE)
            status.text = "Listening for “Hello RJ”..."
            scheduleListening(250L)
        }
    }

    private fun containsWakePhrase(value: String): Boolean {
        val normalized = value.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        return Regex("\\b(?:hey|hello)\\s+(?:r\\s*j|rj|are\\s+jay)\\b").containsMatchIn(normalized)
    }

    private fun speakHandsFree(message: String) {
        waitingForResponse = false
        if (!handsFreeEnabled || !visible) return
        waitingForSpeech = true
        if (::coreOrb.isInitialized) coreOrb.setState(AiCoreView.State.SPEAKING)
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
            if (::coreOrb.isInitialized) coreOrb.setState(if (handsFreeEnabled) AiCoreView.State.LISTENING else AiCoreView.State.IDLE)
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
        handsFreeButton.text = if (enabled) "● Listening" else "◉  Hello RJ"
        handsFreeButton.background = rounded(if (enabled) "#123F5A" else "#112442", 20)
        handsFreeButton.setTextColor(hex(if (enabled) "#6BE8FF" else "#69DFFF"))
        if (::coreOrb.isInitialized) coreOrb.setState(if (enabled) AiCoreView.State.LISTENING else AiCoreView.State.IDLE)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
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
            if (::coreOrb.isInitialized) coreOrb.setState(AiCoreView.State.IDLE)
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                composer.setText(spoken)
                composer.setSelection(composer.text.length)
            }
        } else if (requestCode == REQUEST_IMAGE && resultCode == RESULT_OK) {
            if (::coreOrb.isInitialized) coreOrb.setState(AiCoreView.State.THINKING)
            imageUri = data?.data
            documentUri = null
            documentName = null
            documentMimeType = null
            photoStatus.text = "▧  Photo attached  ·  sent to Gemini with your message"
            photoStatus.visibility = if (imageUri == null) View.GONE else View.VISIBLE
        } else if (requestCode == REQUEST_DOCUMENT && resultCode == RESULT_OK) {
            try {
                val result = data ?: return
                val uri = result.data ?: return
                val name = queryDisplayName(uri)
                val mimeType = contentResolver.getType(uri).orEmpty().lowercase(Locale.ROOT).let { type ->
                    when {
                        type == "application/pdf" || name?.endsWith(".pdf", true) == true -> "application/pdf"
                        type == "text/plain" || name?.endsWith(".txt", true) == true -> "text/plain"
                        else -> type
                    }
                }
                if (mimeType != "application/pdf" && mimeType != "text/plain") {
                    status.text = "Unsupported document. Choose a PDF or plain-text (.txt) file."
                    return
                }
                val flags = result.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                if (flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION != 0) {
                    contentResolver.takePersistableUriPermission(uri, flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                imageUri = null
                documentUri = uri
                documentName = name
                documentMimeType = mimeType
                photoStatus.text = "▤  ${documentName ?: "Document"} · attach it to a question"
                photoStatus.visibility = View.VISIBLE
                status.text = "Document selected. Add a question and tap Send to analyze it."
            } catch (error: SecurityException) {
                Log.e(TAG, "Permission denied while selecting a document", error)
                status.text = "Could not keep access to that document. Please select it again."
            } catch (error: Exception) {
                Log.e(TAG, "Could not inspect selected document metadata", error)
                status.text = "Couldn't read that document's details. Try another PDF or TXT file."
            }
        }
    }

    private fun pickImage() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        startActivityForResult(intent, REQUEST_IMAGE)
    }

    private fun pickDocument() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/pdf", "text/plain"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        try {
            startActivityForResult(intent, REQUEST_DOCUMENT)
        } catch (_: ActivityNotFoundException) {
            status.text = "No document picker is available on this phone."
        }
    }

    private fun queryDisplayName(uri: Uri): String? = try {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.take(120) else null
            }
    } catch (error: Exception) {
        Log.w(TAG, "Document provider did not return a display name", error)
        null
    }

    private fun clearAttachment() {
        imageUri = null
        documentUri = null
        documentName = null
        documentMimeType = null
        if (::photoStatus.isInitialized) photoStatus.visibility = View.GONE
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
        val attachedImage = imageUri
        val attachedDocument = documentUri
        if (prompt.isBlank() && attachedImage == null && attachedDocument == null) {
            status.text = "Type a question or attach a photo first"
            return
        }
        if (prompt.length > MAX_USER_PROMPT_CHARS) {
            status.text = "That message is too long to send safely. Keep it under 50,000 characters or attach it as a text document."
            return
        }
        if (attachedImage == null && attachedDocument == null && handleLocalCommand(prompt)) {
            composer.text.clear()
            return
        }
        if (apiKey.isBlank()) {
            if (::coreOrb.isInitialized) coreOrb.setState(AiCoreView.State.ERROR)
            status.text = "Add your Google Gemini API key in Settings to get AI answers"
            waitingForResponse = false
            stopRecognizer()
            showSettingsDialog()
            return
        }
        val speakAnswer = handsFreeEnabled || fromHandsFree
        if (::coreOrb.isInitialized) coreOrb.setState(AiCoreView.State.THINKING)
        waitingForResponse = speakAnswer
        if (speakAnswer) stopRecognizer()
        currentTab = HomeTab.CHAT
        updateDrawerSelection()
        showChatPage()
        selectChats()
        welcome.visibility = View.GONE
        messages.visibility = View.VISIBLE
        val previousMessages = chatHistory.takeLast(12).toList()
        val includeMemoryContext = memoryEnabled
        val mimeType = documentMimeType.orEmpty()
        val messageText = prompt.ifBlank {
            if (attachedDocument != null) "Please analyze ${documentName ?: "this document"}."
            else "What is in this photo?"
        }
        val attachmentLabel = when {
            attachedImage != null -> "Photo attached"
            attachedDocument != null -> documentName ?: "Document attached"
            else -> null
        }
        addMessage(messageText, true, attachedImage != null, attachmentLabel = attachmentLabel)
        val responseChatId = activeChatId ?: return
        composer.text.clear()
        clearAttachment()
        status.text = when {
            attachedDocument != null -> "Reading ${documentName ?: "document"} and preparing analysis..."
            attachedImage != null -> "Preparing your image for analysis..."
            else -> "RJ AI is thinking..."
        }
        startAnswerAnimation()
        worker.execute {
            try {
                val imageBytes = attachedImage?.let { loadPhoto(it) }
                val documentBytes = if (attachedDocument != null && mimeType == "application/pdf") {
                    readDocumentBytes(attachedDocument, MAX_INLINE_DOCUMENT_BYTES)
                } else null
                val documentText = if (attachedDocument != null && mimeType == "text/plain") {
                    readDocumentText(attachedDocument, MAX_TEXT_DOCUMENT_BYTES)
                } else null
                val query = prompt.ifBlank { messageText }
                val relevantMemories = if (includeMemoryContext) personalMemory.searchRelevant(query) else emptyList()
                val answer = askGemini(
                    apiKey,
                    query,
                    imageBytes,
                    if (imageBytes != null) "image/jpeg" else if (documentBytes != null) "application/pdf" else null,
                    documentBytes,
                    documentText,
                    previousMessages,
                    relevantMemories
                )
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    stopAnswerAnimation()
                    try {
                        addMessage(answer, false, chatId = responseChatId)
                    } catch (renderError: Exception) {
                        Log.e(TAG, "Gemini answered, but the reply could not be rendered", renderError)
                        waitingForResponse = false
                        if (::coreOrb.isInitialized) coreOrb.setState(AiCoreView.State.ERROR)
                        status.text = "RJ received a reply but couldn't display it safely. The chat is preserved; try reopening it."
                        return@runOnUiThread
                    }
                    if (speakAnswer && handsFreeEnabled) {
                        waitingForResponse = false
                        status.text = "RJ AI is replying..."
                        coreOrb.setState(AiCoreView.State.SPEAKING)
                        speakHandsFree(answer)
                    } else {
                        waitingForResponse = false
                        coreOrb.setState(AiCoreView.State.IDLE)
                        status.text = if (handsFreeEnabled) "Say “Hello RJ” when you need me." else ""
                    }
                }
            } catch (error: Exception) {
                Log.e(TAG, "Chat request failed", error)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    stopAnswerAnimation()
                    val message = error.message ?: "Couldn't reach Gemini. Check your connection and API key."
                    status.text = "Request failed: $message"
                    try {
                        addMessage("I couldn't complete that request: $message", false, chatId = responseChatId)
                    } catch (renderError: Exception) {
                        Log.e(TAG, "Failed to display chat request error", renderError)
                    }
                    if (::coreOrb.isInitialized) coreOrb.setState(AiCoreView.State.ERROR)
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
        val plan = ActionPlanner.parse(prompt)
        if (plan != null) {
            confirmAndExecutePlan(plan)
            return true
        }
        val open = Regex("(?i)^open app\\s*:\\s*(.+)$").matchEntire(prompt)
        if (open != null) {
            val requested = open.groupValues[1].trim()
            val apps = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            val item = apps.firstOrNull { it.loadLabel(packageManager).toString().contains(requested, true) }
            val launch = item?.let { packageManager.getLaunchIntentForPackage(it.activityInfo.packageName) }
            if (launch == null) {
                status.text = "Couldn't find an installed app named $requested"
            } else {
                try {
                    startActivity(launch)
                    status.text = "Opened $requested."
                } catch (_: ActivityNotFoundException) {
                    status.text = "That app is no longer available."
                } catch (_: SecurityException) {
                    status.text = "Android did not allow opening that app."
                }
            }
            return true
        }
        val sms = Regex("(?i)^send sms to\\s+(\\+?[0-9][0-9 -]{5,})\\s*:\\s*(.+)$", RegexOption.DOT_MATCHES_ALL).matchEntire(prompt)
        if (sms != null) {
            openSms(sms.groupValues[1].replace(" ", "").replace("-", ""), sms.groupValues[2].trim())
            return true
        }
        return false
    }

    private fun confirmAndExecutePlan(plan: ActionPlan) {
        val sensitiveActions = plan.actions.any {
            it.type == PlannedAction.Type.PREPARE_SMS ||
                it.type == PlannedAction.Type.PREPARE_WHATSAPP ||
                it.type == PlannedAction.Type.DIAL_PHONE
        }
        AlertDialog.Builder(this)
            .setTitle("RJ action plan")
            .setMessage(
                "${plan.summary()}\n\n" +
                    if (sensitiveActions) {
                        "Confirm to open the message composer or phone dialer. RJ will not send messages or place calls."
                    } else {
                        "Confirm to open these apps or Android activities. RJ cannot verify what happens inside another app."
                    }
            )
            .setNegativeButton("Cancel") { _, _ ->
                actionStatus?.text = "Action plan cancelled. Nothing was launched."
                status.text = "Action plan cancelled."
            }
            .setPositiveButton("Confirm and run") { _, _ ->
                executePlan(plan)
            }
            .show()
    }

    private fun executePlan(plan: ActionPlan) {
        if (::coreOrb.isInitialized) coreOrb.setState(AiCoreView.State.EXECUTING)
        actionStatus?.text = "Executing supported steps..."
        val results = mutableListOf<String>()
        plan.actions.forEach { action ->
            actionStatus?.text = "Executing: ${action.type.name.lowercase(Locale.ROOT).replace('_', ' ')}"
            val result = try {
                when (action.type) {
                    PlannedAction.Type.OPEN_APP -> {
                        val launcherApps = packageManager.queryIntentActivities(
                            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
                        )
                        val app = launcherApps.firstOrNull {
                            it.loadLabel(packageManager).toString().contains(action.value, ignoreCase = true)
                        }
                        val launchIntent = app?.let {
                            packageManager.getLaunchIntentForPackage(it.activityInfo.packageName)
                        }
                        if (launchIntent == null) "Not found: ${action.value}"
                        else {
                            startActivity(launchIntent)
                            "Opened ${action.value}"
                        }
                    }
                    PlannedAction.Type.WEB_SEARCH -> {
                        val searchIntent = Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://www.google.com/search?q=${Uri.encode(action.value)}")
                        )
                        startActivity(searchIntent)
                        "Opened web results for ${action.value}"
                    }
                    PlannedAction.Type.OPEN_SETTINGS -> {
                        startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
                        "Opened Android Settings"
                    }
                    PlannedAction.Type.SET_TIMER -> {
                        val timerIntent = Intent(android.provider.AlarmClock.ACTION_SET_TIMER)
                            .putExtra(android.provider.AlarmClock.EXTRA_LENGTH, action.value.toInt() * 60)
                            .putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, "RJ AI Study Session")
                            .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, false)
                        startActivity(timerIntent)
                        "Opened timer for ${action.value} minutes"
                    }
                    PlannedAction.Type.SET_REMINDER -> {
                        val minutes = action.value.substringBefore('\n').toInt()
                        val reminderText = action.value.substringAfter('\n')
                        val reminderIntent = Intent(android.provider.AlarmClock.ACTION_SET_TIMER)
                            .putExtra(android.provider.AlarmClock.EXTRA_LENGTH, minutes * 60)
                            .putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, reminderText)
                            .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, false)
                        startActivity(reminderIntent)
                        "Opened Clock reminder handoff for “$reminderText”; confirm it in Clock"
                    }
                    PlannedAction.Type.PREPARE_SMS -> {
                        val number = action.value.substringBefore('\n')
                        val body = action.value.substringAfter('\n', "")
                        val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
                            .putExtra("sms_body", body)
                        startActivity(intent)
                        "Opened SMS draft; review and tap Send yourself"
                    }
                    PlannedAction.Type.PREPARE_WHATSAPP -> {
                        val number = action.value.substringBefore('\n').filter(Char::isDigit)
                        val message = action.value.substringAfter('\n', "")
                        val waIntent = Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://wa.me/$number?text=${Uri.encode(message)}")
                        )
                        val target = packageManager.queryIntentActivities(waIntent, PackageManager.MATCH_DEFAULT_ONLY)
                            .firstOrNull {
                                it.activityInfo.packageName == "com.whatsapp" ||
                                    it.activityInfo.packageName == "com.whatsapp.w4b"
                            }?.activityInfo?.packageName
                        if (target == null) {
                            "WhatsApp is unavailable; draft not opened"
                        } else {
                            waIntent.setPackage(target)
                            startActivity(waIntent)
                            "Opened WhatsApp draft; review and tap Send yourself"
                        }
                    }
                    PlannedAction.Type.DIAL_PHONE -> {
                        startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", action.value, null)))
                        "Opened dialer; no call was placed"
                    }
                }
            } catch (_: ActivityNotFoundException) {
                "Unavailable: ${action.value}"
            } catch (_: SecurityException) {
                "Not permitted: ${action.value}"
            }
            results.add(result)
        }
        if (::coreOrb.isInitialized) coreOrb.setState(AiCoreView.State.IDLE)
        actionStatus?.text = results.joinToString("\n")
        status.text = results.joinToString(" · ")
    }

    private fun addMessage(
        value: String,
        fromUser: Boolean,
        hasPhoto: Boolean = false,
        persist: Boolean = true,
        chatId: String? = null,
        attachmentLabel: String? = null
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
            val storedValue = value.take(MAX_SAVED_MESSAGE_CHARS)
            activeSession.messages.add(ChatEntry(storedValue, fromUser, hasPhoto, attachmentLabel))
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
            background = if (fromUser) rounded("#155CCB", 20) else rounded("#0D1729", 20).apply {
                setStroke(dp(1), hex("#27436A"))
            }
        }
        if (!fromUser) bubble.addView(text("✦  RJ", 10f, "#68DFFF", true).apply { setPadding(0, 0, 0, dp(6)) })
        val displayedAttachment = attachmentLabel?.takeIf(String::isNotBlank)
            ?: if (hasPhoto) "Photo attached" else null
        if (displayedAttachment != null) bubble.addView(text("▧  $displayedAttachment", 12f, if (fromUser) "#E7E9FF" else "#68718B").apply {
            setPadding(0, 0, 0, dp(5))
        })
        val displayValue = value.take(MAX_SAVED_MESSAGE_CHARS)
        val messageText = text(displayValue, 15f, "#E4EDFF")
        if (!fromUser) messageText.text = try {
            formatAssistantMessage(displayValue)
        } catch (error: Exception) {
            Log.e(TAG, "Assistant message formatting failed; displaying original text", error)
            displayValue
        }
        bubble.addView(messageText)
        if (!fromUser) bubble.addView(button("▶  Listen", "#14294A", "#68DFFF", 12f) {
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
                output.setSpan(ForegroundColorSpan(hex("#C7E9FF")), lineStart, lineEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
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
        if (::coreOrb.isInitialized) coreOrb.setState(AiCoreView.State.SPEAKING)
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

    private fun readDocumentBytes(uri: Uri, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Couldn't open the selected document." }
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= maxBytes) { "PDF is too large to send. Choose a PDF smaller than 6 MB." }
                output.write(buffer, 0, count)
            }
        }
        val bytes = output.toByteArray()
        require(bytes.isNotEmpty()) { "The selected document is empty." }
        return bytes
    }

    private fun readDocumentText(uri: Uri, maxBytes: Int): String {
        val bytes = readDocumentBytes(uri, maxBytes)
        return bytes.toString(Charsets.UTF_8).trim()
            .ifBlank { error("The selected text document is empty.") }
    }

    private fun askGemini(
        key: String,
        prompt: String,
        image: ByteArray?,
        inlineMimeType: String?,
        pdf: ByteArray?,
        documentText: String?,
        previousMessages: List<ChatEntry>,
        relevantMemories: List<String>
    ): String {
        val systemInstruction = buildString {
            append("You are RJ, a helpful personal assistant. Understand Hindi, English, and Hinglish; reply in the user's language. ")
            append("Use conversation context, explain clearly, and admit uncertainty rather than inventing facts.")
            if (relevantMemories.isNotEmpty()) {
                append("\nRelevant user-approved local memories (use only if helpful): ")
                append(relevantMemories.joinToString("; "))
            }
        }
        val contents = JSONArray()
        previousMessages.forEach { entry ->
            contents.put(
                JSONObject()
                    .put("role", if (entry.fromUser) "user" else "model")
                    .put("parts", JSONArray().put(JSONObject().put("text", entry.text)))
            )
        }
        val userText = buildString {
            append(prompt.ifBlank { if (pdf != null || documentText != null) "Summarize and analyze the attached document." else "Describe the attached photo." })
            if (!documentText.isNullOrBlank()) append("\n\nDocument text:\n${documentText.take(MAX_TEXT_DOCUMENT_CHARS)}")
        }
        val parts = JSONArray().put(JSONObject().put("text", userText))
        val attachment = image ?: pdf
        if (attachment != null && inlineMimeType != null) {
            parts.put(JSONObject().put("inline_data", JSONObject()
                .put("mime_type", inlineMimeType)
                .put("data", android.util.Base64.encodeToString(attachment, android.util.Base64.NO_WRAP))))
        }
        contents.put(JSONObject().put("role", "user").put("parts", parts))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction))))
            .put("contents", contents)
            .toString()
        val connection = (URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("x-goog-api-key", key)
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
            val answer = (0 until answerParts.length()).mapNotNull { answerParts.optJSONObject(it)?.optString("text") }
                .filter { it.isNotBlank() }.joinToString("\n").ifBlank { "Gemini returned an empty answer. Please try again." }
            return if (answer.length > MAX_SAVED_MESSAGE_CHARS) {
                answer.take(MAX_SAVED_MESSAGE_CHARS - 36) + "\n\n[Reply shortened for safe chat history.]"
            } else answer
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
        if (::coreOrb.isInitialized) coreOrb.setActive(false)
        worker.shutdownNow()
        personalMemory.close()
        tts?.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "RjAiActivity"
        private const val PREFERENCES_NAME = "rj_ai_preferences"
        private const val PROFILE_NAME_KEY = "profile_name"
        private const val GUEST_MODE_KEY = "guest_mode_enabled"
        private const val SPLASH_DURATION_MS = 850L
        private const val MEMORY_ENABLED_KEY = "memory_enabled"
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
        private const val REQUEST_DOCUMENT = 104
        private const val REQUEST_VOICE = 102
        private const val MAX_INLINE_DOCUMENT_BYTES = 6 * 1024 * 1024
        private const val MAX_TEXT_DOCUMENT_BYTES = 1024 * 1024
        private const val MAX_TEXT_DOCUMENT_CHARS = 100_000
        private const val MAX_SAVED_MESSAGE_CHARS = 20_000
        private const val MAX_USER_PROMPT_CHARS = 50_000
        private const val MAX_SAVED_HISTORY_CHARS = 500_000
        private const val MAX_CHAT_HISTORY_JSON_CHARS = 1_500_000
    }

    private enum class HomeTab { HOME, CHAT, ACTIONS, STUDY, MEMORY, SETTINGS, ABOUT }

    private data class ChatEntry(
        val text: String,
        val fromUser: Boolean,
        val hasPhoto: Boolean,
        val attachmentLabel: String? = null
    )

    private data class ChatSession(
        val id: String,
        var title: String,
        val messages: MutableList<ChatEntry>
    )
}
