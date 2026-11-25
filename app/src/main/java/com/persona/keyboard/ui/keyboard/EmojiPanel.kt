package com.persona.keyboard.ui.keyboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.persona.keyboard.PersonaApp
import com.persona.keyboard.emoji.Emoji
import com.persona.keyboard.emoji.EmojiRepository
import com.persona.keyboard.ime.KeyboardEngine
import com.persona.keyboard.ime.KeyboardState
import com.persona.keyboard.ime.Panel
import com.persona.keyboard.ime.PersonaIME
import com.persona.keyboard.media.MediaKind
import com.persona.keyboard.theme.KeyboardTheme
import kotlinx.coroutines.launch

private sealed interface GridEntry {
    data class Header(val title: String) : GridEntry
    data class Item(val emoji: Emoji?, val value: String) : GridEntry
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun EmojiPanel(
    height: Dp,
    theme: KeyboardTheme,
    engine: KeyboardEngine,
    state: KeyboardState,
    ime: PersonaIME,
    onSearch: () -> Unit,
) {
    val repo = PersonaApp.instance.emoji
    val categories by repo.categories.collectAsState()
    // Snapshot taken when the panel opens: tapping an emoji must not reshuffle the grid under the finger.
    val recents = remember { repo.recents.value }
    var emoticons by rememberSaveable { mutableStateOf(false) }
    var variantsFor by remember { mutableStateOf<Emoji?>(null) }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()

    // Flatten into one grid with section headers; remember where each section starts.
    val (entries, sectionStarts) = remember(categories) {
        val list = ArrayList<GridEntry>()
        val starts = ArrayList<Int>()
        starts += list.size
        list += GridEntry.Header("Recently used")
        if (recents.isEmpty()) list += GridEntry.Item(null, "")
        recents.forEach { r -> list += GridEntry.Item(repo.baseOf(r), r) }
        categories.forEach { c ->
            starts += list.size
            list += GridEntry.Header(c.title)
            c.emojis.forEach { e -> list += GridEntry.Item(e, repo.preferredTone(e.value)) }
        }
        list to starts
    }
    val currentSection by remember(sectionStarts) {
        derivedStateOf { sectionStarts.indexOfLast { it <= gridState.firstVisibleItemIndex }.coerceAtLeast(0) }
    }

    Column(Modifier.fillMaxWidth().height(height)) {
        // Category tabs
        Row(
            Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolIcon(theme, Icons.Outlined.Search, "Search emoji", size = 36.dp, onClick = onSearch)
            if (!emoticons) LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween) {
                item {
                    CategoryTab(theme, selected = currentSection == 0, onClick = { scope.launch { gridState.scrollToItem(0) } }) {
                        Icon(Icons.Outlined.AccessTime, "Recent", tint = if (currentSection == 0) theme.accent else theme.subText, modifier = Modifier.size(19.dp))
                    }
                }
                items(categories.size) { i ->
                    val selected = currentSection == i + 1
                    CategoryTab(theme, selected, onClick = { scope.launch { gridState.scrollToItem(sectionStarts[i + 1]) } }) {
                        Text(categories[i].icon, fontSize = 18.sp, color = Color.Unspecified)
                    }
                }
            } else {
                Text("Emoticons", color = theme.subText, fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp).weight(1f))
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (emoticons) {
                LazyVerticalGrid(GridCells.Adaptive(96.dp), Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(6.dp)) {
                    items(EmojiRepository.emoticons.size) { i ->
                        val e = EmojiRepository.emoticons[i]
                        Box(
                            Modifier.padding(3.dp).height(42.dp).clip(RoundedCornerShape(10.dp)).background(theme.panel)
                                .clickable { ime.feedback.keyPress(); engine.insertText(e) },
                            contentAlignment = Alignment.Center,
                        ) { Text(e, color = theme.text, fontSize = 14.sp, maxLines = 1) }
                    }
                }
            } else if (categories.isEmpty()) {
                CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp), color = theme.accent, strokeWidth = 2.dp)
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(44.dp),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 8.dp, end = 8.dp, bottom = 6.dp),
                ) {
                    items(
                        count = entries.size,
                        span = { i -> if (entries[i] is GridEntry.Header || (entries[i] as GridEntry.Item).emoji == null && (entries[i] as GridEntry.Item).value.isEmpty()) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                        contentType = { i -> if (entries[i] is GridEntry.Header) 0 else 1 },
                    ) { i ->
                        when (val entry = entries[i]) {
                            is GridEntry.Header -> Text(
                                entry.title, color = theme.subText, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(start = 6.dp, top = 10.dp, bottom = 4.dp),
                            )
                            is GridEntry.Item -> if (entry.value.isEmpty()) {
                                Text("Emoji you use will show up here", color = theme.subText, fontSize = 12.sp, modifier = Modifier.padding(8.dp))
                            } else {
                                val hasVariants = entry.emoji?.variants?.isNotEmpty() == true
                                Box(
                                    Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp))
                                        .combinedClickable(
                                            onClick = { ime.feedback.keyPress(); engine.insertEmoji(entry.value) },
                                            onLongClick = { if (hasVariants) { ime.feedback.tick(); variantsFor = entry.emoji } },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(entry.value, fontSize = 27.sp, color = Color.Unspecified)
                                    if (hasVariants) Box(
                                        Modifier.align(Alignment.BottomEnd).padding(5.dp).size(4.dp).clip(CircleShape).background(theme.subText.copy(alpha = 0.4f))
                                    )
                                }
                            }
                        }
                    }
                }
            }

            SkinTonePicker(variantsFor, theme, onDismiss = { variantsFor = null }) { e, v ->
                repo.setPreferredTone(e.value, v)
                engine.insertEmoji(v)
                variantsFor = null
            }
        }

        PanelBottomBar(
            theme = theme, state = state, engine = engine, ime = ime,
            current = if (emoticons) BottomTab.EMOTICONS else BottomTab.EMOJI,
            onTab = { tab ->
                when (tab) {
                    BottomTab.EMOJI -> emoticons = false
                    BottomTab.EMOTICONS -> emoticons = true
                    BottomTab.GIF -> { state.mediaKind = MediaKind.GIF; state.panel = Panel.MEDIA }
                    BottomTab.STICKER -> { state.mediaKind = MediaKind.STICKER; state.panel = Panel.MEDIA }
                }
            },
        )
    }
}

