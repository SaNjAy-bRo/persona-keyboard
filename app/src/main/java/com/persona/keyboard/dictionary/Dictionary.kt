package com.persona.keyboard.dictionary

import com.persona.keyboard.layout.Layouts
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.min
import kotlin.math.sqrt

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
 * English word list + learned words, with frequency-ranked completion and a
 * keyboard-aware weighted Damerau-Levenshtein for typo correction.
 */
class Dictionary(
    private val openWords: () -> InputStream,
    private val dataDir: () -> File,
    private val openTypos: (() -> InputStream)? = null,
) {
    @Volatile private var words: Array<String> = emptyArray()
    @Volatile private var keys: Array<String> = emptyArray()       // words without apostrophes
    @Volatile private var shown: Array<String?> = emptyArray()     // proper spelling ("iPhone", "Monday") or null
    @Volatile private var logFreq: FloatArray = FloatArray(0)
    @Volatile private var buckets: Map<Char, IntArray> = emptyMap() // first letter -> indices, by frequency
    @Volatile private var index: Map<String, Int> = emptyMap()     // word and apostrophe-free key -> index
    @Volatile private var apostrophe: Map<String, Int> = emptyMap() // "its" -> index of "it's" when both are words
    @Volatile private var typos: Map<String, String> = emptyMap()  // known misspelling -> correction
    @Volatile var isLoaded = false
        private set

    private val learned = ConcurrentHashMap<String, Int>()          // user words -> times used
    private val forms = ConcurrentHashMap<String, String>()         // user word -> how they capitalise it ("Rohan", "OnePlus")
    private val lastUsed = ConcurrentHashMap<String, Int>()         // user word -> day it was last typed
    private val used = ConcurrentHashMap<String, Int>()             // dictionary words -> times used
    private val bigrams = ConcurrentHashMap<String, ConcurrentHashMap<String, Int>>()
    private val userFile get() = File(dataDir(), "user_words.tsv")
    private val usageFile get() = File(dataDir(), "usage.tsv")
    private val bigramFile get() = File(dataDir(), "bigrams.tsv")

    fun load() {
        if (isLoaded) return
        val w = ArrayList<String>(120_000)
        val f = ArrayList<Float>(120_000)
        val d = ArrayList<String?>(120_000)
        openWords().bufferedReader().useLines { lines ->
            lines.forEach { line ->
                val p = line.split('\t')
                if (p.size >= 2 && p[0].isNotEmpty()) {
                    w += p[0]
                    f += ln(p[1].toFloat() + 1f)
                    d += p.getOrNull(2)?.takeIf { it.isNotEmpty() }
                }
            }
        }
        val k = Array(w.size) { w[it].replace("'", "") }
        val idx = HashMap<String, Int>(w.size * 2)
        for (i in w.indices) idx.putIfAbsent(w[i], i)
        val apos = HashMap<String, Int>()
        for (i in w.indices) {
            if (k[i] == w[i]) continue
            val bare = idx[k[i]]
            if (bare == null) idx[k[i]] = i else if (w[bare] == k[i]) apos.putIfAbsent(k[i], i)
        }
        val grouped = HashMap<Char, MutableList<Int>>()
        for (i in w.indices) grouped.getOrPut(k[i][0]) { ArrayList() }.add(i)
        val t = HashMap<String, String>(70_000)
        openTypos?.let { open ->
            runCatching {
                open().bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        val tab = line.indexOf('\t')
                        if (tab > 0) t[line.substring(0, tab)] = line.substring(tab + 1)
                    }
                }
            }
        }
        words = w.toTypedArray()
        keys = k
        shown = d.toTypedArray()
        logFreq = f.toFloatArray()
        index = idx
        apostrophe = apos
        typos = t
        buckets = grouped.mapValues { it.value.toIntArray() }
        loadUserData()
        isLoaded = true
    }

    private fun loadUserData() {
        runCatching {
            if (userFile.exists()) userFile.forEachLine { line ->
                // word <TAB> count [<TAB> Capitalised form] [<TAB> day last used]
                val p = line.split('\t')
                if (p.size >= 2 && p[0].isNotEmpty()) {
                    learned[p[0]] = p[1].toIntOrNull() ?: 1
                    p.getOrNull(2)?.takeIf { it.isNotEmpty() && it.lowercase() == p[0] }?.let { forms[p[0]] = it }
                    lastUsed[p[0]] = p.getOrNull(3)?.toIntOrNull() ?: today()
                }
            }
            if (usageFile.exists()) usageFile.forEachLine { line ->
                val p = line.split('\t')
                if (p.size == 2) used[p[0]] = p[1].toIntOrNull() ?: 1
            }
            if (bigramFile.exists()) bigramFile.forEachLine { line ->
                val p = line.split('\t')
                if (p.size == 3) bigrams.getOrPut(p[0]) { ConcurrentHashMap() }[p[1]] = p[2].toIntOrNull() ?: 1
            }
        }
    }

    fun save() {
        runCatching {
            prune()
            userFile.writeText(learned.entries.joinToString("\n") { e ->
                "${e.key}\t${e.value}\t${forms[e.key].orEmpty()}\t${lastUsed[e.key] ?: today()}"
            })
            usageFile.writeText(used.entries.sortedByDescending { it.value }.take(MAX_USAGE).joinToString("\n") { "${it.key}\t${it.value}" })
            bigramFile.writeText(buildString {
                bigrams.forEach { (a, m) -> m.forEach { (b, c) -> append(a).append('\t').append(b).append('\t').append(c).append('\n') } }
            })
        }
    }

    // ---------- learning ----------

    /** A word counts as known once it is in the dictionary or the user has typed it twice (or kept it once on purpose). */
    fun isKnown(word: String): Boolean {
        val lw = word.lowercase()
        return index.containsKey(lw) || ChatWords.isCasual(lw) || (learned[lw] ?: 0) >= LEARN_THRESHOLD
    }

    /**
     * Counts a finished word. [midSentence] is true when the word didn't start a sentence, so its capital letter
     * (if any) was chosen by the user: that is how names are remembered as "Rohan" rather than "rohan".
     */
    fun onWordCommitted(word: String, previous: String?, midSentence: Boolean = previous != null) {
        val clean = word.trim('\'', '’')
        val lw = clean.lowercase()
        if (lw.isEmpty() || !lw.any { it.isLetter() }) return
        // New words are learned after two uses; words already known are counted so favourites rank first.
        if (index.containsKey(lw)) {
            used.merge(lw, 1, Int::plus)
            if (used.size > MAX_USAGE * 2) used.entries.sortedBy { it.value }.take(MAX_USAGE).forEach { used.remove(it.key) }
        } else {
            learned.merge(lw, 1, Int::plus)
            lastUsed[lw] = today()
            if (midSentence) {
                rememberForm(clean)
                // A capitalised word in mid-sentence is a name: remember it from the first use.
                if (clean.length >= 2 && clean[0].isUpperCase() && clean.drop(1).any { it.isLowerCase() }) {
                    learned[lw] = maxOf(learned[lw] ?: 0, LEARN_THRESHOLD)
                }
            }
        }
        previous?.lowercase()?.let { prev ->
            if (prev.isNotEmpty()) {
                val m = bigrams.getOrPut(prev) { ConcurrentHashMap() }
                m.merge(lw, 1, Int::plus)
                if (m.size > 40) m.entries.minByOrNull { it.value }?.let { m.remove(it.key) }
            }
        }
    }

    private fun rememberForm(word: String) {
        val lw = word.lowercase()
        when {
            word == lw -> forms.remove(lw)
            word.length > 1 && word.all { !it.isLetter() || it.isUpperCase() } && word.length > 5 -> Unit // shouting, not a name
            else -> forms[lw] = word
        }
    }

    /** The user undid an autocorrection or picked their own spelling, so they meant this word. */
    fun addWord(word: String, midSentence: Boolean = false) {
        val clean = word.trim('\'', '’')
        val lw = clean.lowercase()
        if (lw.isEmpty()) return
        if (!index.containsKey(lw)) {
            learned[lw] = maxOf(learned[lw] ?: 0, LEARN_THRESHOLD)
            lastUsed[lw] = today()
        }
        if (midSentence) rememberForm(clean)
    }

    /** Adds a word typed in the Personal dictionary screen, keeping its capitals ("Rohan", "iPhone"). */
    fun addUserWord(word: String): Boolean {
        val clean = word.trim().trim('\'', '’')
        val lw = clean.lowercase()
        if (lw.isEmpty() || lw.length > 40 || !lw.all { it.isLetterOrDigit() || it == '\'' || it == '-' }) return false
        learned[lw] = maxOf(learned[lw] ?: 0, LEARN_THRESHOLD)
        lastUsed[lw] = today()
        if (clean != lw) forms[lw] = clean else forms.remove(lw)
        return true
    }

    /** Changes how a remembered word is written ("rohan" -> "Rohan"). */
    fun setForm(word: String, form: String) {
        val lw = word.lowercase()
        if (form.lowercase() != lw) return
        if (form == lw) forms.remove(lw) else forms[lw] = form
    }

    /** Remembers first and last names from the user's contacts. Returns how many new names were added. */
    fun importNames(names: Collection<String>): Int {
        var added = 0
        names.flatMap { it.split(Regex("[\\s,.()]+")) }.forEach { part ->
            val name = part.trim('\'', '’', '-')
            val lw = name.lowercase()
            if (name.length < 2 || name.length > 30 || !name.all { it.isLetter() || it == '\'' || it == '-' }) return@forEach
            if (index.containsKey(lw) && shown[index.getValue(lw)] == null) return@forEach // an ordinary word like "Rose" stays a word
            if ((learned[lw] ?: 0) < LEARN_THRESHOLD) added++
            learned[lw] = maxOf(learned[lw] ?: 0, LEARN_THRESHOLD)
            lastUsed.putIfAbsent(lw, today())
            if (name != lw && name[0].isUpperCase()) forms.putIfAbsent(lw, name)
        }
        return added
    }

    fun isLearned(word: String): Boolean = (learned[word.lowercase()] ?: 0) >= LEARN_THRESHOLD

    fun removeLearned(word: String) {
        val lw = word.lowercase()
        learned.remove(lw); forms.remove(lw); lastUsed.remove(lw); bigrams.remove(lw)
    }
    fun clearLearned() { learned.clear(); forms.clear(); lastUsed.clear(); used.clear(); bigrams.clear(); save() }

    data class LearnedWord(val word: String, val display: String, val uses: Int, val daysAgo: Int)

    fun learnedWords(): List<LearnedWord> {
        val now = today()
        return learned.entries.filter { it.value >= LEARN_THRESHOLD }
            .map { LearnedWord(it.key, forms[it.key] ?: it.key, it.value, now - (lastUsed[it.key] ?: now)) }
            .sortedByDescending { strength(it.word) }
    }

    /** Uses, halved for every [HALF_LIFE_DAYS] without use, so old one-off words fade while favourites stay. */
    private fun strength(word: String): Float {
        val c = learned[word] ?: return 0f
        val age = (today() - (lastUsed[word] ?: today())).coerceAtLeast(0)
        return c * 0.5.pow(age / HALF_LIFE_DAYS).toFloat()
    }

    /** Keeps the personal dictionary to the [MAX_LEARNED] strongest words; one-off typos fade out first. */
    private fun prune() {
        val now = today()
        learned.entries.filter { it.value < LEARN_THRESHOLD && now - (lastUsed[it.key] ?: now) > 30 }
            .forEach { removeLearned(it.key) }
        if (learned.size <= MAX_LEARNED) return
        learned.keys.sortedBy(::strength).take(learned.size - MAX_LEARNED).forEach(::removeLearned)
    }

    private fun today(): Int = (System.currentTimeMillis() / 86_400_000L).toInt()

    // ---------- lookup ----------

    fun predictNext(previous: String): List<String> {
        val m = bigrams[previous.lowercase()] ?: return emptyList()
        return m.entries.sortedByDescending { it.value }.take(3).map { display(it.key) }
    }

    private fun display(word: String): String = forms[word] ?: index[word]?.let { shown[it] } ?: word

    private fun usageBoost(word: String): Float = used[word]?.let { (0.7f * ln(1f + it)).coerceAtMost(2.5f) } ?: 0f

    /**
     * Suggestions for the word being typed. [capitalisedOnPurpose] is true when the user pressed Shift themselves
     * in the middle of a sentence: an unknown word typed that way is almost always a name, so it is left alone.
     */
    fun suggest(typed: String, allowAutocorrect: Boolean, capitalisedOnPurpose: Boolean = false): Suggestions {
        if (!isLoaded || typed.isEmpty()) return Suggestions.EMPTY
        val lower = typed.lowercase()
        val key = lower.replace("'", "").replace("’", "")
        if (key.isEmpty() || !key[0].isLetter()) return Suggestions.EMPTY

        val exactIdx = index[lower] ?: index[key]
        val userKnown = (learned[lower] ?: 0) >= LEARN_THRESHOLD
        // Things people type on purpose: slang, Hinglish, "sooo", "iPhone", "b4", words they taught the keyboard.
        val deliberate = userKnown || ChatWords.isCasual(lower) || typed.any { it.isDigit() } ||
            isMixedCase(typed) || isStretched(key) ||
            (capitalisedOnPurpose && exactIdx == null && typed.length > 1 && typed[0].isUpperCase())
        val typedKnown = exactIdx != null || deliberate
        val completions = HashMap<String, Float>()
        val corrections = HashMap<String, Float>()

        // Completions: most frequent words starting with what was typed.
        var found = 0
        buckets[key[0]]?.let { bucket ->
            for (i in bucket) {
                val k = keys[i]
                if (k.length > key.length && k.startsWith(key)) {
                    if (logFreq[i] < 6.5f) break // only obscure words left
                    val s = logFreq[i] + usageBoost(words[i]) - 0.9f * (k.length - key.length).coerceAtMost(4) - 1.5f
                    completions.merge(words[i], s, ::maxOf)
                    if (++found >= 8) break
                }
            }
        }
        learned.forEach { (w, c) ->
            if (c >= LEARN_THRESHOLD && w.length > lower.length && w.startsWith(lower)) {
                completions.merge(w, 9f + ln(1f + strength(w)) - 0.6f * (w.length - lower.length), ::maxOf)
            }
        }
        used.forEach { (w, c) ->
            if (c >= 3 && w.length > lower.length && w.startsWith(lower)) {
                index[w]?.let { completions.merge(w, logFreq[it] + usageBoost(w) - 0.6f * (w.length - lower.length).coerceAtMost(4), ::maxOf) }
            }
        }

        // Corrections: words within a small weighted edit distance.
        val maxDist = when {
            key.length <= 2 -> 0.6f
            key.length <= 4 -> 1.05f
            key.length <= 7 -> 1.6f
            else -> 2.1f
        }
        var best: String? = null
        var bestScore = Float.NEGATIVE_INFINITY
        var bestDist = 0f
        var runnerUp = Float.NEGATIVE_INFINITY
        fun offer(word: String, score: Float, d: Float) {
            corrections.merge(word, score, ::maxOf)
            if (score > bestScore) {
                if (best != word) runnerUp = bestScore
                bestScore = score; best = word; bestDist = d
            } else if (word != best && score > runnerUp) runnerUp = score
        }
        // Words starting with the typed letter, a neighbouring key, or the second letter ("ot" -> "to").
        val firstChars = (neighbours[key[0]] ?: emptySet()) + key[0] + (key.getOrNull(1)?.takeIf { it.isLetter() } ?: key[0])
        for (c in firstChars) {
            val bucket = buckets[c] ?: continue
            for (i in bucket) {
                if (logFreq[i] < MIN_CANDIDATE) break // sorted by frequency: the rest are too rare to suggest
                val k = keys[i]
                if (k.length < key.length - 2 || k.length > key.length + 2) continue
                if (k == key && words[i] == lower) continue
                val d = distance(key, k, maxDist)
                if (d > maxDist) continue
                val firstPenalty = if (c != key[0] && !(key.length > 1 && c == key[1] && k.length > 1 && k[1] == key[0])) 0.8f else 0f
                // Only a doubled letter is missing ("helo"): every typed letter is right, so favour it.
                val intact = if (d <= 0.36f) 1.3f else 0f
                offer(words[i], logFreq[i] + usageBoost(words[i]) - d * 4.2f - firstPenalty + intact, d)
            }
        }
        learned.forEach { (w, c) ->
            if (c >= LEARN_THRESHOLD && w != lower && kotlin.math.abs(w.length - key.length) <= 2) {
                val d = distance(key, w, maxDist)
                if (d <= maxDist) offer(w, 9.5f + ln(1f + strength(w)) - d * 4.2f, d)
            }
        }

        val exactWord = exactIdx?.let { words[it] }
        val properForm = exactIdx?.let { shown[it] }
        val listed = typos[lower]
        val autocorrect: String? = when {
            !allowAutocorrect -> null
            lower == "i" || (exactWord != null && exactWord.startsWith("i'")) -> applyCase(typed, exactWord ?: "i")
            lower in MANUAL -> applyCase(typed, MANUAL.getValue(lower))
            // A name the user always capitalises: "rohan" -> "Rohan".
            userKnown && typed == lower && forms[lower] != null -> forms[lower]
            deliberate -> null
            // "dont" -> "don't"
            exactWord != null && exactWord != lower -> applyCase(typed, exactWord)
            // "monday" -> "Monday", "iphone" -> "iPhone"
            properForm != null -> properForm.takeIf { typed == lower && it != typed }
            listed != null && (exactIdx == null || logFreq[exactIdx] < RARE_WORD) -> applyCase(typed, listed)
            exactIdx != null -> {
                // A very rare word one slip away from a very common one is nearly always that slip ("wil", "nad").
                val b = best
                val margin = if (logFreq[exactIdx] < 5.5f) 4.5f else RARE_MARGIN
                if (b != null && key.length >= 4 && logFreq[exactIdx] < RARE_WORD && bestDist <= 0.6f &&
                    bestScore - logFreq[exactIdx] >= margin) cased(typed, b) else null
            }
            key.length < 2 -> null
            else -> {
                // An unfinished common word ("becau", "tomorr") beats a far-fetched respelling.
                val finish = if (key.length < 4) null else completions.entries
                    .filter { index[it.key]?.let { i -> logFreq[i] >= 9f && keys[i].length - key.length <= 3 } == true }
                    .maxByOrNull { it.value }
                if (finish != null && finish.value - 1f > bestScore) cased(typed, finish.key)
                else best?.takeIf { confident(typed, key, bestScore, bestDist, runnerUp) }?.let { cased(typed, it) }
            }
        }.takeIf { it != typed }

        val typedDisplay = when {
            exactWord == null -> if (typed == lower) forms[lower] ?: typed else typed
            properForm != null && typed == lower -> typed
            else -> applyCase(typed, exactWord)
        }
        fun ranked(m: Map<String, Float>) = m.entries.sortedByDescending { it.value }.map { cased(typed, it.key) }
        val variant = apostrophe[key]?.let { applyCase(typed, if (words[it] == lower) key else words[it]) }
        val merged = HashMap(corrections).also { all -> completions.forEach { (w, s) -> all.merge(w, s, ::maxOf) } }
        val others = (
            listOfNotNull(variant, properForm, listed?.let { applyCase(typed, it) }) +
                if (typedKnown) ranked(completions) + ranked(corrections).take(1) else ranked(merged)
            ).filter { it != autocorrect && it != typedDisplay && it != typed }.distinct()
        val list = when {
            autocorrect != null -> listOf(typed, autocorrect) + others.take(1)
            typedKnown -> listOf(others.getOrNull(0), typedDisplay, others.getOrNull(1)).filterNotNull()
            else -> listOf(typed) + others.take(2)
        }
        return Suggestions(list.distinct(), autocorrect, typed)
    }

    /** Whether the best candidate is likely enough to replace a word the keyboard doesn't know. */
    private fun confident(typed: String, key: String, score: Float, d: Float, runnerUp: Float): Boolean {
        val n = key.length
        // Short all-caps words are acronyms far more often than typos.
        if (n <= 4 && typed.length > 1 && typed.all { it.isUpperCase() }) return false
        val (maxD, minScore) = when {
            n <= 2 -> 0.6f to 11f
            n == 3 -> 0.6f to 9.5f
            n == 4 -> 1.0f to 7.5f
            n <= 6 -> 1.3f to 5.5f
            else -> 2.1f to 3f
        }
        if (d > maxD || score < minScore) return false
        return n > 4 || score - runnerUp >= 0.4f
    }

    private fun cased(typed: String, word: String): String {
        val proper = forms[word] ?: index[word]?.let { shown[it] }
        return if (proper != null && !(typed.length > 1 && typed.all { !it.isLetter() || it.isUpperCase() })) proper
        else applyCase(typed, word)
    }

    private fun isMixedCase(typed: String): Boolean {
        val rest = typed.drop(1)
        return rest.any { it.isUpperCase() } && rest.any { it.isLowerCase() }
    }

    /** "sooo", "yesss", "heyy": letters held or repeated for emphasis. */
    private fun isStretched(key: String): Boolean {
        for (i in 2 until key.length) if (key[i] == key[i - 1] && key[i] == key[i - 2]) return true
        val n = key.length
        if (n >= 3 && key[n - 1] == key[n - 2]) {
            val base = key.trimEnd(key[n - 1]) + key[n - 1]
            if (base.length <= 4 && !index.containsKey(key) && (index.containsKey(base) || ChatWords.isCasual(base))) return true
        }
        return LAUGHTER.matches(key)
    }

    // ---------- distance ----------

    /** Optimal-string-alignment distance with costs tuned for touch typing. Bails out early above [max]. */
    private fun distance(a: String, b: String, max: Float): Float {
        val n = a.length
        val m = b.length
        var prev2 = FloatArray(m + 1)
        var prev = FloatArray(m + 1) { it.toFloat() }
        var cur = FloatArray(m + 1)
        var prevRowMin = 0f
        for (i in 1..n) {
            cur[0] = i.toFloat()
            var rowMin = cur[0]
            val ca = a[i - 1]
            for (j in 1..m) {
                val cb = b[j - 1]
                val sub = if (ca == cb) 0f else if (isNeighbour(ca, cb)) 0.55f else if (ca in VOWELS && cb in VOWELS) 0.8f else 1f
                // Typing a letter twice, brushing the key next to the one you meant, missing a double letter,
                // or dropping the h of wh/ch/sh/th is very common.
                val del = when {
                    i >= 2 && a[i - 2] == ca -> 0.4f
                    i >= 2 && isNeighbour(a[i - 2], ca) || i < n && isNeighbour(a[i], ca) -> 0.8f
                    else -> 1f
                }
                val ins = when {
                    j >= 2 && b[j - 2] == cb -> 0.35f
                    cb == 'h' && j >= 2 && b[j - 2] in "wcstgp" -> 0.45f
                    cb == 'e' && j == m - 1 && b[m - 1] == 'd' -> 0.4f // "happend" -> "happened"
                    else -> 1f
                }
                var v = min(min(prev[j] + del, cur[j - 1] + ins), prev[j - 1] + sub)
                if (i > 1 && j > 1 && ca == b[j - 2] && a[i - 2] == cb) v = min(v, prev2[j - 2] + 0.45f)
                cur[j] = v
                if (v < rowMin) rowMin = v
            }
            // A transposition can still bring the cost down from two rows back, so check both rows.
            if (rowMin > max && prevRowMin > max) return Float.MAX_VALUE
            prevRowMin = rowMin
            val t = prev2; prev2 = prev; prev = cur; cur = t
        }
        return prev[m]
    }

    private fun isNeighbour(a: Char, b: Char) = neighbours[a]?.contains(b) == true

    companion object {
        private const val LEARN_THRESHOLD = 2
        private const val MAX_LEARNED = 5000
        private const val HALF_LIFE_DAYS = 90.0
        private const val MAX_USAGE = 3000
        private const val MIN_CANDIDATE = 4.5f   // ln(count): rarer words are never offered as corrections
        private const val RARE_WORD = 8f
        private const val RARE_MARGIN = 6.2f
        private const val VOWELS = "aeiou"
        private val LAUGHTER = Regex("(ha|he|hi|ho|lo|xo|na|la|mu|ja|ba|ah|ja)\\1+h?|a?(ha)+h?|l+o+l+|h+m+|u+m+|u+h+|a+w+|o+h+|a+h+|e+h+|y+a+y+|w+o+w+|o+o+h*|z+")

        /** Corrections edit distance can't find: split words and common texting spellings. */
        private val MANUAL = mapOf(
            "alot" to "a lot", "tonite" to "tonight", "infact" to "in fact", "aswell" to "as well",
            "eachother" to "each other", "incase" to "in case", "atleast" to "at least", "thankyou" to "thank you",
            "noone" to "no one", "inspite" to "in spite", "everytime" to "every time", "alright" to null,
            "pleas" to "please", "calender" to "calendar", "wether" to "whether", "helo" to "hello", "thx" to null,
        ).filterValues { it != null }.mapValues { it.value!! }

        private val neighbours: Map<Char, Set<Char>> by lazy {
            val pos = HashMap<Char, Pair<Float, Float>>()
            val offsets = floatArrayOf(0f, 0.5f, 1.5f)
            Layouts.qwertyRows.forEachIndexed { r, row -> row.forEachIndexed { c, ch -> pos[ch] = (c + offsets[r]) to r.toFloat() } }
            pos.mapValues { (ch, p) ->
                pos.filter { (o, q) ->
                    o != ch && sqrt((p.first - q.first) * (p.first - q.first) + (p.second - q.second) * (p.second - q.second)) < 1.3f
                }.keys
            }
        }

        fun applyCase(typed: String, word: String): String {
            if (word == "i" || word.startsWith("i'")) return "I" + word.substring(1)
            if (typed.length > 1 && typed.all { !it.isLetter() || it.isUpperCase() }) return word.uppercase()
            if (typed.firstOrNull()?.isUpperCase() == true) return word.replaceFirstChar { it.uppercaseChar() }
            return word
        }
    }
}
