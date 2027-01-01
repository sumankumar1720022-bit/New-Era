package com.newera.ai

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

internal val AuroraBgTop = Color(0xFF0C142B)
internal val AuroraBgMid = Color(0xFF070B16)
internal val AuroraBgBottom = Color(0xFF050811)
internal val AuroraSurface = Color(0xFF10182D)
internal val AuroraSurfaceElevated = Color(0xFF17223E)
internal val AuroraUserBubble = Color(0xFF233262)
internal val AuroraBorder = Color(0xFF233252)
internal val AuroraCyan = Color(0xFF38E8F5)
internal val AuroraViolet = Color(0xFF8E72FF)
internal val AuroraEmerald = Color(0xFF34D399)
internal val AuroraCoral = Color(0xFFF87171)
internal val AuroraText = Color(0xFFF2F6FF)
internal val AuroraMuted = Color(0xFF94A3C4)

@Composable
internal fun YaraOrb(
    size: Dp = 44.dp,
    listening: Boolean = false,
    thinking: Boolean = false,
    audioLevel: Float = 0f,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "yara_orb")
    val pulse by transition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (listening) 700 else if (thinking) 950 else 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (thinking) 2400 else 6500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    val primary = if (listening) AuroraEmerald else if (thinking) AuroraViolet else AuroraCyan
    val secondary = if (listening) AuroraCyan else AuroraViolet
    val reactivePulse = pulse + audioLevel.coerceIn(0f, 1f) * 0.24f

    Canvas(modifier = modifier.size(size)) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val baseRadius = this.size.minDimension / 2f

        // Outer ambient halo
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = 0.36f), Color.Transparent),
                center = center,
                radius = baseRadius * reactivePulse
            ),
            radius = baseRadius * reactivePulse,
            center = center
        )

        // Core rotating gradient sphere
        val rad = Math.toRadians(rotation.toDouble())
        val highlight = Offset(
            x = center.x + (cos(rad) * baseRadius * 0.25f).toFloat(),
            y = center.y + (sin(rad) * baseRadius * 0.25f).toFloat()
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.85f), primary, secondary.copy(alpha = 0.9f), AuroraBgTop),
                center = highlight,
                radius = baseRadius * 0.95f
            ),
            radius = baseRadius * 0.64f * (0.96f + (reactivePulse - 0.88f) * 0.3f),
            center = center
        )

        // Inner crisp specular ring
        drawCircle(
            color = Color.White.copy(alpha = 0.22f),
            radius = baseRadius * 0.42f,
            center = Offset(center.x - baseRadius * 0.1f, center.y - baseRadius * 0.1f)
        )
    }
}

