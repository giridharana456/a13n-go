package com.saurlax.a13ngo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NixWakeWordTest {
    private val phrase = "hey nix"

    @Test fun exactPhrase() {
        assertEquals("", NixWakeWord.match(phrase, "Hey Nix"))
        assertEquals("", NixWakeWord.match(phrase, "hey nix."))
    }

    @Test fun keepsTheCommand() {
        assertEquals("whats the time", NixWakeWord.match(phrase, "Hey Nix, what's the time"))
        assertEquals("open the clock", NixWakeWord.match(phrase, "hey nix open the clock"))
    }

    @Test fun midSentence() {
        assertEquals("what time is it", NixWakeWord.match(phrase, "Ok hey Nix what time is it"))
    }

    @Test fun oneMisheardLetter() {
        assertEquals("call mom", NixWakeWord.match(phrase, "Hey Nixx call mom"))
        // Two edits away is another word, not the name.
        assertNull(NixWakeWord.match(phrase, "Hey Nick call mom"))
        assertNull(NixWakeWord.match(phrase, "hey knox"))
        assertNull(NixWakeWord.match(phrase, "they nix"))
    }

    @Test fun mustStartAWord() {
        assertNull(NixWakeWord.match(phrase, "hey nixed"))
    }

    @Test fun otherSpeech() {
        assertNull(NixWakeWord.match(phrase, ""))
        assertNull(NixWakeWord.match(phrase, "open the clock"))
    }

    @Test fun phraseWithoutSpaces() {
        assertEquals("時計を開いて", NixWakeWord.match("ヘイニックス", "ヘイニックス、時計を開いて"))
        assertNull(NixWakeWord.match("ヘイニックス", "時計を開いて"))
    }
}
