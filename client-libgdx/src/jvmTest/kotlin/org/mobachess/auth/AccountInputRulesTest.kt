package org.mobachess.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountInputRulesTest {
    @Test fun passwordsAcceptEveryPrintableAsciiCharacter() {
        assertTrue(AccountInputRules.PASSWORD.accepts((' '..'~').joinToString("")))
        assertTrue(AccountInputRules.PASSWORD.accepts("  spaces and \"quotes\"\\!@#$%^&*()_+-={}[]:;'<>?,./|`~  "))
    }

    @Test fun credentialsRejectNonAsciiAndControlCharacters() {
        for (rules in AccountInputRules.entries) {
            for (character in listOf('Ж', 'ё', 'é', '中', '\u00a0', '\u200b', '\ud83d', '\ude00', '\n', '\r', '\t', '\u0000', '\u007f')) {
                assertFalse("$rules must reject U+${character.code.toString(16)}", rules.accepts(character))
                assertFalse(rules.accepts("valid${character}tail"))
            }
        }
    }

    @Test fun usernamesAndKeysFollowServerAlphabet() {
        assertTrue(AccountInputRules.USERNAME.accepts("AaZz_019"))
        assertTrue(AccountInputRules.RECOVERY_KEY.accepts("AaZz_019-"))
        for (character in " .-@") assertFalse(AccountInputRules.USERNAME.accepts(character))
        for (character in " .@") assertFalse(AccountInputRules.RECOVERY_KEY.accepts(character))
    }
}
