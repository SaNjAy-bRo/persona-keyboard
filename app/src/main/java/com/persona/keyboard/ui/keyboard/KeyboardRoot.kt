package com.persona.keyboard.ui.keyboard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.core.view.WindowCompat
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.persona.keyboard.PersonaApp
import com.persona.keyboard.core.KeyboardSettings
import com.persona.keyboard.core.OneHandMode
import com.persona.keyboard.ime.KeyboardEngine
import com.persona.keyboard.ime.KeyboardState
import com.persona.keyboard.ime.Panel
import com.persona.keyboard.ime.PersonaIME
import com.persona.keyboard.layout.FieldKind
import com.persona.keyboard.layout.Layer
import com.persona.keyboard.layout.Layouts
import com.persona.keyboard.theme.KeyboardTheme
import com.persona.keyboard.theme.family
import java.io.File
import android.content.res.Configuration
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

enum class SearchTarget { EMOJI, MEDIA }

/** Layers that part in two in split mode; number pads stay whole. */
private val SPLIT_LAYERS = setOf(Layer.LETTERS, Layer.SYMBOLS, Layer.SYMBOLS2)

object Dimens {
    // Sized after the most-used keyboards: a 48 dp bar and ~51 dp tall keys (58 dp rows minus the gap),
    // comfortably above the 48 dp minimum touch target. Landscape uses shorter rows, as screen height is scarce.
    val baseRow = 58.dp
    val landscapeRow = 46.dp

    /** Height of the suggestion bar and panel headers for the current orientation. */
    val toolbar: Dp
        @Composable @ReadOnlyComposable get() = LocalKeyboardMetrics.current.toolbar
}

/** Heights for the current screen: the bar on top and the keys below it. */
@Immutable
data class KeyboardMetrics(val toolbar: Dp, val keys: Dp, val landscape: Boolean) {
    val total: Dp get() = toolbar + keys
}

val LocalKeyboardMetrics = staticCompositionLocalOf { KeyboardMetrics(48.dp, Dimens.baseRow * 4, landscape = false) }

fun keysHeight(s: KeyboardSettings, landscape: Boolean = false): Dp =
    (if (landscape) Dimens.landscapeRow else Dimens.baseRow) * s.heightScale * (if (s.numberRow) 5 else 4) * (if (s.numberRow) 0.92f else 1f)

/**
 * Fits the keyboard to the screen. It never takes much more than half the height, so the app behind it (or a small
 * floating window over a game) keeps room for its text box; otherwise the box can be covered or squeezed away and
 * typing goes nowhere.
 */
fun keyboardMetrics(s: KeyboardSettings, screenHeightDp: Int, landscape: Boolean): KeyboardMetrics {
    val toolbar = if (landscape) 40.dp else 48.dp
    val rows = if (s.numberRow) 5 else 4
    val wanted = keysHeight(s, landscape)
    val room = screenHeightDp.dp * (if (landscape) 0.5f else 0.46f) - toolbar
    val smallest = minOf(wanted, (if (landscape) 32.dp else 40.dp) * rows)
    return KeyboardMetrics(toolbar, wanted.coerceAtMost(room).coerceAtLeast(smallest), landscape)
}

