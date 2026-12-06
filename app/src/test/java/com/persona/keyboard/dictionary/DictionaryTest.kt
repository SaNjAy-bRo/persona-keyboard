package com.persona.keyboard.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DictionaryTest {
    companion object {
        private lateinit var dict: Dictionary

        @BeforeClass @JvmStatic
        fun setUp() {
            val tmp = Files.createTempDirectory("dict").toFile()
            dict = Dictionary({ File("src/main/assets/words_en.tsv").inputStream() }, { tmp }, { File("src/main/assets/typos_en.tsv").inputStream() })
            dict.load()
        }
    }

    private fun corrected(typed: String) = dict.suggest(typed, allowAutocorrect = true).autocorrect

    @Test fun commonTyposAreCorrected() {
        val cases = mapOf(
            "teh" to "the", "recieve" to "receive", "becuase" to "because", "wierd" to "weird",
            "helo" to "hello", "thnaks" to "thanks", "tommorow" to "tomorrow", "definately" to "definitely",
            "realy" to "really", "goign" to "going", "freind" to "friend", "beleive" to "believe",
            "seperate" to "separate", "untill" to "until", "wich" to "which", "jsut" to "just",
            "abuot" to "about", "knwo" to "know", "pleas" to "please", "becasue" to "because",
            "waht" to "what", "adn" to "and", "taht" to "that", "yuo" to "you", "ot" to "to",
            "hwo" to "how", "whre" to "where", "thsi" to "this", "agian" to "again", "alot" to "a lot",
            "beutiful" to "beautiful", "happend" to "happened", "probaly" to "probably", "tonite" to "tonight",
            "thier" to "their", "wanna" to null, "gonna" to null, "lol" to null, "okay" to null, "haha" to null,
        )
        val failures = cases.filter { (typo, want) -> corrected(typo) != want }
            .map { (typo, want) -> "$typo -> ${corrected(typo)} (wanted $want)" }
        println("typos: ${cases.size - failures.size}/${cases.size} correct")
        failures.forEach(::println)
        assertTrue("Wrong corrections:\n" + failures.joinToString("\n"), failures.size <= 1)
    }

    @Test fun neighbouringKeyTyposAreCorrected() {
        // One letter replaced by an adjacent QWERTY key.
        assertEquals("hello", corrected("hwllo"))
        assertEquals("good", corrected("giod"))
        assertEquals("work", corrected("wotk"))
    }

    @Test fun contractionsGetApostrophes() {
        assertEquals("don't", corrected("dont"))
        assertEquals("I'm", corrected("im"))
        assertEquals("can't", corrected("cant"))
        assertEquals("Didn't", corrected("Didnt"))
        assertEquals("I", corrected("i"))
        assertEquals("I'm", corrected("i'm"))
        assertNull(corrected("I"))
    }

    @Test fun realWordsAreLeftAlone() {
        listOf("the", "hello", "keyboard", "awesome", "their", "there", "its", "well", "ill").forEach {
            assertNull("'$it' should not be corrected", corrected(it))
        }
    }

    @Test fun caseIsPreserved() {
        assertEquals("The", corrected("Teh"))
        assertEquals("THE", corrected("TEH"))
    }

    @Test fun completionsAreOffered() {
        val words = dict.suggest("tomo", allowAutocorrect = true).words
        assertTrue(words.toString(), words.any { it == "tomorrow" })
    }

    @Test fun undoneCorrectionIsLearned() {
        assertTrue(corrected("sanjayy") != null || !dict.isKnown("sanjayy"))
        dict.addWord("sanjayy")
        assertTrue(dict.isKnown("sanjayy"))
        assertNull(corrected("sanjayy"))
    }

    @Test fun nextWordPredictionLearnsFromUse() {
        repeat(3) { dict.onWordCommitted("morning", "good") }
        assertEquals("morning", dict.predictNext("good").first())
    }

    @Test fun suggestIsFast() {
        val words = listOf("teh", "recieve", "becuase", "keybaord", "tommorow", "definately", "accomodate", "occured")
        dict.suggest("warmup", true)
        val start = System.nanoTime()
        repeat(10) { words.forEach { dict.suggest(it, true) } }
        val perCallMs = (System.nanoTime() - start) / 1e6 / (10 * words.size)
        println("suggest(): %.2f ms per call".format(perCallMs))
        assertTrue("too slow: $perCallMs ms", perCallMs < 25)
    }

    @Test fun chatWordsAndNamesAreLeftAlone() {
        val keep = "nahi haan acha theek yaar kaise bahut kuch liye woh thx pls idk wth kk sooo yesss hii lol haha " +
            "wifi gr8 b4 mp3 user1 iPhone tmrw bro gonna hmm"
        val wrong = keep.split(" ").mapNotNull { w -> dict.suggest(w, true).autocorrect?.let { "$w -> $it" } }
        assertTrue("Changed: $wrong", wrong.isEmpty())
    }

    @Test fun properNounsAreCapitalised() {
        assertEquals("Monday", dict.suggest("monday", true).autocorrect)
        assertEquals("WhatsApp", dict.suggest("whatsapp", true).autocorrect)
        assertEquals(null, dict.suggest("may", true).autocorrect)
    }

    @Test fun listedMisspellingsAreCorrected() {
        for ((typo, want) in listOf("definately" to "definitely", "recieve" to "receive", "wont" to "won't", "hasnt" to "hasn't", "becau" to "because")) {
            assertEquals(typo, want, dict.suggest(typo, true).autocorrect)
        }
        assertTrue("it's" in dict.suggest("its", true).words)
    }

    @Test fun namesAreRememberedWithTheirCapitals() {
        // A new name typed mid-sentence twice is learned with its capital and offered that way.
        dict.onWordCommitted("Zorvikan", "with", midSentence = true)
        dict.onWordCommitted("Zorvikan", "and", midSentence = true)
        assertTrue(dict.isKnown("zorvikan"))
        assertEquals("Zorvikan", corrected("zorvikan"))
        assertTrue(dict.suggest("zorvi", allowAutocorrect = true).words.contains("Zorvikan"))
    }

    @Test fun capitalisedOnPurposeIsLeftAlone() {
        // Shift pressed by the user on an unknown word in mid-sentence: a name, not a typo.
        assertNull(dict.suggest("Kavrish", allowAutocorrect = true, capitalisedOnPurpose = true).autocorrect)
        // A real typo at the start of a sentence is still fixed.
        assertEquals("This", dict.suggest("Thsi", allowAutocorrect = true).autocorrect)
    }

    @Test fun aCapitalisedNameIsLearnedOnFirstUse() {
        dict.onWordCommitted("Tanvisha", "with", midSentence = true)
        assertTrue(dict.isKnown("tanvisha"))
        assertEquals("Tanvisha", corrected("tanvisha"))
    }

    @Test fun contactNamesAreImportedButCommonWordsStayWords() {
        val added = dict.importNames(listOf("Prathik Venkatesh", "Rose Miller"))
        assertTrue(added >= 2)
        assertTrue(dict.isLearned("prathik"))
        assertTrue(!dict.isLearned("rose")) // an ordinary English word, not turned into a name
    }

    @Test fun learnedWordsSurviveASaveAndReload() {
        val dir = Files.createTempDirectory("dict2").toFile()
        val a = Dictionary({ File("src/main/assets/words_en.tsv").inputStream() }, { dir })
        a.load()
        a.addUserWord("Zuvara")
        a.save()
        val b = Dictionary({ File("src/main/assets/words_en.tsv").inputStream() }, { dir })
        b.load()
        val w = b.learnedWords().first { it.word == "zuvara" }
        assertEquals("Zuvara", w.display)
        assertEquals(0, w.daysAgo)
    }
}
