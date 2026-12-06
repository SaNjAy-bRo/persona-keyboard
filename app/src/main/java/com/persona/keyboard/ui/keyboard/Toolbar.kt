@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.persona.keyboard.ui.keyboard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.persona.keyboard.PersonaApp
import com.persona.keyboard.core.KeyboardSettings
import com.persona.keyboard.ime.Feedback
import com.persona.keyboard.ime.KeyboardEngine
import com.persona.keyboard.ime.KeyboardState
import com.persona.keyboard.ime.Panel
import com.persona.keyboard.ime.PersonaIME
import com.persona.keyboard.layout.FieldKind
import com.persona.keyboard.theme.KeyboardTheme
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class BarMode { SWIPE_DELETE, TOAST, UNDO, SUGGESTIONS, CLIP, TOOLS }

@Composable
fun KeyboardToolbar(
    state: KeyboardState,
    engine: KeyboardEngine,
    theme: KeyboardTheme,
    settings: KeyboardSettings,
    ime: PersonaIME,
) {
    val app = PersonaApp.instance
    val freshClip by app.clipboard.freshClip.collectAsState()
    val clipIsFresh = freshClip?.let { System.currentTimeMillis() - it.time < 90_000 } == true &&
        settings.showRecentClip && state.field != FieldKind.PASSWORD

    val mode = when {
        state.swipeDeleteActive -> BarMode.SWIPE_DELETE
        state.toast != null -> BarMode.TOAST
        state.undoDeleted != null -> BarMode.UNDO
        state.suggestions.words.isNotEmpty() || state.emojiSuggestions.isNotEmpty() -> BarMode.SUGGESTIONS
        clipIsFresh -> BarMode.CLIP
        else -> BarMode.TOOLS
    }

    // Red sweep that runs across the bar after a swipe-delete / clear.
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(state.sweep) {
        if (state.sweep > 0) {
            sweep.snapTo(0f)
            sweep.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
            sweep.snapTo(0f)
        }
    }

    Box(
        Modifier
            .fillMaxWidth()
            .height(Dimens.toolbar)
            .drawWithContent {
                drawContent()
                val p = sweep.value
                if (p > 0f) {
                    val x = size.width * (1f - p)
                    drawRect(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, theme.danger.copy(alpha = 0.45f * (1f - p)), Color.Transparent),
                            startX = x - size.width * 0.35f, endX = x + size.width * 0.35f,
                        ),
                        topLeft = Offset.Zero, size = Size(size.width, size.height),
                    )
                }
            },
    ) {
        AnimatedContent(
            targetState = mode,
            transitionSpec = {
                (fadeIn(tween(140)) + slideInVertically(tween(160)) { it / 3 }) togetherWith
                    (fadeOut(tween(90)) + slideOutVertically(tween(120)) { -it / 3 })
            },
            label = "toolbar",
        ) { m ->
            when (m) {
                BarMode.SWIPE_DELETE -> SwipeDeleteChip(state.swipeDeleteCount, theme)
                BarMode.TOAST -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(state.toast.orEmpty(), color = theme.text, fontSize = 14.sp)
                }
                BarMode.UNDO -> Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Chip(theme, Icons.AutoMirrored.Outlined.Undo, "Undo delete", accent = true) { engine.undoDelete() }
                    Spacer(Modifier.weight(1f))
                    ToolIcons(state, engine, theme, settings, ime, compact = true)
                }
                BarMode.SUGGESTIONS -> SuggestionStrip(state, engine, theme, ime)
                BarMode.CLIP -> Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val clip = freshClip
                    Chip(theme, Icons.Outlined.ContentPaste, clip?.text?.replace('\n', ' ').orEmpty(), maxWidth = 190.dp) {
                        clip?.let { engine.insertText(it.text) }
                        app.clipboard.freshClip.value = null
                    }
                    Spacer(Modifier.weight(1f))
                    ToolIcons(state, engine, theme, settings, ime, compact = true)
                }
                BarMode.TOOLS -> Row(Modifier.fillMaxSize().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    AiButton(theme) { engine.openAi() }
                    Spacer(Modifier.weight(1f))
                    ToolIcons(state, engine, theme, settings, ime, compact = false)
                }
            }
        }
    }
}

