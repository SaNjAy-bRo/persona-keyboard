package com.persona.keyboard.ime

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.persona.keyboard.ai.AiMode
import com.persona.keyboard.ai.AiResult
import com.persona.keyboard.dictionary.Suggestions
import com.persona.keyboard.layout.FieldKind
import com.persona.keyboard.layout.Layer
import com.persona.keyboard.media.MediaKind

enum class ShiftState { OFF, ON, AUTO, LOCKED;
    val isUpper get() = this != OFF
}

enum class Panel { KEYBOARD, EMOJI, MEDIA, CLIPBOARD, AI, MENU, EDIT }

/** Everything the keyboard UI renders. Mutated on the main thread only. */
class KeyboardState {
    var layer by mutableStateOf(Layer.LETTERS)
    var shift by mutableStateOf(ShiftState.OFF)
    var panel by mutableStateOf(Panel.KEYBOARD)
    var field by mutableStateOf(FieldKind.TEXT)
    var enterAction by mutableIntStateOf(0)
    var multiLine by mutableStateOf(false)

    var suggestions by mutableStateOf(Suggestions.EMPTY)
    /** Set while the strip shows corrections for a word the user selected or tapped into, rather than one being typed. */
    var correctionTarget by mutableStateOf<String?>(null)
    var emojiSuggestions by mutableStateOf<List<String>>(emptyList())
    var composing by mutableStateOf("")

    /** Words currently selected by a swipe on the delete key; -1 means "everything before the cursor". */
    var swipeDeleteCount by mutableIntStateOf(0)
    var swipeDeleteActive by mutableStateOf(false)
    var undoDeleted by mutableStateOf<String?>(null)
    /** Increments on each delete so the UI can play a sweep animation. */
    var deletePulse by mutableIntStateOf(0)
    /** Increments when a swipe-delete or clear completes, for the sweep animation. */
    var sweep by mutableIntStateOf(0)

    var mediaKind by mutableStateOf(MediaKind.GIF)
    /** Text-editing pad: arrows extend the selection while this is on. */
    var editSelecting by mutableStateOf(false)
    /** ⋯ menu is in "choose toolbar items" mode. */
    var menuEditing by mutableStateOf(false)
    var toast by mutableStateOf<String?>(null)
    /** Increments every time the keyboard is shown, so leftover touches and modes are dropped. */
    var session by mutableIntStateOf(0)
    /** Pixels of the keyboard covered by the system's navigation strip (hide / switch-keyboard buttons). */
    var systemBottomInset by mutableIntStateOf(0)

    // AI panel
    var aiMode by mutableStateOf(AiMode.REWRITE)
    var aiLoading by mutableStateOf(false)
    var aiResults by mutableStateOf<List<AiResult>>(emptyList())
    var aiError by mutableStateOf<String?>(null)
    var aiNeedsKey by mutableStateOf(false)
    var aiSource by mutableStateOf("")
    var aiContext by mutableStateOf<String?>(null)
    /** The AI is working on the selected text only; using a result replaces just that selection. */
    var aiOnSelection by mutableStateOf(false)
}
