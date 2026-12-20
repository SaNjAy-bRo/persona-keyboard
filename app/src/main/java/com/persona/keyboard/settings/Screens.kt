package com.persona.keyboard.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.persona.keyboard.PersonaApp
import com.persona.keyboard.ai.AiException
import com.persona.keyboard.core.KeyFont
import com.persona.keyboard.core.KeyStyle
import com.persona.keyboard.core.KeyboardSettings
import com.persona.keyboard.core.ThemeMode
import com.persona.keyboard.core.ToolId
import com.persona.keyboard.core.MediaProviderId
import com.persona.keyboard.core.OneHandMode
import com.persona.keyboard.core.Persona
import com.persona.keyboard.core.SecureStore
import com.persona.keyboard.ime.ShiftState
import com.persona.keyboard.layout.FieldKind
import com.persona.keyboard.layout.Layouts
import com.persona.keyboard.media.MediaItem
import com.persona.keyboard.theme.KeyboardTheme
import com.persona.keyboard.theme.family
import com.persona.keyboard.theme.label
import com.persona.keyboard.theme.sizeScale
import androidx.compose.foundation.layout.fillMaxHeight
import com.persona.keyboard.ui.keyboard.KeyGrid
import com.persona.keyboard.ui.keyboard.keysHeight
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import androidx.compose.material.icons.outlined.Person
import com.persona.keyboard.dictionary.Dictionary
import androidx.compose.material.icons.outlined.Keyboard
import kotlinx.coroutines.launch
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.persona.keyboard.update.UpdateState
import com.persona.keyboard.update.Updater
import kotlinx.coroutines.withContext
import java.io.File

private val store get() = PersonaApp.instance.settings

@Composable
private fun settingsState(): KeyboardSettings = store.flow.collectAsState().value

@Composable
private fun ScrollColumn(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) { content() }
}

// ---------------- preview ----------------

@Composable
fun KeyboardPreview(s: KeyboardSettings) {
    val context = LocalContext.current
    val theme = remember(s) { KeyboardTheme.resolve(s, context) }
    val rows = remember(s.layoutId, s.numberRow, s.showEmojiKey) { Layouts.letters(s.layoutId, s.numberRow, s.showEmojiKey, FieldKind.TEXT) }
    val bg = theme.gradient?.let { Modifier.background(Brush.verticalGradient(it)) } ?: Modifier.background(theme.background)
    Box(Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).then(bg)) {
        s.backgroundImage?.let {
            AsyncImage(File(it), null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = s.backgroundDim)))
        }
        Column(Modifier.padding(vertical = 6.dp)) {
            Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clip(CircleShape).background(theme.accent).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Text("✨ AI", color = theme.accentText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.weight(1f))
                listOf("hello", "Hey", "help").forEachIndexed { i, w ->
                    Text(w, color = if (i == 1) theme.accent else theme.text, fontSize = 14.sp, fontFamily = s.keyFont.family,
                        fontWeight = if (i == 1) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.padding(horizontal = 12.dp))
                }
                Spacer(Modifier.weight(1f))
            }
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalTextStyle provides androidx.compose.material3.LocalTextStyle.current.copy(fontFamily = s.keyFont.family),
            ) {
                KeyGrid(
                    modifier = Modifier.padding(horizontal = s.sidePaddingDp.dp),
                    rows = rows, theme = theme, settings = s, shift = ShiftState.OFF, enterAction = 0, multiLine = false,
                    height = keysHeight(s) * 0.82f, swipeDeleteActive = false, deletePulse = 0,
                    translucentKeys = s.backgroundImage != null, feedback = null, overflowTop = 36.dp, onAction = {},
                )
            }
        }
    }
}

