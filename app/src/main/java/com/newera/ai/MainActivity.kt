package com.newera.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.Locale

private data class ChatMessage(val text: String, val fromUser: Boolean)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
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
        mutableStateListOf(
            ChatMessage(
                "नमस्ते! मैं Yara हूँ। अभी मेरा शुरुआती चैट इंटरफेस तैयार हो रहा है।",
                fromUser = false
            )
        )
    }
    var draft by remember { mutableStateOf("") }
    var ttsReady by remember { mutableStateOf(false) }
    var speakingMessage by remember { mutableStateOf<String?>(null) }

    val textToSpeech = remember(context) {
        TextToSpeech(context) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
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
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("New Era", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Yara • आपका AI assistant",
            style = MaterialTheme.typography.bodyMedium
        )

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages) { message ->
                MessageBubble(
                    message = message,
                    isSpeaking = speakingMessage == message.text,
                    canSpeak = ttsReady,
                    onCopy = {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard.setPrimaryClip(ClipData.newPlainText("Yara का जवाब", message.text))
                        Toast.makeText(context, "जवाब कॉपी हो गया", Toast.LENGTH_SHORT).show()
                    },
                    onToggleSpeech = {
                        if (speakingMessage == message.text) {
                            textToSpeech.stop()
                            speakingMessage = null
                        } else {
                            val language = if (message.text.any { it in '\u0900'..'\u097F' }) {
                                Locale.forLanguageTag("hi-IN")
                            } else {
                                Locale.getDefault()
                            }
                            if (textToSpeech.isLanguageAvailable(language) >= TextToSpeech.LANG_AVAILABLE) {
                                textToSpeech.language = language
                            } else {
                                textToSpeech.language = Locale.getDefault()
                            }
                            speakingMessage = message.text
                            textToSpeech.speak(
                                message.text,
                                TextToSpeech.QUEUE_FLUSH,
                                null,
                                "yara_reply"
                            )
                        }
                    }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("अपना सवाल लिखें…") },
                shape = RoundedCornerShape(24.dp),
                maxLines = 3
            )
            Button(
                onClick = {
                    val question = draft.trim()
                    if (question.isNotEmpty()) {
                        messages.add(ChatMessage(question, fromUser = true))
                        messages.add(
                            ChatMessage(
                                "आपका सवाल मिल गया। अगला चरण AI सेवा से सुरक्षित कनेक्शन जोड़ना है।",
                                fromUser = false
                            )
                        )
                        draft = ""
                    }
                },
                enabled = draft.isNotBlank()
            ) {
                Text("भेजें")
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    isSpeaking: Boolean,
    canSpeak: Boolean,
    onCopy: () -> Unit,
    onToggleSpeech: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyLarge
            )
            if (!message.fromUser) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onCopy) {
                        Text("कॉपी")
                    }
                    TextButton(
                        onClick = onToggleSpeech,
                        enabled = canSpeak || isSpeaking
                    ) {
                        Text(if (isSpeaking) "⏹ रोकें" else "🔊 सुनें")
                    }
                }
            }
        }
    }
}
