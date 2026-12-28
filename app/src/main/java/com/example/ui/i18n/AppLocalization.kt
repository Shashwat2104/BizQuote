package com.example.ui.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember

val LocalAppStrings = compositionLocalOf<AppStrings> { StringsEn }
val LocalAppLanguage = compositionLocalOf<AppLanguage> { AppLanguage.EN }

object AppLocalization {
    fun forLanguage(language: AppLanguage): AppStrings {
        return when (language) {
            AppLanguage.EN -> StringsEn
            AppLanguage.HI -> StringsHi
            AppLanguage.HINGLISH -> StringsHinglish
        }
    }

    fun forCode(code: String?): AppStrings {
        return forLanguage(AppLanguage.fromCode(code))
    }
}

@Composable
fun rememberAppStrings(language: AppLanguage): AppStrings {
    return remember(language) { AppLocalization.forLanguage(language) }
}