// ---------------- appearance ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen() {
    val s = settingsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf<String?>(null) }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val path = withContext(Dispatchers.IO) {
                runCatching {
                    val out = File(context.filesDir, "keyboard_bg_${System.currentTimeMillis()}.jpg")
                    context.contentResolver.openInputStream(uri)!!.use { i -> out.outputStream().use { i.copyTo(it) } }
                    context.filesDir.listFiles()?.filter { it.name.startsWith("keyboard_bg_") && it != out }?.forEach { it.delete() }
                    out.absolutePath
                }.getOrNull()
            }
            if (path != null) store.update { it.copy(backgroundImage = path) }
        }
    }

    ScrollColumn {
        KeyboardPreview(s)

        SectionTitle("Mode")
        Segmented(listOf(ThemeMode.SYSTEM to "Auto", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark"), s.themeMode) { v ->
            store.update { it.copy(themeMode = v) }
        }
        SettingsCard {
            SettingSwitch("Pure black in dark mode", "Saves battery on AMOLED screens", s.pureBlack) { v -> store.update { it.copy(pureBlack = v) } }
            Divider()
            SettingSwitch("Soft gradient background", "A gentle wash of your accent colour", s.gradientBackground) { v -> store.update { it.copy(gradientBackground = v) } }
        }

        SectionTitle("Colour palette")
        FlowRow(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            maxItemsInEachRow = 3,
        ) {
            KeyboardTheme.palettes.forEach { p ->
                PaletteTile(
                    name = p.name, selected = s.themeId == p.id,
                    light = KeyboardTheme.build(p, dark = false), dark = KeyboardTheme.build(p, dark = true, pureBlack = s.pureBlack),
                    modifier = Modifier.weight(1f),
                ) { store.update { it.copy(themeId = p.id) } }
            }
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                val you = s.copy(themeId = KeyboardTheme.MATERIAL_YOU, gradientBackground = false)
                PaletteTile(
                    name = "Material You", selected = s.themeId == KeyboardTheme.MATERIAL_YOU,
                    light = KeyboardTheme.resolve(you.copy(themeMode = ThemeMode.LIGHT), context),
                    dark = KeyboardTheme.resolve(you.copy(themeMode = ThemeMode.DARK), context),
                    modifier = Modifier.weight(1f),
                ) { store.update { it.copy(themeId = KeyboardTheme.MATERIAL_YOU) } }
            }
            val custom = KeyboardTheme.resolve(s.copy(themeId = KeyboardTheme.CUSTOM, gradientBackground = false), context)
            PaletteTile(
                name = "Custom", selected = s.themeId == KeyboardTheme.CUSTOM, light = custom, dark = custom,
                modifier = Modifier.weight(1f),
            ) { store.update { it.copy(themeId = KeyboardTheme.CUSTOM) } }
        }
        if (s.themeId == KeyboardTheme.CUSTOM) {
            Spacer(Modifier.height(12.dp))
            SettingsCard {
                ColorRow("Background", s.customBackground) { picking = "bg" }
                ColorRow("Letter keys", s.customKey) { picking = "key" }
                ColorRow("Function keys", s.customSpecialKey) { picking = "special" }
                ColorRow("Text", s.customText) { picking = "text" }
                ColorRow("Accent", s.customAccent) { picking = "accent" }
            }
            Text(
                "Custom colours ignore Light/Dark mode.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }

        SectionTitle("Key style")
        val previewTheme = remember(s) { KeyboardTheme.resolve(s, context) }
        Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(KeyStyle.FILLED to "Filled", KeyStyle.SOFT to "Soft", KeyStyle.OUTLINED to "Outlined", KeyStyle.MINIMAL to "Minimal").forEach { (style, label) ->
                KeyStyleTile(style, label, previewTheme, s.keyStyle == style, Modifier.weight(1f)) { store.update { it.copy(keyStyle = style) } }
            }
        }

        SectionTitle("Font")
        FlowRow(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            maxItemsInEachRow = 4,
        ) {
            KeyFont.entries.forEach { f ->
                FontTile(f, s.keyFont == f, s.boldLabels, Modifier.weight(1f)) { store.update { it.copy(keyFont = f) } }
            }
        }
        Spacer(Modifier.height(12.dp))
        SettingsCard {
            SettingSwitch("Bold labels", checked = s.boldLabels) { v -> store.update { it.copy(boldLabels = v) } }
            Divider()
            SettingSlider("Label size", s.keyTextScale, 0.8f..1.3f, label = { "${(it * 100).toInt()}%" }) { v -> store.update { it.copy(keyTextScale = v) } }
        }

        SectionTitle("Key shape")
        SettingsCard {
            SettingSlider("Corner roundness", s.keyCornerDp.toFloat(), 0f..22f, steps = 21, label = { "${it.toInt()} dp" }) { v -> store.update { it.copy(keyCornerDp = v.toInt()) } }
            Divider()
            SettingSlider("Space between keys", s.keyGapDp.toFloat(), 2f..10f, steps = 7, label = { "${it.toInt()} dp" }) { v -> store.update { it.copy(keyGapDp = v.toInt()) } }
            Divider()
            SettingSwitch("Key shadows", "Filled style only", s.keyShadows) { v -> store.update { it.copy(keyShadows = v) } }
            Divider()
            SettingSwitch("Key borders", checked = s.keyBorders) { v -> store.update { it.copy(keyBorders = v) } }
            Divider()
            SettingSwitch("Long-press hints", "Small symbols in key corners", s.showKeyHints) { v -> store.update { it.copy(showKeyHints = v) } }
            Divider()
            SettingSwitch("Popup on key press", checked = s.keyPopup) { v -> store.update { it.copy(keyPopup = v) } }
        }

        SectionTitle("Background photo")
        SettingsCard {
            SettingRow("Choose a photo", if (s.backgroundImage != null) "Photo set" else "Show any picture behind the keys") {
                pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            if (s.backgroundImage != null) {
                Divider()
                SettingSlider("Dim photo", s.backgroundDim, 0f..0.85f, label = { "${(it * 100).toInt()}%" }) { v -> store.update { it.copy(backgroundDim = v) } }
                Divider()
                SettingRow("Remove photo") { store.update { it.copy(backgroundImage = null) } }
            }
        }
    }

    picking?.let { which ->
        val initial = when (which) {
            "bg" -> s.customBackground; "key" -> s.customKey; "special" -> s.customSpecialKey; "text" -> s.customText; else -> s.customAccent
        }
        ColorPickerDialog("Pick colour", initial, onDismiss = { picking = null }) { c ->
            store.update {
                when (which) {
                    "bg" -> it.copy(customBackground = c); "key" -> it.copy(customKey = c); "special" -> it.copy(customSpecialKey = c)
                    "text" -> it.copy(customText = c); else -> it.copy(customAccent = c)
                }
            }
            picking = null
        }
    }
}

/** Palette swatch: light version on the left, dark on the right, each with a key and the accent. */
@Composable
private fun PaletteTile(name: String, selected: Boolean, light: KeyboardTheme, dark: KeyboardTheme, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.fillMaxWidth().height(62.dp).clip(RoundedCornerShape(14.dp))
                .border(
                    if (selected) 2.5.dp else 1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    RoundedCornerShape(14.dp),
                ),
        ) {
            listOf(light, dark).forEach { t ->
                Box(Modifier.weight(1f).fillMaxSize().background(t.background).padding(7.dp)) {
                    Box(Modifier.align(Alignment.TopStart).size(18.dp, 14.dp).clip(RoundedCornerShape(4.dp)).background(t.key))
                    Box(Modifier.align(Alignment.TopEnd).size(10.dp, 14.dp).clip(RoundedCornerShape(4.dp)).background(t.specialKey))
                    Box(Modifier.align(Alignment.BottomStart).size(12.dp).clip(CircleShape).background(t.accent))
                    Box(Modifier.align(Alignment.BottomEnd).size(16.dp, 3.dp).clip(CircleShape).background(t.text))
                }
            }
        }
        Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selected) Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp).padding(end = 2.dp))
            Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
        }
    }
}

