package com.example.utils

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale

data class LanguageOption(
    val code: String,
    val displayName: String,
    val nativeName: String
)

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private class LocalizedContextWrapper(
    base: Context,
    private val localizedConfigContext: Context
) : ContextWrapper(base) {
    override fun getResources(): Resources = localizedConfigContext.resources
    override fun getAssets(): AssetManager = localizedConfigContext.resources.assets
    override fun createConfigurationContext(overrideConfiguration: Configuration): Context =
        localizedConfigContext.createConfigurationContext(overrideConfiguration)
}

object LocaleHelper {

    val supportedLanguages = listOf(
        LanguageOption("en", "English", "English"),
        LanguageOption("bn", "Bangla", "বাংলা"),
        LanguageOption("hi", "Hindi", "हिन्दी"),
        LanguageOption("ar", "Arabic", "العربية"),
        LanguageOption("es", "Spanish", "Español"),
        LanguageOption("fr", "French", "Français"),
        LanguageOption("pt", "Portuguese", "Português"),
        LanguageOption("de", "German", "Deutsch"),
        LanguageOption("ru", "Russian", "Русский"),
        LanguageOption("ja", "Japanese", "日本語"),
        LanguageOption("ko", "Korean", "한국어"),
        LanguageOption("zh", "Chinese", "中文"),
        LanguageOption("in", "Indonesian", "Bahasa Indonesia")
    )

    private const val LOCALE_PREFS_NAME = "towatch_locale_prefs"
    private const val KEY_LANGUAGE_CODE = "app_language"

    fun persistLanguageCode(context: Context, languageCode: String) {
        runCatching {
            val safe = supportedLanguages.firstOrNull { it.code == languageCode }?.code ?: "en"
            context.applicationContext
                .getSharedPreferences(LOCALE_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LANGUAGE_CODE, safe)
                .apply()
        }
    }

    fun readPersistedLanguageCode(context: Context): String {
        return runCatching {
            val saved = context
                .getSharedPreferences(LOCALE_PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_LANGUAGE_CODE, null)
            supportedLanguages.firstOrNull { it.code == saved }?.code ?: "en"
        }.getOrDefault("en")
    }

    fun buildLocalizedConfiguration(
        baseConfiguration: Configuration,
        languageCode: String
    ): Configuration {
        val locale = resolveLocale(languageCode)
        val config = Configuration(baseConfiguration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocales(LocaleList(locale))
        }
        return config
    }

    fun applyLanguage(
        context: Context,
        languageCode: String,
        baseConfiguration: Configuration? = null
    ): Context {
        val locale = resolveLocale(languageCode)
        Locale.setDefault(locale)

        val config = buildLocalizedConfiguration(
            baseConfiguration ?: context.resources.configuration,
            languageCode
        )
        val configContext = context.createConfigurationContext(config)
        return LocalizedContextWrapper(context, configContext)
    }

    fun syncSystemLocale(context: Context, languageCode: String) {
        persistLanguageCode(context, languageCode)
        val locale = resolveLocale(languageCode)
        Locale.setDefault(locale)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val localeManager = context.getSystemService(LocaleManager::class.java)
                val targetList = LocaleList(locale)
                if (localeManager != null && localeManager.applicationLocales != targetList) {
                    localeManager.applicationLocales = targetList
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun resolveLocale(languageCode: String): Locale {
        return when (languageCode) {
            "zh" -> Locale.SIMPLIFIED_CHINESE
            "in" -> Locale.Builder().setLanguage("in").setRegion("ID").build()
            else -> Locale.forLanguageTag(languageCode)
        }
    }

    fun getLanguageDisplayName(code: String): String {
        return supportedLanguages.find { it.code == code }?.let { "${it.displayName} (${it.nativeName})" } ?: "English"
    }

    fun computeSafePipAspectRatio(width: Int, height: Int): Float {
        return if (width > 0 && height > 0) {
            (width.toFloat() / height.toFloat()).coerceIn(0.42f, 2.38f)
        } else {
            16f / 9f
        }
    }
}


