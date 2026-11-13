package com.persona.keyboard.core

import org.json.JSONObject

/** A reply "personality" shown as one of the AI cards. [instruction] is sent to the model. */
data class Persona(
    val id: String,
    val emoji: String,
    val name: String,
    val instruction: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("emoji", emoji).put("name", name).put("instruction", instruction)

    companion object {
        fun fromJson(o: JSONObject?): Persona? {
            o ?: return null
            val id = o.optString("id").ifEmpty { return null }
            val instruction = o.optString("instruction")
            val current = if (instruction == legacyInstructions[id]) defaults.firstOrNull { it.id == id }?.instruction else null
            return Persona(id, o.optString("emoji", "✨"), o.optString("name", id), current ?: instruction)
        }

        val defaults = listOf(
            Persona("pro", "💼", "Professional",
                "A capable colleague writing to a client or manager. Clear, confident and courteous; complete sentences and " +
                    "correct punctuation; gets to the point in the first line and states any ask or next step plainly. " +
                    "No slang, no emojis, no filler such as 'I hope this message finds you well'."),
            Persona("friendly", "😊", "Friendly",
                "Texting a good friend. Warm, relaxed and upbeat, with contractions and everyday words. Sounds spoken, " +
                    "not written. At most one emoji, and only where it feels natural."),
            Persona("funny", "😂", "Funny",
                "The witty friend in the group chat. Says the same thing with one clever twist: a playful exaggeration, " +
                    "a dry understatement or light self-mockery. The joke must come from this exact situation, never a stock " +
                    "pun. Kind, never mean. The message still has to do its job."),
            Persona("short", "✂️", "Short",
                "Ruthlessly brief. Only the core point, in the fewest natural words, ideally under 12. Drop greetings, " +
                    "softeners and anything the reader can infer. Still polite and complete."),
            Persona("polite", "🙏", "Polite",
                "Gracious and considerate. Softens requests ('could you', 'would you mind'), thanks or acknowledges the " +
                    "other person where it fits, and never sounds demanding or stiff."),
            Persona("flirty", "😉", "Flirty",
                "Charming and a little teasing, with easy confidence. Playful compliments and curiosity about the other " +
                    "person. Tasteful and light, never crude or needy. One emoji at most."),
            Persona("romantic", "❤️", "Romantic",
                "Tender and sincere, written to a partner. Affectionate and specific to what is being said rather than " +
                    "greeting-card lines. Heartfelt, not dramatic."),
            Persona("savage", "🔥", "Savage",
                "Unbothered, sharp and self-assured. Short, punchy lines with attitude and dry wit. Confident rather " +
                    "than cruel: no insults about looks, identity or family, no profanity."),
            Persona("hinglish", "🇮🇳", "Hinglish",
                "Everyday Hinglish exactly as Indian friends text: Hindi in Roman letters mixed naturally with English " +
                    "(yaar, acha, kya, hai, nahi, chal). Casual and warm. Never Devanagari script, never textbook Hindi."),
            Persona("formal", "📜", "Formal",
                "Suitable for an email or letter to a senior, an official or an institution. Respectful and precise, " +
                    "full sentences, no contractions, no emojis, measured and neutral in tone."),
            Persona("empathetic", "🤗", "Empathetic",
                "Leads with understanding. Acknowledges how the other person may feel before anything else, in gentle, " +
                    "reassuring and patient words. Supportive without lecturing or fixing."),
            Persona("hype", "🚀", "Excited",
                "Bursting with real enthusiasm, like sharing great news. Energetic, positive words, an exclamation mark " +
                    "or two and one or two fitting emojis. Never shouting in all caps."),
        )

        /** Instructions shipped before 1.2; saved copies are replaced by the current defaults. */
        private val legacyInstructions = mapOf(
            "pro" to "Clear, confident and professional. No slang, no emojis.",
            "friendly" to "Warm, casual and friendly, like texting a good friend. One emoji at most.",
            "funny" to "Witty and playful with a clever joke or light sarcasm. Keep it kind.",
            "short" to "As short as possible while keeping the meaning. Under 12 words.",
            "polite" to "Very polite, respectful and considerate.",
            "flirty" to "Charming, flirty and a little teasing, never crude.",
            "romantic" to "Sweet, affectionate and romantic.",
            "savage" to "Bold, confident and savage with attitude, but not offensive.",
            "hinglish" to "Casual Hinglish (Hindi words written in English letters mixed with English), like Indian friends text.",
            "formal" to "Formal and suitable for an email to a manager or official.",
            "empathetic" to "Caring, supportive and understanding.",
            "hype" to "Super energetic and enthusiastic with exclamation marks and emojis.",
        )
    }
}
