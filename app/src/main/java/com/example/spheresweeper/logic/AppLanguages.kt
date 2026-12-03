package com.example.spheresweeper.logic

/**
 * A language the app is translated into: its BCP 47 [tag], matching a `res/values-<tag>/` folder (Polish,
 * the default, lives in `res/values/`), and its [endonym], the name in the language itself, which the
 * settings show the same way in every app language.
 */
data class AppLanguage(val tag: String, val endonym: String)

/**
 * Languages the player can choose in the settings, in the order shown there, after the choice that
 * follows the system. Adding a language takes a `res/values-<tag>/` folder with every string, one entry
 * here and one `<locale>` line in `res/xml/locales_config.xml`.
 */
object AppLanguages {

    val all: List<AppLanguage> = listOf(
        AppLanguage("pl", "Polski"),
        AppLanguage("en", "English"),
    )

    /**
     * The supported language [tag] stands for, or null for null, blank text and languages not in [all],
     * so a stored or system-given tag the app no longer offers falls back to following the system. A
     * tag with a region or script, such as "en-GB", matches by its language part when no entry has the
     * whole tag; letter case does not matter, and "_" counts as "-".
     */
    fun resolve(tag: String?): AppLanguage? {
        val normalized = tag?.trim()?.replace('_', '-')?.lowercase()
        if (normalized.isNullOrEmpty()) return null
        all.firstOrNull { it.tag.lowercase() == normalized }?.let { return it }
        val language = normalized.substringBefore('-')
        return all.firstOrNull { it.tag.lowercase() == language }
    }
}
