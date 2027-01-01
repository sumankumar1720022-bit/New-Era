package com.newera.ai

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val wakeIntentSignal = mutableIntStateOf(0)

    private fun wakeScreenIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra(WakeWordService.EXTRA_WAKE_DETECTED, false) == true) {
            wakeScreenIfNeeded()
            wakeIntentSignal.intValue += 1
        }
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = AuroraCyan,
                    secondary = AuroraViolet,
                    background = AuroraBgMid,
                    surface = AuroraSurface,
                    onBackground = AuroraText,
                    onSurface = AuroraText
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = AuroraBgMid) {
                    NewEraChat(wakeIntentTrigger = wakeIntentSignal.intValue)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(WakeWordService.EXTRA_WAKE_DETECTED, false)) {
            wakeScreenIfNeeded()
            wakeIntentSignal.intValue += 1
        }
    }
}

@Composable
private fun NewEraChat(wakeIntentTrigger: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chatListState = rememberLazyListState()
    val prefs = remember(context) {
        context.getSharedPreferences("new_era_preferences", Context.MODE_PRIVATE)
    }

    val messages = remember {
        mutableStateListOf<ChatLine>().apply {
            addAll(loadChatHistory(prefs))
        }
    }

    var apiKey by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var idToken by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    var status by remember {
        mutableStateOf(
            if (wakeIntentTrigger > 0) "Hey Yara detected! साइन-इन करके बोलें।"
            else "Firebase अकाउंट से सुरक्षित साइन-इन करें।"
        )
    }
    var busy by remember { mutableStateOf(false) }
    var ttsReady by remember { mutableStateOf(false) }
    var speakingMessageId by remember { mutableStateOf<String?>(null) }
    var resumeWakeAfterSpeech by remember { mutableStateOf(false) }
    var isListening by remember { mutableStateOf(false) }
    var partialTranscript by remember { mutableStateOf("") }
    var voiceLevel by remember { mutableStateOf(0f) }
    var voiceUiActive by remember { mutableStateOf(false) }
    var wakeHandoffInProgress by remember { mutableStateOf(false) }
    var wakeWordActive by remember { mutableStateOf(WakeWordService.isListening) }
    var submitVoiceResultAutomatically by remember { mutableStateOf(false) }
    var restartWakeAfterVoiceTurn by remember { mutableStateOf(false) }
    var lastTurnWasVoice by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    var responseMode by remember {
        mutableStateOf(ResponseMode.fromKey(prefs.getString(PREF_RESPONSE_MODE, null)))
    }
    var voiceLanguage by remember {
        mutableStateOf(VoiceLanguage.fromKey(prefs.getString(PREF_VOICE_LANGUAGE, null)))
    }
    var autoSpeak by remember {
        mutableStateOf(prefs.getBoolean(PREF_AUTO_SPEAK, true))
    }

    val speechRecognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
    }

    val textToSpeech = remember(context) {
        TextToSpeech(context) { initStatus ->
            ttsReady = initStatus == TextToSpeech.SUCCESS
        }
    }

    val persistMessages = {
        saveChatHistory(prefs, messages)
    }

    val speakText: (String, String) -> Unit = { messageId, rawText ->
        val cleaned = stripMarkdownForSpeech(rawText)
        if (cleaned.isNotBlank() && ttsReady) {
            val preferredLocale = if (cleaned.any { it.code in 0x0900..0x097F }) {
                Locale.forLanguageTag("hi-IN")
            } else {
                Locale.getDefault()
            }
            val selectedLocale = if (textToSpeech.isLanguageAvailable(preferredLocale) >= TextToSpeech.LANG_AVAILABLE) {
                preferredLocale
            } else {
                Locale.getDefault()
            }
            textToSpeech.language = selectedLocale
            speakingMessageId = messageId
            textToSpeech.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, messageId)
        }
    }

    val stopSpeaking = {
        textToSpeech.stop()
        speakingMessageId = null
    }

    val buildSpeechIntent: () -> Intent = {
        val tag = voiceLanguage.localeTag ?: Locale.getDefault().toLanguageTag()
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
    }

    val startWakeWordListening = {
        val micOk = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val notifOk = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (micOk && notifOk) {
            prefs.edit().putBoolean("wake_word_enabled", true).apply()
            val started = runCatching {
                ContextCompat.startForegroundService(context, Intent(context, WakeWordService::class.java))
            }
            if (started.isSuccess) {
                wakeWordActive = true
                status = "Hey Era / Hey Yara सुन रहा है।"
            } else {
                wakeWordActive = false
                status = "Hey Era बैकग्राउंड सेवा शुरू नहीं हो पाई।"
            }
        } else {
            status = "Hey Era के लिए Microphone और Notification अनुमति दें।"
        }
    }

    val stopWakeWordListening = {
        prefs.edit().putBoolean("wake_word_enabled", false).apply()
        runCatching {
            context.startService(Intent(context, WakeWordService::class.java).setAction(WakeWordService.ACTION_STOP))
        }
        wakeWordActive = false
        status = "Hey Era listening बंद है।"
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startWakeWordListening()
        } else {
            status = "Hey Era के लिए Notification अनुमति दें ताकि listening नियंत्रण दिखे।"
        }
    }

    val wakeWordPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                startWakeWordListening()
            }
        } else {
            status = "Hey Era के लिए Microphone अनुमति आवश्यक है।"
        }
    }

    val speechPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val recognizer = speechRecognizer
            if (recognizer != null) {
                lastTurnWasVoice = true
                isListening = true
                partialTranscript = ""
                status = "सुन रहा हूँ…"
                recognizer.startListening(buildSpeechIntent())
            } else {
                status = "इस डिवाइस पर Speech Recognition उपलब्ध नहीं है।"
            }
        } else {
            status = "Voice Input के लिए Microphone अनुमति आवश्यक है।"
        }
    }

    val submitQuestion: (String, Boolean) -> Unit = { rawQuestion, fromVoice ->
        val question = rawQuestion.trim()
        val token = idToken
        if (question.isNotEmpty() && token != null && !busy) {
            messages.add(ChatLine(role = "user", content = question))
            persistMessages()
            draft = ""
            partialTranscript = ""
            busy = true
            status = "Era जवाब तैयार कर रही है…"
            val historySnapshot = messages.toList()
            val modeSnapshot = responseMode
            scope.launch {
                var startedSpeaking = false
                try {
                    val result = withContext(Dispatchers.IO) {
                        sendChat(token, historySnapshot, modeSnapshot)
                    }
                    val assistantMsg = ChatLine(
                        role = "assistant",
                        content = result.reply,
                        sources = result.sources,
                        meta = result.meta
                    )
                    messages.add(assistantMsg)
                    persistMessages()
                    status = when (result.meta?.grounded) {
                        "news" -> "ताज़ा समाचारों के आधार पर जवाब तैयार।"
                        "wikipedia" -> "सत्यापित स्रोत के आधार पर जवाब तैयार।"
                        else -> "जवाब तैयार।"
                    }
                    if (fromVoice && autoSpeak && ttsReady) {
                        startedSpeaking = true
                        resumeWakeAfterSpeech = restartWakeAfterVoiceTurn
                        restartWakeAfterVoiceTurn = false
                        speakText(assistantMsg.id, assistantMsg.content)
                    }
                } catch (error: Exception) {
                    val errText = error.message ?: "AI सेवा से कनेक्शन नहीं हो पाया।"
                    messages.add(
                        ChatLine(
                            role = "assistant",
                            content = errText,
                            isError = true,
                            retryQuery = question
                        )
                    )
                    status = errText
                } finally {
                    busy = false
                    lastTurnWasVoice = false
                    if (!startedSpeaking && restartWakeAfterVoiceTurn) {
                        restartWakeAfterVoiceTurn = false
                        voiceUiActive = false
                        startWakeWordListening()
                    } else if (!startedSpeaking && fromVoice) {
                        voiceUiActive = false
                    }
                }
            }
        } else if (token == null) {
            draft = question
            status = "पहले साइन-इन करें।"
        }
    }

    val startSpeechAfterWake = {
        val activity = context as? ComponentActivity
        // The service sends a broadcast and may also deliver an Activity intent.
        // Accept only the first signal so SpeechRecognizer is never started twice.
        if (!wakeHandoffInProgress && !isListening && !busy) {
            if (activity?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true && idToken != null) {
                wakeHandoffInProgress = true
                voiceUiActive = true
                stopSpeaking()
                submitVoiceResultAutomatically = true
                restartWakeAfterVoiceTurn = true
                context.stopService(Intent(context, WakeWordService::class.java))
                Handler(Looper.getMainLooper()).postDelayed({
                    val recognizer = speechRecognizer
                    if (activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && recognizer != null) {
                        lastTurnWasVoice = true
                        isListening = true
                        partialTranscript = ""
                        voiceLevel = 0f
                        status = "Hey Yara! अब अपना सवाल बोलें…"
                        runCatching { recognizer.startListening(buildSpeechIntent()) }
                            .onFailure {
                                isListening = false
                                wakeHandoffInProgress = false
                                voiceUiActive = false
                                submitVoiceResultAutomatically = false
                                restartWakeAfterVoiceTurn = false
                                status = "Voice Input शुरू नहीं हो पाया। दोबारा Hey Yara बोलें।"
                                startWakeWordListening()
                            }
                    } else {
                        wakeHandoffInProgress = false
                        voiceUiActive = false
                        submitVoiceResultAutomatically = false
                        restartWakeAfterVoiceTurn = false
                        status = "बातचीत शुरू करने के लिए ऐप खोलें।"
                        startWakeWordListening()
                    }
                }, 700L)
            } else {
                status = if (idToken == null) "Hey Yara detected! बातचीत के लिए पहले साइन-इन करें।"
                else "Hey Yara detected! ऐप खोलकर सवाल पूछें।"
            }
        }
    }

    LaunchedEffect(Unit) {
        val microphoneGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val notificationsGranted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (prefs.getBoolean("wake_word_enabled", false)) {
            if (microphoneGranted && notificationsGranted) {
                startWakeWordListening()
            } else {
                status = "Hey Era शुरू करने के लिए Microphone और Notification अनुमति दें।"
            }
        } else if (!prefs.getBoolean("wake_word_setup_done", false)) {
            prefs.edit().putBoolean("wake_word_setup_done", true).apply()
            when {
                !microphoneGranted -> wakeWordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                !notificationsGranted -> notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else -> startWakeWordListening()
            }
        }
    }

    LaunchedEffect(wakeIntentTrigger) {
        if (wakeIntentTrigger > 0) {
            startSpeechAfterWake()
        }
    }

    LaunchedEffect(messages.size, busy) {
        val targetIndex = (messages.size + if (busy) 1 else 0) - 1
        if (targetIndex >= 0) {
            chatListState.animateScrollToItem(targetIndex)
        }
    }

    DisposableEffect(context) {
        val wakeReceiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                when (intent?.action) {
                    WakeWordService.ACTION_WAKE_DETECTED -> {
                        status = "Hey Era detected!"
                        startSpeechAfterWake()
                    }
                    WakeWordService.ACTION_STATE_CHANGED -> {
                        wakeWordActive = intent.getBooleanExtra(WakeWordService.EXTRA_LISTENING, false)
                        if (!wakeWordActive && !isListening) {
                            status = "Hey Era listening बंद है।"
                        }
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(WakeWordService.ACTION_WAKE_DETECTED)
            addAction(WakeWordService.ACTION_STATE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(wakeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(wakeReceiver, filter)
        }
        onDispose { runCatching { context.unregisterReceiver(wakeReceiver) } }
    }

    DisposableEffect(speechRecognizer) {
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isListening = true
            }
            override fun onBeginningOfSpeech() {
                status = "आवाज़ पहचान रहा हूँ…"
            }
            override fun onRmsChanged(rmsdB: Float) {
                voiceLevel = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            }
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                isListening = false
                voiceLevel = 0f
            }
            override fun onError(error: Int) {
                isListening = false
                voiceLevel = 0f
                partialTranscript = ""
                submitVoiceResultAutomatically = false
                lastTurnWasVoice = false
                wakeHandoffInProgress = false
                voiceUiActive = false
                status = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "आवाज़ स्पष्ट नहीं मिली। फिर से बोलें।"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "कोई आवाज़ नहीं मिली। फिर से कोशिश करें।"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone अनुमति उपलब्ध नहीं है।"
                    else -> "Voice Input पूरा नहीं हुआ (कोड $error)।"
                }
                if (restartWakeAfterVoiceTurn) {
                    restartWakeAfterVoiceTurn = false
                    startWakeWordListening()
                }
            }
            override fun onResults(results: Bundle?) {
                isListening = false
                voiceLevel = 0f
                wakeHandoffInProgress = false
                partialTranscript = ""
                val spokenText = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!spokenText.isNullOrBlank()) {
                    val autoSubmit = submitVoiceResultAutomatically
                    submitVoiceResultAutomatically = false
                    if (autoSubmit) {
                        submitQuestion(spokenText, true)
                    } else {
                        draft = listOf(draft.trim(), spokenText.trim()).filter { it.isNotBlank() }.joinToString(" ")
                        lastTurnWasVoice = true
                        status = "आवाज़ टेक्स्ट में बदल गई। भेजें या सुधारें।"
                    }
                } else {
                    submitVoiceResultAutomatically = false
                    lastTurnWasVoice = false
                    voiceUiActive = false
                    status = "आवाज़ से टेक्स्ट नहीं मिला।"
                    if (restartWakeAfterVoiceTurn) {
                        restartWakeAfterVoiceTurn = false
                        startWakeWordListening()
                    }
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!partial.isNullOrBlank()) {
                    partialTranscript = partial
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        onDispose {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
    }

    DisposableEffect(textToSpeech) {
        textToSpeech.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            private val mainHandler = Handler(Looper.getMainLooper())
            private fun onFinishUtterance(utteranceId: String?) {
                mainHandler.post {
                    if (speakingMessageId == utteranceId) speakingMessageId = null
                    voiceUiActive = false
                    if (resumeWakeAfterSpeech) {
                        resumeWakeAfterSpeech = false
                        startWakeWordListening()
                    }
                }
            }
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = onFinishUtterance(utteranceId)
            @Deprecated("Deprecated in Android API")
            override fun onError(utteranceId: String?) = onFinishUtterance(utteranceId)
            override fun onError(utteranceId: String?, errorCode: Int) = onFinishUtterance(utteranceId)
        })
        onDispose {
            textToSpeech.stop()
            textToSpeech.shutdown()
        }
    }

    val openUrl: (String) -> Unit = { url ->
        if (url.startsWith("https://") || url.startsWith("http://")) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }.onFailure {
                Toast.makeText(context, "लिंक नहीं खुल पाया", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val shareReply: (String) -> Unit = { text ->
        runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(sendIntent, "Era का जवाब शेयर करें"))
        }
    }

    val clearChat = {
        stopSpeaking()
        messages.clear()
        messages.add(defaultGreeting())
        persistMessages()
        status = "नई बातचीत शुरू।"
    }

    val signOut = {
        stopSpeaking()
        idToken = null
        status = "आप साइन-आउट हो गए हैं।"
    }

    val openBatterySettings: () -> Unit = {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }.onFailure {
            Toast.makeText(context, "बैटरी सेटिंग्स नहीं खुल पाईं", Toast.LENGTH_SHORT).show()
        }
        Unit
    }

    if (voiceUiActive) {
        Dialog(onDismissRequest = { }) {
            Surface(
                color = AuroraSurface,
                shape = RoundedCornerShape(30.dp),
                border = BorderStroke(1.dp, AuroraCyan.copy(alpha = 0.55f)),
                shadowElevation = 24.dp
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 30.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    YaraOrb(
                        size = 156.dp,
                        listening = isListening,
                        thinking = busy || speakingMessageId != null,
                        audioLevel = voiceLevel
                    )
                    Text(
                        text = when {
                            isListening -> "मैं सुन रही हूँ"
                            busy -> "आपकी बात समझ रही हूँ…"
                            speakingMessageId != null -> "जवाब दे रही हूँ"
                            else -> "Hey Yara"
                        },
                        color = AuroraText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = partialTranscript.ifBlank {
                            if (busy) "आपके सवाल का जवाब तैयार हो रहा है"
                            else if (speakingMessageId != null) "कृपया सुनें…"
                            else "बोलना शुरू करें"
                        },
                        color = AuroraMuted,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            selectedMode = responseMode,
            voiceLanguage = voiceLanguage,
            autoSpeak = autoSpeak,
            wakeWordActive = wakeWordActive,
            onSelectMode = {
                responseMode = it
                prefs.edit().putString(PREF_RESPONSE_MODE, it.apiKey).apply()
            },
            onSelectVoiceLanguage = {
                voiceLanguage = it
                prefs.edit().putString(PREF_VOICE_LANGUAGE, it.prefKey).apply()
            },
            onToggleAutoSpeak = {
                autoSpeak = it
                prefs.edit().putBoolean(PREF_AUTO_SPEAK, it).apply()
            },
            onToggleWakeWord = { enable ->
                if (enable) {
                    val micOk = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    val notifOk = Build.VERSION.SDK_INT < 33 ||
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                    when {
                        !micOk -> wakeWordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        !notifOk -> notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else -> startWakeWordListening()
                    }
                } else {
                    stopWakeWordListening()
                }
            },
            onTestHeyEra = { startSpeechAfterWake() },
            onOpenBatterySettings = openBatterySettings,
            onClearChat = clearChat,
            onSignOut = signOut,
            onDismiss = { showSettings = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(AuroraBgTop, AuroraBgMid, AuroraBgBottom)))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Brand Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            YaraOrb(size = 44.dp, listening = isListening || wakeWordActive, thinking = busy)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "NEW ERA",
                    color = AuroraText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp
                )
                Text(
                    if (idToken != null) "YARA · ${responseMode.label.uppercase()}" else "YOUR AI COMPANION",
                    color = AuroraMuted,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.6.sp
                )
            }

            // Live Wake-Word Status Pill
            Surface(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable {
                        if (wakeWordActive) {
                            stopWakeWordListening()
                        } else {
                            val micOk = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            val notifOk = Build.VERSION.SDK_INT < 33 ||
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                            when {
                                !micOk -> wakeWordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                !notifOk -> notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                else -> startWakeWordListening()
                            }
                        }
                    },
                color = if (wakeWordActive) AuroraEmerald.copy(alpha = 0.14f) else AuroraSurface,
                border = BorderStroke(1.dp, if (wakeWordActive) AuroraEmerald.copy(alpha = 0.6f) else AuroraBorder),
                shape = CircleShape
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .background(if (wakeWordActive) AuroraEmerald else AuroraMuted, CircleShape)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if (wakeWordActive) "ERA ON" else "ERA OFF",
                        color = if (wakeWordActive) AuroraEmerald else AuroraMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (idToken != null) {
                Spacer(Modifier.width(6.dp))
                Surface(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable { showSettings = true },
                    color = AuroraSurface,
                    border = BorderStroke(1.dp, AuroraBorder),
                    shape = CircleShape
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("⚙", color = AuroraCyan, fontSize = 15.sp)
                    }
                }
            }
        }

        if (idToken == null) {
            // Scrollable Secure Sign-In Screen
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = AuroraSurface),
                    border = BorderStroke(1.dp, AuroraBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("✦  MEET ERA", color = AuroraCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Text("आपका स्मार्ट और सटीक AI असिस्टेंट।", color = AuroraText, fontSize = 23.sp, fontWeight = FontWeight.Bold, lineHeight = 29.sp)
                        Text("“Hey Era” या “Hey Yara” बोलें — स्क्रीन खुलेगी, सवाल सुनेगी और बोलकर सटीक जवाब देगी।", color = AuroraMuted, fontSize = 13.sp, lineHeight = 19.sp)
                        Row(
                            modifier = Modifier.padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("🎯 Accurate", "📰 Live News", "🎙 Voice").forEach { chip ->
                                Surface(
                                    color = AuroraSurfaceElevated,
                                    shape = CircleShape,
                                    border = BorderStroke(0.8.dp, AuroraBorder)
                                ) {
                                    Text(
                                        chip,
                                        color = AuroraCyan,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = AuroraSurface),
                    border = BorderStroke(1.dp, AuroraBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("SECURE SIGN IN", color = AuroraCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
                        Text("Yara से जुड़ने के लिए अपना Firebase अकाउंट इस्तेमाल करें। पासवर्ड केवल मेमोरी में रहता है।", color = AuroraMuted, fontSize = 12.sp)
                        AuroraField(apiKey, { apiKey = it }, "Firebase Web API Key", secret = true)
                        AuroraField(email, { email = it }, "Email address", keyboardType = KeyboardType.Email)
                        AuroraField(password, { password = it }, "Password", secret = true)
                        Button(
                            onClick = {
                                busy = true
                                status = "Firebase में साइन-इन हो रहा है…"
                                scope.launch {
                                    try {
                                        idToken = withContext(Dispatchers.IO) {
                                            firebaseSignIn(apiKey.trim(), email.trim(), password)
                                        }
                                        password = ""
                                        status = "साइन-इन सफल! Yara तैयार है।"
                                    } catch (error: Exception) {
                                        status = error.message ?: "साइन-इन नहीं हो पाया। Firebase सेटिंग जाँचें।"
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                            enabled = !busy && apiKey.isNotBlank() && email.isNotBlank() && password.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AuroraViolet, contentColor = Color.White)
                        ) {
                            Text(if (busy) "कृपया प्रतीक्षा करें…" else "Continue to Yara  →", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                        Text(status, color = AuroraMuted, fontSize = 11.sp)
                    }
                }
            }
        } else {
            // Mode Switcher Bar
            ModePillBar(
                selectedMode = responseMode,
                onSelectMode = {
                    responseMode = it
                    prefs.edit().putString(PREF_RESPONSE_MODE, it.apiKey).apply()
                    status = "मोड: ${it.badge}"
                }
            )

            // Chat Stream
            LazyColumn(
                state = chatListState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { message ->
                    MessageBubble(
                        message = message,
                        isSpeaking = speakingMessageId == message.id,
                        canSpeak = ttsReady,
                        onCopy = {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard.setPrimaryClip(ClipData.newPlainText("Yara का जवाब", message.content))
                            Toast.makeText(context, "जवाब कॉपी हो गया", Toast.LENGTH_SHORT).show()
                        },
                        onShare = { shareReply(message.content) },
                        onToggleSpeech = {
                            if (speakingMessageId == message.id) {
                                stopSpeaking()
                            } else {
                                speakText(message.id, message.content)
                            }
                        },
                        onOpenUrl = openUrl,
                        onRetry = { query -> submitQuestion(query, false) }
                    )
                }

                if (messages.size <= 1 && !busy) {
                    item(key = "quick_prompts") {
                        Spacer(Modifier.height(4.dp))
                        QuickPromptsSection(onPickPrompt = { prompt -> submitQuestion(prompt, false) })
                    }
                }

                if (busy) {
                    item(key = "thinking") {
                        ThinkingBubble()
                    }
                }
            }

            // Live Partial Voice Transcript / Status Strip
            if (isListening || partialTranscript.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = AuroraEmerald.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, AuroraEmerald.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = if (partialTranscript.isNotBlank()) "🎙 $partialTranscript" else "🎙 सुन रहा हूँ… अपना सवाल बोलें",
                        color = AuroraEmerald,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            } else {
                Text(
                    text = status,
                    color = AuroraMuted.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }

            // Frosted Composer Bar
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = AuroraSurfaceElevated,
                border = BorderStroke(1.dp, if (isListening) AuroraEmerald.copy(alpha = 0.7f) else AuroraBorder),
                shape = RoundedCornerShape(22.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Yara से कुछ भी पूछें…", color = AuroraMuted, fontSize = 14.sp) },
                        shape = RoundedCornerShape(16.dp),
                        maxLines = 4,
                        enabled = !busy,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = AuroraText,
                            unfocusedTextColor = AuroraText,
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            cursorColor = AuroraCyan
                        )
                    )
                    Spacer(Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(if (isListening) AuroraCoral else Color(0xFF233252))
                            .clickable(enabled = !busy) {
                                stopSpeaking()
                                if (isListening) {
                                    speechRecognizer?.stopListening()
                                    isListening = false
                                    partialTranscript = ""
                                    status = "Voice Input रोक दिया गया।"
                                } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                    val recognizer = speechRecognizer
                                    if (recognizer == null) {
                                        status = "इस डिवाइस पर Speech Recognition उपलब्ध नहीं है।"
                                    } else {
                                        lastTurnWasVoice = true
                                        isListening = true
                                        partialTranscript = ""
                                        status = "सुन रहा हूँ…"
                                        recognizer.startListening(buildSpeechIntent())
                                    }
                                } else {
                                    speechPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (isListening) "■" else "🎙", color = Color.White, fontSize = 16.sp)
                    }
                    Spacer(Modifier.width(6.dp))
                    val canSend = !busy && draft.isNotBlank()
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                if (canSend) Brush.linearGradient(listOf(AuroraCyan, AuroraViolet))
                                else Brush.linearGradient(listOf(Color(0xFF24304C), Color(0xFF24304C)))
                            )
                            .clickable(enabled = canSend) {
                                submitQuestion(draft, lastTurnWasVoice)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (busy) "…" else "↑",
                            color = if (canSend) AuroraBgMid else AuroraMuted,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }
        }
    }
}
