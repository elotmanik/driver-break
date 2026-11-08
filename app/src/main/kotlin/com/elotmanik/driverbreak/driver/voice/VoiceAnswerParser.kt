package com.elotmanik.driverbreak.driver.voice

import java.text.Normalizer
import java.util.Locale

/**
 * The phrases that count as yes or no, compared after [normalize]: lower case,
 * no accents, punctuation and apostrophes as spaces.
 *
 * This is the recognizer's grammar, not text shown to the driver, so it lives
 * in code next to the parser. Another language gets its own vocabulary.
 */
class AnswerVocabulary(yes: List<String>, no: List<String>) {
    val yes: List<List<String>> = yes.map(::tokens)
    val no: List<List<String>> = no.map(::tokens)

    companion object {
        val FRENCH = AnswerVocabulary(
            yes = listOf(
                "oui", "ouais", "ouai", "ouaip", "ouep", "ouip", "yes", "ok", "okay", "d'accord", "dac",
                "vas-y", "allons-y", "on y va", "j'y vais", "volontiers", "carrément", "bien sûr",
                "avec plaisir", "c'est parti", "go", "allez", "parfait", "super",
            ),
            no = listOf(
                "non", "nan", "no", "nope", "pas maintenant", "pas aujourd'hui", "pas la peine",
                "pas envie", "veux pas", "laisse tomber", "une autre fois", "plus tard", "jamais",
                "sans façon",
            ),
        )
    }
}

/**
 * Turns what the recognizer heard into an answer. "oui", "ouais" and "non merci"
 * work, and a sentence holding both a yes and a no is not taken as an answer.
 */
class VoiceAnswerParser(private val vocabulary: AnswerVocabulary = AnswerVocabulary.FRENCH) {

    /** The answer from the first candidate that is clearly yes or no, or null. */
    fun parse(candidates: List<String>): OfferAnswer? = candidates.firstNotNullOfOrNull(::parse)

    fun parse(utterance: String): OfferAnswer? {
        val words = tokens(utterance)
        if (words.isEmpty()) return null
        val saysYes = vocabulary.yes.any { words.containsPhrase(it) }
        val saysNo = vocabulary.no.any { words.containsPhrase(it) }
        return when {
            saysYes && !saysNo -> OfferAnswer.ACCEPT
            saysNo && !saysYes -> OfferAnswer.DECLINE
            else -> null
        }
    }
}

private fun List<String>.containsPhrase(phrase: List<String>): Boolean =
    phrase.isNotEmpty() && windowed(phrase.size).any { it == phrase }

private val DIACRITICS = Regex("\\p{Mn}+")
private val NON_LETTERS = Regex("[^a-z0-9]+")

internal fun normalize(text: String): String =
    Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(DIACRITICS, "")
        .replace(NON_LETTERS, " ")
        .trim()

internal fun tokens(text: String): List<String> =
    normalize(text).split(' ').filter { it.isNotEmpty() }
