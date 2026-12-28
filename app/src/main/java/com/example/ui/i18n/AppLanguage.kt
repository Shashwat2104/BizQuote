package com.example.ui.i18n

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class AppLanguage(
    val code: String,
    val englishName: String,
    val nativeName: String,
    val locale: Locale
) {
    EN("en", "English", "English", Locale.ENGLISH),
    HI("hi", "Hindi", "हिन्दी", Locale("hi", "IN")),
    HINGLISH("hinglish", "Hinglish", "Hinglish", Locale("en", "IN"));

    companion object {
        fun fromCode(raw: String?): AppLanguage {
            val normalized = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
            return when (normalized) {
                "hi" -> HI
                "hinglish" -> HINGLISH
                "en" -> EN
                else -> EN
            }
        }
    }
}

object LocaleFormatters {
    private fun groupingLocale(language: AppLanguage): Locale {
        return if (language == AppLanguage.HI) {
            Locale("hi", "IN")
        } else {
            Locale("en", "IN")
        }
    }

    fun formatDate(
        millis: Long,
        language: AppLanguage,
        pattern: String = "dd MMM yyyy"
    ): String {
        return try {
            SimpleDateFormat(pattern, language.locale).format(Date(millis))
        } catch (_: IllegalArgumentException) {
            SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(Date(millis))
        }
    }

    fun formatNumber(value: Double, language: AppLanguage): String {
        val formatter = NumberFormat.getNumberInstance(groupingLocale(language)).apply {
            isGroupingUsed = true
            maximumFractionDigits = 2
        }
        return formatter.format(value)
    }

    fun formatCurrency(
        value: Double,
        language: AppLanguage,
        showDecimals: Boolean = true
    ): String {
        val digits = if (showDecimals) 2 else 0
        val formatter = NumberFormat.getNumberInstance(groupingLocale(language)).apply {
            isGroupingUsed = true
            minimumFractionDigits = digits
            maximumFractionDigits = digits
        }
        val formatted = formatter.format(abs(value))
        return if (value < 0.0) "-₹$formatted" else "₹$formatted"
    }
}
