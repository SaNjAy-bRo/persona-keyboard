package com.persona.keyboard.ui.keyboard

import android.os.SystemClock
import android.view.inputmethod.EditorInfo
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.persona.keyboard.core.KeyStyle
import com.persona.keyboard.core.KeyboardSettings
import com.persona.keyboard.theme.sizeScale
import com.persona.keyboard.ime.Feedback
import com.persona.keyboard.ime.ShiftState
import com.persona.keyboard.layout.Key
import com.persona.keyboard.layout.KeyType
import com.persona.keyboard.layout.Layer
import com.persona.keyboard.theme.KeyboardTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

sealed interface KeyAction {
    /** [tapX]/[tapY]: where the key was touched, from its centre, as a fraction of its width/height (NaN if unknown). */
    data class Text(val text: String, val tapX: Float = Float.NaN, val tapY: Float = Float.NaN) : KeyAction
    data object Space : KeyAction
    data object Enter : KeyAction
    data object Shift : KeyAction
    data object ShiftLock : KeyAction
    data object Emoji : KeyAction
    data class Delete(val repeat: Int) : KeyAction
    data class SetLayer(val layer: Layer) : KeyAction
    data object SwipeDeleteStart : KeyAction
    data class SwipeDeleteUpdate(val words: Int) : KeyAction
    data class SwipeDeleteEnd(val cancel: Boolean) : KeyAction
    data class CursorMove(val steps: Int) : KeyAction
    data object CursorMoveEnd : KeyAction
}

/** Rows at least this tall (dp) show labels at full size; shorter ones scale them down, to no less than [MIN_FIT]. */
private const val FULL_SIZE_ROW = 52f
private const val MIN_FIT = 0.68f

/** Rows shorter than this (dp) leave out the small corner hints. */
private const val MIN_HINT_ROW = 33f

private fun keyFit(rowDp: Float): Float = (rowDp / FULL_SIZE_ROW).coerceIn(MIN_FIT, 1f)

private data class KeyGeo(val key: Key, val row: Int, val rect: Rect)

private class PopupState(val keyIndex: Int, val options: List<String>, val rect: Rect, val perRow: Int, val cell: Size) {
    var selected by mutableStateOf(0)
    val rows get() = ceil(options.size / perRow.toFloat()).toInt()
}