@Composable
internal fun AuroraField(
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
        label = { Text(label, fontSize = 13.sp) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        visualTransformation = if (secret && !valueVisible) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = {
            if (secret) {
                TextButton(onClick = { valueVisible = !valueVisible }) {
                    Text(if (valueVisible) "Hide" else "Show", color = AuroraCyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = AuroraText,
            unfocusedTextColor = AuroraText,
            focusedContainerColor = Color(0xFF0B1224),
            unfocusedContainerColor = Color(0xFF0B1224),
            focusedBorderColor = AuroraCyan,
            unfocusedBorderColor = AuroraBorder,
            focusedLabelColor = AuroraCyan,
            unfocusedLabelColor = AuroraMuted,
            cursorColor = AuroraCyan
        )
    )
}

@Composable
internal fun ModePillBar(
    selectedMode: ResponseMode,
    onSelectMode: (ResponseMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ResponseMode.entries.forEach { mode ->
            val selected = mode == selectedMode
            Surface(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onSelectMode(mode) },
                color = if (selected) AuroraCyan.copy(alpha = 0.16f) else AuroraSurface.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, if (selected) AuroraCyan.copy(alpha = 0.7f) else AuroraBorder),
                shape = CircleShape
            ) {
                Text(
                    text = mode.badge,
                    color = if (selected) AuroraCyan else AuroraMuted,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
internal fun QuickPromptsSection(
    onPickPrompt: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val suggestions = listOf(
        "📰 आज की ताज़ा खबर क्या है?" to "लाइव न्यूज़",
        "🌍 भारत की राजधानी और इतिहास बताओ" to "Verified Fact",
        "🧮 15% of 2,480 step by step निकालो" to "सटीक गणित",
        "✍️ छुट्टी के लिए हिंदी में प्रोफेशनल ईमेल लिखो" to "Writing",
        "💡 एक छोटे ऑनलाइन बिज़नेस के 5 आइडिया दो" to "Ideas"
    )
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "TRY ASKING YARA",
            color = AuroraMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.6.sp
        )
        suggestions.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { (prompt, tag) ->
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onPickPrompt(prompt.substringAfter(" ").trim()) },
                        color = AuroraSurface,
                        border = BorderStroke(1.dp, AuroraBorder),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = tag.uppercase(),
                                color = AuroraCyan.copy(alpha = 0.9f),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = prompt,
                                color = AuroraText,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun ThinkingBubble() {
    val transition = rememberInfiniteTransition(label = "thinking")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start
    ) {
        Surface(
            color = AuroraSurface,
            border = BorderStroke(1.dp, AuroraViolet.copy(alpha = 0.35f)),
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 6.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text("✦ YARA", color = AuroraCyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Spacer(Modifier.width(4.dp))
                repeat(3) { index ->
                    val alpha by transition.animateFloat(
                        initialValue = 0.25f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(650, delayMillis = index * 180, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "dot_$index"
                    )
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(AuroraCyan.copy(alpha = alpha), CircleShape)
                    )
                }
            }
        }
    }
}

@Composable
internal fun MessageBubble(
    message: ChatLine,
    isSpeaking: Boolean,
    canSpeak: Boolean,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onToggleSpeech: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onRetry: ((String) -> Unit)? = null
) {
    val isUser = message.role == "user"
    val timeLabel = remember(message.timestamp) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestamp))
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(if (isUser) 0.86f else 0.94f),
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (isUser) 20.dp else 5.dp,
                bottomEnd = if (isUser) 5.dp else 20.dp
            ),
            colors = CardDefaults.cardColors(
                containerColor = when {
                    message.isError -> Color(0xFF2B141D)
                    isUser -> AuroraUserBubble
                    else -> AuroraSurface
                }
            ),
            border = BorderStroke(
                1.dp,
                when {
                    message.isError -> AuroraCoral.copy(alpha = 0.5f)
                    isUser -> AuroraViolet.copy(alpha = 0.35f)
                    else -> AuroraBorder
                }
            )
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = when {
                                message.isError -> "⚠ ERROR"
                                isUser -> "YOU"
                                else -> "✦ YARA"
                            },
                            color = when {
                                message.isError -> AuroraCoral
                                isUser -> Color(0xFFC5CEFF)
                                else -> AuroraCyan
                            },
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                        val grounded = message.meta?.grounded
                        if (!isUser && (grounded == "news" || grounded == "wikipedia")) {
                            Surface(
                                color = AuroraEmerald.copy(alpha = 0.14f),
                                shape = CircleShape,
                                border = BorderStroke(0.5.dp, AuroraEmerald.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = if (grounded == "news") "● Live News" else "● Verified",
                                    color = AuroraEmerald,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val ms = message.meta?.responseTimeMs ?: 0L
                        if (!isUser && ms > 0L) {
                            Text(
                                text = String.format(Locale.US, "%.1fs", ms / 1000.0),
                                color = AuroraMuted.copy(alpha = 0.7f),
                                fontSize = 9.sp
                            )
                        }
                        Text(
                            text = timeLabel,
                            color = AuroraMuted.copy(alpha = 0.7f),
                            fontSize = 9.sp
                        )
                    }
                }

                if (isUser || message.isError) {
                    Text(
                        text = message.content,
                        color = if (message.isError) Color(0xFFFFD6DB) else AuroraText,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                } else {
                    FormattedMessageText(message.content)
                }

                if (message.sources.isNotEmpty()) {
                    HorizontalDivider(color = AuroraBorder.copy(alpha = 0.7f))
                    Text(
                        text = "SOURCES",
                        color = AuroraMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        message.sources.forEach { source ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onOpenUrl(source.url) },
                                color = AuroraSurfaceElevated,
                                border = BorderStroke(0.8.dp, AuroraBorder),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = source.title,
                                            color = AuroraText,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (source.type == "wikipedia") "Wikipedia · ${source.domain}" else source.domain,
                                            color = AuroraCyan.copy(alpha = 0.85f),
                                            fontSize = 10.sp,
                                            maxLines = 1
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text("↗", color = AuroraCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                if (!isUser && !message.isError) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MiniActionChip("Copy", onCopy)
                        MiniActionChip(
                            label = if (isSpeaking) "■ Stop" else "🔊 Listen",
                            enabled = canSpeak || isSpeaking,
                            accent = if (isSpeaking) AuroraCoral else AuroraCyan,
                            onClick = onToggleSpeech
                        )
                        MiniActionChip("Share", onShare)
                    }
                } else if (message.isError && message.retryQuery != null && onRetry != null) {
                    MiniActionChip(
                        label = "↻ फिर से कोशिश करें",
                        accent = AuroraCyan,
                        onClick = { onRetry(message.retryQuery) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniActionChip(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    accent: Color = AuroraMuted
) {
    Surface(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        color = Color(0xFF141E36),
        border = BorderStroke(0.6.dp, if (enabled) accent.copy(alpha = 0.35f) else AuroraBorder.copy(alpha = 0.3f)),
        shape = CircleShape
    ) {
        Text(
            text = label,
            color = if (enabled) accent else AuroraMuted.copy(alpha = 0.4f),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun FormattedMessageText(content: String) {
    val segments = remember(content) { splitCodeBlocks(content) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        segments.forEach { (isCode, text) ->
            if (isCode) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFF080D1C),
                    border = BorderStroke(0.8.dp, AuroraBorder),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = text.trimEnd(),
                        color = Color(0xFFB7F4FF),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            } else {
                val annotated = remember(text) { parseInlineMarkdown(text) }
                Text(
                    text = annotated,
                    color = AuroraText,
                    fontSize = 14.sp,
                    lineHeight = 21.sp
                )
            }
        }
    }
}

private fun splitCodeBlocks(raw: String): List<Pair<Boolean, String>> {
    val parts = mutableListOf<Pair<Boolean, String>>()
    val regex = Regex("```[a-zA-Z0-9_-]*\\n?([\\s\\S]*?)```")
    var lastEnd = 0
    for (match in regex.findAll(raw)) {
        if (match.range.first > lastEnd) {
            val prose = raw.substring(lastEnd, match.range.first).trim('\n')
            if (prose.isNotBlank()) parts.add(false to prose)
        }
        val code = match.groupValues[1]
        if (code.isNotBlank()) parts.add(true to code)
        lastEnd = match.range.last + 1
    }
    if (lastEnd < raw.length) {
        val tail = raw.substring(lastEnd).trim('\n')
        if (tail.isNotBlank()) parts.add(false to tail)
    }
    return if (parts.isEmpty()) listOf(false to raw) else parts
}

private fun parseInlineMarkdown(raw: String): AnnotatedString {
    return buildAnnotatedString {
        val lines = raw.lines()
        lines.forEachIndexed { lineIndex, originalLine ->
            val trimmed = originalLine.trimStart()
            val (lineText, isHeading) = when {
                trimmed.startsWith("### ") -> trimmed.removePrefix("### ") to true
                trimmed.startsWith("## ") -> trimmed.removePrefix("## ") to true
                trimmed.startsWith("# ") -> trimmed.removePrefix("# ") to true
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> ("• " + trimmed.drop(2)) to false
                else -> originalLine to false
            }
            val startOfLine = length
            var i = 0
            while (i < lineText.length) {
                when {
                    lineText.startsWith("**", i) -> {
                        val end = lineText.indexOf("**", i + 2)
                        if (end != -1) {
                            val start = length
                            append(lineText.substring(i + 2, end))
                            addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.White), start, length)
                            i = end + 2
                        } else {
                            append(lineText[i]); i++
                        }
                    }
                    lineText[i] == '`' -> {
                        val end = lineText.indexOf('`', i + 1)
                        if (end != -1) {
                            val start = length
                            append(lineText.substring(i + 1, end))
                            addStyle(
                                SpanStyle(
                                    fontFamily = FontFamily.Monospace,
                                    color = AuroraCyan,
                                    background = Color(0xFF1A2847)
                                ),
                                start,
                                length
                            )
                            i = end + 1
                        } else {
                            append(lineText[i]); i++
                        }
                    }
                    lineText[i] == '*' && i + 1 < lineText.length && lineText[i + 1] != ' ' -> {
                        val end = lineText.indexOf('*', i + 1)
                        if (end != -1) {
                            val start = length
                            append(lineText.substring(i + 1, end))
                            addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
                            i = end + 1
                        } else {
                            append(lineText[i]); i++
                        }
                    }
                    else -> {
                        append(lineText[i]); i++
                    }
                }
            }
            if (isHeading) {
                addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = AuroraCyan, fontSize = 15.sp), startOfLine, length)
            }
            if (lineIndex < lines.lastIndex) append('\n')
        }
    }
}

@Composable
internal fun SettingsDialog(
    selectedMode: ResponseMode,
    voiceLanguage: VoiceLanguage,
    autoSpeak: Boolean,
    wakeWordActive: Boolean,
    onSelectMode: (ResponseMode) -> Unit,
    onSelectVoiceLanguage: (VoiceLanguage) -> Unit,
    onToggleAutoSpeak: (Boolean) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onTestHeyEra: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onClearChat: () -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AuroraSurface,
        titleContentColor = AuroraText,
        textContentColor = AuroraText,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                YaraOrb(size = 28.dp)
                Text("Era Settings", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("RESPONSE MODE", color = AuroraCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                    ModePillBar(selectedMode = selectedMode, onSelectMode = onSelectMode)
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("VOICE INPUT LANGUAGE", color = AuroraCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VoiceLanguage.entries.forEach { lang ->
                            val selected = lang == voiceLanguage
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectVoiceLanguage(lang) },
                                color = if (selected) AuroraViolet.copy(alpha = 0.25f) else AuroraSurfaceElevated,
                                border = BorderStroke(1.dp, if (selected) AuroraViolet else AuroraBorder),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        lang.label,
                                        color = if (selected) AuroraText else AuroraMuted,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = AuroraBorder)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-speak voice replies", color = AuroraText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text("बोलकर पूछने पर खुद जवाब पढ़कर सुनाए", color = AuroraMuted, fontSize = 10.sp)
                    }
                    Switch(
                        checked = autoSpeak,
                        onCheckedChange = onToggleAutoSpeak,
                        colors = SwitchDefaults.colors(checkedThumbColor = AuroraBgMid, checkedTrackColor = AuroraCyan)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Hey Era / Hey Yara", color = AuroraText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(if (wakeWordActive) "ऑन-डिवाइस listening चालू है" else "अभी बंद है", color = AuroraMuted, fontSize = 10.sp)
                    }
                    Switch(
                        checked = wakeWordActive,
                        onCheckedChange = onToggleWakeWord,
                        colors = SwitchDefaults.colors(checkedThumbColor = AuroraBgMid, checkedTrackColor = AuroraEmerald)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onDismiss(); onTestHeyEra() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF12303A), contentColor = AuroraCyan)
                    ) {
                        Text("🎙 Test Era", fontSize = 11.sp)
                    }
                    Button(
                        onClick = { onOpenBatterySettings() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AuroraSurfaceElevated, contentColor = AuroraText)
                    ) {
                        Text("🔋 Battery", fontSize = 11.sp)
                    }
                }

                HorizontalDivider(color = AuroraBorder)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onClearChat(); onDismiss() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AuroraSurfaceElevated, contentColor = AuroraText)
                    ) {
                        Text("New Chat", fontSize = 12.sp)
                    }
                    Button(
                        onClick = { onSignOut(); onDismiss() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3A1A26), contentColor = AuroraCoral)
                    ) {
                        Text("Sign out", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = AuroraCyan, fontWeight = FontWeight.Bold)
            }
        }
    )
}
