package com.persona.keyboard.dictionary

/**
 * The typing engine, written in Rust (see `native/`). Kotlin only passes text in and out; dictionary lookup,
 * autocorrect, touch-aware correction, prediction and learning all run natively.
 */
internal object NativeCore {
    init { System.loadLibrary("persona_core") }

    @JvmStatic external fun create(dataDir: String): Long
    @JvmStatic external fun load(handle: Long, words: ByteArray, typos: ByteArray?): Boolean
    @JvmStatic external fun setLayout(handle: Long, rows: String)
    /** `[autocorrect or "", word, word, …]`. [taps] holds an x/y offset pair per typed character, or is null. */
    @JvmStatic external fun suggest(handle: Long, typed: String, allowAutocorrect: Boolean, capOnPurpose: Boolean, taps: FloatArray?): Array<String>
    @JvmStatic external fun predictNext(handle: Long, previous: String): Array<String>
    @JvmStatic external fun isKnown(handle: Long, word: String): Boolean
    @JvmStatic external fun isLearned(handle: Long, word: String): Boolean
    @JvmStatic external fun wordCommitted(handle: Long, word: String, previous: String?, midSentence: Boolean)
    @JvmStatic external fun addWord(handle: Long, word: String, midSentence: Boolean)
    @JvmStatic external fun addUserWord(handle: Long, word: String): Boolean
    @JvmStatic external fun setForm(handle: Long, word: String, form: String)
    @JvmStatic external fun importNames(handle: Long, names: Array<String>): Int
    @JvmStatic external fun removeLearned(handle: Long, word: String)
    @JvmStatic external fun clearLearned(handle: Long)
    /** One `word<TAB>display<TAB>uses<TAB>daysAgo` line per learned word, strongest first. */
    @JvmStatic external fun learnedWords(handle: Long): Array<String>
    @JvmStatic external fun save(handle: Long)
    @JvmStatic external fun applyCase(typed: String, word: String): String?
}