@Composable
private fun KeyStyleTile(style: KeyStyle, label: String, theme: KeyboardTheme, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(14.dp)).background(theme.background)
                .border(
                    if (selected) 2.5.dp else 1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    RoundedCornerShape(14.dp),
                )
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            repeat(2) {
                val shape = RoundedCornerShape(if (style == KeyStyle.SOFT) 9.dp else 5.dp)
                val fill = when (style) {
                    KeyStyle.FILLED -> theme.key
                    KeyStyle.SOFT -> androidx.compose.ui.graphics.lerp(theme.background, theme.key, 0.65f)
                    KeyStyle.OUTLINED, KeyStyle.MINIMAL -> Color.Transparent
                }
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(shape).background(fill)
                        .then(if (style == KeyStyle.OUTLINED) Modifier.border(1.2.dp, theme.border, shape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) { Text(if (it == 0) "a" else "b", color = theme.text, fontSize = 13.sp) }
            }
        }
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 5.dp),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun FontTile(font: KeyFont, selected: Boolean, bold: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
            .border(if (selected) 2.dp else 0.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Aa", fontFamily = font.family, fontSize = 22.sp * font.sizeScale,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        )
        Text(font.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

// ---------------- layout ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LayoutScreen() {
    val s = settingsState()
    ScrollColumn {
        KeyboardPreview(s)
        SectionTitle("Keyboard layout")
        SettingsCard {
            Layouts.letterLayouts.forEachIndexed { i, l ->
                SettingRow(l.name, l.rows.first().take(6).uppercase(), trailing = {
                    if (s.layoutId == l.id) Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary)
                }) { store.update { it.copy(layoutId = l.id) } }
                if (i < Layouts.letterLayouts.lastIndex) Divider()
            }
        }
        SectionTitle("Rows & keys")
        SettingsCard {
            SettingSwitch("Number row", "Always show 1–0 above the letters", s.numberRow) { v -> store.update { it.copy(numberRow = v) } }
            Divider()
            SettingSwitch("Emoji key", "Show 😀 next to the space bar", s.showEmojiKey) { v -> store.update { it.copy(showEmojiKey = v) } }
            Divider()
            SettingSlider("Keyboard height", s.heightScale, 0.8f..1.4f, label = { "${(it * 100).toInt()}%" }) { v -> store.update { it.copy(heightScale = v) } }
            Divider()
            SettingSlider("Side padding", s.sidePaddingDp.toFloat(), 0f..16f, steps = 15, label = { "${it.toInt()} dp" }) { v -> store.update { it.copy(sidePaddingDp = v.toInt()) } }
            Divider()
            SettingSlider("Bottom padding", s.bottomPaddingDp.toFloat(), 0f..32f, steps = 15, label = { "${it.toInt()} dp" }) { v -> store.update { it.copy(bottomPaddingDp = v.toInt()) } }
        }
        SectionTitle("Landscape")
        SettingsCard {
            SettingSwitch("Split keyboard", "Letters part in two when the phone is sideways, one half per thumb", s.splitLandscape) { v ->
                store.update { it.copy(splitLandscape = v) }
            }
            Divider()
            SettingSlider("Landscape height", s.landscapeHeightScale, 0.85f..1.25f, label = { "${(it * 100).roundToInt()}%" }) { v ->
                store.update { it.copy(landscapeHeightScale = v) }
            }
            Divider()
            SettingSlider("Landscape bottom padding", s.landscapeBottomPaddingDp.toFloat(), 0f..24f, steps = 11, label = { "${it.toInt()} dp" }) { v ->
                store.update { it.copy(landscapeBottomPaddingDp = v.toInt()) }
            }
        }
        Text(
            "Sideways, the keyboard keeps to just over half the screen so the app stays visible. These change only " +
                "the landscape keyboard.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )
        SectionTitle("Top bar tools")
        Text(
            "Pick up to 5 tools to show next to ✨ AI. Everything else is in the keyboard's ⋯ menu.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ToolId.entries.forEach { id ->
                val on = id in s.toolbarTools
                FilterChip(
                    selected = on,
                    onClick = {
                        store.update {
                            val list = it.toolbarTools.toMutableList()
                            if (id in list) list.remove(id) else { if (list.size >= 5) list.removeAt(0); list.add(id) }
                            it.copy(toolbarTools = list)
                        }
                    },
                    label = { Text(toolName(id)) },
                    leadingIcon = if (on) { { Icon(Icons.Outlined.Check, null, Modifier.size(16.dp)) } } else null,
                )
            }
        }
        SectionTitle("One-handed mode")
        Segmented(listOf(OneHandMode.OFF to "Off", OneHandMode.LEFT to "Left", OneHandMode.RIGHT to "Right"), s.oneHand) { v ->
            store.update { it.copy(oneHand = v) }
        }
        SectionTitle("Switch-keyboard button")
        val context = LocalContext.current
        SettingsCard {
            SettingRow(
                "Remove the ⌨ button under the keyboard",
                "Android adds it whenever more than one keyboard is turned on. Turn off the keyboards you don't use and it disappears.",
                Icons.Outlined.Keyboard,
            ) { context.startActivity(Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        }
    }
}

// ---------------- typing ----------------

@Composable
fun TypingScreen() {
    val s = settingsState()
    val context = LocalContext.current
    ScrollColumn {
        SectionTitle("Corrections")
        SettingsCard {
            SettingSwitch("Autocorrect", "Fix typos when you press space or punctuation. Backspace undoes it.", s.autocorrect) { v -> store.update { it.copy(autocorrect = v) } }
            Divider()
            SettingSwitch("Word suggestions", checked = s.suggestions) { v -> store.update { it.copy(suggestions = v) } }
            Divider()
            SettingSwitch("Emoji suggestions", "Suggest 🔥 when you type “fire”", s.emojiSuggestions) { v -> store.update { it.copy(emojiSuggestions = v) } }
            Divider()
            SettingSwitch("Learn new words", "Remember names and words you use", s.learnWords) { v -> store.update { it.copy(learnWords = v) } }
            Divider()
            SettingSwitch("Auto-capitalisation", checked = s.autoCapitalize) { v -> store.update { it.copy(autoCapitalize = v) } }
            Divider()
            SettingSwitch("Double-space full stop", "Tap space twice for “. ”", s.doubleSpacePeriod) { v -> store.update { it.copy(doubleSpacePeriod = v) } }
        }
        SectionTitle("Gestures")
        SettingsCard {
            SettingSwitch("Swipe space bar to move cursor", checked = s.swipeCursor) { v -> store.update { it.copy(swipeCursor = v) } }
            Divider()
            SettingSwitch("Swipe left on ⌫ to delete words", "Slide to the edge to clear everything", s.swipeDelete) { v -> store.update { it.copy(swipeDelete = v) } }
            Divider()
            SettingSlider("Long-press delay", s.longPressDelayMs.toFloat(), 150f..700f, label = { "${it.toInt()} ms" }) { v -> store.update { it.copy(longPressDelayMs = v.toInt()) } }
        }
        SectionTitle("Feel")
        SettingsCard {
            val haptics = remember(context) { com.persona.keyboard.ime.Feedback(context) }
            SettingSlider(
                "Haptic feedback", s.vibration.toFloat(), 0f..100f,
                label = { when { it < 1 -> "Off"; it <= 30 -> "Light"; it <= 65 -> "Medium"; else -> "Strong" } },
            ) { v -> store.update { it.copy(vibration = v.toInt()) }; haptics.keyPress() }
            Divider()
            SettingSlider("Key sound", s.sound.toFloat(), 0f..100f, label = { if (it < 1) "Off" else "${it.toInt()}%" }) { v -> store.update { it.copy(sound = v.toInt()) } }
        }
    }
}

// ---------------- AI ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiScreen() {
    val s = settingsState()
    val app = PersonaApp.instance
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf(app.secure.get(SecureStore.GEMINI)) }
    var showKey by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    val models = remember { mutableStateListOf<String>() }
    var editing by remember { mutableStateOf<Persona?>(null) }
    var modelText by remember(s.aiModel) { mutableStateOf(s.aiModel) }

    fun test() {
        app.secure.set(SecureStore.GEMINI, key)
        testing = true; status = null
        scope.launch {
            status = try {
                val list = app.gemini.listModels(key.trim())
                models.clear(); models += list
                "✅ Key works — ${list.size} models available"
            } catch (e: AiException) { "⚠️ ${e.message}" } finally { testing = false }
        }
    }

    ScrollColumn {
        SectionTitle("Gemini API key")
        SettingsCard {
            Column(Modifier.padding(16.dp)) {
                OutlinedTextField(
                    key, { key = it.trim() }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("API key") }, placeholder = { Text("AIza…") },
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton({ showKey = !showKey }) { Icon(if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, null) }
                    },
                    shape = RoundedCornerShape(14.dp),
                )
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(::test, enabled = key.isNotBlank() && !testing) { Text("Save & test") }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton({ context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))) }) {
                        Text("Get a free key")
                    }
                    if (testing) CircularProgressIndicator(Modifier.padding(start = 10.dp).size(20.dp), strokeWidth = 2.dp)
                }
                status?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
                Text(
                    "Stored encrypted on this phone with Android Keystore. Text is sent to Google only when you tap ✨ AI.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        SectionTitle("Model")
        SettingsCard {
            Column(Modifier.padding(16.dp)) {
                OutlinedTextField(
                    modelText, { modelText = it.trim() }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Model id") }, shape = RoundedCornerShape(14.dp),
                    trailingIcon = {
                        if (modelText != s.aiModel && modelText.isNotBlank()) IconButton({ store.update { it.copy(aiModel = modelText) } }) {
                            Icon(Icons.Outlined.Check, "Save")
                        }
                    },
                )
                Text(
                    "“gemini-3.1-flash-lite” is fast and reliable. If a model is busy, the keyboard automatically tries another. Tap Save & test above to list every model your key can use.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                )
                if (models.isNotEmpty()) FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    models.forEach { m ->
                        FilterChip(selected = s.aiModel == m, onClick = { store.update { it.copy(aiModel = m) } }, label = { Text(m, fontSize = 12.sp) })
                    }
                }
            }
            SettingSlider("Creativity", s.aiCreativity, 0f..1.5f, label = { String.format(java.util.Locale.US, "%.1f", it) }) { v -> store.update { it.copy(aiCreativity = v) } }
        }

        SectionTitle("Translate to")
        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Hindi", "English", "Tamil", "Telugu", "Kannada", "Malayalam", "Marathi", "Bengali", "Gujarati", "Punjabi", "Urdu",
                "Spanish", "French", "German", "Arabic", "Japanese", "Korean", "Chinese").forEach { lang ->
                FilterChip(selected = s.translateLanguage == lang, onClick = { store.update { it.copy(translateLanguage = lang) } }, label = { Text(lang) })
            }
        }

        SectionTitle("Personalities (pick 4)")
        Text(
            "These are the 4 reply styles you see when you tap ✨ AI. Tap to select, ✏️ to edit the instruction.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        SettingsCard {
            s.personas.forEachIndexed { i, p ->
                val active = p.id in s.activePersonaIds
                val order = s.activePersonaIds.indexOf(p.id)
                Row(
                    Modifier.fillMaxWidth().clickable {
                        store.update {
                            val ids = it.activePersonaIds.toMutableList()
                            if (p.id in ids) ids.remove(p.id) else { if (ids.size >= 4) ids.removeAt(0); ids.add(p.id) }
                            it.copy(activePersonaIds = ids)
                        }
                    }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(28.dp).clip(CircleShape)
                            .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center,
                    ) { if (active) Text("${order + 1}", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                    Text(p.emoji, fontSize = 22.sp, modifier = Modifier.padding(horizontal = 12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.bodyLarge)
                        Text(p.instruction, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    }
                    IconButton({ editing = p }) { Icon(Icons.Outlined.Edit, "Edit") }
                }
                if (i < s.personas.lastIndex) Divider()
            }
            SettingRow("Add personality", icon = Icons.Outlined.Add) { editing = Persona("p${System.currentTimeMillis()}", "✨", "", "") }
            Divider()
            SettingRow("Restore default personalities") { store.update { it.copy(personas = Persona.defaults, activePersonaIds = KeyboardSettings().activePersonaIds) } }
        }
    }

    editing?.let { p ->
        PersonaDialog(p, isNew = s.personas.none { it.id == p.id }, onDismiss = { editing = null }, onDelete = {
            store.update { it.copy(personas = it.personas.filter { x -> x.id != p.id }, activePersonaIds = it.activePersonaIds - p.id) }
            editing = null
        }) { updated ->
            store.update {
                val exists = it.personas.any { x -> x.id == updated.id }
                it.copy(personas = if (exists) it.personas.map { x -> if (x.id == updated.id) updated else x } else it.personas + updated)
            }
            editing = null
        }
    }
}

