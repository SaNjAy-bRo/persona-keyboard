package com.persona.keyboard.ime

import android.os.SystemClock
import android.text.InputType
import android.text.TextUtils
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import com.persona.keyboard.PersonaApp
import com.persona.keyboard.ai.AiException
import com.persona.keyboard.ai.AiMode
import com.persona.keyboard.ai.AiRequest
import com.persona.keyboard.core.KeyboardSettings
import com.persona.keyboard.dictionary.Dictionary
import com.persona.keyboard.dictionary.Suggestions
import com.persona.keyboard.layout.FieldKind
import com.persona.keyboard.layout.Layer
import com.persona.keyboard.media.CommitResult
import com.persona.keyboard.media.MediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * All text-editing behaviour: composing, autocorrect (with backspace undo), smart spacing,
 * auto-capitalisation, deleting, cursor control and the AI actions.
 */
class KeyboardEngine(
    private val ime: PersonaIME,
    val state: KeyboardState,
    private val scope: CoroutineScope,
) {
    private val app = PersonaApp.instance
    private val dictionary: Dictionary get() = app.dictionary
    private val settings: KeyboardSettings get() = app.settings.value
    private val ic: InputConnection? get() = ime.currentInputConnection
    private val editorInfo: EditorInfo? get() = ime.currentInputEditorInfo

    private val composing = StringBuilder()
    /** Where each character of [composing] was touched: an x/y pair per character, NaN when not from a key tap. */
    private val taps = ArrayList<Float>()
    private var previousWord: String? = null
    private var suggestJob: Job? = null
    private var undoJob: Job? = null
    private var aiJob: Job? = null

    private var lastAutocorrect: Triple<String, String, String>? = null // typed, corrected, separator
    private var lastCommitMidSentence = false
    /** The word being composed was capitalised with Shift by the user (likely a name), not by auto-caps. */
    private var composingManualCap = false
    /** The word's capital came from auto-capitalisation (sentence start, or a field that capitalises every word). */
    private var composingAutoCap = false
    /** A word picked up again at the cursor; it is only autocorrected if the user changes it. */
    private var resumedWord: String? = null
    private var targetJob: Job? = null
    private var saveJob: Job? = null
    private var toastJob: Job? = null
    private var autoSpace = false
    private var lastSpaceTime = 0L
    private var lastOwnEdit = 0L
    private var selStart = 0
    private var selEnd = 0

    private var composingEnabled = true
    private var learningEnabled = true
    private var rawKeys = false

    // ---------- lifecycle ----------

    fun onStartInput(info: EditorInfo, restarting: Boolean) {
        composing.clear()
        taps.clear()
        state.composing = ""
        lastAutocorrect = null
        autoSpace = false
        previousWord = null
        selStart = info.initialSelStart
        selEnd = info.initialSelEnd

        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        val field = when {
            cls == InputType.TYPE_CLASS_PHONE -> FieldKind.PHONE
            cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_DATETIME ->
                if (variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) FieldKind.PASSWORD else FieldKind.NUMBER
            cls == InputType.TYPE_CLASS_TEXT -> when (variation) {
                InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> FieldKind.PASSWORD
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> FieldKind.EMAIL
                InputType.TYPE_TEXT_VARIATION_URI -> FieldKind.URL
                else -> FieldKind.TEXT
            }
            else -> FieldKind.TEXT
        }
        rawKeys = cls == 0
        val noSuggestions = (info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0
        composingEnabled = field == FieldKind.TEXT && !noSuggestions && !rawKeys
        learningEnabled = (info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) == 0 && field == FieldKind.TEXT

        state.field = field
        state.enterAction = info.imeOptions and EditorInfo.IME_MASK_ACTION
        state.multiLine = (info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0 ||
            (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        if (!restarting || state.layer == Layer.NUMPAD || state.layer == Layer.PHONE) {
            state.layer = when (field) {
                FieldKind.NUMBER -> Layer.NUMPAD
                FieldKind.PHONE -> Layer.PHONE
                else -> Layer.LETTERS
            }
        }
        if (!restarting) state.panel = Panel.KEYBOARD
        state.shift = ShiftState.OFF
        state.suggestions = Suggestions.EMPTY
        state.emojiSuggestions = emptyList()
        updateShift()
    }

    /** The keyboard just appeared: start clean, whatever state it was left in last time. */
    fun onKeyboardShown() {
        state.session++
        if (state.swipeDeleteActive) { state.swipeDeleteActive = false; state.swipeDeleteCount = 0 }
        state.toast = null
        state.menuEditing = false
        state.editSelecting = false
        if (state.panel == Panel.MENU || state.panel == Panel.EDIT) state.panel = Panel.KEYBOARD
    }

    fun onFinishInput() {
        commitComposing(false)
        if (learningEnabled) scope.launch(Dispatchers.IO) { dictionary.save() }
    }

    fun onUpdateSelection(newStart: Int, newEnd: Int, candStart: Int, candEnd: Int) {
        val moved = newStart != selEnd || newEnd != selEnd
        selStart = newStart
        selEnd = newEnd
        // Updates caused by our own edits arrive asynchronously; only react to the user moving the cursor.
        val own = SystemClock.uptimeMillis() - lastOwnEdit < OWN_EDIT_WINDOW_MS
        if (own || state.swipeDeleteActive) return
        if (composing.isNotEmpty() && (newStart != newEnd || candEnd != newEnd || candStart < 0)) {
            ic?.finishComposingText()
            resetComposing()
        }
        if (moved && composing.isEmpty()) {
            lastAutocorrect = null
            autoSpace = false
            updateShift()
        }
        if (composing.isEmpty()) scheduleCorrectionsAtCursor()
    }

    private fun markEdit() {
        lastOwnEdit = SystemClock.uptimeMillis()
        clearCorrectionTarget()
    }

    // ---------- typing ----------

    fun onText(text: String, tapX: Float = Float.NaN, tapY: Float = Float.NaN) {
        val ic = ic ?: return
        markEdit()
        undoClear()
        val shifted = if (state.shift.isUpper && state.layer == Layer.LETTERS) text.uppercase() else text
        val ch = shifted.singleOrNull()
        when {
            rawKeys && ch != null -> ime.sendKeyChar(ch)
            ch != null && isWordChar(ch) && composingEnabled && (settings.suggestions || settings.autocorrect) -> {
                if (composing.isEmpty()) {
                    resetAutocorrectMemory()
                    clearCorrectionTarget()
                    composingManualCap = (state.shift == ShiftState.ON || state.shift == ShiftState.LOCKED) && ch.isLetter()
                    composingAutoCap = state.shift == ShiftState.AUTO && ch.isLetter()
                }
                composing.append(ch)
                taps.add(tapX); taps.add(tapY)
                ic.setComposingText(composing, 1)
                state.composing = composing.toString()
                autoSpace = false
                updateSuggestions()
            }
            ch != null && isSeparator(ch) -> onSeparator(shifted)
            else -> {
                commitComposing(false)
                ic.commitText(shifted, 1)
                autoSpace = false
                lastAutocorrect = null
            }
        }
        if (state.shift == ShiftState.ON || state.shift == ShiftState.AUTO) state.shift = ShiftState.OFF
        updateShift()
    }

    private fun onSeparator(sep: String) {
        val ic = ic ?: return
        val hadWord = composing.isNotEmpty()
        val autoSpaced = autoSpace
        ic.beginBatchEdit()
        if (hadWord) commitComposing(settings.autocorrect && state.field == FieldKind.TEXT, sep)
        else lastAutocorrect = null
        // "word |" + "." -> "word.|" when the space was added by the keyboard.
        if (autoSpaced && sep in ".,!?;:)" && ic.getTextBeforeCursor(1, 0) == " ") {
            ic.deleteSurroundingText(1, 0)
        }
        ic.commitText(sep, 1)
        ic.endBatchEdit()
        autoSpace = false
        if (sep in ".!?") previousWord = null
    }

    fun onSpace() {
        val ic = ic ?: return
        markEdit()
        undoClear()
        if (rawKeys) { ime.sendKeyChar(' '); return }
        val now = SystemClock.uptimeMillis()
        if (composing.isNotEmpty()) {
            ic.beginBatchEdit()
            commitComposing(settings.autocorrect && state.field == FieldKind.TEXT, " ")
            ic.commitText(" ", 1)
            ic.endBatchEdit()
            lastSpaceTime = now
        } else if (settings.doubleSpacePeriod && state.field == FieldKind.TEXT && now - lastSpaceTime < 700 &&
            ic.getTextBeforeCursor(2, 0)?.let { it.length == 2 && it[1] == ' ' && it[0].isLetterOrDigit() } == true
        ) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(1, 0)
            ic.commitText(". ", 1)
            ic.endBatchEdit()
            lastSpaceTime = 0
            previousWord = null
        } else {
            ic.commitText(" ", 1)
            lastSpaceTime = now
        }
        autoSpace = false
        // The numbers/symbols layer stays until the user taps ABC, so "12 34" or "5 x 3" can be typed in one go.
        if (state.shift == ShiftState.ON || state.shift == ShiftState.AUTO) state.shift = ShiftState.OFF
        updateShift()
        showPredictions()
    }

    fun onEnter() {
        val ic = ic ?: return
        markEdit()
        undoClear()
        commitComposing(settings.autocorrect && state.field == FieldKind.TEXT)
        val action = state.enterAction
        val noAction = (editorInfo?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        if (!noAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
        } else if (state.multiLine) {
            ic.commitText("\n", 1)
        } else {
            ime.sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
        autoSpace = false
        previousWord = null
        updateShift()
    }

    fun onShift() {
        state.shift = when (state.shift) {
            ShiftState.OFF -> ShiftState.ON
            ShiftState.ON, ShiftState.AUTO, ShiftState.LOCKED -> ShiftState.OFF
        }
    }

    fun onShiftLock() { state.shift = ShiftState.LOCKED }

    fun setLayer(layer: Layer) {
        state.layer = layer
        if (layer == Layer.LETTERS) updateShift()
    }

    // ---------- deleting ----------

    /** One backspace. [repeatCount] grows while the key is held so deletion speeds up to whole words. */
    fun onDelete(repeatCount: Int = 0) {
        val ic = ic ?: return
        markEdit()
        undoClear()
        if (repeatCount == 0) {
            lastAutocorrect?.let { (typed, corrected, sep) ->
                val expected = corrected + sep
                if (ic.getTextBeforeCursor(expected.length, 0)?.toString() == expected) {
                    // Undo autocorrect: "the " + ⌫ -> "teh", and remember the word.
                    ic.beginBatchEdit()
                    ic.deleteSurroundingText(expected.length, 0)
                    composing.clear().append(typed)
                    resetTaps()
                    ic.setComposingText(composing, 1)
                    ic.endBatchEdit()
                    state.composing = typed
                    dictionary.addWord(typed, midSentence = lastCommitMidSentence)
                    scheduleSave()
                    lastAutocorrect = null
                    updateSuggestions()
                    return
                }
            }
        }
        lastAutocorrect = null
        autoSpace = false
        state.deletePulse++
        if (composing.isNotEmpty() && repeatCount < WORD_DELETE_AFTER) {
            val cut = Character.offsetByCodePoints(composing, composing.length, -1)
            composing.setLength(cut)
            while (taps.size > cut * 2) taps.removeAt(taps.size - 1)
            if (composing.isEmpty()) {
                ic.commitText("", 1)
                resetComposing()
                showPredictions()
            } else {
                ic.setComposingText(composing, 1)
                state.composing = composing.toString()
                updateSuggestions()
            }
        } else if (repeatCount >= WORD_DELETE_AFTER) {
            if (composing.isNotEmpty()) { ic.commitText("", 1); resetComposing() }
            deleteWordBeforeCursor()
        } else {
            if (selStart != selEnd) ic.commitText("", 1) else ime.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            if (repeatCount == 0) scope.launch { delay(30); restartComposingAtCursor() }
        }
        updateShift()
    }

    private fun deleteWordBeforeCursor() {
        val ic = ic ?: return
        val before = ic.getTextBeforeCursor(64, 0)?.toString().orEmpty()
        if (before.isEmpty()) return
        val len = wordChunkLength(before, 1)
        ic.deleteSurroundingText(len, 0)
    }

    /** Number of chars covering the last [words] words (plus trailing spaces) of [text]. */
    private fun wordChunkLength(text: String, words: Int): Int {
        var i = text.length
        repeat(words) {
            while (i > 0 && text[i - 1].isWhitespace()) i--
            if (i > 0 && !isWordChar(text[i - 1])) {
                while (i > 0 && !text[i - 1].isWhitespace() && !isWordChar(text[i - 1])) i--
            } else {
                while (i > 0 && isWordChar(text[i - 1])) i--
            }
        }
        return text.length - i
    }

    private var swipeCursor = 0

    fun onSwipeDeleteStart() {
        commitComposing(false)
        swipeCursor = ic?.let(::cursorPosition) ?: selEnd
        state.swipeDeleteActive = true
        state.swipeDeleteCount = 0
    }

    /** Selects the last [words] words (or everything before the cursor when -1) so the user sees what will go. */
    fun onSwipeDeleteUpdate(words: Int) {
        val ic = ic ?: return
        if (words == state.swipeDeleteCount) return
        state.swipeDeleteCount = words
        val cursor = swipeCursor
        val before = ic.getTextBeforeCursor(if (words < 0) 10_000 else 400, 0)?.toString().orEmpty()
        val len = when {
            words == 0 -> 0
            words < 0 -> before.length
            else -> wordChunkLength(before, words)
        }
        ic.setSelection(cursor - len, cursor)
    }

    fun onSwipeDeleteEnd(cancel: Boolean) {
        val ic = ic ?: return
        markEdit()
        state.swipeDeleteActive = false
        val count = state.swipeDeleteCount
        state.swipeDeleteCount = 0
        if (cancel || count == 0) {
            ic.setSelection(swipeCursor, swipeCursor)
            return
        }
        val deleted = ic.getSelectedText(0)?.toString()
        ic.commitText("", 1)
        state.deletePulse++
        state.sweep++
        if (!deleted.isNullOrEmpty()) {
            state.undoDeleted = deleted
            undoJob?.cancel()
            undoJob = scope.launch { delay(6000); state.undoDeleted = null }
        }
        updateShift()
    }

    fun undoDelete() {
        val text = state.undoDeleted ?: return
        markEdit()
        ic?.commitText(text, 1)
        undoClear()
        updateShift()
    }

    private fun undoClear() {
        if (state.undoDeleted != null) { state.undoDeleted = null; undoJob?.cancel() }
    }

    // ---------- cursor ----------

    fun onCursorMove(steps: Int) {
        if (steps == 0) return
        commitComposing(false)
        val code = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        repeat(kotlin.math.abs(steps)) { ime.sendDownUpKeyEvents(code) }
    }

    fun onCursorMoveEnd() {
        scope.launch { delay(40); restartComposingAtCursor(); updateShift() }
    }

    // ---------- text editing pad ----------

    /** Arrow / Home / End key; extends the selection while "Select" is on. */
    fun editKey(code: Int) {
        val ic = ic ?: return
        commitComposing(false)
        markEdit()
        val meta = if (state.editSelecting) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
        val now = SystemClock.uptimeMillis()
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta))
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, meta))
    }

    /** android.R.id.selectAll / copy / cut / paste. */
    fun editAction(id: Int) {
        val ic = ic ?: return
        commitComposing(false)
        markEdit()
        ic.performContextMenuAction(id)
        when (id) {
            android.R.id.selectAll -> state.editSelecting = true
            android.R.id.copy, android.R.id.cut, android.R.id.paste -> state.editSelecting = false
        }
    }

    // ---------- suggestions ----------

    fun pickSuggestion(word: String) {
        val ic = ic ?: return
        if (state.correctionTarget != null && composing.isEmpty()) { replaceTarget(word); return }
        markEdit()
        ic.beginBatchEdit()
        if (composing.isNotEmpty()) {
            val typed = composing.toString()
            ic.commitText(word, 1)
            if (word == typed) {
                val wasKnown = dictionary.isKnown(typed)
                dictionary.addWord(typed, midSentence = composingManualCap || (previousWord != null && !composingAutoCap))
                scheduleSave()
                if (!wasKnown && learningEnabled) showToast("Added “$typed” to your dictionary")
            }
            if (learningEnabled && settings.learnWords) learn(word, previousWord)
            resetComposing()
        } else {
            ic.commitText(word, 1)
            if (learningEnabled && settings.learnWords) learn(word, previousWord)
        }
        ic.commitText(" ", 1)
        ic.endBatchEdit()
        previousWord = word
        autoSpace = true
        lastAutocorrect = null
        if (state.shift == ShiftState.ON || state.shift == ShiftState.AUTO) state.shift = ShiftState.OFF
        updateShift()
        showPredictions()
    }

    fun insertEmoji(emoji: String, fromSuggestion: Boolean = false) {
        val ic = ic ?: return
        markEdit()
        undoClear()
        ic.beginBatchEdit()
        if (composing.isNotEmpty()) {
            commitComposing(false)
            if (fromSuggestion) ic.commitText(" ", 1)
        }
        ic.commitText(emoji, 1)
        ic.endBatchEdit()
        app.emoji.addRecent(emoji)
        autoSpace = false
        lastAutocorrect = null
        state.emojiSuggestions = emptyList()
        state.suggestions = Suggestions.EMPTY
        updateShift()
    }

    fun insertText(text: String) {
        val ic = ic ?: return
        markEdit()
        commitComposing(false)
        ic.commitText(text, 1)
        autoSpace = false
        updateShift()
    }

    fun commitMedia(item: MediaItem) {
        scope.launch {
            commitComposing(false)
            state.toast = "Sending…"
            val result = app.media.commit(item, ic, editorInfo)
            state.toast = when (result) {
                CommitResult.SENT -> null
                CommitResult.LINK_INSERTED -> "This app doesn't accept GIFs — link inserted"
                CommitResult.UNSUPPORTED -> "This app doesn't accept images"
                CommitResult.FAILED -> "Couldn't send. Try again."
            }
            if (state.toast != null) { delay(2500); state.toast = null }
        }
    }

    private fun commitComposing(applyAutocorrect: Boolean, separator: String = "") {
        val ic = ic ?: return
        if (composing.isEmpty()) return
        val typed = composing.toString()
        val corrected = if (applyAutocorrect && typed != resumedWord) {
            // Suggestions are computed in the background; if they're for an older prefix, compute now (~3 ms).
            val s = state.suggestions.takeIf { it.typed == typed } ?: dictionary.suggest(typed, true, composingManualCap, tapArray())
            s.autocorrect
        } else null
        val word = corrected ?: typed
        ic.commitText(word, 1)
        lastAutocorrect = if (corrected != null && corrected != typed) Triple(typed, corrected, separator) else null
        // Only a capital the user chose says how a word is written ("Rohan"); one added by auto-capitalisation
        // (e.g. a name or company field that capitalises every word) says nothing.
        lastCommitMidSentence = composingManualCap || (previousWord != null && !composingAutoCap)
        // A word picked up again and left as it was has already been counted.
        if (learningEnabled && settings.learnWords && typed != resumedWord) learn(word, previousWord, lastCommitMidSentence)
        previousWord = word
        resetComposing()
    }

    private fun resetComposing() {
        composingManualCap = false
        composingAutoCap = false
        resumedWord = null
        composing.clear()
        taps.clear()
        state.composing = ""
        suggestJob?.cancel()
        state.suggestions = Suggestions.EMPTY
        state.emojiSuggestions = emptyList()
    }

    private fun resetAutocorrectMemory() { lastAutocorrect = null }

    /** The composing word was set as a whole (picked up again, or an undone correction): positions are unknown. */
    private fun resetTaps() {
        taps.clear()
        repeat(composing.length * 2) { taps.add(Float.NaN) }
    }

    private fun tapArray(): FloatArray? = if (taps.size == composing.length * 2) taps.toFloatArray() else null

    private fun updateSuggestions() {
        val typed = composing.toString()
        suggestJob?.cancel()
        if (typed.isEmpty()) { state.suggestions = Suggestions.EMPTY; return }
        val allowCorrection = settings.autocorrect && state.field == FieldKind.TEXT
        val showEmoji = settings.emojiSuggestions
        val manualCap = composingManualCap
        val touched = tapArray()
        suggestJob = scope.launch {
            val (result, emoji) = withContext(Dispatchers.Default) {
                dictionary.suggest(typed, allowCorrection, manualCap, touched) to
                    (if (showEmoji) app.emoji.forWord(typed) else emptyList())
            }
            if (composing.toString() == typed) {
                state.suggestions = if (settings.suggestions) result else Suggestions(emptyList(), result.autocorrect)
                state.emojiSuggestions = emoji
            }
        }
    }

    private fun showPredictions() {
        if (!composingEnabled || !settings.suggestions) return
        val prev = previousWord ?: return
        val p = dictionary.predictNext(prev).map { Dictionary.applyCase(if (state.shift.isUpper) "A" else "a", it) }
        // Best prediction goes in the centre slot.
        state.suggestions = Suggestions(listOfNotNull(p.getOrNull(1), p.getOrNull(0), p.getOrNull(2)), null)
    }

    /** After deleting back into a word or moving the cursor, pick that word up again so suggestions work. */
    private fun restartComposingAtCursor() {
        val ic = ic ?: return
        if (!composingEnabled || composing.isNotEmpty() || selStart != selEnd) return
        val before = ic.getTextBeforeCursor(48, 0)?.toString() ?: return
        val after = ic.getTextAfterCursor(1, 0)?.toString().orEmpty()
        if (after.isNotEmpty() && isWordChar(after[0])) return
        var i = before.length
        while (i > 0 && isWordChar(before[i - 1])) i--
        val word = before.substring(i)
        if (word.isEmpty() || word.length > 40 || !word[0].isLetter()) return
        val cursor = cursorPosition(ic)
        ic.setComposingRegion(cursor - word.length, cursor)
        composing.clear().append(word)
        resetTaps()
        resumedWord = word
        state.composing = word
        updateSuggestions()
    }

    // ---------- correcting an existing word ----------

    /**
     * When the user selects a single word, or taps into the middle of one, show corrections for it.
     * Tapping a suggestion then replaces that word in place. Debounced, because dragging a selection
     * handle fires many updates.
     */
    private fun scheduleCorrectionsAtCursor() {
        targetJob?.cancel()
        if (!composingEnabled || !settings.suggestions || state.swipeDeleteActive) { clearCorrectionTarget(); return }
        targetJob = scope.launch {
            delay(140)
            val ic = ic ?: return@launch
            val word: String
            if (selStart != selEnd) {
                word = ic.getSelectedText(0)?.toString()?.trim('\'', '’').orEmpty()
                if (!isSingleWord(word)) { clearCorrectionTarget(); return@launch }
            } else {
                val before = ic.getTextBeforeCursor(48, 0)?.toString().orEmpty()
                val after = ic.getTextAfterCursor(48, 0)?.toString().orEmpty()
                val head = before.takeLastWhile(::isWordChar)
                val tail = after.takeWhile(::isWordChar)
                if (tail.isEmpty()) {
                    // At the end of a word: pick it up as the composing word so typing continues it.
                    clearCorrectionTarget()
                    if (head.isNotEmpty()) restartComposingAtCursor()
                    return@launch
                }
                word = head + tail
                if (head.isEmpty() || !isSingleWord(word)) { clearCorrectionTarget(); return@launch }
            }
            val result = withContext(Dispatchers.Default) { dictionary.suggest(word, true) }
            val candidates = (listOfNotNull(result.autocorrect) + result.words)
                .filter { it != word }
                .distinct().take(3)
            if (candidates.isEmpty() || composing.isNotEmpty()) { clearCorrectionTarget(); return@launch }
            state.correctionTarget = word
            // Best candidate in the centre, like the typing strip.
            state.suggestions = Suggestions(
                listOfNotNull(candidates.getOrNull(1), candidates[0], candidates.getOrNull(2)),
                autocorrect = candidates[0].takeIf { result.autocorrect != null || !dictionary.isKnown(word) },
                typed = word,
            )
            state.emojiSuggestions = emptyList()
        }
    }

    /** Counts a finished word and saves what was learned a few seconds later, so nothing is lost if Android closes the app. */
    private fun learn(word: String, previous: String?, midSentence: Boolean = previous != null) {
        dictionary.onWordCommitted(word, previous, midSentence)
        scheduleSave()
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch { delay(4000); withContext(Dispatchers.IO) { dictionary.save() } }
    }

    private fun showToast(text: String, ms: Long = 1600) {
        toastJob?.cancel()
        state.toast = text
        toastJob = scope.launch { delay(ms); state.toast = null }
    }

    /** Long-press on a suggestion: forget it if the keyboard learned it from the user. */
    fun forgetSuggestion(word: String) {
        if (!dictionary.isLearned(word)) { showToast("“$word” is a dictionary word"); return }
        dictionary.removeLearned(word)
        scheduleSave()
        showToast("Forgot “$word”")
        if (composing.isNotEmpty()) updateSuggestions() else state.suggestions = Suggestions.EMPTY
    }

    private fun isSingleWord(w: String) = w.length in 1..40 && w.all(::isWordChar) && w[0].isLetter()

    private fun clearCorrectionTarget() {
        targetJob?.cancel()
        if (state.correctionTarget != null) {
            state.correctionTarget = null
            if (composing.isEmpty()) state.suggestions = Suggestions.EMPTY
        }
    }

    /** Replaces the selected (or tapped) word with [word], keeping the rest of the text untouched. */
    private fun replaceTarget(word: String) {
        val ic = ic ?: return
        val target = state.correctionTarget ?: return
        markEdit()
        ic.beginBatchEdit()
        val selected = ic.getSelectedText(0)?.toString()
        if (!selected.isNullOrEmpty() && selected.trim('\'', '’') == target) {
            ic.commitText(word, 1)
        } else {
            val before = ic.getTextBeforeCursor(48, 0)?.toString().orEmpty().takeLastWhile(::isWordChar)
            val after = ic.getTextAfterCursor(48, 0)?.toString().orEmpty().takeWhile(::isWordChar)
            if (before + after == target) {
                ic.deleteSurroundingText(before.length, after.length)
                ic.commitText(word, 1)
            }
        }
        ic.endBatchEdit()
        if (learningEnabled && settings.learnWords) learn(word, null, midSentence = false)
        state.correctionTarget = null
        state.suggestions = Suggestions.EMPTY
        lastAutocorrect = null
        updateShift()
    }

    // ---------- shift ----------

    fun updateShift() {
        if (state.shift == ShiftState.LOCKED || state.shift == ShiftState.ON) return
        if (!settings.autoCapitalize || state.layer != Layer.LETTERS || composing.isNotEmpty()) {
            if (state.shift == ShiftState.AUTO) state.shift = ShiftState.OFF
            return
        }
        val info = editorInfo ?: return
        val ic = ic ?: return
        val caps = when (state.field) {
            FieldKind.TEXT -> {
                val requested = info.inputType and (InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or
                    InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
                if (requested != 0) ic.getCursorCapsMode(info.inputType) != 0
                else {
                    val before = ic.getTextBeforeCursor(64, 0)?.toString().orEmpty()
                    TextUtils.getCapsMode(before, before.length, TextUtils.CAP_MODE_SENTENCES) != 0
                }
            }
            else -> false
        }
        state.shift = if (caps) ShiftState.AUTO else ShiftState.OFF
    }

    // ---------- AI ----------

    fun openAi(mode: AiMode? = null) {
        commitComposing(false)
        clearCorrectionTarget()
        val selected = if (selStart != selEnd) ic?.getSelectedText(0)?.toString()?.trim().orEmpty() else ""
        state.aiOnSelection = selected.isNotEmpty()
        val text = selected.ifEmpty { currentFieldText().trim() }
        val clip = app.clipboard.latestText()?.trim()
        state.aiSource = text
        state.aiContext = clip
        state.aiMode = mode ?: when {
            text.isEmpty() && !clip.isNullOrEmpty() -> AiMode.REPLY
            else -> AiMode.REWRITE
        }
        state.panel = Panel.AI
        runAi()
    }

    fun runAi(mode: AiMode = state.aiMode) {
        state.aiMode = mode
        aiJob?.cancel()
        state.aiResults = emptyList()
        state.aiError = null
        state.aiNeedsKey = false
        val text = state.aiSource
        if (state.field == FieldKind.PASSWORD) { state.aiError = "AI is turned off in password fields"; return }
        if (mode == AiMode.REPLY && state.aiContext.isNullOrBlank()) {
            state.aiError = "Copy the message you want to reply to, then tap Reply"
            return
        }
        if (mode != AiMode.REPLY && text.isBlank()) {
            state.aiError = when (mode) {
                AiMode.ASK -> "Type a question in the text box first"
                else -> "Type something in the text box first — or copy a message and tap Reply"
            }
            return
        }
        state.aiLoading = true
        val s = settings
        aiJob = scope.launch {
            try {
                state.aiResults = app.gemini.generate(
                    s.aiModel,
                    AiRequest(
                        mode, text, state.aiContext, s.activePersonas, s.translateLanguage,
                        app = targetAppName(), fieldHint = editorInfo?.hintText?.toString()?.take(60),
                        partial = state.aiOnSelection,
                    ),
                    s.aiCreativity,
                )
            } catch (e: AiException) {
                state.aiError = e.message
                state.aiNeedsKey = e.needsKey
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                state.aiError = "Something went wrong: ${e.message}"
            } finally {
                state.aiLoading = false
            }
        }
    }

    /** Name of the app being typed into, so the AI can match a chat, an email or a post. */
    private fun targetAppName(): String? {
        val pkg = editorInfo?.packageName ?: return null
        KNOWN_APPS[pkg]?.let { return it }
        return runCatching {
            val pm = ime.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrNull()
    }

    /** Replaces everything in the text box with [text] (or inserts it for ASK). */
    fun applyAiResult(text: String, replace: Boolean = state.aiMode != AiMode.ASK) {
        val ic = ic ?: return
        markEdit()
        ic.beginBatchEdit()
        ic.finishComposingText()
        resetComposing()
        val selected = ic.getSelectedText(0)
        if (replace && state.aiOnSelection && !selected.isNullOrEmpty()) {
            // Only the selected part was rewritten, so only that part is replaced.
            ic.commitText(text, 1)
        } else if (replace) {
            val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
            if (extracted?.text != null) {
                ic.setSelection(0, extracted.text.length)
                ic.commitText(text, 1)
            } else {
                val before = ic.getTextBeforeCursor(10_000, 0)?.length ?: 0
                val after = ic.getTextAfterCursor(10_000, 0)?.length ?: 0
                ic.deleteSurroundingText(before, after)
                ic.commitText(text, 1)
            }
        } else {
            ic.commitText(text, 1)
        }
        ic.endBatchEdit()
        state.panel = Panel.KEYBOARD
        state.aiSource = text
        state.aiOnSelection = false
        updateShift()
    }

    /** Absolute cursor position from the editor itself (our cached selection can lag behind). */
    private fun cursorPosition(ic: InputConnection): Int {
        val et = ic.getExtractedText(ExtractedTextRequest(), 0)
        return if (et != null && et.selectionEnd >= 0) et.startOffset + et.selectionEnd else selEnd
    }

    fun currentFieldText(): String {
        val ic = ic ?: return ""
        ic.getExtractedText(ExtractedTextRequest().apply { hintMaxChars = 10_000 }, 0)?.text?.let { return it.toString() }
        val before = ic.getTextBeforeCursor(5000, 0)?.toString().orEmpty()
        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        val after = ic.getTextAfterCursor(5000, 0)?.toString().orEmpty()
        return before + selected + after
    }

    companion object {
        private val KNOWN_APPS = mapOf(
            "com.whatsapp" to "WhatsApp", "com.whatsapp.w4b" to "WhatsApp Business", "com.instagram.android" to "Instagram",
            "org.telegram.messenger" to "Telegram", "com.google.android.gm" to "Gmail", "com.linkedin.android" to "LinkedIn",
            "com.facebook.orca" to "Messenger", "com.snapchat.android" to "Snapchat", "com.twitter.android" to "X (Twitter)",
            "com.slack" to "Slack", "com.microsoft.teams" to "Microsoft Teams", "com.discord" to "Discord",
            "com.google.android.apps.messaging" to "SMS (Messages)", "com.microsoft.office.outlook" to "Outlook",
        )
        private const val WORD_DELETE_AFTER = 18
        private const val OWN_EDIT_WINDOW_MS = 250L

        fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '’'
        fun isSeparator(c: Char) = !isWordChar(c)
    }
}
