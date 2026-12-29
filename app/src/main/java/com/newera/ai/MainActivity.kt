package com.newera.ai

import android.os.Bundle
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private const val CHAT_ENDPOINT = "https://new-era-ai.sumankumar1720022.workers.dev/v1/chat"
private const val FIREBASE_SIGN_IN_ENDPOINT = "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword"

private data class ChatLine(val role: String, val content: String)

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
    val messages = remember {
        mutableStateListOf(
            ChatLine("assistant", "नमस्ते! मैं Yara हूँ। Firebase से साइन-इन करके मुझसे बात शुरू करें।")
        )
    }
    val scope = rememberCoroutineScope()
    var apiKey by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var idToken by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("पहले Firebase Email/Password से साइन-इन करें।") }
    var busy by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("New Era", style = MaterialTheme.typography.headlineMedium)
        Text("Yara • AI assistant", style = MaterialTheme.typography.bodyMedium)

        if (idToken == null) {
            Text("Firebase कनेक्शन")
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Firebase Web API Key") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Firebase account email") },
                singleLine = true
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Password") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true
            )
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
                            status = "साइन-इन सफल। अब Yara से बात कर सकते हैं।"
                        } catch (error: Exception) {
                            status = error.message ?: "साइन-इन नहीं हो पाया। Firebase सेटिंग जाँचें।"
                        } finally {
                            busy = false
                        }
                    }
                },
                enabled = !busy && apiKey.isNotBlank() && email.isNotBlank() && password.isNotBlank()
            ) {
                Text(if (busy) "कृपया प्रतीक्षा करें…" else "Firebase Sign in")
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Firebase: Connected", modifier = Modifier.weight(1f))
                Button(onClick = {
                    idToken = null
                    status = "आप साइन-आउट हो गए हैं।"
                    messages.clear()
                    messages.add(ChatLine("assistant", "फिर से नमस्ते!"))
                }) { Text("Sign out") }
            }
        }

        Text(status, style = MaterialTheme.typography.bodySmall)

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages) { message ->
                MessageBubble(message)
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
                maxLines = 3,
                enabled = idToken != null && !busy
            )
            Button(
                onClick = {
                    val question = draft.trim()
                    val token = idToken
                    if (question.isNotEmpty() && token != null) {
                        messages.add(ChatLine("user", question))
                        draft = ""
                        busy = true
                        status = "Yara जवाब तैयार कर रही है…"
                        val history = messages.takeLast(12).toList()
                        scope.launch {
                            try {
                                val reply = withContext(Dispatchers.IO) {
                                    sendChat(token, history)
                                }
                                messages.add(ChatLine("assistant", reply))
                                status = "जवाब मिल गया।"
                            } catch (error: Exception) {
                                status = error.message ?: "AI सेवा से कनेक्शन नहीं हो पाया।"
                            } finally {
                                busy = false
                            }
                        }
                    }
                },
                enabled = idToken != null && !busy && draft.isNotBlank()
            ) {
                Text(if (busy) "…" else "भेजें")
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
            messagesJson.put(
                JSONObject()
                    .put("role", line.role)
                    .put("content", line.content)
            )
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
        connection.outputStream.use { output ->
            output.write(body.toByteArray(Charsets.UTF_8))
        }
        val statusCode = connection.responseCode
        val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
        val responseText = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        val response = try {
            JSONObject(responseText)
        } catch (_: Exception) {
            JSONObject()
        }
        if (statusCode !in 200..299) {
            val firebaseError = response.optJSONObject("error")?.optString("message")
            val workerError = response.optString("error")
            val detail = when {
                !firebaseError.isNullOrBlank() -> firebaseError
                workerError.isNotBlank() -> workerError
                else -> "HTTP $statusCode"
            }
            throw IllegalStateException("कनेक्शन त्रुटि: $detail")
        }
        return response
    } finally {
        connection.disconnect()
    }
}

@Composable
private fun MessageBubble(message: ChatLine) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Text(
            text = if (message.role == "user") "आप: ${message.content}" else "Yara: ${message.content}",
            modifier = Modifier.padding(14.dp),
            style = MaterialTheme.typography.bodyLarge
        )
    }
}