@Composable
private fun PersonaDialog(p: Persona, isNew: Boolean, onDismiss: () -> Unit, onDelete: () -> Unit, onSave: (Persona) -> Unit) {
    var emoji by remember { mutableStateOf(p.emoji) }
    var name by remember { mutableStateOf(p.name) }
    var instruction by remember { mutableStateOf(p.instruction) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "New personality" else "Edit personality") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(emoji, { emoji = it.take(8) }, Modifier.width(80.dp), label = { Text("Emoji") }, singleLine = true)
                    OutlinedTextField(name, { name = it.take(24) }, Modifier.weight(1f), label = { Text("Name") }, singleLine = true)
                }
                OutlinedTextField(
                    instruction, { instruction = it.take(400) }, Modifier.fillMaxWidth(), minLines = 3,
                    label = { Text("How should it write?") },
                    placeholder = { Text("e.g. Reply like a pirate, short and funny") },
                )
            }
        },
        confirmButton = {
            TextButton({ onSave(p.copy(emoji = emoji.ifBlank { "✨" }, name = name.trim(), instruction = instruction.trim())) },
                enabled = name.isNotBlank() && instruction.isNotBlank()) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onDismiss) { Text("Cancel") }
            }
        },
    )
}

// ---------------- media ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaScreen(openStickers: () -> Unit) {
    val s = settingsState()
    val app = PersonaApp.instance
    val context = LocalContext.current
    var giphy by remember { mutableStateOf(app.secure.get(SecureStore.GIPHY)) }
    var klipy by remember { mutableStateOf(app.secure.get(SecureStore.KLIPY)) }
    var saved by remember { mutableStateOf(false) }

    ScrollColumn {
        SectionTitle("Provider")
        Segmented(listOf(MediaProviderId.GIPHY to "GIPHY", MediaProviderId.KLIPY to "KLIPY"), s.mediaProvider) { v -> store.update { it.copy(mediaProvider = v) } }
        Text(
            "Both are free for personal use. (Google shut down the Tenor API in June 2026.)",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        SectionTitle("API key")
        SettingsCard {
            Column(Modifier.padding(16.dp)) {
                if (s.mediaProvider == MediaProviderId.GIPHY) {
                    OutlinedTextField(giphy, { giphy = it.trim(); saved = false }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("GIPHY API key") }, shape = RoundedCornerShape(14.dp))
                    TextButton({ context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://developers.giphy.com/dashboard/"))) }) {
                        Text("Create a free key at developers.giphy.com")
                    }
                } else {
                    OutlinedTextField(klipy, { klipy = it.trim(); saved = false }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("KLIPY app key") }, shape = RoundedCornerShape(14.dp))
                    TextButton({ context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://partner.klipy.com"))) }) {
                        Text("Create a free key at partner.klipy.com")
                    }
                }
                Button({
                    app.secure.set(SecureStore.GIPHY, giphy)
                    app.secure.set(SecureStore.KLIPY, klipy)
                    saved = true
                }) { Text(if (saved) "Saved ✓" else "Save") }
            }
        }
        SectionTitle("Content filter")
        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("g" to "Everyone (G)", "pg" to "PG", "pg-13" to "PG-13", "r" to "R").forEach { (id, label) ->
                FilterChip(selected = s.contentRating == id, onClick = { store.update { it.copy(contentRating = id) } }, label = { Text(label) })
            }
        }
        SectionTitle("Your stickers")
        SettingsCard { SettingRow("My stickers", "Turn your photos into stickers", onClick = openStickers) }
    }
}

