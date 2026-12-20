package com.persona.keyboard.dictionary

import java.io.File
import java.io.InputStream

data class Suggestions(
    /** Up to three words for the strip: left, centre (best), right. */
    val words: List<String> = emptyList(),
    /** Word that will replace the typed one when a separator is pressed, or null. */
    val autocorrect: String? = null,
    /** The typed word these suggestions were computed for. */
    val typed: String = "",
) {
    companion object { val EMPTY = Suggestions() }
}

/**
 * English word list + learned words. A thin handle on the Rust engine ([NativeCore]), which is thread-safe:
 * suggestions can run in parallel while learning and saving take turns.
 */
class Dictionary(
    private val openWords: () -> InputStream,
    private val dataDir: () -> File,
    private val openTypos: (() -> InputStream)? = null,
) {
    /** 0 if the engine couldn't be loaded; the keyboard then still types, just without suggestions. */
    private val handle: Long by lazy { runCatching { NativeCore.create(dataDir().absolutePath) }.getOrDefault(0L) }
    private val ready: Boolean get() = handle != 0L

    @Volatile var isLoaded = false
        private set

    @Synchronized
    fun load() {
        if (isLoaded || !ready) return
        val words = openWords().use { it.readBytes() }
        val typos = openTypos?.let { open -> runCatching { open().use { it.readBytes() } }.getOrNull() }
        isLoaded = NativeCore.load(handle, words, typos)
    }

    fun save() { if (ready) NativeCore.save(handle) }

    /** Letter rows of the layout in use, top to bottom, so touch correction knows which keys are neighbours. */
    fun setLayout(rows: List<String>) { if (ready) NativeCore.setLayout(handle, rows.joinToString("\n")) }

    // ---------- learning ----------

    /** A word counts as known once it is in the dictionary or the user has typed it twice (or kept it once on purpose). */
    fun isKnown(word: String): Boolean = ready && NativeCore.isKnown(handle, word)

    /**
     * Counts a finished word. [midSentence] is true when the word didn't start a sentence, so its capital letter
     * (if any) was chosen by the user: that is how names are remembered as "Rohan" rather than "rohan".
     */
    fun onWordCommitted(word: String, previous: String?, midSentence: Boolean = previous != null) {
        if (ready) NativeCore.wordCommitted(handle, word, previous, midSentence)
    }

    /** The user undid an autocorrection or picked their own spelling, so they meant this word. */
    fun addWord(word: String, midSentence: Boolean = false) { if (ready) NativeCore.addWord(handle, word, midSentence) }

    /** Adds a word typed in the Personal dictionary screen, keeping its capitals ("Rohan", "iPhone"). */
    fun addUserWord(word: String): Boolean = ready && NativeCore.addUserWord(handle, word)

    /** Changes how a remembered word is written ("rohan" -> "Rohan"). */
    fun setForm(word: String, form: String) { if (ready) NativeCore.setForm(handle, word, form) }

    /** Remembers first and last names from the user's contacts. Returns how many new names were added. */
    fun importNames(names: Collection<String>): Int = if (ready) NativeCore.importNames(handle, names.toTypedArray()) else 0

    fun isLearned(word: String): Boolean = ready && NativeCore.isLearned(handle, word)

    fun removeLearned(word: String) { if (ready) NativeCore.removeLearned(handle, word) }

    fun clearLearned() { if (ready) NativeCore.clearLearned(handle) }

    data class LearnedWord(val word: String, val display: String, val uses: Int, val daysAgo: Int)

    fun learnedWords(): List<LearnedWord> = if (!ready) emptyList() else NativeCore.learnedWords(handle).mapNotNull { line ->
        val p = line.split('\t')
        if (p.size < 4) null else LearnedWord(p[0], p[1], p[2].toIntOrNull() ?: 0, p[3].toIntOrNull() ?: 0)
    }

    // ---------- lookup ----------

    fun predictNext(previous: String): List<String> = if (ready) NativeCore.predictNext(handle, previous).toList() else emptyList()

    /**
     * Suggestions for the word being typed. [capitalisedOnPurpose] is true when the user pressed Shift themselves
     * in the middle of a sentence: an unknown word typed that way is almost always a name, so it is left alone.
     * [taps] holds, for each typed character, where it was touched (x and y offset from the key's centre as a
     * fraction of its size, NaN if unknown), so a tap on the border of two keys can be read either way.
     */
    fun suggest(typed: String, allowAutocorrect: Boolean, capitalisedOnPurpose: Boolean = false, taps: FloatArray? = null): Suggestions {
        if (!isLoaded || typed.isEmpty()) return Suggestions.EMPTY
        val out = NativeCore.suggest(handle, typed, allowAutocorrect, capitalisedOnPurpose, taps)
        if (out.isEmpty()) return Suggestions.EMPTY
        return Suggestions(out.drop(1), out[0].ifEmpty { null }, typed)
    }

    companion object {
        /** Gives [word] the capitalisation the user typed: "Teh" -> "The", "TEH" -> "THE". */
        fun applyCase(typed: String, word: String): String = runCatching { NativeCore.applyCase(typed, word) }.getOrNull() ?: word
    }
}