@Composable
fun KeyGrid(
    rows: List<List<Key>>,
    theme: KeyboardTheme,
    settings: KeyboardSettings,
    shift: ShiftState,
    enterAction: Int,
    multiLine: Boolean,
    height: Dp,
    swipeDeleteActive: Boolean,
    deletePulse: Int,
    translucentKeys: Boolean,
    feedback: Feedback?,
    /** Changes each time the keyboard is shown; drops any touch left over from the previous time. */
    session: Int = 0,
    /** Part the rows in two with a gap in the middle (landscape thumb typing). */
    split: Boolean = false,
    modifier: Modifier = Modifier,
    /** How far above the grid previews may draw (the toolbar sits there). */
    overflowTop: Dp = 48.dp,
    onAction: (KeyAction) -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val latestAction by rememberUpdatedState(onAction)
    val latestSettings by rememberUpdatedState(settings)
    val latestShift by rememberUpdatedState(shift)

    BoxWithConstraints(modifier.fillMaxWidth().height(height)) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        val gapFraction = if (split) SPLIT_GAP else 0f
        val geometry = remember(rows, widthPx, heightPx, gapFraction) { layoutKeys(rows, widthPx, heightPx, widthPx * gapFraction) }
        val pressed = remember(rows) { List(rows.sumOf { it.size }) { mutableStateOf(false) } }
        val preview = remember { mutableStateOf<Int?>(null) }
        val popup = remember { mutableStateOf<PopupState?>(null) }
        val cursorMode = remember { mutableStateOf(false) }
        val overflowPx = with(density) { overflowTop.toPx() }

        // One touch handler per showing of the keyboard. It places the keys itself from the size the touch layer
        // really has, so neither a relayout (rotation, the window resizing) nor the extra measuring passes Android
        // makes can move keys under a finger or drop a finger that is already down.
        val controller = remember(session) {
            TouchController(
                rows = rows, gapFraction = gapFraction, scope = scope, density = density.density,
                pressed = pressed, preview = preview, popup = popup, cursorMode = cursorMode,
                settings = { latestSettings }, shift = { latestShift }, feedback = feedback,
                emit = { latestAction(it) },
            )
        }
        SideEffect { controller.update(rows, gapFraction, pressed) }

        geometry.forEachIndexed { i, g ->
            KeyCap(
                geo = g, theme = theme, settings = settings, pressed = pressed[i].value, shift = shift,
                enterAction = enterAction, multiLine = multiLine, swipeDeleteActive = swipeDeleteActive,
                cursorMode = cursorMode.value, deletePulse = deletePulse, translucent = translucentKeys,
            )
        }

        // Touch layer covering the whole grid, so there are no dead zones between keys.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(controller) {
                    awaitPointerEventScope {
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                controller.resize(size.width.toFloat(), size.height.toFloat())
                                for (change in event.changes) {
                                    val id = change.id.value
                                    when {
                                        change.changedToDownIgnoreConsumed() -> controller.down(id, change.position)
                                        change.changedToUpIgnoreConsumed() -> controller.up(id, cancelled = false)
                                        change.pressed && change.positionChanged() -> controller.move(id, change.position)
                                    }
                                    change.consume()
                                }
                            }
                        } finally {
                            controller.cancelAll()
                        }
                    }
                }
        )

        // Key preview bubble
        val previewIndex = preview.value
        if (settings.keyPopup && previewIndex != null && popup.value == null) {
            val g = geometry.getOrNull(previewIndex)
            if (g != null && g.key.type == KeyType.CHAR) {
                val w = maxOf(g.rect.width * 1.25f, with(density) { 48.dp.toPx() })
                var top = g.rect.top + g.rect.height * 0.25f - g.rect.height * 1.15f
                top = maxOf(top, -overflowPx)
                val bottom = g.rect.top + g.rect.height * 0.25f
                val left = (g.rect.center.x - w / 2).coerceIn(0f, widthPx - w)
                val label = displayLabel(g.key, shift, Layer.LETTERS)
                Box(
                    Modifier
                        .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                        .size(with(density) { w.toDp() }, with(density) { (bottom - top).toDp() })
                        .shadow(6.dp, RoundedCornerShape(settings.keyCornerDp.dp + 2.dp))
                        .background(theme.popup, RoundedCornerShape(settings.keyCornerDp.dp + 2.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label, color = theme.text, maxLines = 1,
                        fontSize = 32.sp * settings.keyTextScale * keyFit(g.rect.height / density.density),
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        // Long-press alternatives
        AnimatedVisibility(
            visible = popup.value != null,
            enter = fadeIn(tween(90)) + scaleIn(initialScale = 0.85f, animationSpec = tween(120)),
            exit = fadeOut(tween(80)),
        ) {
            val p = popup.value ?: return@AnimatedVisibility
            val upper = shift.isUpper
            Box(
                Modifier
                    .offset { IntOffset(p.rect.left.roundToInt(), p.rect.top.roundToInt()) }
                    .size(with(density) { p.rect.width.toDp() }, with(density) { p.rect.height.toDp() })
                    .shadow(10.dp, RoundedCornerShape(12.dp))
                    .background(theme.popup, RoundedCornerShape(12.dp))
            ) {
                p.options.forEachIndexed { i, option ->
                    val row = i / p.perRow
                    val col = i % p.perRow
                    val x = col * p.cell.width
                    val y = p.rect.height - (row + 1) * p.cell.height
                    val selected = p.selected == i
                    Box(
                        Modifier
                            .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                            .size(with(density) { p.cell.width.toDp() }, with(density) { p.cell.height.toDp() })
                            .padding(3.dp)
                            .background(if (selected) theme.accent else Color.Transparent, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (upper && option.length == 1) option.uppercase() else option,
                            color = if (selected) theme.accentText else theme.text,
                            fontSize = if (option.length > 2) 15.sp else 24.sp,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Places the keys, each row centred. With a [gap], every row is parted at the key border nearest its middle
 * ("qwert | yuiop"); a wide key across the middle, like the space bar, stretches over the gap instead.
 */
private fun layoutKeys(rows: List<List<Key>>, width: Float, height: Float, gap: Float = 0f): List<KeyGeo> {
    if (rows.isEmpty() || width <= 0f) return emptyList()
    val rowH = height / rows.size
    val maxUnits = rows.maxOf { r -> r.sumOf { it.width.toDouble() } }.toFloat()
    val unit = (width - gap) / maxUnits
    val out = ArrayList<KeyGeo>()
    rows.forEachIndexed { r, row ->
        val units = row.sumOf { it.width.toDouble() }.toFloat()
        val split = if (gap > 0f) splitPoint(row, units) else Float.MAX_VALUE
        var x = (width - gap - units * unit) / 2f
        var at = 0f
        row.forEach { key ->
            val start = at
            val end = at + key.width
            var w = key.width * unit
            when {
                start < split - EPS && end > split + EPS -> w += gap // spans the middle
                kotlin.math.abs(start - split) <= EPS -> x += gap
            }
            out += KeyGeo(key, r, Rect(x, r * rowH, x + w, (r + 1) * rowH))
            x += w
            at = end
        }
    }
    return out
}

private const val EPS = 0.001f
/** Width of the middle gap in split mode, as a fraction of the keyboard's width. */
private const val SPLIT_GAP = 0.2f
private const val BOUNCE_MS = 35L

/** Where a row parts: the key border nearest its middle, or the middle itself when a wide key sits across it. */
private fun splitPoint(row: List<Key>, units: Float): Float {
    val half = units / 2f
    var at = 0f
    var best = 0f
    for (key in row) {
        val end = at + key.width
        if (at < half && end > half && key.width >= 2f) return half
        if (kotlin.math.abs(end - half) < kotlin.math.abs(best - half) || (kotlin.math.abs(end - half) == kotlin.math.abs(best - half) && end > best)) best = end
        at = end
    }
    return best
}

private fun displayLabel(key: Key, shift: ShiftState, layer: Layer): String =
    if (shift.isUpper && key.label.length == 1 && key.label[0].isLetter()) key.label.uppercase() else key.label

private class TouchController(
    private var rows: List<List<Key>>,
    private var gapFraction: Float,
    private val scope: CoroutineScope,
    private val density: Float,
    private var pressed: List<MutableState<Boolean>>,
    private val preview: MutableState<Int?>,
    private val popup: MutableState<PopupState?>,
    private val cursorMode: MutableState<Boolean>,
    private val settings: () -> KeyboardSettings,
    private val shift: () -> ShiftState,
    private val feedback: Feedback?,
    private val emit: (KeyAction) -> Unit,
) {
    private enum class Mode { NORMAL, POPUP, CURSOR, SWIPE_DELETE, DONE }

    private class Touch(var index: Int, var origin: Offset) {
        var mode = Mode.NORMAL
        var job: Job? = null
        var consumed = false
        var cursorSteps = 0
        var deleteWords = 0
    }

    private val touches = LinkedHashMap<Long, Touch>()

    private var geometry: List<KeyGeo> = emptyList()
    private var widthPx = 0f
    private var heightPx = 0f

    /** New keys (another layer or layout). Fingers already down keep their keys if the keys are the same. */
    fun update(newRows: List<List<Key>>, newGapFraction: Float, newPressed: List<MutableState<Boolean>>) {
        if (newRows == rows && newGapFraction == gapFraction && newPressed === pressed) return
        if (newRows == rows) touches.values.forEach { t -> newPressed.getOrNull(t.index)?.value = pressed.getOrNull(t.index)?.value == true }
        else cancelAll()
        rows = newRows
        gapFraction = newGapFraction
        pressed = newPressed
        relayout()
    }

    /** The touch layer's real size; keys are placed exactly as they are drawn. */
    fun resize(width: Float, height: Float) {
        if (width == widthPx && height == heightPx) return
        widthPx = width
        heightPx = height
        relayout()
    }

    private fun relayout() {
        geometry = layoutKeys(rows, widthPx, heightPx, widthPx * gapFraction)
    }
    private var lastShiftTap = 0L
    private var lastUpIndex = -1
    private var lastUpTime = 0L

    private fun dp(v: Float) = v * density

    private fun hit(pos: Offset): Int? {
        if (geometry.isEmpty()) return null
        val rowCount = geometry.last().row + 1
        val rowH = geometry.first().rect.height
        val row = (pos.y / rowH).toInt().coerceIn(0, rowCount - 1)
        var best: Int? = null
        var bestDist = Float.MAX_VALUE
        geometry.forEachIndexed { i, g ->
            if (g.row != row) return@forEachIndexed
            if (pos.x >= g.rect.left && pos.x < g.rect.right) return i
            val d = minOf(abs(pos.x - g.rect.left), abs(pos.x - g.rect.right))
            if (d < bestDist) { bestDist = d; best = i }
        }
        return best
    }

    fun down(id: Long, pos: Offset) {
        val index = hit(pos) ?: return
        // A second contact on the same key a few milliseconds after lifting is the screen registering one tap twice.
        if (index == lastUpIndex && SystemClock.uptimeMillis() - lastUpTime < BOUNCE_MS && geometry[index].key.type == KeyType.CHAR) return
        // Rolling over to a new key commits the previous one immediately (fast two-thumb typing).
        touches.values.filter { it.mode == Mode.NORMAL && !it.consumed && geometry[it.index].key.type == KeyType.CHAR }
            .forEach { fire(it); it.consumed = true; release(it) }

        val t = Touch(index, pos)
        touches[id] = t
        val key = geometry[index].key
        pressed[index].value = true
        feedback?.keyPress(
            when (key.type) {
                KeyType.DELETE -> Feedback.Sound.DELETE
                KeyType.SPACE -> Feedback.Sound.SPACE
                KeyType.ENTER -> Feedback.Sound.RETURN
                else -> Feedback.Sound.STANDARD
            }
        )
        when (key.type) {
            KeyType.CHAR -> {
                preview.value = index
                scheduleLongPress(t)
            }
            KeyType.DELETE -> {
                emit(KeyAction.Delete(0))
                t.job = scope.launch {
                    delay(380)
                    var n = 1
                    while (true) {
                        emit(KeyAction.Delete(n))
                        n++
                        delay(if (n > 18) 120 else if (n > 6) 45 else 65)
                    }
                }
            }
            KeyType.SHIFT -> {
                val now = SystemClock.uptimeMillis()
                emit(if (now - lastShiftTap < 320) KeyAction.ShiftLock else KeyAction.Shift)
                lastShiftTap = now
                t.consumed = true
            }
            else -> Unit
        }
    }

    private fun scheduleLongPress(t: Touch) {
        t.job?.cancel()
        val key = geometry[t.index].key
        if (key.popup.isEmpty()) return
        t.job = scope.launch {
            delay(settings().longPressDelayMs.toLong())
            openPopup(t)
        }
    }

    private fun openPopup(t: Touch) {
        val g = geometry[t.index]
        val options = g.key.popup
        val perRow = minOf(options.size, 6)
        val rows = ceil(options.size / perRow.toFloat()).toInt()
        val cell = Size(maxOf(g.rect.width, dp(34f)), maxOf(g.rect.height * 0.82f, dp(40f)))
        val w = perRow * cell.width
        val h = rows * cell.height
        val left = (g.rect.center.x - cell.width / 2).coerceIn(0f, maxOf(0f, widthPx - w))
        val top = maxOf(g.rect.top + dp(6f) - h, -dp(48f))
        popup.value = PopupState(t.index, options, Rect(left, top, left + w, top + h), perRow, cell)
        preview.value = null
        t.mode = Mode.POPUP
        feedback?.tick()
    }

    fun move(id: Long, pos: Offset) {
        val t = touches[id] ?: return
        val key = geometry[t.index].key
        val dx = pos.x - t.origin.x
        val dy = pos.y - t.origin.y
        val s = settings()
        when (t.mode) {
            Mode.POPUP -> popup.value?.let { p ->
                val col = ((pos.x - p.rect.left) / p.cell.width).toInt().coerceIn(0, p.perRow - 1)
                val row = ((p.rect.bottom - pos.y) / p.cell.height).toInt().coerceIn(0, p.rows - 1)
                val idx = (row * p.perRow + col).coerceAtMost(p.options.size - 1)
                if (idx != p.selected) { p.selected = idx; feedback?.tick() }
            }
            Mode.CURSOR -> {
                val steps = (dx / dp(11f)).toInt()
                if (steps != t.cursorSteps) {
                    emit(KeyAction.CursorMove(steps - t.cursorSteps))
                    t.cursorSteps = steps
                    feedback?.tick()
                }
            }
            Mode.SWIPE_DELETE -> updateSwipeDelete(t, pos, dx)
            Mode.DONE -> Unit
            Mode.NORMAL -> when {
                key.type == KeyType.SPACE && s.swipeCursor && abs(dx) > dp(16f) -> {
                    t.job?.cancel()
                    t.mode = Mode.CURSOR
                    t.origin = pos
                    t.cursorSteps = 0
                    cursorMode.value = true
                }
                key.type == KeyType.DELETE && s.swipeDelete && dx < -dp(22f) && abs(dx) > abs(dy) -> {
                    t.job?.cancel()
                    t.mode = Mode.SWIPE_DELETE
                    emit(KeyAction.SwipeDeleteStart)
                    updateSwipeDelete(t, pos, dx)
                }
                key.type == KeyType.CHAR && !t.consumed -> {
                    // Slide to the neighbouring key only if the finger clearly left the original one: a thumb rolls a
                    // few millimetres while pressing, and that must not change the letter.
                    val r = geometry[t.index].rect
                    val outside = pos.x < r.left - r.width * 0.3f || pos.x > r.right + r.width * 0.3f ||
                        pos.y < r.top - r.height * 0.3f || pos.y > r.bottom + r.height * 0.3f
                    if (outside && sqrt(dx * dx + dy * dy) > dp(18f)) {
                        val n = hit(pos)
                        if (n != null && n != t.index && geometry[n].key.type == KeyType.CHAR) {
                            pressed[t.index].value = false
                            t.index = n
                            t.origin = pos
                            pressed[n].value = true
                            preview.value = n
                            feedback?.tick()
                            scheduleLongPress(t)
                        }
                    }
                }
                else -> Unit
            }
        }
    }

    private fun updateSwipeDelete(t: Touch, pos: Offset, dx: Float) {
        val words = when {
            dx > -dp(14f) -> 0
            pos.x < widthPx * 0.08f -> -1 // far left edge: everything
            else -> (((-dx - dp(14f)) / dp(26f)).toInt() + 1).coerceAtMost(60)
        }
        if (words != t.deleteWords) {
            t.deleteWords = words
            feedback?.tick()
            emit(KeyAction.SwipeDeleteUpdate(words))
        }
    }

    fun up(id: Long, cancelled: Boolean) {
        val t = touches.remove(id) ?: return
        release(t)
        if (!cancelled) {
            lastUpIndex = t.index
            lastUpTime = SystemClock.uptimeMillis()
        }
        when (t.mode) {
            Mode.POPUP -> {
                val p = popup.value
                popup.value = null
                if (!cancelled && p != null) emit(KeyAction.Text(p.options[p.selected]))
            }
            Mode.CURSOR -> { cursorMode.value = false; emit(KeyAction.CursorMoveEnd) }
            Mode.SWIPE_DELETE -> emit(KeyAction.SwipeDeleteEnd(cancel = cancelled))
            Mode.DONE -> Unit
            Mode.NORMAL -> if (!t.consumed && !cancelled) fire(t)
        }
    }

    private fun release(t: Touch) {
        t.job?.cancel()
        pressed.getOrNull(t.index)?.value = false
        if (preview.value == t.index) preview.value = null
    }

    private fun fire(t: Touch) {
        val key = geometry[t.index].key
        when (key.type) {
            KeyType.CHAR -> {
                val r = geometry[t.index].rect
                emit(KeyAction.Text(key.text, (t.origin.x - r.center.x) / r.width, (t.origin.y - r.center.y) / r.height))
            }
            KeyType.SPACE -> emit(KeyAction.Space)
            KeyType.ENTER -> emit(KeyAction.Enter)
            KeyType.TO_SYMBOLS -> emit(KeyAction.SetLayer(Layer.SYMBOLS))
            KeyType.TO_SYMBOLS2 -> emit(KeyAction.SetLayer(Layer.SYMBOLS2))
            KeyType.TO_LETTERS -> emit(KeyAction.SetLayer(Layer.LETTERS))
            KeyType.EMOJI -> emit(KeyAction.Emoji)
            KeyType.SHIFT, KeyType.DELETE -> Unit
        }
    }

    fun cancelAll() {
        touches.keys.toList().forEach { up(it, cancelled = true) }
        popup.value = null
        preview.value = null
        cursorMode.value = false
    }
}

@Composable
private fun KeyCap(
    geo: KeyGeo,
    theme: KeyboardTheme,
    settings: KeyboardSettings,
    pressed: Boolean,
    shift: ShiftState,
    enterAction: Int,
    multiLine: Boolean,
    swipeDeleteActive: Boolean,
    cursorMode: Boolean,
    deletePulse: Int,
    translucent: Boolean,
) {
    val density = LocalDensity.current
    val key = geo.key
    val gap = settings.keyGapDp.dp
    val style = settings.keyStyle
    val corner = settings.keyCornerDp.dp + if (style == KeyStyle.SOFT) 4.dp else 0.dp
    val shape = RoundedCornerShape(corner)
    val alpha = if (translucent) 0.55f else 1f
    val danger = key.type == KeyType.DELETE && swipeDeleteActive
    val fill = when (style) {
        KeyStyle.FILLED -> if (key.isFunctional) theme.specialKey else theme.key
        KeyStyle.SOFT -> if (key.isFunctional) lerp(theme.background, theme.specialKey, 0.7f) else lerp(theme.background, theme.key, 0.65f)
        KeyStyle.OUTLINED -> if (key.isFunctional) theme.panel else Color.Transparent
        KeyStyle.MINIMAL -> when {
            key.type == KeyType.SPACE -> theme.panel
            key.isFunctional -> theme.specialKey.copy(alpha = 0.55f)
            else -> Color.Transparent
        }
    }
    val base = when {
        danger -> theme.danger
        key.type == KeyType.ENTER -> theme.accent
        key.type == KeyType.SHIFT && shift == ShiftState.LOCKED -> theme.accent.copy(alpha = 0.35f)
        else -> fill.copy(alpha = fill.alpha * alpha)
    }
    val color by animateColorAsState(
        if (pressed && !danger) (if (key.type == KeyType.ENTER) theme.accent.copy(alpha = 0.75f) else theme.keyPressed) else base,
        animationSpec = tween(if (pressed) 30 else 160), label = "key",
    )
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, spring(stiffness = 1400f), label = "scale")
    val textColor = when {
        danger -> Color.White
        key.type == KeyType.ENTER -> theme.accentText
        else -> theme.text
    }
    // Labels follow the key's height: full size on normal rows, smaller on the short rows of landscape or a low
    // keyboard, so a letter never crowds its key or its corner hint.
    val fit = keyFit(geo.rect.height / density.density)
    val textScale = settings.keyTextScale * settings.keyFont.sizeScale * fit
    val iconSize = 24.dp * fit.coerceAtLeast(0.8f)
    val labelWeight = if (settings.boldLabels) FontWeight.SemiBold else FontWeight.Normal
    val showShadow = settings.keyShadows && style == KeyStyle.FILLED && key.type != KeyType.ENTER
    val showBorder = (settings.keyBorders && style != KeyStyle.MINIMAL) || (style == KeyStyle.OUTLINED && key.type != KeyType.ENTER)

    with(density) {
        Box(
            Modifier
                .offset { IntOffset(geo.rect.left.roundToInt(), geo.rect.top.roundToInt()) }
                .size(geo.rect.width.toDp(), geo.rect.height.toDp())
                .padding(horizontal = gap / 2, vertical = gap / 2 + 1.dp)
                .scale(scale)
                .drawBehind {
                    if (showShadow) drawRoundRect(
                        theme.shadow, topLeft = Offset(0f, 1.5.dp.toPx()), size = size,
                        cornerRadius = CornerRadius(corner.toPx()),
                    )
                }
                .background(color, shape)
                .then(if (showBorder) Modifier.border(if (style == KeyStyle.OUTLINED) 1.2.dp else 1.dp, theme.border, shape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            when (key.type) {
                KeyType.CHAR -> {
                    val label = displayLabel(key, shift, Layer.LETTERS)
                    // Corner hints need a little height; on very short rows they would collide with the letter.
                    val hint = key.hint.takeIf { settings.showKeyHints && geo.rect.height / density.density >= MIN_HINT_ROW }
                    Text(
                        label, color = textColor,
                        fontSize = (if (label.length == 1) 23.sp else 16.sp) * textScale,
                        fontWeight = if (label.length == 1 && label[0].isDigit()) FontWeight.Medium else labelWeight,
                        maxLines = 1, softWrap = false,
                        // Nudge the letter down so the corner hint never touches it.
                        modifier = if (hint != null) Modifier.padding(top = 5.dp * fit) else Modifier,
                    )
                    if (hint != null) {
                        val hintSize = 9.sp * (settings.keyTextScale * settings.keyFont.sizeScale * fit.coerceAtLeast(0.85f))
                        Text(
                            hint, color = theme.subText, fontSize = hintSize, lineHeight = hintSize * 1.1f, maxLines = 1,
                            modifier = Modifier.align(Alignment.TopEnd).padding(top = 2.dp * fit, end = 4.dp * fit),
                        )
                    }
                }
                KeyType.SPACE -> Text(
                    if (cursorMode) "◀   ▶" else if (key.label == "␣") "␣" else "English",
                    color = if (cursorMode) theme.accent else theme.subText,
                    fontSize = 13.sp * textScale, maxLines = 1,
                )
                KeyType.SHIFT -> ShiftIcon(shift, textColor, iconSize)
                KeyType.DELETE -> {
                    val shake = remember { Animatable(0f) }
                    LaunchedEffect(deletePulse) {
                        if (deletePulse > 0) { shake.snapTo(1f); shake.animateTo(0f, tween(220)) }
                    }
                    Icon(
                        Icons.AutoMirrored.Outlined.Backspace, "Delete", tint = textColor,
                        modifier = Modifier.size(iconSize).graphicsLayer {
                            translationX = -shake.value * 3.dp.toPx()
                            scaleX = 1f - shake.value * 0.1f; scaleY = scaleX
                        },
                    )
                }
                KeyType.ENTER -> Icon(enterIcon(enterAction, multiLine), "Enter", tint = textColor, modifier = Modifier.size(iconSize))
                KeyType.EMOJI -> Icon(Icons.Outlined.EmojiEmotions, "Emoji", tint = textColor, modifier = Modifier.size(iconSize))
                else -> Text(
                    key.label, color = textColor, fontSize = 15.sp * textScale, maxLines = 1, softWrap = false,
                    fontWeight = if (settings.boldLabels) FontWeight.SemiBold else FontWeight.Medium,
                )
            }
        }
    }
}

private fun enterIcon(action: Int, multiLine: Boolean): ImageVector = when {
    multiLine -> Icons.AutoMirrored.Filled.KeyboardReturn
    action == EditorInfo.IME_ACTION_SEARCH -> Icons.Filled.Search
    action == EditorInfo.IME_ACTION_SEND -> Icons.AutoMirrored.Filled.Send
    action == EditorInfo.IME_ACTION_GO || action == EditorInfo.IME_ACTION_NEXT -> Icons.AutoMirrored.Filled.ArrowForward
    action == EditorInfo.IME_ACTION_PREVIOUS -> Icons.AutoMirrored.Filled.ArrowBack
    action == EditorInfo.IME_ACTION_DONE -> Icons.Filled.Check
    else -> Icons.AutoMirrored.Filled.KeyboardReturn
}

@Composable
private fun ShiftIcon(state: ShiftState, color: Color, iconSize: Dp = 24.dp) {
    Canvas(Modifier.size(iconSize)) {
        val w = size.width
        val h = size.height
        val bottom = if (state == ShiftState.LOCKED) h * 0.72f else h * 0.86f
        val path = Path().apply {
            moveTo(w / 2, h * 0.1f)
            lineTo(w * 0.92f, h * 0.52f)
            lineTo(w * 0.67f, h * 0.52f)
            lineTo(w * 0.67f, bottom)
            lineTo(w * 0.33f, bottom)
            lineTo(w * 0.33f, h * 0.52f)
            lineTo(w * 0.08f, h * 0.52f)
            close()
        }
        if (state == ShiftState.OFF) drawPath(path, color, style = Stroke(width = 1.7.dp.toPx()))
        else drawPath(path, color)
        if (state == ShiftState.LOCKED) {
            drawRect(color, topLeft = Offset(w * 0.33f, h * 0.82f), size = Size(w * 0.34f, 1.8.dp.toPx()))
        }
    }
}