@Composable
fun StickersScreen() {
    val app = PersonaApp.instance
    val scope = rememberCoroutineScope()
    val stickers = remember { mutableStateListOf<MediaItem>().apply { addAll(app.media.localStickers()) } }
    var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            uris.forEach { app.media.importSticker(it) }
            stickers.clear(); stickers.addAll(app.media.localStickers())
            busy = false
        }
    }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Button({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(6.dp)); Text("Add from photos")
            }
            if (busy) CircularProgressIndicator(Modifier.padding(start = 12.dp).size(22.dp), strokeWidth = 2.dp)
        }
        Text(
            "PNG with transparency and GIFs work best. Stickers send as images in apps that support them (WhatsApp, Telegram, Messages…).",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyVerticalGrid(GridCells.Adaptive(96.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
            items(stickers, key = { it.id }) { st ->
                Box(Modifier.padding(4.dp).aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
                    AsyncImage(st.localFile, null, Modifier.fillMaxSize().padding(6.dp), contentScale = ContentScale.Fit)
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(4.dp).size(26.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .clickable { app.media.deleteSticker(st); stickers.remove(st) },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Outlined.Close, "Delete", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onErrorContainer) }
                }
            }
        }
    }
}

// ---------------- clipboard ----------------

@Composable
fun ClipboardScreen() {
    val s = settingsState()
    val clip = PersonaApp.instance.clipboard
    val items by clip.items.collectAsState()
    ScrollColumn {
        SectionTitle("Clipboard")
        SettingsCard {
            SettingSwitch("Clipboard history", "Keep things you copy so you can paste them later", s.clipboardHistory) { v -> store.update { it.copy(clipboardHistory = v) } }
            Divider()
            SettingSwitch("Suggest recent copy", "Show what you just copied in the suggestion bar", s.showRecentClip) { v -> store.update { it.copy(showRecentClip = v) } }
            Divider()
            SettingSlider("Items to keep", s.clipboardMax.toFloat(), 10f..100f, label = { "${it.toInt()}" }) { v -> store.update { it.copy(clipboardMax = v.toInt()) } }
            Divider()
            SettingRow("Clear history", "${items.size} items (pinned included)", icon = Icons.Outlined.Delete) { clip.clearAll() }
        }
        Text(
            "Passwords and other items your apps mark as sensitive are never saved.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
    }
}

// ---------------- dictionary ----------------

@Composable
fun DictionaryScreen() {
    val dict = PersonaApp.instance.dictionary
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var words by remember { mutableStateOf(dict.learnedWords()) }
    fun refresh() { words = dict.learnedWords(); scope.launch(Dispatchers.IO) { dict.save() } }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Dictionary.LearnedWord?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun importContacts() {
        scope.launch {
            val names = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.query(
                        android.provider.ContactsContract.Contacts.CONTENT_URI,
                        arrayOf(android.provider.ContactsContract.Contacts.DISPLAY_NAME_PRIMARY), null, null, null,
                    )?.use { c -> buildList { while (c.moveToNext()) c.getString(0)?.let(::add) } }.orEmpty()
                }.getOrDefault(emptyList())
            }
            val added = withContext(Dispatchers.Default) { dict.importNames(names) }
            message = if (names.isEmpty()) "No contacts found" else "Added $added new names from ${names.size} contacts"
            refresh()
        }
    }
    val askContacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) importContacts() else message = "Contacts permission was not given"
    }

    val shown = remember(words, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) words else words.filter { it.word.contains(q) }
    }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                query, { query = it }, Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(14.dp),
                placeholder = { Text("Search or add a word") },
                keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            )
            val canAdd = query.isNotBlank() && words.none { it.word == query.trim().lowercase() }
            IconButton(
                onClick = {
                    if (dict.addUserWord(query)) { message = "Added “${query.trim()}”"; query = ""; refresh() }
                    else message = "Use letters only, up to 40"
                },
                enabled = canAdd, modifier = Modifier.padding(start = 6.dp),
            ) { Icon(Icons.Outlined.Add, "Add word") }
        }
        SettingsCard {
            SettingRow(
                "Learn names from contacts", "Adds first and last names so they're never autocorrected", Icons.Outlined.Person,
            ) {
                if (context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                ) importContacts() else askContacts.launch(android.Manifest.permission.READ_CONTACTS)
            }
        }
        message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        }
        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${words.size} remembered words", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
            )
            if (words.isNotEmpty()) TextButton({ confirmClear = true }) { Text("Clear all") }
        }
        if (words.isEmpty()) Text(
            "Names are remembered the first time you type them with a capital letter. Other new words are " +
                "remembered after two uses, or straight away when you undo an autocorrection or tap the word in quotes. " +
                "Long-press a suggestion on the keyboard to forget it.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        LazyColumn(Modifier.fillMaxSize()) {
            items(shown, key = { it.word }) { w ->
                Row(
                    Modifier.fillMaxWidth().clickable { editing = w }.padding(start = 20.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(w.display, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "used ${w.uses}× · " + when (w.daysAgo) { 0 -> "today"; 1 -> "yesterday"; else -> "${w.daysAgo} days ago" },
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton({ dict.removeLearned(w.word); refresh() }) { Icon(Icons.Outlined.Close, "Forget ${w.display}") }
                }
            }
        }
    }

    editing?.let { w ->
        var form by remember(w) { mutableStateOf(w.display) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("How it's written") },
            text = {
                Column {
                    Text("Change capital letters, e.g. rohan → Rohan.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(form, { form = it }, singleLine = true, modifier = Modifier.padding(top = 10.dp))
                    if (form.trim().lowercase() != w.word) Text(
                        "Only the capital letters can change here. To store a different spelling, add it as a new word.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            },
            confirmButton = {
                TextButton({ dict.setForm(w.word, form.trim()); editing = null; refresh() }, enabled = form.trim().lowercase() == w.word) { Text("Save") }
            },
            dismissButton = { TextButton({ editing = null }) { Text("Cancel") } },
        )
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Forget all ${words.size} words?") },
        text = { Text("Names and words Persona has learned from you will be removed. This can't be undone.") },
        confirmButton = { TextButton({ dict.clearLearned(); confirmClear = false; refresh() }) { Text("Forget all") } },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } },
    )
}

// ---------------- about ----------------

@Composable
fun UpdatesScreen() {
    val s = settingsState()
    val context = LocalContext.current
    val state by Updater.state.collectAsState()
    val scope = rememberCoroutineScope()
    var allowed by remember { mutableStateOf(Updater.canInstall(context)) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                allowed = Updater.canInstall(context)
                // Coming back from the permission screen: carry on with a waiting update.
                if (allowed) Updater.install(context, manual = true)
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    val askNotifications = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) {}
    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    val busy = state is UpdateState.Checking || state is UpdateState.Downloading || state is UpdateState.Installing
    val status = when (val st = state) {
        UpdateState.Idle -> "Tap to check for a new version"
        UpdateState.Checking -> "Checking…"
        UpdateState.UpToDate -> "You're on the latest version"
        is UpdateState.Downloading -> "Downloading ${st.version}… ${st.percent}%"
        is UpdateState.Ready -> if (st.needsPermission) "Version ${st.version} is downloaded. Allow installing below to finish."
            else "Version ${st.version} is ready. Tap to install."
        is UpdateState.Installing -> "Installing ${st.version}… the app will restart"
        is UpdateState.Failed -> st.message
    }
    ScrollColumn {
        SectionTitle("This version")
        SettingsCard {
            SettingRow("Persona Keyboard ${com.persona.keyboard.BuildConfig.VERSION_NAME}", status, icon = Icons.Outlined.SystemUpdate) {
                if (busy) return@SettingRow
                if (state is UpdateState.Ready && allowed) Updater.install(context, manual = true)
                else scope.launch { Updater.check(context, manual = true) }
            }
            if (state is UpdateState.Downloading) LinearProgressIndicator(
                progress = { (state as UpdateState.Downloading).percent / 100f },
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            )
        }
        SectionTitle("Automatic updates")
        SettingsCard {
            SettingSwitch("Update automatically", "Check for new releases in the background and install them", s.autoUpdate) { v ->
                store.update { it.copy(autoUpdate = v) }; Updater.schedule(context)
            }
            Divider()
            SettingSwitch("Only on Wi-Fi", "Off: updates also download on mobile data (about 8 MB each)", s.updateWifiOnly) { v ->
                store.update { it.copy(updateWifiOnly = v) }; Updater.schedule(context)
            }
            Divider()
            SettingRow(
                if (allowed) "Installing updates is allowed" else "Allow Persona to install updates",
                if (allowed) "Updates install by themselves on Android 12 and newer" else "Needed once. Opens your phone's \"Install unknown apps\" setting.",
                icon = Icons.Outlined.CheckCircle,
            ) {
                if (!allowed) context.startActivity(
                    Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:${context.packageName}")),
                )
            }
        }
        Text(
            "Updates come from the Persona Keyboard releases page and are only installed when they carry the same signature " +
                "as this app. On Android 11 and older, or on some phones, the system asks you to confirm each update.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
    }
}

@Composable
fun AboutScreen() {
    var confirmReset by remember { mutableStateOf(false) }
    val version = LocalContext.current.let { it.packageManager.getPackageInfo(it.packageName, 0).versionName }
    ScrollColumn {
        SectionTitle("Privacy")
        SettingsCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Bullet("Everything you type stays on your phone. Autocorrect and learning run offline.")
                Bullet("Text goes to Google Gemini only when you tap ✨ AI, using your own API key.")
                Bullet("GIF searches go to the provider you choose (GIPHY or KLIPY).")
                Bullet("AI, learning and clipboard history are off in password fields and incognito keyboards.")
                Bullet("API keys are encrypted with Android Keystore.")
            }
        }
        SectionTitle("Credits")
        SettingsCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Emoji data: Unicode Emoji 18.0 & CLDR annotations — © Unicode, Inc. (Unicode License v3)", style = MaterialTheme.typography.bodySmall)
                Text("Word frequencies: wordfreq by Robyn Speer (CC BY-SA 4.0). Misspelling list: codespell and Wikipedia (CC BY-SA)", style = MaterialTheme.typography.bodySmall)
                Text("GIFs: Powered by GIPHY / KLIPY", style = MaterialTheme.typography.bodySmall)
                Text("Version $version", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        SectionTitle("Reset")
        SettingsCard { SettingRow("Reset all settings", "Themes, layout, typing and AI options") { confirmReset = true } }
    }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text("Reset settings?") },
        text = { Text("API keys, stickers, clipboard and learned words are kept.") },
        confirmButton = { TextButton({ store.reset(); confirmReset = false }) { Text("Reset") } },
        dismissButton = { TextButton({ confirmReset = false }) { Text("Cancel") } },
    )
}

@Composable
private fun Bullet(text: String) {
    Row {
        Text("•", modifier = Modifier.padding(end = 8.dp), color = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun toolName(id: ToolId): String = when (id) {
    ToolId.EMOJI -> "Emoji"
    ToolId.GIF -> "GIFs"
    ToolId.STICKERS -> "Stickers"
    ToolId.CLIPBOARD -> "Clipboard"
    ToolId.EDIT -> "Text editing"
    ToolId.TRANSLATE -> "Translate"
    ToolId.FIX -> "Fix grammar"
    ToolId.THEME_MODE -> "Light/Dark"
    ToolId.ONE_HAND -> "One-handed"
    ToolId.NUMBER_ROW -> "Number row"
    ToolId.SWITCH_KEYBOARD -> "Switch keyboard"
    ToolId.SETTINGS -> "Settings"
}
