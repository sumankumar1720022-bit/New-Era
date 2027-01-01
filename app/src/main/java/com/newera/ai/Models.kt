package com.newera.ai

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class ChatSource(
    val title: String,
    val url: String,
    val domain: String,
    val seenDate: String,
    val type: String
)

internal data class ChatMeta(
    val provider: String,
    val mode: String,
    val grounded: String,
    val responseTimeMs: Long
)

internal data class ChatLine(
    val id: String = UUID.randomUUID().toString(),
    val role: String,
    val content: String,
    val isGreeting: Boolean = false,
    val sources: List<ChatSource> = emptyList(),
    val meta: ChatMeta? = null,
    val isError: Boolean = false,
    val retryQuery: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

internal enum class ResponseMode(val apiKey: String, val label: String, val badge: String) {
    ACCURATE("accurate", "Accurate", "🎯 Accurate"),
    CONCISE("concise", "Concise", "⚡ Concise"),
    DETAILED("detailed", "Detailed", "📚 Detailed"),
    CREATIVE("creative", "Creative", "✨ Creative");

    companion object {
        fun fromKey(value: String?): ResponseMode =
            entries.firstOrNull { it.apiKey == value } ?: ACCURATE
    }
}

internal enum class VoiceLanguage(val prefKey: String, val label: String, val localeTag: String?) {
    AUTO("auto", "Auto", null),
    HINDI("hi", "हिन्दी", "hi-IN"),
    ENGLISH("en", "English", "en-IN");

    companion object {
        fun fromKey(value: String?): VoiceLanguage =
            entries.firstOrNull { it.prefKey == value } ?: AUTO
    }
}

internal fun defaultGreeting(): ChatLine = ChatLine(
    role = "assistant",
    content = "नमस्ते! मैं **Yara** हूँ — आपकी स्मार्ट AI असिस्टेंट।\nआप हिंदी, Hinglish या English में लिखकर या बोलकर कुछ भी पूछ सकते हैं।",
    isGreeting = true
)

internal const val PREF_CHAT_HISTORY = "yara_chat_history_v2"
internal const val PREF_RESPONSE_MODE = "yara_response_mode"
internal const val PREF_VOICE_LANGUAGE = "yara_voice_language"
internal const val PREF_AUTO_SPEAK = "yara_auto_speak"

private const val MAX_SAVED_MESSAGES = 40

internal fun saveChatHistory(prefs: SharedPreferences, messages: List<ChatLine>) {
    val array = JSONArray()
    messages
        .filter { !it.isError }
        .takeLast(MAX_SAVED_MESSAGES)
        .forEach { line ->
            val obj = JSONObject()
                .put("id", line.id)
                .put("role", line.role)
                .put("content", line.content)
                .put("isGreeting", line.isGreeting)
                .put("timestamp", line.timestamp)
            if (line.sources.isNotEmpty()) {
                val sourcesArray = JSONArray()
                line.sources.forEach { source ->
                    sourcesArray.put(
                        JSONObject()
                            .put("title", source.title)
                            .put("url", source.url)
                            .put("domain", source.domain)
                            .put("seenDate", source.seenDate)
                            .put("type", source.type)
                    )
                }
                obj.put("sources", sourcesArray)
            }
            line.meta?.let { meta ->
                obj.put(
                    "meta",
                    JSONObject()
                        .put("provider", meta.provider)
                        .put("mode", meta.mode)
                        .put("grounded", meta.grounded)
                        .put("responseTimeMs", meta.responseTimeMs)
                )
            }
            array.put(obj)
        }
    prefs.edit().putString(PREF_CHAT_HISTORY, array.toString()).apply()
}

internal fun loadChatHistory(prefs: SharedPreferences): List<ChatLine> {
    val raw = prefs.getString(PREF_CHAT_HISTORY, null).orEmpty()
    if (raw.isBlank()) return listOf(defaultGreeting())
    return runCatching {
        val array = JSONArray(raw)
        val parsed = mutableListOf<ChatLine>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val role = obj.optString("role")
            val content = obj.optString("content")
            if ((role != "user" && role != "assistant") || content.isBlank()) continue

            val sources = mutableListOf<ChatSource>()
            val sourcesArr = obj.optJSONArray("sources")
            if (sourcesArr != null) {
                for (j in 0 until sourcesArr.length()) {
                    val s = sourcesArr.optJSONObject(j) ?: continue
                    val url = s.optString("url")
                    if (url.startsWith("https://") || url.startsWith("http://")) {
                        sources.add(
                            ChatSource(
                                title = s.optString("title").ifBlank { s.optString("domain") },
                                url = url,
                                domain = s.optString("domain"),
                                seenDate = s.optString("seenDate"),
                                type = s.optString("type").ifBlank { "news" }
                            )
                        )
                    }
                }
            }

            val metaObj = obj.optJSONObject("meta")
            val meta = metaObj?.let {
                ChatMeta(
                    provider = it.optString("provider"),
                    mode = it.optString("mode"),
                    grounded = it.optString("grounded"),
                    responseTimeMs = it.optLong("responseTimeMs", 0L)
                )
            }

            parsed.add(
                ChatLine(
                    id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                    role = role,
                    content = content,
                    isGreeting = obj.optBoolean("isGreeting", false),
                    sources = sources,
                    meta = meta,
                    timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                )
            )
        }
        if (parsed.isEmpty()) listOf(defaultGreeting()) else parsed
    }.getOrDefault(listOf(defaultGreeting()))
}
