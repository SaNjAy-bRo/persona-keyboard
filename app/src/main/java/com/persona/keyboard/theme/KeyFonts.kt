package com.persona.keyboard.theme

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.persona.keyboard.R
import com.persona.keyboard.core.KeyFont

val KeyFont.label: String get() = when (this) {
    KeyFont.SYSTEM -> "System"
    KeyFont.ROUNDED -> "Rounded"
    KeyFont.GEOMETRIC -> "Geometric"
    KeyFont.SOFT -> "Soft"
    KeyFont.READABLE -> "Readable"
    KeyFont.MONO -> "Mono"
    KeyFont.SERIF -> "Serif"
    KeyFont.HANDWRITTEN -> "Handwritten"
}

/** Bundled variable fonts (SIL Open Font License), one file per family covering every weight. */
@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int): FontFamily = FontFamily(
    listOf(300, 400, 500, 600, 700).map { w ->
        Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    }
)

private val cache = HashMap<KeyFont, FontFamily>()

val KeyFont.family: FontFamily get() = cache.getOrPut(this) {
    when (this) {
        KeyFont.SYSTEM -> FontFamily.Default
        KeyFont.ROUNDED -> variable(R.font.nunito)
        KeyFont.GEOMETRIC -> variable(R.font.outfit)
        KeyFont.SOFT -> variable(R.font.quicksand)
        KeyFont.READABLE -> variable(R.font.lexend)
        KeyFont.MONO -> variable(R.font.jetbrains_mono)
        KeyFont.SERIF -> FontFamily.Serif
        KeyFont.HANDWRITTEN -> variable(R.font.caveat)
    }
}

/** Handwritten faces run small; scale them up so key labels look the same size. */
val KeyFont.sizeScale: Float get() = if (this == KeyFont.HANDWRITTEN) 1.22f else 1f
