package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The languages of the settings: the list holds Polish and English with their own names, and a stored
 * or system-given tag resolves to a listed language or to null, which means following the system.
 */
class AppLanguagesTest {

    @Test
    fun listHoldsPolishAndEnglishWithTheirOwnNames() {
        assertTrue("pl", AppLanguage("pl", "Polski") in AppLanguages.all)
        assertTrue("en", AppLanguage("en", "English") in AppLanguages.all)
    }

    @Test
    fun tagsAreUniqueAndLowerCase() {
        val tags = AppLanguages.all.map { it.tag }
        assertEquals(tags.size, tags.toSet().size)
        for (tag in tags) assertTrue(tag, tag == tag.lowercase() && tag.isNotBlank())
    }

    @Test
    fun everyListedTagResolvesToItsEntry() {
        for (language in AppLanguages.all) assertEquals(language, AppLanguages.resolve(language.tag))
    }

    @Test
    fun missingAndBlankTagsFollowTheSystem() {
        assertNull(AppLanguages.resolve(null))
        assertNull(AppLanguages.resolve(""))
        assertNull(AppLanguages.resolve("   "))
    }

    @Test
    fun unlistedLanguagesFollowTheSystem() {
        assertNull(AppLanguages.resolve("de"))
        assertNull(AppLanguages.resolve("de-DE"))
        assertNull(AppLanguages.resolve("und"))
        // A language whose code only starts like a listed one is a different language.
        assertNull(AppLanguages.resolve("plx"))
    }

    @Test
    fun regionsScriptsCaseAndUnderscoresMatchByLanguage() {
        val english = AppLanguages.resolve("en")
        val polish = AppLanguages.resolve("pl")
        assertEquals(english, AppLanguages.resolve("en-GB"))
        assertEquals(english, AppLanguages.resolve("EN-us"))
        assertEquals(english, AppLanguages.resolve("en_US"))
        assertEquals(english, AppLanguages.resolve("en-Latn-GB"))
        assertEquals(polish, AppLanguages.resolve("pl-PL"))
        assertEquals(polish, AppLanguages.resolve(" pl "))
    }
}
