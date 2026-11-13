package com.persona.keyboard.ui.keyboard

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.persona.keyboard.PersonaApp
import com.persona.keyboard.core.KeyboardSettings
import com.persona.keyboard.ime.KeyboardEngine
import com.persona.keyboard.ime.KeyboardState
import com.persona.keyboard.ime.Panel
import com.persona.keyboard.ime.PersonaIME
import com.persona.keyboard.theme.KeyboardTheme

@Composable
fun ClipboardPanel(
    height: Dp,
    theme: KeyboardTheme,
    engine: KeyboardEngine,
    state: KeyboardState,
    settings: KeyboardSettings,
    ime: PersonaIME,
) {
    val repo = PersonaApp.instance.clipboard
    val items by repo.items.collectAsState()

    Column(Modifier.fillMaxWidth().height(height)) {
        PanelHeader(theme, "Clipboard", onBack = { state.panel = Panel.KEYBOARD }) {
            if (items.any { !it.pinned }) Chip(theme, Icons.Outlined.DeleteSweep, "Clear") {
                repo.clearUnpinned()
                state.sweep++
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (!settings.clipboardHistory) {
                Message(theme, "Clipboard history is off", "Turn it on in Persona settings → Clipboard")
            } else if (items.isEmpty()) {
                Message(theme, "Nothing copied yet", "Text you copy will appear here. Pin items to keep them.")
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(160.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(items, key = { it.time.toString() + it.text.hashCode() }) { item ->
                        Column(
                            Modifier.animateItem().clip(RoundedCornerShape(12.dp)).background(theme.key)
                                .clickable { ime.feedback.keyPress(); engine.insertText(item.text) }
                                .padding(start = 10.dp, top = 6.dp, end = 2.dp, bottom = 2.dp),
                        ) {
                            Text(
                                item.text, color = theme.text, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.height(54.dp),
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(timeAgo(item.time), color = theme.subText, fontSize = 10.sp, modifier = Modifier.weight(1f))
                                Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).clickable { repo.togglePin(item) }, contentAlignment = Alignment.Center) {
                                    Icon(
                                        if (item.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                        "Pin", tint = if (item.pinned) theme.accent else theme.subText, modifier = Modifier.size(16.dp),
                                    )
                                }
                                Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).clickable { repo.remove(item) }, contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.Close, "Remove", tint = theme.subText, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Message(theme: KeyboardTheme, title: String, body: String) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Outlined.ContentPaste, null, tint = theme.subText, modifier = Modifier.size(32.dp))
        Text(title, color = theme.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
        Text(body, color = theme.subText, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}

private fun timeAgo(t: Long): String {
    val s = (System.currentTimeMillis() - t) / 1000
    return when {
        s < 60 -> "just now"
        s < 3600 -> "${s / 60} min ago"
        s < 86400 -> "${s / 3600} h ago"
        else -> "${s / 86400} d ago"
    }
}
