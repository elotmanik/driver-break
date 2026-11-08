package com.elotmanik.driverbreak.driver.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceAnswerParserTest {

    private val parser = VoiceAnswerParser()

    @Test
    fun yesAndItsNaturalVariantsAccept() {
        listOf(
            "oui", "Oui.", "OUI !", "ouais", "Ouais vas-y", "oui merci", "d'accord", "D’accord",
            "ok", "OK on y va", "bien sûr", "carrément", "allons-y", "volontiers",
        ).forEach { assertEquals(it, OfferAnswer.ACCEPT, parser.parse(it)) }
    }

    @Test
    fun noAndItsNaturalVariantsDecline() {
        listOf(
            "non", "Non.", "non merci", "Non, merci !", "nan", "pas maintenant", "pas aujourd’hui",
            "je veux pas", "laisse tomber", "plus tard", "une autre fois",
        ).forEach { assertEquals(it, OfferAnswer.DECLINE, parser.parse(it)) }
    }

    @Test
    fun aSentenceWithBothYesAndNoIsNotAnAnswer() {
        assertNull(parser.parse("oui non"))
        assertNull(parser.parse("oui mais pas maintenant"))
    }

    @Test
    fun unrelatedWordsAreNotAnAnswer() {
        listOf("", "  ", "merci", "bonjour", "c'est où", "ouille", "nonante").forEach {
            assertNull(it, parser.parse(it))
        }
    }

    @Test
    fun theFirstClearCandidateWins() {
        assertEquals(OfferAnswer.ACCEPT, parser.parse(listOf("bonjour", "oui", "non")))
        assertEquals(OfferAnswer.DECLINE, parser.parse(listOf("non merci", "oui merci")))
        assertNull(parser.parse(emptyList<String>()))
    }
}
