package com.persona.keyboard.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

enum class OneHandMode { OFF, LEFT, RIGHT }
enum class MediaProviderId { GIPHY, KLIPY }
enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class KeyStyle { FILLED, SOFT, OUTLINED, MINIMAL }
enum class KeyFont { SYSTEM, ROUNDED, GEOMETRIC, SOFT, READABLE, MONO, SERIF, HANDWRITTEN }

/** Actions available in the keyboard's ⋯ menu; any of them can be pinned to the top bar. */
enum class ToolId { EMOJI, GIF, STICKERS, CLIPBOARD, EDIT, TRANSLATE, FIX, THEME_MODE, ONE_HAND, NUMBER_ROW, SWITCH_KEYBOARD, SETTINGS }

data class KeyboardSettings(
    // Appearance
    val themeId: String = "graphite",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val pureBlack: Boolean = false,
    val gradientBackground: Boolean = false,
    val keyStyle: KeyStyle = KeyStyle.FILLED,
    val keyFont: KeyFont = KeyFont.SYSTEM,
    val boldLabels: Boolean = false,
    val customBackground: Long = 0xFF14161C,
    val customKey: Long = 0xFF2A2E38,
    val customSpecialKey: Long = 0xFF1E2129,
    val customText: Long = 0xFFF2F3F7,
    val customAccent: Long = 0xFF8C6CFF,
    val keyCornerDp: Int = 8,
    val keyGapDp: Int = 5,
    val keyBorders: Boolean = false,
    val keyShadows: Boolean = true,
    val keyTextScale: Float = 1f,
    val backgroundImage: String? = null,
    val backgroundDim: Float = 0.35f,
    val showKeyHints: Boolean = true,
    val keyPopup: Boolean = true,

    // Layout
    val layoutId: String = "qwerty",
    val numberRow: Boolean = false,
    /** In landscape, part the letters in two so each thumb reaches its half. */
    val splitLandscape: Boolean = false,
    val heightScale: Float = 1f,
    val oneHand: OneHandMode = OneHandMode.OFF,
    val showEmojiKey: Boolean = true,
    val bottomPaddingDp: Int = 4,
    val sidePaddingDp: Int = 3,
    /** Landscape has its own height and bottom gap: screen height is scarce there and the app must stay visible. */
    val landscapeHeightScale: Float = 1f,
    val landscapeBottomPaddingDp: Int = 0,
    val toolbarTools: List<ToolId> = listOf(ToolId.EMOJI, ToolId.GIF, ToolId.CLIPBOARD, ToolId.EDIT, ToolId.THEME_MODE),

    // Typing
    val autocorrect: Boolean = true,
    val suggestions: Boolean = true,
    val autoCapitalize: Boolean = true,
    val doubleSpacePeriod: Boolean = true,
    val emojiSuggestions: Boolean = true,
    val learnWords: Boolean = true,
    val swipeCursor: Boolean = true,
    val swipeDelete: Boolean = true,
    val longPressDelayMs: Int = 300,
    val vibration: Int = 35,
    val sound: Int = 0,

    // AI
    val aiModel: String = "gemini-3.1-flash-lite",
    val personas: List<Persona> = Persona.defaults,
    val activePersonaIds: List<String> = listOf("pro", "friendly", "funny", "short"),
    val translateLanguage: String = "Hindi",
    val aiCreativity: Float = 0.9f,

    // GIFs & stickers
    val mediaProvider: MediaProviderId = MediaProviderId.GIPHY,
    val contentRating: String = "pg-13",

    // Clipboard
    val clipboardHistory: Boolean = true,
    val autoUpdate: Boolean = true,
    val updateWifiOnly: Boolean = false,
    val clipboardMax: Int = 30,
    val showRecentClip: Boolean = true,
) {
    val activePersonas: List<Persona>
        get() = activePersonaIds.mapNotNull { id -> personas.firstOrNull { it.id == id } }
            .ifEmpty { personas.take(4) }

    fun toJson(): JSONObject = JSONObject().apply {
        put("themeId", themeId)
        put("themeMode", themeMode.name); put("pureBlack", pureBlack); put("gradientBackground", gradientBackground)
        put("keyStyle", keyStyle.name); put("keyFont", keyFont.name); put("boldLabels", boldLabels)
        put("sidePaddingDp", sidePaddingDp)
        put("toolbarTools", JSONArray(toolbarTools.map { it.name }))
        put("customBackground", customBackground); put("customKey", customKey)
        put("customSpecialKey", customSpecialKey); put("customText", customText)
        put("customAccent", customAccent)
        put("keyCornerDp", keyCornerDp); put("keyGapDp", keyGapDp)
        put("keyBorders", keyBorders); put("keyShadows", keyShadows)
        put("keyTextScale", keyTextScale.toDouble())
        put("backgroundImage", backgroundImage ?: ""); put("backgroundDim", backgroundDim.toDouble())
        put("showKeyHints", showKeyHints); put("keyPopup", keyPopup)
        put("layoutId", layoutId); put("numberRow", numberRow); put("splitLandscape", splitLandscape)
        put("heightScale", heightScale.toDouble()); put("oneHand", oneHand.name)
        put("showEmojiKey", showEmojiKey); put("bottomPaddingDp", bottomPaddingDp)
        put("landscapeHeightScale", landscapeHeightScale.toDouble()); put("landscapeBottomPaddingDp", landscapeBottomPaddingDp)
        put("autocorrect", autocorrect); put("suggestions", suggestions)
        put("autoCapitalize", autoCapitalize); put("doubleSpacePeriod", doubleSpacePeriod)
        put("emojiSuggestions", emojiSuggestions); put("learnWords", learnWords)
        put("swipeCursor", swipeCursor); put("swipeDelete", swipeDelete)
        put("longPressDelayMs", longPressDelayMs); put("vibration", vibration); put("sound", sound)
        put("aiModel", aiModel)
        put("personas", JSONArray().apply { personas.forEach { put(it.toJson()) } })
        put("activePersonaIds", JSONArray(activePersonaIds))
        put("translateLanguage", translateLanguage); put("aiCreativity", aiCreativity.toDouble())
        put("mediaProvider", mediaProvider.name); put("contentRating", contentRating)
        put("autoUpdate", autoUpdate); put("updateWifiOnly", updateWifiOnly)
        put("clipboardHistory", clipboardHistory); put("clipboardMax", clipboardMax)
        put("showRecentClip", showRecentClip)
    }

    companion object {
        fun fromJson(o: JSONObject): KeyboardSettings {
            val d = KeyboardSettings()
            fun b(k: String, def: Boolean) = o.optBoolean(k, def)
            fun i(k: String, def: Int) = o.optInt(k, def)
            fun l(k: String, def: Long) = o.optLong(k, def)
            fun f(k: String, def: Float) = o.optDouble(k, def.toDouble()).toFloat()
            fun s(k: String, def: String) = o.optString(k, def)
            val personas = o.optJSONArray("personas")?.let { arr ->
                (0 until arr.length()).mapNotNull { Persona.fromJson(arr.optJSONObject(it)) }
            }?.ifEmpty { null } ?: d.personas
            val active = o.optJSONArray("activePersonaIds")?.let { arr ->
                (0 until arr.length()).map { arr.optString(it) }
            } ?: d.activePersonaIds
            val tools = o.optJSONArray("toolbarTools")?.let { arr ->
                (0 until arr.length()).mapNotNull { runCatching { ToolId.valueOf(arr.optString(it)) }.getOrNull() }
            } ?: d.toolbarTools
            return KeyboardSettings(
                themeId = s("themeId", d.themeId),
                themeMode = enumOr(o, "themeMode", d.themeMode),
                pureBlack = b("pureBlack", d.pureBlack),
                gradientBackground = b("gradientBackground", d.gradientBackground),
                keyStyle = enumOr(o, "keyStyle", d.keyStyle),
                keyFont = enumOr(o, "keyFont", d.keyFont),
                boldLabels = b("boldLabels", d.boldLabels),
                sidePaddingDp = i("sidePaddingDp", d.sidePaddingDp),
                toolbarTools = tools,
                customBackground = l("customBackground", d.customBackground),
                customKey = l("customKey", d.customKey),
                customSpecialKey = l("customSpecialKey", d.customSpecialKey),
                customText = l("customText", d.customText),
                customAccent = l("customAccent", d.customAccent),
                keyCornerDp = i("keyCornerDp", d.keyCornerDp),
                keyGapDp = i("keyGapDp", d.keyGapDp),
                keyBorders = b("keyBorders", d.keyBorders),
                keyShadows = b("keyShadows", d.keyShadows),
                keyTextScale = f("keyTextScale", d.keyTextScale),
                backgroundImage = s("backgroundImage", "").ifEmpty { null },
                backgroundDim = f("backgroundDim", d.backgroundDim),
                showKeyHints = b("showKeyHints", d.showKeyHints),
                keyPopup = b("keyPopup", d.keyPopup),
                layoutId = s("layoutId", d.layoutId),
                numberRow = b("numberRow", d.numberRow),
                splitLandscape = b("splitLandscape", d.splitLandscape),
                heightScale = f("heightScale", d.heightScale),
                oneHand = runCatching { OneHandMode.valueOf(s("oneHand", d.oneHand.name)) }.getOrDefault(d.oneHand),
                showEmojiKey = b("showEmojiKey", d.showEmojiKey),
                bottomPaddingDp = i("bottomPaddingDp", d.bottomPaddingDp),
                landscapeHeightScale = f("landscapeHeightScale", d.landscapeHeightScale).coerceIn(0.85f, 1.25f),
                landscapeBottomPaddingDp = i("landscapeBottomPaddingDp", d.landscapeBottomPaddingDp).coerceIn(0, 24),
                autocorrect = b("autocorrect", d.autocorrect),
                suggestions = b("suggestions", d.suggestions),
                autoCapitalize = b("autoCapitalize", d.autoCapitalize),
                doubleSpacePeriod = b("doubleSpacePeriod", d.doubleSpacePeriod),
                emojiSuggestions = b("emojiSuggestions", d.emojiSuggestions),
                learnWords = b("learnWords", d.learnWords),
                swipeCursor = b("swipeCursor", d.swipeCursor),
                swipeDelete = b("swipeDelete", d.swipeDelete),
                longPressDelayMs = i("longPressDelayMs", d.longPressDelayMs),
                vibration = i("vibration", d.vibration),
                sound = i("sound", d.sound),
                aiModel = s("aiModel", d.aiModel),
                personas = personas,
                activePersonaIds = active,
                translateLanguage = s("translateLanguage", d.translateLanguage),
                aiCreativity = f("aiCreativity", d.aiCreativity),
                mediaProvider = runCatching { MediaProviderId.valueOf(s("mediaProvider", d.mediaProvider.name)) }
                    .getOrDefault(d.mediaProvider),
                contentRating = s("contentRating", d.contentRating),
                clipboardHistory = b("clipboardHistory", d.clipboardHistory),
                autoUpdate = b("autoUpdate", d.autoUpdate),
                updateWifiOnly = b("updateWifiOnly", d.updateWifiOnly),
                clipboardMax = i("clipboardMax", d.clipboardMax),
                showRecentClip = b("showRecentClip", d.showRecentClip),
            )
        }
    }
}

/**
 * Process-wide settings. The settings activity and the IME service live in the same process,
 * so edits made in the app are reflected in the keyboard immediately through [flow].
 */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val flow: StateFlow<KeyboardSettings> = state.asStateFlow()
    val value: KeyboardSettings get() = state.value

    private fun load(): KeyboardSettings = prefs.getString("json", null)
        ?.let { runCatching { KeyboardSettings.fromJson(JSONObject(it)) }.getOrNull() }
        ?: KeyboardSettings()

    fun update(transform: (KeyboardSettings) -> KeyboardSettings) {
        state.update(transform)
        prefs.edit().putString("json", state.value.toJson().toString()).apply()
    }

    fun reset() = update { KeyboardSettings() }
}

private inline fun <reified E : Enum<E>> enumOr(o: JSONObject, key: String, def: E): E =
    runCatching { enumValueOf<E>(o.optString(key, def.name)) }.getOrDefault(def)
