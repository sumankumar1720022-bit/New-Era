package com.newera.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

private const val CHAT_ENDPOINT = "https://new-era-ai.sumankumar1720022.workers.dev/v1/chat"
private const val FIREBASE_SIGN_IN_ENDPOINT = "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword"

private val Night = Color(0xFF080D1C)
private val Panel = Color(0xFF121B31)
private val Cyan = Color(0xFF4DE8F4)
private val Violet = Color(0xFF9B7BFF)
private val Muted = Color(0xFF9AA8C3)

private data class ChatLine(val role: String, val content: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Night) {
                    NewEraChat()
                }
            }
        }
    }
}

@Composable
private fun NewEraChat() {
    val context = LocalContext.current
    val messages = remember {
        mutableStateListOf(ChatLine("assistant", "नमस्ते! मैं Yara हूँ। आज मैं आपकी किस तरह मदद कर सकती हूँ?"))
    }
    val scope = rememberCoroutineScope()
    val chatListState = rememberLazyListState()
    var apiKey by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var idToken by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    var status by remember { mutableStateOf(if ((context as? ComponentActivity)?.intent?.getBooleanExtra(WakeWordService.EXTRA_WAKE_DETECTED, false) == true) "Hey Yara detected! Yara खुल गई है। अब माइक्रोफोन से बोलें।" else "Firebase से सुरक्षित साइन-इन करें।") }
    var busy by remember { mutableStateOf(false) }
    var ttsReady by remember { mutableStateOf(false) }
    var speakingMessage by remember { mutableStateOf<String?>(null) }
    var isListening by remember { mutableStateOf(false) }
    var wakeWordActive by remember { mutableStateOf(WakeWordService.isListening) }
    var submitVoiceResultAutomatically by remember { mutableStateOf(false) }
    var restartWakeAfterVoiceTurn by remember { mutableStateOf(false) }
    val wakePreferences = remember(context) {
        context.getSharedPreferences("new_era_preferences", Context.MODE_PRIVATE)
    }

    val speechRecognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
    }


    val startWakeWordListening = {
        wakePreferences.edit().putBoolean("wake_word_enabled", true).apply()
        ContextCompat.startForegroundService(context, Intent(context, WakeWordService::class.java))
        wakeWordActive = true
        status = "Hey Yara अपने-आप सुन रहा है। आप बोल सकते हैं।"
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startWakeWordListening()
        } else {
            status = "Hey Yara चलाने के लिए notification अनुमति दें, ताकि listening दिखे और आप उसे बंद कर सकें।"
        }
    }

    val wakeWordPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                startWakeWordListening()
            }
        } else {
            status = "Hey Yara के लिए माइक्रोफोन अनुमति आवश्यक है।"
        }
    }

    LaunchedEffect(Unit) {
        val microphoneGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val notificationsGranted = android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (wakePreferences.getBoolean("wake_word_enabled", false)) {
            if (microphoneGranted && notificationsGranted) {
                startWakeWordListening()
            } else {
                status = "Hey Yara फिर शुरू करने के लिए New Era को Microphone और Notification अनुमति दें।"
            }
        } else if (!wakePreferences.getBoolean("wake_word_setup_done", false)) {
            wakePreferences.edit().putBoolean("wake_word_setup_done", true).apply()
            when {
                !microphoneGranted -> wakeWordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                !notificationsGranted -> notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else -> startWakeWordListening()
            }
        }
    }

    val speechPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val recognizer = speechRecognizer
            if (recognizer != null) {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                isListening = true
                status = "आवाज़ सुन रहा हूँ…"
                recognizer.startListening(intent)
            } else {
                status = "इस डिवाइस पर Speech Recognition उपलब्ध नहीं है।"
            }
        } else {
            status = "Voice Input के लिए माइक्रोफोन अनुमति आवश्यक है।"
        }
    }

    val submitQuestion: (String) -> Unit = { rawQuestion ->
        val question = rawQuestion.trim()
        val token = idToken
        if (question.isNotEmpty() && token != null && !busy) {
            messages.add(ChatLine("user", question))
            draft = ""
            busy = true
            status = "Yara जवाब तैयार कर रही है…"
            val history = messages.takeLast(12).toList()
            scope.launch {
                try {
                    val reply = withContext(Dispatchers.IO) { sendChat(token, history) }
                    messages.add(ChatLine("assistant", reply))
                    status = "जवाब मिल गया।"
                } catch (error: Exception) {
                    status = error.message ?: "AI सेवा से कनेक्शन नहीं हो पाया।"
                } finally {
                    busy = false
                    if (restartWakeAfterVoiceTurn) {
                        restartWakeAfterVoiceTurn = false
                        startWakeWordListening()
                    }
                }
            }
        } else if (token == null) {
            draft = question
            status = "पहले Yara में साइन-इन करें।"
        }
    }

    val startSpeechAfterWake = {
        val activity = context as? ComponentActivity
        if (activity?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true && idToken != null) {
            context.stopService(Intent(context, WakeWordService::class.java))
            Handler(Looper.getMainLooper()).postDelayed({
                val recognizer = speechRecognizer
                if (activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && recognizer != null) {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    }
                    submitVoiceResultAutomatically = true
                    restartWakeAfterVoiceTurn = true
                    isListening = true
                    status = "Hey Yara! अब अपना सवाल बोलें…"
                    recognizer.startListening(intent)
                }
            }, 700L)
        } else {
            status = if (idToken == null) "Hey Yara detected. बातचीत शुरू करने के लिए पहले साइन-इन करें।" else "Hey Yara detected. ऐप खोलकर बोलना शुरू करें।"
        }
    }

    val textToSpeech = remember(context) {
        TextToSpeech(context) { initStatus ->
            ttsReady = initStatus == TextToSpeech.SUCCESS
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            chatListState.animateScrollToItem(messages.lastIndex)
        }
    }

    DisposableEffect(context) {
        val wakeReceiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                when (intent?.action) {
                    WakeWordService.ACTION_WAKE_DETECTED -> {
                        status = "Hey Yara detected!"
                        startSpeechAfterWake()
                    }
                    WakeWordService.ACTION_STATE_CHANGED -> {
                        wakeWordActive = intent.getBooleanExtra(WakeWordService.EXTRA_LISTENING, false)
                        if (!wakeWordActive && status.startsWith("Hey Yara चालू है")) {
                            status = "Hey Yara listening बंद है।"
                        }
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(WakeWordService.ACTION_WAKE_DETECTED)
            addAction(WakeWordService.ACTION_STATE_CHANGED)
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(wakeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(wakeReceiver, filter)
        }
        onDispose { runCatching { context.unregisterReceiver(wakeReceiver) } }
    }

    DisposableEffect(speechRecognizer) {
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { isListening = true }
            override fun onBeginningOfSpeech() { status = "आवाज़ पहचान रहा हूँ…" }
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() { isListening = false }
            override fun onError(error: Int) {
                isListening = false
                submitVoiceResultAutomatically = false
                status = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "आवाज़ स्पष्ट नहीं मिली। फिर से बोलें।"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "कोई आवाज़ नहीं मिली। फिर से कोशिश करें।"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "माइक्रोफोन अनुमति उपलब्ध नहीं है।"
                    else -> "Voice Input पूरा नहीं हुआ (कोड $error)।"
                }
                if (restartWakeAfterVoiceTurn) {
                    restartWakeAfterVoiceTurn = false
                    startWakeWordListening()
                }
            }
            override fun onResults(results: Bundle?) {
                isListening = false
                val spokenText = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!spokenText.isNullOrBlank()) {
                    if (submitVoiceResultAutomatically) {
                        submitVoiceResultAutomatically = false
                        submitQuestion(spokenText)
                    } else {
                        draft = listOf(draft.trim(), spokenText.trim()).filter { it.isNotBlank() }.joinToString(" ")
                        status = "आवाज़ टेक्स्ट में बदल गई। भेजने से पहले जाँच लें।"
                    }
                } else {
                    status = "आवाज़ से टेक्स्ट नहीं मिला।"
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!partial.isNullOrBlank()) status = "सुन रहा हूँ: $partial"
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

            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                mainHandler.post { speakingMessage = null }
            }

            @Deprecated("Deprecated in Android API")
            override fun onError(utteranceId: String?) {
                mainHandler.post { speakingMessage = null }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                mainHandler.post { speakingMessage = null }
            }
        })
        onDispose {
            textToSpeech.stop()
            textToSpeech.shutdown()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF101B3A), Night, Color(0xFF090D19))))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(Brush.linearGradient(listOf(Cyan, Violet)), RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("N", color = Night, fontSize = 27.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("NEW ERA", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                Text("YOUR AI COMPANION", color = Muted, fontSize = 9.sp, letterSpacing = 2.sp)
            }
            Surface(color = Color(0xFF172C3B), shape = CircleShape) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(7.dp).background(if (idToken != null) Cyan else Violet, CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text(if (idToken != null) "CONNECTED" else "SECURE", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }

        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Panel)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("✦  MEET YARA", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text("आपका AI, आपकी नई शुरुआत।", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text("Ideas, learning और रोज़मर्रा के सवाल — एक ही जगह।", color = Muted, fontSize = 12.sp)
            }
        }

        if (idToken == null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF10182A))
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("SECURE SIGN IN", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    Text("Yara से जुड़ने के लिए Firebase अकाउंट इस्तेमाल करें।", color = Color.White, fontSize = 13.sp)
                    DarkField(apiKey, { apiKey = it }, "Firebase Web API Key", secret = true)
                    DarkField(email, { email = it }, "Email address", keyboardType = KeyboardType.Email)
                    DarkField(password, { password = it }, "Password", secret = true)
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
                                    status = "साइन-इन सफल। Yara तैयार है।"
                                } catch (error: Exception) {
                                    status = error.message ?: "साइन-इन नहीं हो पाया। Firebase सेटिंग जाँचें।"
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        enabled = !busy && apiKey.isNotBlank() && email.isNotBlank() && password.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Violet, contentColor = Color.White)
                    ) {
                        Text(if (busy) "कृपया प्रतीक्षा करें…" else "Continue to Yara  →", fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("CHAT WITH YARA", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    Text("आपकी बातचीत", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = {
                    idToken = null
                    status = "आप साइन-आउट हो गए हैं।"
                    messages.clear()
                    messages.add(ChatLine("assistant", "फिर से नमस्ते!"))
                }) { Text("Sign out", color = Muted) }
            }
        }

        Text(status, color = Muted, fontSize = 11.sp)

        LazyColumn(
            state = chatListState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            items(messages) { message ->
                MessageBubble(
                    message = message,
                    isSpeaking = speakingMessage == message.content,
                    canSpeak = ttsReady,
                    onCopy = {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard.setPrimaryClip(ClipData.newPlainText("Yara का जवाब", message.content))
                        Toast.makeText(context, "जवाब कॉपी हो गया", Toast.LENGTH_SHORT).show()
                    },
                    onToggleSpeech = {
                        if (speakingMessage == message.content) {
                            textToSpeech.stop()
                            speakingMessage = null
                        } else {
                            val language = if (message.content.any { it.code in 0x0900..0x097F }) {
                                Locale.forLanguageTag("hi-IN")
                            } else {
                                Locale.getDefault()
                            }
                            val selectedLanguage = if (textToSpeech.isLanguageAvailable(language) >= TextToSpeech.LANG_AVAILABLE) {
                                language
                            } else {
                                Locale.getDefault()
                            }
                            textToSpeech.language = selectedLanguage
                            speakingMessage = message.content
                            textToSpeech.speak(
                                message.content,
                                TextToSpeech.QUEUE_FLUSH,
                                null,
                                "yara_reply"
                            )
                        }
                    }
                )
            }
            if (idToken == null) {
                item {
                    Text("आप साइन-इन के बाद Yara से सवाल पूछ सकते हैं।", color = Muted, fontSize = 11.sp)
                }
            }
        }

        if (idToken != null) {
            Row(
                modifier = Modifier.fillMaxWidth().background(Color(0xFF17223A), RoundedCornerShape(20.dp)).padding(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Yara से कुछ पूछें…", color = Muted) },
                    shape = RoundedCornerShape(16.dp),
                    maxLines = 3,
                    enabled = !busy,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        cursorColor = Cyan
                    )
                )
                Spacer(Modifier.width(4.dp))
                Button(
                    onClick = {
                        if (isListening) {
                            speechRecognizer?.stopListening()
                            isListening = false
                            status = "Voice Input रोक दिया गया।"
                        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            val recognizer = speechRecognizer
                            if (recognizer == null) {
                                status = "इस डिवाइस पर Speech Recognition उपलब्ध नहीं है।"
                            } else {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                                }
                                isListening = true
                                status = "आवाज़ सुन रहा हूँ…"
                                recognizer.startListening(intent)
                            }
                        } else {
                            speechPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    enabled = !busy,
                    shape = RoundedCornerShape(15.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (isListening) Color(0xFFB84D66) else Color(0xFF263654)),
                    modifier = Modifier.size(48.dp)
                ) { Text(if (isListening) "■" else "🎙", fontSize = 17.sp) }
                Spacer(Modifier.width(4.dp))
                Button(
                    onClick = { submitQuestion(draft) },
                    enabled = !busy && draft.isNotBlank(),
                    shape = RoundedCornerShape(15.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Violet),
                    modifier = Modifier.height(48.dp)
                ) { Text(if (busy) "…" else "↑", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
            }
        } else {
            Text("NEW ERA  •  AI CHAT EXPERIENCE", color = Color(0xFF61708F), fontSize = 9.sp, letterSpacing = 1.4.sp)
        }
    }
}

@Composable
private fun DarkField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    secret: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    var valueVisible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (secret && !valueVisible) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        trailingIcon = {
            if (secret) {
                TextButton(onClick = { valueVisible = !valueVisible }) {
                    Text(if (valueVisible) "🙈" else "👁", color = Cyan)
                }
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedBorderColor = Cyan,
            unfocusedBorderColor = Color(0xFF34415C),
            focusedLabelColor = Cyan,
            unfocusedLabelColor = Muted,
            cursorColor = Cyan
        )
    )
}

