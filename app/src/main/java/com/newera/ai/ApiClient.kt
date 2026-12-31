package com.newera.ai

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

internal const val CHAT_ENDPOINT = "https://new-era-ai.sumankumar1720022.workers.dev/v1/chat"
internal const val FIREBASE_SIGN_IN_ENDPOINT = "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword"

internal data class ChatApiResponse(
    val reply: String,
    val sources: List<ChatSource>,
    val meta: ChatMeta?
)

internal fun firebaseSignIn(apiKey: String, email: String, password: String): String {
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

internal fun sendChat(
    token: String,
    history: List<ChatLine>,
    mode: ResponseMode
): ChatApiResponse {
    val messagesJson = JSONArray()
    history
        .filter { !it.isGreeting && !it.isError && (it.role == "user" || it.role == "assistant") }
        .takeLast(12)
        .forEach { line ->
            messagesJson.put(JSONObject().put("role", line.role).put("content", line.content))
        }
    val payload = JSONObject()
        .put("messages", messagesJson)
        .put("mode", mode.apiKey)
        .put("inlineSources", false)
        .toString()
    val response = postJson(CHAT_ENDPOINT, payload, token)
    val reply = response.optString("reply")
    if (reply.isBlank()) throw IllegalStateException("AI सेवा से खाली जवाब मिला। कृपया फिर से कोशिश करें।")

    val sources = mutableListOf<ChatSource>()
    val sourcesArray = response.optJSONArray("sources")
    if (sourcesArray != null) {
        for (i in 0 until sourcesArray.length()) {
            val item = sourcesArray.optJSONObject(i) ?: continue
            val url = item.optString("url")
            if (!url.startsWith("https://") && !url.startsWith("http://")) continue
            sources.add(
                ChatSource(
                    title = item.optString("title").ifBlank { item.optString("domain") },
                    url = url,
                    domain = item.optString("domain"),
                    seenDate = item.optString("seenDate"),
                    type = item.optString("type").ifBlank { "news" }
                )
            )
        }
    }

    val metaObj = response.optJSONObject("meta")
    val meta = metaObj?.let {
        ChatMeta(
            provider = it.optString("provider"),
            mode = it.optString("mode"),
            grounded = it.optString("grounded"),
            responseTimeMs = it.optLong("responseTimeMs", 0L)
        )
    }

    return ChatApiResponse(reply = reply, sources = sources, meta = meta)
}

internal fun stripMarkdownForSpeech(text: String): String {
    return text
        .replace(Regex("```[\\s\\S]*?```"), " कोड ब्लॉक। ")
        .replace(Regex("`([^`]*)`"), "$1")
        .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
        .replace(Regex("\\*([^*]+)\\*"), "$1")
        .replace(Regex("^#{1,6}\\s*", RegexOption.MULTILINE), "")
        .replace(Regex("^[•\\-*]\\s+", RegexOption.MULTILINE), "")
        .replace(Regex("https?://\\S+"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
}

private fun postJson(url: String, body: String, bearerToken: String? = null): JSONObject {
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 15_000
        readTimeout = 35_000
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
        val response = try {
            JSONObject(responseText)
        } catch (_: Exception) {
            JSONObject()
        }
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
                    statusCode == 401 -> "आपका सेशन समाप्त हो गया है। कृपया Sign out करके दोबारा साइन-इन करें।"
                    statusCode == 429 -> "बहुत ज़्यादा अनुरोध भेजे गए हैं। कुछ सेकंड बाद फिर कोशिश करें।"
                    !firebaseError.isNullOrBlank() -> firebaseError
                    workerError.isNotBlank() -> workerError
                    else -> "HTTP $statusCode"
                }
            }
            throw IllegalStateException(detail)
        }
        return response
    } finally {
        connection.disconnect()
    }
}