@Composable
fun KeyboardRoot(engine: KeyboardEngine, state: KeyboardState, ime: PersonaIME) {
    val app = PersonaApp.instance
    val settings by app.settings.flow.collectAsState()
    val context = LocalContext.current
    val uiMode = LocalConfiguration.current.uiMode
    val theme = remember(settings, uiMode) { KeyboardTheme.resolve(settings, context) }

    var searchTarget by remember { mutableStateOf<SearchTarget?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var mediaQuery by rememberSaveable { mutableStateOf("") }

    val configuration = LocalConfiguration.current
    val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val metrics = remember(settings, configuration.screenHeightDp, landscape) {
        keyboardMetrics(settings, configuration.screenHeightDp, landscape)
    }
    val keysH = metrics.keys
    val totalH = metrics.total

    // A new showing of the keyboard always starts on the normal keys, never inside a stale search box.
    LaunchedEffect(state.session) { searchTarget = null }

    // Colour the system's navigation strip under the keyboard to match it, with icons that stay readable.
    // Only when the colours change: re-applying window attributes makes the window lay out again, which in
    // landscape (next to a camera cut-out) can resize it back and forth and lose taps.
    val imeWindow = ime.window.window
    val navColor = (theme.gradient?.last() ?: theme.background).toArgb()
    LaunchedEffect(imeWindow, navColor, theme.isDark) {
        imeWindow?.let { w ->
            @Suppress("DEPRECATION")
            if (w.navigationBarColor != navColor) w.navigationBarColor = navColor
            val controller = WindowCompat.getInsetsController(w, w.decorView)
            if (controller.isAppearanceLightNavigationBars == theme.isDark) controller.isAppearanceLightNavigationBars = !theme.isDark
        }
    }
    val density = LocalDensity.current
    val composeBottom = WindowInsets.navigationBars.union(WindowInsets.tappableElement).getBottom(density)
    val systemBottom = with(density) { maxOf(composeBottom, state.systemBottomInset).toDp() }

    fun dispatch(a: KeyAction) {
        if (searchTarget != null) {
            when (a) {
                is KeyAction.Text -> {
                    searchQuery += if (state.shift.isUpper) a.text.uppercase() else a.text
                    if (state.shift == com.persona.keyboard.ime.ShiftState.ON) engine.onShift()
                }
                KeyAction.Space -> searchQuery += " "
                is KeyAction.Delete -> searchQuery = searchQuery.dropLast(1)
                is KeyAction.SwipeDeleteEnd -> searchQuery = ""
                KeyAction.Enter -> {
                    if (searchTarget == SearchTarget.MEDIA) mediaQuery = searchQuery.trim()
                    searchTarget = null
                }
                KeyAction.Shift -> engine.onShift()
                KeyAction.ShiftLock -> engine.onShiftLock()
                is KeyAction.SetLayer -> state.layer = a.layer
                KeyAction.Emoji -> searchTarget = null
                else -> Unit
            }
            return
        }
        when (a) {
            is KeyAction.Text -> engine.onText(a.text, a.tapX, a.tapY)
            KeyAction.Space -> engine.onSpace()
            KeyAction.Enter -> engine.onEnter()
            KeyAction.Shift -> engine.onShift()
            KeyAction.ShiftLock -> engine.onShiftLock()
            KeyAction.Emoji -> state.panel = Panel.EMOJI
            is KeyAction.Delete -> engine.onDelete(a.repeat)
            is KeyAction.SetLayer -> engine.setLayer(a.layer)
            KeyAction.SwipeDeleteStart -> engine.onSwipeDeleteStart()
            is KeyAction.SwipeDeleteUpdate -> engine.onSwipeDeleteUpdate(a.words)
            is KeyAction.SwipeDeleteEnd -> engine.onSwipeDeleteEnd(a.cancel)
            is KeyAction.CursorMove -> engine.onCursorMove(a.steps)
            KeyAction.CursorMoveEnd -> engine.onCursorMoveEnd()
        }
    }

    val background: Modifier = when {
        theme.gradient != null -> Modifier.background(Brush.verticalGradient(theme.gradient))
        else -> Modifier.background(theme.background)
    }

    CompositionLocalProvider(
        LocalKeyboardMetrics provides metrics,
        LocalContentColor provides theme.text,
        LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = settings.keyFont.family),
    ) {
        Box(Modifier.fillMaxWidth().then(background)) {
            settings.backgroundImage?.let { path ->
                AsyncImage(
                    model = File(path), contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = settings.backgroundDim)))
            }
            Column(Modifier.fillMaxWidth().padding(bottom = systemBottom + settings.bottomPaddingDp.dp)) {
                val target = searchTarget
                if (target != null) {
                    SearchKeyboard(
                        target = target, query = searchQuery, theme = theme, settings = settings,
                        state = state, engine = engine, ime = ime, keysH = keysH,
                        onClose = { searchTarget = null },
                        onAction = ::dispatch,
                    )
                } else {
                    AnimatedContent(
                        targetState = state.panel,
                        transitionSpec = {
                            (fadeIn(tween(160)) + slideInVertically(tween(200)) { it / 12 }) togetherWith fadeOut(tween(100))
                        },
                        label = "panel",
                    ) { panel ->
                        when (panel) {
                            Panel.KEYBOARD -> Column {
                                KeyboardToolbar(state, engine, theme, settings, ime)
                                MainKeys(state, theme, settings, ime, keysH, ::dispatch)
                            }
                            Panel.EMOJI -> EmojiPanel(
                                height = totalH, theme = theme, engine = engine, state = state, ime = ime,
                                onSearch = { searchQuery = ""; state.layer = Layer.LETTERS; searchTarget = SearchTarget.EMOJI },
                            )
                            Panel.MEDIA -> MediaPanel(
                                height = totalH, theme = theme, engine = engine, state = state, ime = ime,
                                query = mediaQuery, onQueryChange = { mediaQuery = it },
                                onSearch = { searchQuery = mediaQuery; state.layer = Layer.LETTERS; searchTarget = SearchTarget.MEDIA },
                            )
                            Panel.CLIPBOARD -> ClipboardPanel(totalH, theme, engine, state, settings, ime)
                            Panel.AI -> AiPanel(totalH, theme, engine, state, settings, ime)
                            Panel.MENU -> MenuPanel(totalH, theme, engine, state, settings, ime)
                            Panel.EDIT -> EditPanel(totalH, theme, engine, state, ime)
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = state.toast != null && state.panel != Panel.KEYBOARD,
                enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it },
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp),
            ) {
                Text(
                    state.toast.orEmpty(), color = theme.accentText, fontSize = 13.sp,
                    modifier = Modifier.shadow(6.dp, CircleShape).background(theme.accent, CircleShape)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }
    }
}

@Composable
private fun MainKeys(
    state: KeyboardState,
    theme: KeyboardTheme,
    settings: KeyboardSettings,
    ime: PersonaIME,
    keysH: Dp,
    onAction: (KeyAction) -> Unit,
) {
    val rows = remember(settings.layoutId, settings.numberRow, settings.showEmojiKey, state.layer, state.field) {
        when (state.layer) {
            Layer.LETTERS -> Layouts.letters(settings.layoutId, settings.numberRow, settings.showEmojiKey, state.field)
            Layer.SYMBOLS -> Layouts.symbols(settings.showEmojiKey, state.field)
            Layer.SYMBOLS2 -> Layouts.symbols2(settings.showEmojiKey, state.field)
            Layer.NUMPAD -> Layouts.numpad()
            Layer.PHONE -> Layouts.phone()
        }
    }
    val grid: @Composable (Modifier) -> Unit = { m ->
        KeyGrid(
            rows = rows, theme = theme, settings = settings, shift = state.shift,
            enterAction = state.enterAction, multiLine = state.multiLine, height = keysH,
            swipeDeleteActive = state.swipeDeleteActive, deletePulse = state.deletePulse,
            translucentKeys = settings.backgroundImage != null, feedback = ime.feedback,
            session = state.session, modifier = m, onAction = onAction,
            split = LocalKeyboardMetrics.current.landscape && settings.splitLandscape && state.layer in SPLIT_LAYERS,
        )
    }
    val oneHand = settings.oneHand
    val side = Modifier.padding(horizontal = settings.sidePaddingDp.dp)
    if (oneHand == OneHandMode.OFF || state.field == FieldKind.NUMBER || state.field == FieldKind.PHONE) {
        grid(side)
    } else {
        Row(Modifier.fillMaxWidth().height(keysH).then(side)) {
            if (oneHand == OneHandMode.RIGHT) OneHandRail(theme, oneHand)
            Box(Modifier.weight(1f)) { grid(Modifier) }
            if (oneHand == OneHandMode.LEFT) OneHandRail(theme, oneHand)
        }
    }
}

@Composable
private fun OneHandRail(theme: KeyboardTheme, mode: OneHandMode) {
    val store = PersonaApp.instance.settings
    Column(
        Modifier.width(52.dp).fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
    ) {
        RailButton(theme, Icons.Outlined.OpenInFull, "Full width") { store.update { it.copy(oneHand = OneHandMode.OFF) } }
        RailButton(theme, Icons.Outlined.SwapHoriz, "Switch side") {
            store.update { it.copy(oneHand = if (mode == OneHandMode.LEFT) OneHandMode.RIGHT else OneHandMode.LEFT) }
        }
    }
}

@Composable
private fun RailButton(theme: KeyboardTheme, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(theme.panel).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = theme.subText, modifier = Modifier.size(20.dp)) }
}

