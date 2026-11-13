package com.persona.keyboard.layout

enum class KeyType { CHAR, SHIFT, DELETE, ENTER, SPACE, TO_SYMBOLS, TO_SYMBOLS2, TO_LETTERS, EMOJI }

enum class Layer { LETTERS, SYMBOLS, SYMBOLS2, NUMPAD, PHONE }

/** What kind of text field the keyboard is attached to; changes a few keys and the typing logic. */
enum class FieldKind { TEXT, EMAIL, URL, PASSWORD, NUMBER, PHONE }

data class Key(
    val type: KeyType,
    val label: String = "",
    val text: String = label,
    val width: Float = 1f,
    val popup: List<String> = emptyList(),
    val hint: String? = null,
) {
    val isFunctional: Boolean get() = type != KeyType.CHAR && type != KeyType.SPACE
}

data class LayoutInfo(val id: String, val name: String, val rows: List<String>)

object Layouts {
    val letterLayouts = listOf(
        LayoutInfo("qwerty", "QWERTY", listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")),
        LayoutInfo("qwertz", "QWERTZ", listOf("qwertzuiop", "asdfghjkl", "yxcvbnm")),
        LayoutInfo("azerty", "AZERTY", listOf("azertyuiop", "qsdfghjklm", "wxcvbn")),
        LayoutInfo("colemak", "Colemak", listOf("qwfpgjluy", "arstdhneio", "zxcvbkm")),
        LayoutInfo("dvorak", "Dvorak", listOf("',.pyfgcrl", "aoeuidhtns", "qjkxbmwvz")),
    )

    private val accents = mapOf(
        'a' to "àáâäæãåā", 'c' to "çćč", 'e' to "èéêëēęė", 'i' to "îïíīìį", 'l' to "ł",
        'n' to "ñń", 'o' to "ôöòóœøōõ", 's' to "ßśš", 'u' to "ûüùúū", 'y' to "ÿý", 'z' to "žźż",
        'd' to "ð", 'g' to "ğ", 'r' to "ř", 't' to "þ",
    )

    /** Symbol revealed by long-press on letters, shown as a small hint in the key corner. */
    private val symbolHints = mapOf(
        'a' to "@", 's' to "#", 'd' to "₹", 'f' to "_", 'g' to "&", 'h' to "-", 'j' to "+", 'k' to "(", 'l' to ")",
        'z' to "*", 'x' to "\"", 'c' to "'", 'v' to ":", 'b' to ";", 'n' to "!", 'm' to "?",
    )

    private val digitPopups = mapOf(
        "1" to listOf("¹", "½", "⅓", "¼", "⅛"), "2" to listOf("²", "⅔"), "3" to listOf("³", "¾", "⅜"),
        "4" to listOf("⁴"), "5" to listOf("⅝"), "7" to listOf("⅞"), "0" to listOf("ⁿ", "∅"),
    )

    private val punctuationPopup = listOf("!", "?", ",", "'", "\"", "-", ":", ";", "/", "@", "#", "&", "…")

    fun letters(layoutId: String, numberRow: Boolean, showEmojiKey: Boolean, field: FieldKind): List<List<Key>> {
        val info = letterLayouts.firstOrNull { it.id == layoutId } ?: letterLayouts.first()
        val rows = mutableListOf<List<Key>>()
        if (numberRow) rows += numberRow()
        info.rows.forEachIndexed { index, chars ->
            val keys = chars.mapIndexed { col, ch ->
                val digit = if (index == 0 && !numberRow && col < 10) ((col + 1) % 10).toString() else null
                val hint = digit ?: symbolHints[ch]
                val popup = buildList {
                    hint?.let { add(it) }
                    accents[ch]?.forEach { add(it.toString()) }
                }
                Key(KeyType.CHAR, ch.toString(), popup = popup, hint = hint)
            }
            rows += when (index) {
                2 -> listOf(Key(KeyType.SHIFT, width = 1.5f)) + keys + Key(KeyType.DELETE, width = 1.5f)
                else -> keys
            }
        }
        rows += bottomRow(KeyType.TO_SYMBOLS, "?123", showEmojiKey, field)
        return rows
    }

    fun symbols(showEmojiKey: Boolean, field: FieldKind): List<List<Key>> = listOf(
        "1234567890".map { Key(KeyType.CHAR, it.toString(), popup = digitPopups[it.toString()].orEmpty()) },
        listOf("@", "#", "₹", "_", "&", "-", "+", "(", ")", "/").map {
            Key(KeyType.CHAR, it, popup = when (it) {
                "₹" -> listOf("$", "€", "£", "¥", "¢", "₩", "₽")
                "-" -> listOf("—", "–", "·")
                "+" -> listOf("±")
                "(" -> listOf("<", "{", "[")
                ")" -> listOf(">", "}", "]")
                else -> emptyList()
            })
        },
        listOf(Key(KeyType.TO_SYMBOLS2, "=\\<", width = 1.5f)) +
            listOf("*", "\"", "'", ":", ";", "!", "?").map {
                Key(KeyType.CHAR, it, popup = when (it) {
                    "*" -> listOf("†", "‡", "★")
                    "\"" -> listOf("“", "”", "„", "«", "»")
                    "'" -> listOf("‘", "’", "‚", "‹", "›")
                    "!" -> listOf("¡")
                    "?" -> listOf("¿")
                    else -> emptyList()
                })
            } + Key(KeyType.DELETE, width = 1.5f),
        bottomRow(KeyType.TO_LETTERS, "ABC", showEmojiKey, field),
    )

    fun symbols2(showEmojiKey: Boolean, field: FieldKind): List<List<Key>> = listOf(
        listOf("~", "`", "|", "•", "√", "π", "÷", "×", "§", "Δ").map { Key(KeyType.CHAR, it) },
        listOf("£", "¢", "€", "¥", "^", "°", "=", "{", "}", "\\").map { Key(KeyType.CHAR, it) },
        listOf(Key(KeyType.TO_SYMBOLS, "?123", width = 1.5f)) +
            listOf("%", "©", "®", "™", "✓", "[", "]").map { Key(KeyType.CHAR, it, popup = if (it == "%") listOf("‰") else emptyList()) } +
            Key(KeyType.DELETE, width = 1.5f),
        bottomRow(KeyType.TO_LETTERS, "ABC", showEmojiKey, field),
    )

    fun numpad(): List<List<Key>> = listOf(
        listOf(n("1"), n("2"), n("3"), n("-", listOf("+", "/"))),
        listOf(n("4"), n("5"), n("6"), Key(KeyType.SPACE, "␣")),
        listOf(n("7"), n("8"), n("9"), Key(KeyType.DELETE)),
        listOf(n(",", listOf(":", "/")), n("0"), n(".", listOf("e", "%")), Key(KeyType.ENTER)),
    )

    fun phone(): List<List<Key>> = listOf(
        listOf(n("1"), n("2"), n("3"), n("-", listOf("(", ")"))),
        listOf(n("4"), n("5"), n("6"), n("+")),
        listOf(n("7"), n("8"), n("9"), Key(KeyType.DELETE)),
        listOf(n("*", listOf(",", ";")), n("0"), n("#", listOf("N", ".")), Key(KeyType.ENTER)),
    )

    private fun n(label: String, popup: List<String> = emptyList()) = Key(KeyType.CHAR, label, popup = popup)

    private fun numberRow() = "1234567890".map {
        Key(KeyType.CHAR, it.toString(), popup = digitPopups[it.toString()].orEmpty())
    }

    private fun bottomRow(switchType: KeyType, switchLabel: String, showEmojiKey: Boolean, field: FieldKind): List<Key> {
        val commaKey = when (field) {
            FieldKind.EMAIL -> Key(KeyType.CHAR, "@", popup = listOf(",", "_", "-"))
            FieldKind.URL -> Key(KeyType.CHAR, "/", popup = listOf(",", "-", "_", ":"))
            else -> Key(KeyType.CHAR, ",", popup = listOf(";", ":", "'", "\""))
        }
        val periodKey = when (field) {
            FieldKind.EMAIL, FieldKind.URL -> Key(KeyType.CHAR, ".", popup = listOf(".com", ".in", ".net", ".org", ".io"))
            else -> Key(KeyType.CHAR, ".", popup = punctuationPopup)
        }
        val emoji = showEmojiKey && field != FieldKind.PASSWORD
        val space = 10f - 1.5f - 1f - 1f - 1.5f - if (emoji) 1f else 0f
        return buildList {
            add(Key(switchType, switchLabel, width = 1.5f))
            add(commaKey)
            if (emoji) add(Key(KeyType.EMOJI))
            add(Key(KeyType.SPACE, width = space))
            add(periodKey)
            add(Key(KeyType.ENTER, width = 1.5f))
        }
    }

    /** Neighbouring keys on QWERTY, used by autocorrect to make "fat finger" typos cheap. */
    val qwertyRows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
}
