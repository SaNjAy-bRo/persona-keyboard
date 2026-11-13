package com.persona.keyboard.ui.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.persona.keyboard.PersonaApp
import com.persona.keyboard.ime.KeyboardEngine
import com.persona.keyboard.ime.KeyboardState
import com.persona.keyboard.ime.Panel
import com.persona.keyboard.ime.PersonaIME
import com.persona.keyboard.media.MediaException
import com.persona.keyboard.media.MediaItem
import com.persona.keyboard.media.MediaKind
import com.persona.keyboard.media.label
import com.persona.keyboard.theme.KeyboardTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

private val quickSearches = listOf(
    "Haha", "Love", "Yes", "No", "Hi", "Bye", "Thank you", "Wow", "Sad", "OK", "Party", "Hug",
    "Facepalm", "Dance", "Good night", "Good morning", "Congrats", "Sorry", "Miss you", "Cute",
)

@Composable
fun MediaPanel(
    height: Dp,
    theme: KeyboardTheme,
    engine: KeyboardEngine,
    state: KeyboardState,
    ime: PersonaIME,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
) {
    val app = PersonaApp.instance
    val provider = app.settings.value.mediaProvider
    var showMine by rememberSaveable { mutableStateOf(false) }

    val items = remember { mutableStateListOf<MediaItem>() }
    var cursor by remember { mutableStateOf<Int?>(0) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var needsKey by remember { mutableStateOf(false) }
    val gridState = rememberLazyStaggeredGridState()
    val kind = state.mediaKind

    suspend fun loadMore() {
        val c = cursor ?: return
        if (loading) return
        loading = true
        try {
            val page = app.media.load(kind, query, c)
            items += page.items.filter { n -> items.none { it.id == n.id } }
            cursor = page.nextCursor
            error = null
        } catch (e: MediaException) {
            error = e.message; needsKey = e.needsKey; cursor = null
        } catch (e: Exception) {
            error = "Couldn't load: ${e.message}"; cursor = null
        } finally {
            loading = false
        }
    }

    LaunchedEffect(kind, query, showMine) {
        items.clear(); error = null; needsKey = false
        cursor = 0
        gridState.scrollToItem(0)
        if (showMine) {
            items += app.media.localStickers()
            cursor = null
        } else loadMore()
    }
    // Infinite scroll
    val nearEnd by remember { derivedStateOf {
        val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        last >= gridState.layoutInfo.totalItemsCount - 6
    } }
    LaunchedEffect(gridState) {
        snapshotFlow { nearEnd }.distinctUntilChanged().filter { it }.collect { if (!showMine && items.isNotEmpty()) loadMore() }
    }

    Column(Modifier.fillMaxWidth().height(height)) {
        // Search + kind
        Row(
            Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).fillMaxHeight().clip(CircleShape).background(theme.panel).clickable(onClick = onSearch)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Search, null, tint = theme.subText, modifier = Modifier.size(18.dp))
                Text(
                    query.ifEmpty { "Search ${if (kind == MediaKind.GIF) "GIFs" else "stickers"}" },
                    color = if (query.isEmpty()) theme.subText else theme.text, fontSize = 14.sp, maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp).weight(1f),
                )
                if (query.isNotEmpty()) Icon(
                    Icons.Outlined.Close, "Clear", tint = theme.subText,
                    modifier = Modifier.size(18.dp).clickable { onQueryChange("") },
                )
            }
            if (kind == MediaKind.STICKER) {
                Chip(theme, null, "Trending", selected = !showMine) { showMine = false }
                Chip(theme, null, "Mine", selected = showMine) { showMine = true }
            }
        }
        if (!showMine) LazyRow(
            Modifier.fillMaxWidth().height(38.dp),
            contentPadding = PaddingValues(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(quickSearches) { q -> Chip(theme, null, q, selected = query.equals(q, true)) { onQueryChange(if (query.equals(q, true)) "" else q) } }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                error != null && items.isEmpty() -> Column(
                    Modifier.fillMaxSize().padding(20.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(error.orEmpty(), color = theme.text, fontSize = 14.sp, textAlign = TextAlign.Center)
                    if (needsKey) {
                        Text(
                            "It's free: create a key at ${if (provider.label == "GIPHY") "developers.giphy.com" else "partner.klipy.com"}",
                            color = theme.subText, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
                        )
                        Box(Modifier.padding(top = 12.dp)) { Chip(theme, null, "Open settings", accent = true) { ime.openSettings("media") } }
                    }
                }
                showMine && items.isEmpty() -> Column(
                    Modifier.fillMaxSize().padding(20.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Outlined.AddPhotoAlternate, null, tint = theme.subText, modifier = Modifier.size(36.dp))
                    Text("Make stickers from your photos", color = theme.text, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
                    Box(Modifier.padding(top = 12.dp)) { Chip(theme, null, "Add stickers", accent = true) { ime.openSettings("stickers") } }
                }
                items.isEmpty() && loading -> CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp), color = theme.accent, strokeWidth = 2.dp)
                else -> LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Adaptive(if (kind == MediaKind.STICKER) 92.dp else 120.dp),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(6.dp),
                    verticalItemSpacing = 5.dp,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (showMine) item {
                        Box(
                            Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(theme.panel)
                                .clickable { ime.openSettings("stickers") },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Outlined.AddPhotoAlternate, "Add", tint = theme.subText) }
                    }
                    itemsIndexed(items, key = { _, it -> it.id }) { _, item ->
                        val ratio = (item.width.toFloat() / item.height.coerceAtLeast(1)).coerceIn(0.5f, 2.2f)
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current).data(item.localFile ?: item.previewUrl).crossfade(true).build(),
                            contentDescription = null,
                            contentScale = if (kind == MediaKind.STICKER) ContentScale.Fit else ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio(if (kind == MediaKind.STICKER) 1f else ratio)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (kind == MediaKind.STICKER) Color0 else theme.panel)
                                .clickable { ime.feedback.keyPress(); engine.commitMedia(item) },
                        )
                    }
                    if (loading && items.isNotEmpty()) item {
                        Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(20.dp), color = theme.accent, strokeWidth = 2.dp)
                        }
                    }
                }
            }
            if (!showMine && items.isNotEmpty()) Text(
                "Powered by ${provider.label}", color = theme.subText, fontSize = 9.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(CircleShape)
                    .background(theme.background.copy(alpha = 0.8f)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }

        PanelBottomBar(
            theme = theme, state = state, engine = engine, ime = ime,
            current = if (kind == MediaKind.GIF) BottomTab.GIF else BottomTab.STICKER,
            onTab = { tab ->
                when (tab) {
                    BottomTab.GIF -> state.mediaKind = MediaKind.GIF
                    BottomTab.STICKER -> state.mediaKind = MediaKind.STICKER
                    BottomTab.EMOJI, BottomTab.EMOTICONS -> state.panel = Panel.EMOJI
                }
            },
        )
    }
}

private val Color0 = androidx.compose.ui.graphics.Color.Transparent
