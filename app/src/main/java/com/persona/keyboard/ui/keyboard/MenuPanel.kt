package com.persona.keyboard.ui.keyboard

import android.view.KeyEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatAlignLeft
import androidx.compose.material.icons.automirrored.outlined.FormatAlignRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AddReaction
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.GifBox
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.persona.keyboard.PersonaApp
import com.persona.keyboard.ai.AiMode
import com.persona.keyboard.core.KeyboardSettings
import com.persona.keyboard.core.OneHandMode
import com.persona.keyboard.core.ThemeMode
import com.persona.keyboard.core.ToolId
import com.persona.keyboard.ime.Feedback
import com.persona.keyboard.ime.KeyboardEngine
import com.persona.keyboard.ime.KeyboardState
import com.persona.keyboard.ime.Panel
import com.persona.keyboard.ime.PersonaIME
import com.persona.keyboard.media.MediaKind
import com.persona.keyboard.theme.KeyboardTheme
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val MAX_PINNED_TOOLS = 5

data class ToolSpec(val id: ToolId, val label: String, val icon: ImageVector, val active: Boolean = false)

fun toolSpec(id: ToolId, settings: KeyboardSettings, theme: KeyboardTheme): ToolSpec = when (id) {
    ToolId.EMOJI -> ToolSpec(id, "Emoji", Icons.Outlined.EmojiEmotions)
    ToolId.GIF -> ToolSpec(id, "GIFs", Icons.Outlined.GifBox)
    ToolId.STICKERS -> ToolSpec(id, "Stickers", Icons.Outlined.AddReaction)
    ToolId.CLIPBOARD -> ToolSpec(id, "Clipboard", Icons.Outlined.ContentPaste)
    ToolId.EDIT -> ToolSpec(id, "Text editing", Icons.Outlined.TextFields)
    ToolId.TRANSLATE -> ToolSpec(id, "Translate", Icons.Outlined.Translate)
    ToolId.FIX -> ToolSpec(id, "Fix grammar", Icons.Outlined.Spellcheck)
    ToolId.THEME_MODE -> if (theme.isDark) ToolSpec(id, "Light mode", Icons.Outlined.LightMode)
        else ToolSpec(id, "Dark mode", Icons.Outlined.DarkMode)
    ToolId.ONE_HAND -> ToolSpec(id, "One-handed", Icons.Outlined.TouchApp, active = settings.oneHand != OneHandMode.OFF)
    ToolId.NUMBER_ROW -> ToolSpec(id, "Number row", Icons.Outlined.Pin, active = settings.numberRow)
    ToolId.SWITCH_KEYBOARD -> ToolSpec(id, "Switch keyboard", Icons.Outlined.Keyboard)
    ToolId.SETTINGS -> ToolSpec(id, "Settings", Icons.Outlined.Settings)
}

fun runTool(id: ToolId, state: KeyboardState, engine: KeyboardEngine, ime: PersonaIME, theme: KeyboardTheme) {
    val store = PersonaApp.instance.settings
    when (id) {
        ToolId.EMOJI -> state.panel = Panel.EMOJI
        ToolId.GIF -> { state.mediaKind = MediaKind.GIF; state.panel = Panel.MEDIA }
        ToolId.STICKERS -> { state.mediaKind = MediaKind.STICKER; state.panel = Panel.MEDIA }
        ToolId.CLIPBOARD -> state.panel = Panel.CLIPBOARD
        ToolId.EDIT -> { state.editSelecting = false; state.panel = Panel.EDIT }
        ToolId.TRANSLATE -> engine.openAi(AiMode.TRANSLATE)
        ToolId.FIX -> engine.openAi(AiMode.FIX)
        ToolId.THEME_MODE -> store.update { it.copy(themeMode = if (theme.isDark) ThemeMode.LIGHT else ThemeMode.DARK) }
        ToolId.ONE_HAND -> store.update { it.copy(oneHand = if (it.oneHand == OneHandMode.OFF) OneHandMode.RIGHT else OneHandMode.OFF) }
        ToolId.NUMBER_ROW -> store.update { it.copy(numberRow = !it.numberRow) }
        ToolId.SWITCH_KEYBOARD -> ime.showImePicker()
        ToolId.SETTINGS -> ime.openSettings()
    }
}