@Composable
private fun CategoryTab(theme: KeyboardTheme, selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape)
            .background(if (selected) theme.accent.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
fun EmojiSearchResults(query: String, theme: KeyboardTheme, onPick: (String) -> Unit) {
    val repo = PersonaApp.instance.emoji
    val results = remember(query) { if (query.isBlank()) emptyList() else repo.search(query, 60) }
    Box(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.CenterStart) {
        if (results.isEmpty()) {
            Text(
                if (query.isBlank()) "Type to search — try “love”, “lol”, “party”" else "No emoji found",
                color = theme.subText, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp),
            )
        } else LazyRow(Modifier.fillMaxWidth()) {
            items(results, key = { it.value }) { e ->
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).clickable { onPick(repo.preferredTone(e.value)) },
                    contentAlignment = Alignment.Center,
                ) { Text(repo.preferredTone(e.value), fontSize = 28.sp, color = Color.Unspecified) }
            }
        }
    }
}

enum class BottomTab { EMOJI, GIF, STICKER, EMOTICONS }

@Composable
fun PanelBottomBar(
    theme: KeyboardTheme,
    state: KeyboardState,
    engine: KeyboardEngine,
    ime: PersonaIME,
    current: BottomTab,
    onTab: (BottomTab) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(Dimens.toolbar).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(56.dp, 38.dp).clip(RoundedCornerShape(10.dp)).background(theme.specialKey)
                .clickable { state.panel = Panel.KEYBOARD },
            contentAlignment = Alignment.Center,
        ) { Text("ABC", color = theme.text, fontWeight = FontWeight.Medium, fontSize = 14.sp) }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            BottomTabButton(theme, "😀", current == BottomTab.EMOJI) { onTab(BottomTab.EMOJI) }
            BottomTabButton(theme, "GIF", current == BottomTab.GIF) { onTab(BottomTab.GIF) }
            BottomTabButton(theme, "Stickers", current == BottomTab.STICKER) { onTab(BottomTab.STICKER) }
            BottomTabButton(theme, ":-)", current == BottomTab.EMOTICONS) { onTab(BottomTab.EMOTICONS) }
        }
        RepeatDeleteButton(theme, engine, ime.feedback)
    }
}

@Composable
private fun BottomTabButton(theme: KeyboardTheme, label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(32.dp).clip(CircleShape)
            .background(if (selected) theme.accent.copy(alpha = 0.2f) else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, fontSize = if (label == "😀") 18.sp else 13.sp,
            color = if (label == "😀") Color.Unspecified else if (selected) theme.accent else theme.subText,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkinTonePicker(emoji: Emoji?, theme: KeyboardTheme, onDismiss: () -> Unit, onPick: (Emoji, String) -> Unit) {
    AnimatedVisibility(
        visible = emoji != null, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut() + scaleOut(targetScale = 0.95f),
        modifier = Modifier.fillMaxSize(),
    ) {
        val last = remember { mutableStateOf(emoji) }
        if (emoji != null) last.value = emoji
        val e = last.value
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f))
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            if (e != null) FlowRow(
                Modifier.widthIn(max = 330.dp).shadow(12.dp, RoundedCornerShape(16.dp)).background(theme.popup, RoundedCornerShape(16.dp)).padding(8.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                (listOf(e.value) + e.variants).forEach { v ->
                    Box(
                        Modifier.size(50.dp).clip(RoundedCornerShape(10.dp)).clickable { onPick(e, v) },
                        contentAlignment = Alignment.Center,
                    ) { Text(v, fontSize = 30.sp, color = Color.Unspecified) }
                }
            }
        }
    }
}