@Composable
private fun MessageBubble(
    message: ChatLine,
    isSpeaking: Boolean,
    canSpeak: Boolean,
    onCopy: () -> Unit,
    onToggleSpeech: () -> Unit
) {
    val isUser = message.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(0.91f),
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 5.dp,
                bottomEnd = if (isUser) 5.dp else 18.dp
            ),
            colors = CardDefaults.cardColors(
                containerColor = if (isUser) Color(0xFF28335B) else Panel
            )
        ) {
            Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    if (isUser) "YOU" else "✦ YARA",
                    color = if (isUser) Color(0xFFB9C5FF) else Cyan,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Text(message.content, color = Color(0xFFF1F4FF), fontSize = 14.sp, lineHeight = 20.sp)
                if (!isUser) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onCopy) {
                            Text("कॉपी", color = Cyan, fontSize = 11.sp)
                        }
                        TextButton(
                            onClick = onToggleSpeech,
                            enabled = canSpeak || isSpeaking
                        ) {
                            Text(if (isSpeaking) "⏹ रोकें" else "🔊 सुनें", color = Cyan, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

private fun firebaseSignIn(apiKey: String, email: String, password: String): String {
    require(apiKey.isNotBlank()) { "Firebase Web API Key भरें।" }
    val url = "$FIREBASE_SIGN_IN_ENDPOINT?key=${URLEncoder.encode(apiKey, "UTF-8")}"
    val body = JSONObject()
        .put("email", email)
        .put("password", password)
        .put("returnSecureToken", true)
        .toString()
    val response = postJson(url, body)
    val token = response.optString("idToken")
    if (token.isBlank()) throw IllegalStateException("Firebase ने ID token नहीं दिया।")
    return token
}

private fun sendChat(token: String, history: List<ChatLine>): String {
    val messagesJson = JSONArray()
    history.forEach { line ->
        if (line.role == "user" || line.role == "assistant") {
            messagesJson.put(JSONObject().put("role", line.role).put("content", line.content))
        }
    }
    val response = postJson(
        CHAT_ENDPOINT,
        JSONObject().put("messages", messagesJson).toString(),
        token
    )
    val reply = response.optString("reply")
    if (reply.isBlank()) throw IllegalStateException("AI सेवा से खाली जवाब मिला।")
    return reply
}

private fun postJson(url: String, body: String, bearerToken: String? = null): JSONObject {
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 15_000
        readTimeout = 30_000
        doOutput = true
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
        setRequestProperty("Accept", "application/json")
        if (bearerToken != null) setRequestProperty("Authorization", "Bearer $bearerToken")
    }
    try {
        connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val statusCode = connection.responseCode
        val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
        val responseText = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        val response = try { JSONObject(responseText) } catch (_: Exception) { JSONObject() }
        if (statusCode !in 200..299) {
            val firebaseError = response.optJSONObject("error")?.optString("message")
            val workerError = response.optString("error")
            val detail = when (firebaseError?.uppercase()) {
                "INVALID_LOGIN_CREDENTIALS", "EMAIL_NOT_FOUND", "INVALID_PASSWORD" ->
                    "ईमेल या पासवर्ड सही नहीं है। Firebase Authentication में इसी यूज़र का Email/Password अकाउंट जाँचें।"
                "USER_DISABLED" -> "यह Firebase अकाउंट बंद है। Firebase Console में अकाउंट की स्थिति जाँचें।"
                "OPERATION_NOT_ALLOWED" -> "Firebase Console में Authentication → Sign-in method → Email/Password सक्षम करें।"
                "API_KEY_INVALID", "INVALID_API_KEY" -> "Firebase Web API Key गलत है। Firebase Project Settings से Web API Key जाँचें।"
                "TOO_MANY_ATTEMPTS_TRY_LATER" -> "कई असफल प्रयास हुए हैं। थोड़ी देर बाद फिर कोशिश करें।"
                "INVALID_EMAIL" -> "ईमेल पता सही प्रारूप में दर्ज करें।"
                else -> when {
                    !firebaseError.isNullOrBlank() -> firebaseError
                    workerError.isNotBlank() -> workerError
                    else -> "HTTP $statusCode"
                }
            }
            throw IllegalStateException("साइन-इन/कनेक्शन समस्या: $detail")
        }
        return response
    } finally {
        connection.disconnect()
    }
}