/** Panel header shared by menu, editing, clipboard and AI: back · title · trailing actions. */
@Composable
fun PanelHeader(theme: KeyboardTheme, title: String, onBack: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().height(Dimens.toolbar).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToolIcon(theme, Icons.AutoMirrored.Outlined.ArrowBack, "Back", onClick = onBack)
        Text(
            title, color = theme.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            modifier = Modifier.weight(1f).padding(start = 4.dp),
        )
        trailing()
    }
}

@Composable
fun MenuPanel(height: Dp, theme: KeyboardTheme, engine: KeyboardEngine, state: KeyboardState, settings: KeyboardSettings, ime: PersonaIME) {
    val store = PersonaApp.instance.settings
    val editing = state.menuEditing
    Column(Modifier.fillMaxWidth().height(height)) {
        PanelHeader(theme, if (editing) "Pin to top bar" else "Tools", onBack = { state.menuEditing = false; state.panel = Panel.KEYBOARD }) {
            Chip(theme, null, if (editing) "Done" else "Edit top bar", selected = editing) { state.menuEditing = !editing }
        }
        if (editing) Text(
            "Tap to pin or unpin (up to $MAX_PINNED_TOOLS). Pinned tools show next to the AI button.",
            color = theme.subText, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(ToolId.entries) { id ->
                val spec = toolSpec(id, settings, theme)
                val pinned = id in settings.toolbarTools
                MenuTile(theme, spec, showPin = editing, pinned = pinned) {
                    if (editing) {
                        store.update {
                            val list = it.toolbarTools.toMutableList()
                            if (id in list) list.remove(id) else { if (list.size >= MAX_PINNED_TOOLS) list.removeAt(0); list.add(id) }
                            it.copy(toolbarTools = list)
                        }
                    } else {
                        ime.feedback.keyPress()
                        if (id != ToolId.THEME_MODE && id != ToolId.ONE_HAND && id != ToolId.NUMBER_ROW && state.panel == Panel.MENU) {
                            state.panel = Panel.KEYBOARD
                        }
                        runTool(id, state, engine, ime, theme)
                    }
                }
            }
        }
        // Appearance mode, always one tap away
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 8.dp).height(38.dp)
                .clip(RoundedCornerShape(12.dp)).background(theme.panel).padding(3.dp),
        ) {
            listOf(ThemeMode.SYSTEM to "Auto", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark").forEach { (mode, label) ->
                val on = settings.themeMode == mode
                val bg by animateColorAsState(if (on) theme.accent else Color.Transparent, label = "mode")
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(9.dp)).background(bg)
                        .clickable { store.update { it.copy(themeMode = mode) } },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = if (on) theme.accentText else theme.subText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun MenuTile(theme: KeyboardTheme, spec: ToolSpec, showPin: Boolean, pinned: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val highlighted = spec.active || (showPin && pinned)
    Column(
        Modifier.fillMaxWidth().height(74.dp).clip(shape)
            .background(theme.panel)
            .then(if (highlighted) Modifier.border(1.5.dp, theme.accent.copy(alpha = if (showPin) 1f else 0.55f), shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(36.dp).clip(CircleShape)
                    .background(if (spec.active) theme.accent else theme.accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(spec.icon, null, tint = if (spec.active) theme.accentText else theme.accent, modifier = Modifier.size(20.dp))
            }
            if (showPin) Box(
                Modifier.align(Alignment.TopEnd).size(15.dp).clip(CircleShape)
                    .background(if (pinned) theme.accent else theme.divider)
                    .border(1.5.dp, theme.panel, CircleShape),
                contentAlignment = Alignment.Center,
            ) { if (pinned) Icon(Icons.Filled.Check, null, tint = theme.accentText, modifier = Modifier.size(9.dp)) }
        }
        Text(
            spec.label, color = theme.text, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

// ---------------- text editing pad ----------------

@Composable
fun EditPanel(height: Dp, theme: KeyboardTheme, engine: KeyboardEngine, state: KeyboardState, ime: PersonaIME) {
    Column(Modifier.fillMaxWidth().height(height)) {
        PanelHeader(theme, "Text editing", onBack = { state.editSelecting = false; state.panel = Panel.KEYBOARD })
        Row(
            Modifier.weight(1f).fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // D-pad
            Column(Modifier.weight(1.55f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Spacer(Modifier.weight(1f))
                    PadKey(theme, ime.feedback, Icons.Outlined.KeyboardArrowUp, "Up") { engine.editKey(KeyEvent.KEYCODE_DPAD_UP) }
                    Spacer(Modifier.weight(1f))
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PadKey(theme, ime.feedback, Icons.Outlined.KeyboardArrowLeft, "Left") { engine.editKey(KeyEvent.KEYCODE_DPAD_LEFT) }
                    val sel = state.editSelecting
                    Box(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp))
                            .background(if (sel) theme.accent else theme.specialKey)
                            .clickable { state.editSelecting = !sel },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Select", color = if (sel) theme.accentText else theme.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    PadKey(theme, ime.feedback, Icons.Outlined.KeyboardArrowRight, "Right") { engine.editKey(KeyEvent.KEYCODE_DPAD_RIGHT) }
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PadKey(theme, ime.feedback, Icons.AutoMirrored.Outlined.FormatAlignLeft, "Start of line", repeat = false) { engine.editKey(KeyEvent.KEYCODE_MOVE_HOME) }
                    PadKey(theme, ime.feedback, Icons.Outlined.KeyboardArrowDown, "Down") { engine.editKey(KeyEvent.KEYCODE_DPAD_DOWN) }
                    PadKey(theme, ime.feedback, Icons.AutoMirrored.Outlined.FormatAlignRight, "End of line", repeat = false) { engine.editKey(KeyEvent.KEYCODE_MOVE_END) }
                }
            }
            // Actions
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ActionKey(theme, Icons.Outlined.SelectAll, "Select all") { engine.editAction(android.R.id.selectAll) }
                ActionKey(theme, Icons.Outlined.ContentCopy, "Copy") { engine.editAction(android.R.id.copy) }
                ActionKey(theme, Icons.Outlined.ContentCut, "Cut") { engine.editAction(android.R.id.cut) }
                ActionKey(theme, Icons.Outlined.ContentPaste, "Paste") { engine.editAction(android.R.id.paste) }
                Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(theme.specialKey), contentAlignment = Alignment.Center) {
                    RepeatDeleteButton(theme, engine, ime.feedback)
                }
            }
        }
    }
}

@Composable
private fun RowScope.PadKey(theme: KeyboardTheme, feedback: Feedback, icon: ImageVector, label: String, repeat: Boolean = true, onPress: () -> Unit) {
    val latest by rememberUpdatedState(onPress)
    Box(
        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(theme.key)
            .pointerInput(repeat) {
                detectTapGestures(onPress = {
                    feedback.keyPress()
                    latest()
                    if (repeat) coroutineScope {
                        val job = launch { delay(380); while (true) { latest(); delay(55) } }
                        tryAwaitRelease()
                        job.cancel()
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = theme.text, modifier = Modifier.size(26.dp)) }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.ActionKey(theme: KeyboardTheme, icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(theme.specialKey).clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = theme.text, modifier = Modifier.size(18.dp))
        Text(label, color = theme.text, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp), maxLines = 1)
    }
}

