package com.persona.keyboard.ui.keyboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.persona.keyboard.PersonaApp
import com.persona.keyboard.ai.AiMode
import com.persona.keyboard.ai.AiResult
import com.persona.keyboard.core.KeyboardSettings
import com.persona.keyboard.ime.KeyboardEngine
import com.persona.keyboard.ime.KeyboardState
import com.persona.keyboard.ime.Panel
import com.persona.keyboard.ime.PersonaIME
import com.persona.keyboard.theme.KeyboardTheme
import kotlinx.coroutines.delay

@Composable
fun AiPanel(
    height: Dp,
    theme: KeyboardTheme,
    engine: KeyboardEngine,
    state: KeyboardState,
    settings: KeyboardSettings,
    ime: PersonaIME,
) {
    Column(Modifier.fillMaxWidth().height(height)) {
        Row(
            Modifier.fillMaxWidth().height(Dimens.toolbar).padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolIcon(theme, Icons.AutoMirrored.Outlined.ArrowBack, "Back") { state.panel = Panel.KEYBOARD }
            LazyRow(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                items(AiMode.entries) { mode ->
                    Chip(theme, null, "${mode.icon} ${mode.title}", selected = state.aiMode == mode) {
                        if (mode == AiMode.REPLY) state.aiContext = PersonaApp.instance.clipboard.latestText()?.trim()
                        engine.runAi(mode)
                    }
                }
            }
            ToolIcon(theme, Icons.Outlined.Refresh, "Regenerate") {
                if (!state.aiOnSelection) state.aiSource = engine.currentFieldText().trim().ifEmpty { state.aiSource }
                engine.runAi()
            }
        }

        // What the AI is working from
        val sourceLine = when {
            state.aiMode == AiMode.REPLY -> "↩ Replying to: " + (state.aiContext ?: "copy a message first") +
                (if (state.aiSource.isNotBlank()) "   ·  idea: ${state.aiSource}" else "")
            state.aiOnSelection -> "✂️ Selected text: " + state.aiSource
            else -> "✏️ " + state.aiSource.ifBlank { "(text box is empty)" }
        }
        Text(
            sourceLine.replace('\n', ' '), color = theme.subText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
        )

        Box(Modifier.weight(1f).fillMaxWidth()) {
            val error = state.aiError
            when {
                error != null -> Column(
                    Modifier.fillMaxSize().padding(20.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("✨", fontSize = 28.sp)
                    Text(error, color = theme.text, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                    Row(Modifier.padding(top = 12.dp)) {
                        if (state.aiNeedsKey) Chip(theme, null, "Add API key", accent = true) { ime.openSettings("ai") }
                        else Chip(theme, null, "Try again", accent = true) {
                            state.aiSource = engine.currentFieldText().trim()
                            state.aiContext = PersonaApp.instance.clipboard.latestText()?.trim()
                            engine.runAi()
                        }
                    }
                }
                state.aiLoading -> LazyColumn(contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val labels = if (state.aiMode == AiMode.REWRITE || state.aiMode == AiMode.REPLY)
                        settings.activePersonas.map { "${it.emoji} ${it.name}" } else listOf("✨ Thinking…")
                    items(labels) { ShimmerCard(theme, it) }
                }
                else -> LazyColumn(contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(state.aiResults, key = { i, r -> "$i${r.text.hashCode()}" }) { i, r ->
                        ResultCard(theme, r, i, useLabel = when {
                            state.aiMode == AiMode.ASK -> "Insert"
                            state.aiOnSelection -> "Replace selection"
                            else -> "Use this"
                        }, showInsert = state.aiMode != AiMode.ASK, onUse = { engine.applyAiResult(r.text) }, onCopy = {
                            PersonaApp.instance.clipboard.copy(r.text)
                        }, onInsert = { engine.applyAiResult(r.text, replace = false) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultCard(
    theme: KeyboardTheme,
    result: AiResult,
    index: Int,
    useLabel: String,
    showInsert: Boolean,
    onUse: () -> Unit,
    onCopy: () -> Unit,
    onInsert: () -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(index * 70L); visible = true }
    AnimatedVisibility(visible, enter = fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 3 }) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(theme.key).clickable(onClick = onUse)
                .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(26.dp).clip(CircleShape).background(theme.accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) { Text(result.emoji, fontSize = 13.sp) }
                Text(
                    result.label, color = theme.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
                Box(Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onCopy), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.ContentCopy, "Copy", tint = theme.subText, modifier = Modifier.size(17.dp))
                }
            }
            Text(
                result.text, color = theme.text, fontSize = 15.5.sp, lineHeight = 22.sp,
                modifier = Modifier.padding(top = 6.dp, end = 4.dp),
            )
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    useLabel, color = theme.accentText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape).background(theme.accent).clickable(onClick = onUse)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
                if (showInsert) Text(
                    "Insert at cursor", color = theme.text, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 8.dp).clip(CircleShape).background(theme.panel).clickable(onClick = onInsert)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun ShimmerCard(theme: KeyboardTheme, label: String) {
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(-300f, 1200f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "x")
    val brush = Brush.linearGradient(
        listOf(theme.text.copy(alpha = 0.06f), theme.text.copy(alpha = 0.16f), theme.text.copy(alpha = 0.06f)),
        start = Offset(x, 0f), end = Offset(x + 300f, 0f),
    )
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(theme.key).padding(14.dp)) {
        Text(label, color = theme.accent.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(12.dp).clip(CircleShape).background(brush))
        Box(Modifier.padding(top = 6.dp).fillMaxWidth(0.6f).height(12.dp).clip(CircleShape).background(brush))
    }
}