@Composable
private fun SwipeDeleteChip(count: Int, theme: KeyboardTheme) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AnimatedContent(targetState = count, transitionSpec = {
            (scaleIn(initialScale = 0.8f) + fadeIn()) togetherWith fadeOut()
        }, label = "count") { c ->
            Row(
                Modifier.clip(CircleShape).background(if (c == 0) theme.panel else theme.danger)
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.DeleteSweep, null, tint = if (c == 0) theme.subText else Color.White, modifier = Modifier.size(18.dp))
                Text(
                    when {
                        c == 0 -> "Slide left to select words"
                        c < 0 -> "Release to clear everything"
                        c == 1 -> "Release to delete 1 word"
                        else -> "Release to delete $c words"
                    },
                    color = if (c == 0) theme.subText else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun SuggestionStrip(state: KeyboardState, engine: KeyboardEngine, theme: KeyboardTheme, ime: PersonaIME) {
    val s = state.suggestions
    val words = s.words
    val fixing = state.correctionTarget != null
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        AiButton(theme, small = true) { engine.openAi() }
        Row(Modifier.weight(1f).fillMaxHeight().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0 until 3) {
                val w = words.getOrNull(i)
                val isCorrection = w != null && w == s.autocorrect
                // While typing, the left slot keeps exactly what was typed, shown in quotes.
                val isTypedLiteral = i == 0 && s.autocorrect != null && !fixing
                val emphasised = isCorrection || (i == 1 && s.autocorrect == null)
                Box(
                    Modifier.weight(if (i == 1) 1.3f else 1f).fillMaxHeight()
                        .padding(horizontal = 2.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isCorrection) theme.accent.copy(alpha = 0.14f) else Color.Transparent)
                        .then(
                            if (w != null) Modifier.combinedClickable(
                                onLongClick = { ime.feedback.tick(); engine.forgetSuggestion(w) },
                            ) { ime.feedback.tick(); engine.pickSuggestion(w) } else Modifier
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (w != null) Text(
                        if (isTypedLiteral) "“$w”" else w,
                        color = if (isCorrection) theme.accent else if (isTypedLiteral) theme.subText else theme.text,
                        fontWeight = if (emphasised) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
                if (i < 2) Box(Modifier.width(1.dp).height(22.dp).background(theme.divider))
            }
        }
        state.emojiSuggestions.forEach { e ->
            Box(
                Modifier.size(42.dp).clip(CircleShape).clickable { engine.insertEmoji(e, fromSuggestion = true) },
                contentAlignment = Alignment.Center,
            ) { Text(e, fontSize = 23.sp) }
        }
        Spacer(Modifier.width(4.dp))
    }
}

@Composable
private fun AiButton(theme: KeyboardTheme, small: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .padding(start = 6.dp, end = 4.dp)
            .height(36.dp)
            .clip(CircleShape)
            .background(Brush.horizontalGradient(listOf(theme.accent, theme.accent.copy(alpha = 0.7f))))
            .clickable(onClick = onClick)
            .padding(horizontal = if (small) 8.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.AutoAwesome, "AI", tint = theme.accentText, modifier = Modifier.size(19.dp))
        if (!small) Text("AI", color = theme.accentText, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(start = 5.dp))
    }
}

@Composable
private fun RowScope.ToolIcons(
    state: KeyboardState,
    engine: KeyboardEngine,
    theme: KeyboardTheme,
    settings: KeyboardSettings,
    ime: PersonaIME,
    compact: Boolean,
) {
    val pinned = settings.toolbarTools.take(if (compact) 3 else MAX_PINNED_TOOLS)
    pinned.forEach { id ->
        val spec = toolSpec(id, settings, theme)
        ToolIcon(theme, spec.icon, spec.label, active = spec.active) { runTool(id, state, engine, ime, theme) }
    }
    ToolIcon(theme, Icons.Outlined.Apps, "More tools") { state.menuEditing = false; state.panel = Panel.MENU }
}

@Composable
fun ToolIcon(theme: KeyboardTheme, icon: ImageVector, label: String, active: Boolean = false, size: Dp = 42.dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(if (active) theme.accent.copy(alpha = 0.2f) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = if (active) theme.accent else theme.subText, modifier = Modifier.size(23.dp)) }
}

@Composable
fun Chip(
    theme: KeyboardTheme,
    icon: ImageVector?,
    text: String,
    accent: Boolean = false,
    selected: Boolean = false,
    maxWidth: Dp = 240.dp,
    onClick: () -> Unit,
) {
    val bg = when {
        accent || selected -> theme.accent
        else -> theme.panel
    }
    val fg = if (accent || selected) theme.accentText else theme.text
    Row(
        Modifier.padding(horizontal = 4.dp).widthIn(max = maxWidth).height(36.dp).clip(CircleShape).background(bg)
            .clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        icon?.let { Icon(it, null, tint = fg, modifier = Modifier.size(16.dp).padding(end = 0.dp)) }
        Text(
            text, color = fg, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = if (icon != null) 6.dp else 0.dp),
        )
    }
}

/** Backspace button for panels: deletes once on press, then repeats while held. */
@Composable
fun RepeatDeleteButton(theme: KeyboardTheme, engine: KeyboardEngine, feedback: Feedback?, modifier: Modifier = Modifier) {
    val latest by rememberUpdatedState(engine)
    Box(
        modifier.size(48.dp, 40.dp).clip(RoundedCornerShape(10.dp))
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    feedback?.keyPress(Feedback.Sound.DELETE)
                    latest.onDelete(0)
                    coroutineScope {
                        val job = launch {
                            delay(400)
                            var n = 1
                            while (true) { latest.onDelete(n++); delay(if (n > 18) 120 else 60) }
                        }
                        tryAwaitRelease()
                        job.cancel()
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.AutoMirrored.Outlined.Backspace, "Delete", tint = theme.subText, modifier = Modifier.size(22.dp)) }
}