/** Search field typed with the keyboard itself (the target app's text box is untouched). */
@Composable
private fun SearchKeyboard(
    target: SearchTarget,
    query: String,
    theme: KeyboardTheme,
    settings: KeyboardSettings,
    state: KeyboardState,
    engine: KeyboardEngine,
    ime: PersonaIME,
    keysH: Dp,
    onClose: () -> Unit,
    onAction: (KeyAction) -> Unit,
) {
    val app = PersonaApp.instance
    Column {
        Row(
            Modifier.fillMaxWidth().height(Dimens.toolbar).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(50)).background(theme.panel).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Search, null, tint = theme.subText, modifier = Modifier.size(18.dp))
                Text(
                    query.ifEmpty { if (target == SearchTarget.EMOJI) "Search emoji" else "Search GIFs & stickers" } + if (query.isNotEmpty()) "│" else "",
                    color = if (query.isEmpty()) theme.subText else theme.text, fontSize = 15.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp),
                )
            }
            Box(
                Modifier.padding(start = 6.dp).size(34.dp).clip(CircleShape).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Close, "Close search", tint = theme.subText) }
        }
        if (target == SearchTarget.EMOJI) {
            EmojiSearchResults(query, theme) { engine.insertEmoji(it) }
        }
        val rows = remember(settings.layoutId, state.layer) {
            when (state.layer) {
                Layer.SYMBOLS -> Layouts.symbols(false, FieldKind.TEXT)
                Layer.SYMBOLS2 -> Layouts.symbols2(false, FieldKind.TEXT)
                else -> Layouts.letters(settings.layoutId, false, false, FieldKind.TEXT)
            }
        }
        KeyGrid(
            modifier = Modifier.padding(horizontal = settings.sidePaddingDp.dp),
            rows = rows, theme = theme, settings = settings.copy(swipeCursor = false), shift = state.shift,
            enterAction = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH, multiLine = false,
            height = if (settings.numberRow) keysH * 0.8f else keysH, swipeDeleteActive = false,
            deletePulse = 0, translucentKeys = settings.backgroundImage != null, feedback = ime.feedback,
            split = LocalKeyboardMetrics.current.landscape && settings.splitLandscape,
            onAction = onAction,
        )
    }
}
