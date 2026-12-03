package com.example.spheresweeper.ui

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import com.example.spheresweeper.data.GamePreferences
import com.example.spheresweeper.logic.AppLanguage
import com.example.spheresweeper.logic.AppLanguages
import java.util.Locale

/**
 * The app language the player chose ([AppLanguages]), or none to follow the system.
 *
 * Android 13 and newer keep the choice in the system's per-app language setting ([LocaleManager]), so
 * the system settings show it and can change it, and the system recreates the activity when it
 * changes. There the system is the only place that holds the choice. Older versions keep it in
 * [GamePreferences.Language], and the activity puts its language into its own context
 * ([wrap] in `attachBaseContext`) and is recreated after a change.
 */
internal object AppLocale {

    /** The chosen language, or null when the app follows the system or the choice is not offered any more. */
    fun chosen(context: Context): AppLanguage? {
        val tag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            platformLocales(context).takeUnless { it.isEmpty() }?.get(0)?.toLanguageTag()
        } else {
            GamePreferences.Language.read(context)
        }
        return AppLanguages.resolve(tag)
    }

    /**
     * Makes [language] the app language, null to follow the system, and recreates [activity] to show
     * it; does nothing when it already is the chosen one.
     */
    fun choose(activity: Activity, language: AppLanguage?) {
        if (language == chosen(activity)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // The system stores the choice and recreates the activity itself.
            setPlatformLocales(activity, language)
        } else {
            GamePreferences.Language.write(activity, language?.tag)
            activity.recreate()
        }
    }

    /**
     * On Android 13 and newer, moves a choice stored by an older Android version (before a system update)
     * into the system setting, once; the system then recreates the activity in that language. Call it
     * at the start of `onCreate`.
     */
    fun handOverStoredChoice(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val stored = GamePreferences.Language.read(activity) ?: return
        GamePreferences.Language.write(activity, null)
        val language = AppLanguages.resolve(stored) ?: return
        if (platformLocales(activity).isEmpty()) setPlatformLocales(activity, language)
    }

    /**
     * Context for `attachBaseContext` of the activity: before Android 13 [base] with the chosen
     * language's configuration, so the activity's resources and Compose's configuration use it; [base]
     * itself when the app follows the system and on Android 13 and newer, where the system applies the
     * language. Before Android 13 it also sets the default [Locale] of the process to the language
     * shown, so text formatted without an explicit locale matches the screens.
     */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val language = AppLanguages.resolve(GamePreferences.Language.read(base))
        if (language == null) {
            Locale.setDefault(Resources.getSystem().configuration.locales.get(0))
            return base
        }
        val locale = Locale.forLanguageTag(language.tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun platformLocales(context: Context): LocaleList =
        context.getSystemService(LocaleManager::class.java).applicationLocales

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun setPlatformLocales(context: Context, language: AppLanguage?) {
        val locales = if (language == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(language.tag)
        context.getSystemService(LocaleManager::class.java).applicationLocales = locales
    }
}
