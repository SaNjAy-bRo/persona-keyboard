package com.persona.keyboard.emoji

import android.content.Context
import android.graphics.Paint
import androidx.core.graphics.PaintCompat
import androidx.emoji2.text.EmojiCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

data class Emoji(
    val value: String,
    val name: String,
    val keywords: List<String>,
    val variants: List<String>,
)

data class EmojiCategory(val id: String, val title: String, val icon: String, val emojis: List<Emoji>)

class EmojiRepository(private val context: Context) {
    private val _categories = MutableStateFlow<List<EmojiCategory>>(emptyList())
    val categories: StateFlow<List<EmojiCategory>> = _categories
    private val wordIndex = HashMap<String, MutableList<String>>()
    private var all: List<Emoji> = emptyList()

    private val prefs = context.getSharedPreferences("emoji", Context.MODE_PRIVATE)
    private val _recents = MutableStateFlow(prefs.getString("recents", "")!!.split('\u0001').filter { it.isNotEmpty() })
    val recents: StateFlow<List<String>> = _recents
    private val skinTones = HashMap<String, String>().apply {
        prefs.getString("tones", "")!!.split('\u0001').forEach { e ->
            val p = e.split('\u0002'); if (p.size == 2) put(p[0], p[1])
        }
    }

    fun load() {
        if (all.isNotEmpty()) return
        awaitEmojiCompat()
        val paint = Paint()
        val grouped = LinkedHashMap<String, MutableList<Emoji>>()
        context.assets.open("emoji.tsv").bufferedReader().useLines { lines ->
            lines.forEach { line ->
                val p = line.split('\t')
                if (p.size < 5) return@forEach
                val emoji = Emoji(
                    value = p[1], name = p[2],
                    keywords = p[3].split(',').filter { it.isNotEmpty() },
                    variants = p[4].split(' ').filter { it.isNotEmpty() },
                )
                if (!canRender(paint, emoji.value)) return@forEach
                grouped.getOrPut(p[0]) { ArrayList() } += emoji
            }
        }
        all = grouped.values.flatten()
        all.forEach { e ->
            (e.name.split(' ', ':', '-') + e.keywords).forEach { w ->
                val k = w.lowercase().trim()
                if (k.length >= 2) wordIndex.getOrPut(k) { ArrayList() }.let { if (e.value !in it) it += e.value }
            }
        }
        _categories.value = CATEGORY_META.mapNotNull { (id, title, icon) ->
            grouped[id]?.let { EmojiCategory(id, title, icon, it) }
        }
    }

    /** EmojiCompat downloads an up-to-date emoji font in the background; give it a moment before filtering. */
    private fun awaitEmojiCompat() {
        runCatching {
            val ec = EmojiCompat.get()
            if (ec.loadState == EmojiCompat.LOAD_STATE_SUCCEEDED || ec.loadState == EmojiCompat.LOAD_STATE_FAILED) return
            val latch = CountDownLatch(1)
            ec.registerInitCallback(object : EmojiCompat.InitCallback() {
                override fun onInitialized() = latch.countDown()
                override fun onFailed(throwable: Throwable?) = latch.countDown()
            })
            latch.await(4, TimeUnit.SECONDS)
        }
    }

    /**
     * Hides emoji that neither the system font nor EmojiCompat can draw, so the panel never shows
     * empty boxes. Newer emoji appear automatically once the device's emoji font is updated.
     */
    private fun canRender(paint: Paint, emoji: String): Boolean {
        if (PaintCompat.hasGlyph(paint, emoji)) return true
        return runCatching {
            val ec = EmojiCompat.get()
            ec.loadState == EmojiCompat.LOAD_STATE_SUCCEEDED &&
                ec.getEmojiMatch(emoji, Int.MAX_VALUE) == EmojiCompat.EMOJI_SUPPORTED
        }.getOrDefault(false)
    }

    fun search(query: String, limit: Int = 120): List<Emoji> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val scored = all.mapNotNull { e ->
            val name = e.name.lowercase()
            val s = when {
                name == q -> 0
                e.keywords.any { it.equals(q, true) } -> 1
                name.startsWith(q) -> 2
                name.split(' ').any { it.startsWith(q) } -> 3
                e.keywords.any { it.startsWith(q, true) } -> 4
                name.contains(q) -> 5
                else -> return@mapNotNull null
            }
            s to e
        }
        return scored.sortedBy { it.first }.take(limit).map { it.second }
    }

    /** Emoji matching a typed word, for the suggestion strip ("fire" -> 🔥). */
    fun forWord(word: String): List<String> {
        val k = word.lowercase()
        if (k.length < 3) return emptyList()
        return wordIndex[k]?.take(2)?.map { preferredTone(it) }.orEmpty()
    }

    fun preferredTone(base: String): String = skinTones[base] ?: base

    fun setPreferredTone(base: String, variant: String) {
        if (variant == base) skinTones.remove(base) else skinTones[base] = variant
        prefs.edit().putString("tones", skinTones.entries.joinToString("\u0001") { "${it.key}\u0002${it.value}" }).apply()
    }

    fun baseOf(emoji: String): Emoji? = all.firstOrNull { it.value == emoji || emoji in it.variants }

    fun addRecent(emoji: String) {
        val list = (listOf(emoji) + _recents.value.filter { it != emoji }).take(MAX_RECENTS)
        _recents.value = list
        prefs.edit().putString("recents", list.joinToString("\u0001")).apply()
    }

    fun clearRecents() {
        _recents.value = emptyList()
        prefs.edit().remove("recents").apply()
    }

    companion object {
        const val MAX_RECENTS = 48
        val CATEGORY_META = listOf(
            Triple("smileys", "Smileys & Emotion", "😀"),
            Triple("people", "People & Body", "👋"),
            Triple("animals", "Animals & Nature", "🐻"),
            Triple("food", "Food & Drink", "🍔"),
            Triple("travel", "Travel & Places", "🚗"),
            Triple("activities", "Activities", "⚽"),
            Triple("objects", "Objects", "💡"),
            Triple("symbols", "Symbols", "❤️"),
            Triple("flags", "Flags", "🏳️"),
        )

        /** Small curated set of text emoticons for the emoticon tab. */
        val emoticons = listOf(
            ":)", ":-)", ":D", ";)", ":P", ":(", ":'(", ":O", "<3", "^_^", "^.^", "-_-", "o_O", "xD", ":3",
            "¯\\_(ツ)_/¯", "(╯°□°)╯︵ ┻━┻", "┬─┬ノ( º _ ºノ)", "( ͡° ͜ʖ ͡°)", "ʕ•ᴥ•ʔ", "(ᵔᴥᵔ)", "(っ◔◡◔)っ ♥",
            "(づ｡◕‿‿◕｡)づ", "(¬‿¬)", "(ಥ﹏ಥ)", "(ノಠ益ಠ)ノ", "ಠ_ಠ", "(•_•)", "( •_•)>⌐■-■", "(⌐■_■)", "\\(^o^)/",
            "(*^▽^*)", "(≧◡≦)", "(｡♥‿♥｡)", "(￣▽￣)", "(＾▽＾)", "(T_T)", "(>_<)", "(-_-)zzz", "(ᗒᗣᗕ)՞",
            "ᕦ(ò_óˇ)ᕤ", "(ง •̀_•́)ง", "♪~ ᕕ(ᐛ)ᕗ", "(☞ﾟヮﾟ)☞", "☜(ﾟヮﾟ☜)", "( ˘ ³˘)♥", "(✿◠‿◠)", "(•‿•)",
        )
    }
}
