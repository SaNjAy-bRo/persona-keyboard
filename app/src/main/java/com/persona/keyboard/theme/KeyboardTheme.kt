package com.persona.keyboard.theme

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.persona.keyboard.core.KeyboardSettings
import com.persona.keyboard.core.ThemeMode

data class KeyboardTheme(
    val id: String,
    val name: String,
    val isDark: Boolean,
    val background: Color,
    val key: Color,
    val specialKey: Color,
    val text: Color,
    val accent: Color,
    val gradient: List<Color>? = null,
) {
    /** Whichever of near-black or white reads better on the accent. */
    val accentText: Color get() = if (contrast(INK, accent) >= contrast(Color.White, accent)) INK else Color.White
    val subText: Color get() = text.copy(alpha = if (isDark) 0.62f else 0.58f)
    val keyPressed: Color get() = text.copy(alpha = if (isDark) 0.20f else 0.12f).compositeOver(key)
    val panel: Color get() = text.copy(alpha = if (isDark) 0.07f else 0.05f).compositeOver(background)
    val popup: Color get() = if (isDark) lerp(key, text, 0.08f) else Color.White
    val divider: Color get() = text.copy(alpha = if (isDark) 0.12f else 0.10f)
    val shadow: Color get() = Color.Black.copy(alpha = if (isDark) 0.40f else 0.13f)
    val border: Color get() = text.copy(alpha = if (isDark) 0.18f else 0.16f)
    val danger: Color get() = if (isDark) Color(0xFFFF6B81) else Color(0xFFE5304F)

    /** A Material 3 colour scheme in the same palette, so the settings app matches the keyboard. */
    fun toColorScheme(): ColorScheme {
        val onSurfaceVariant = subText.compositeOver(background)
        val outline = text.copy(alpha = 0.38f).compositeOver(background)
        val outlineVariant = divider.compositeOver(background)
        val container = accent.copy(alpha = if (isDark) 0.28f else 0.16f).compositeOver(background)
        val base = if (isDark) darkColorScheme() else lightColorScheme()
        val surfaceBase = if (isDark) background else lerp(background, Color.White, 0.55f)
        val raised = if (isDark) lerp(background, key, 0.55f) else lerp(background, Color.White, 0.85f)
        return base.copy(
            primary = accent, onPrimary = accentText,
            primaryContainer = container, onPrimaryContainer = text,
            secondary = accent, onSecondary = accentText,
            secondaryContainer = container, onSecondaryContainer = text,
            tertiary = accent, onTertiary = accentText,
            background = surfaceBase, onBackground = text,
            surface = surfaceBase, onSurface = text,
            surfaceVariant = raised, onSurfaceVariant = onSurfaceVariant,
            surfaceContainerLowest = surfaceBase,
            surfaceContainerLow = lerp(surfaceBase, raised, 0.5f),
            surfaceContainer = raised,
            surfaceContainerHigh = lerp(raised, text, 0.04f),
            surfaceContainerHighest = lerp(raised, text, 0.08f),
            surfaceBright = raised, surfaceDim = surfaceBase,
            inverseSurface = text, inverseOnSurface = background,
            outline = outline, outlineVariant = outlineVariant,
        )
    }

    companion object {
        private val INK = Color(0xFF111114)

        /** WCAG contrast ratio; [bg] is treated as opaque. */
        fun contrast(fg: Color, bg: Color): Double =
            ColorUtils.calculateContrast(fg.toArgb(), bg.copy(alpha = 1f).toArgb())

        const val MATERIAL_YOU = "material_you"
        const val CUSTOM = "custom"

        val palettes = listOf(
            Palette("graphite", "Graphite", 225f, 0.10f, 217f, 0.70f),
            Palette("indigo", "Indigo", 240f, 0.32f, 248f, 0.82f),
            Palette("ocean", "Ocean", 205f, 0.42f, 196f, 0.88f),
            Palette("mint", "Mint", 168f, 0.30f, 166f, 0.66f),
            Palette("forest", "Forest", 140f, 0.24f, 142f, 0.52f),
            Palette("sand", "Sand", 38f, 0.32f, 28f, 0.78f),
            Palette("sunset", "Sunset", 14f, 0.38f, 16f, 0.88f),
            Palette("rose", "Rose", 340f, 0.36f, 338f, 0.74f),
            Palette("berry", "Berry", 300f, 0.24f, 292f, 0.58f),
            Palette("lavender", "Lavender", 262f, 0.36f, 262f, 0.68f),
            Palette("mocha", "Mocha", 24f, 0.20f, 28f, 0.48f),
            Palette("mono", "Mono", 0f, 0f, 0f, 0f),
        )

        fun isDark(settings: KeyboardSettings, context: Context): Boolean = when (settings.themeMode) {
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
            ThemeMode.SYSTEM -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        }

        fun resolve(settings: KeyboardSettings, context: Context): KeyboardTheme {
            val dark = isDark(settings, context)
            return when (settings.themeId) {
                CUSTOM -> {
                    val bg = Color(settings.customBackground)
                    KeyboardTheme(
                        CUSTOM, "Custom", bg.luminance() < 0.4f, bg, Color(settings.customKey),
                        Color(settings.customSpecialKey), Color(settings.customText), Color(settings.customAccent),
                    )
                }
                MATERIAL_YOU -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val cs = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                    KeyboardTheme(
                        MATERIAL_YOU, "Material You", dark,
                        background = if (dark && settings.pureBlack) Color.Black else cs.surfaceContainer,
                        key = if (dark) cs.surfaceContainerHighest else cs.surfaceBright,
                        specialKey = if (dark) cs.surfaceContainerHigh else cs.secondaryContainer,
                        text = cs.onSurface, accent = cs.primary,
                    ).withGradient(settings.gradientBackground)
                } else build(palettes.first(), dark, settings)
                else -> build(palettes.firstOrNull { it.id == settings.themeId } ?: palettes.first(), dark, settings)
            }
        }

        fun build(p: Palette, dark: Boolean, settings: KeyboardSettings): KeyboardTheme =
            build(p, dark, settings.pureBlack).withGradient(settings.gradientBackground)

        /** Fixed lightness steps per role keep contrast identical across palettes. */
        fun build(p: Palette, dark: Boolean, pureBlack: Boolean = false): KeyboardTheme {
            fun hsl(h: Float, s: Float, l: Float) = Color(ColorUtils.HSLToColor(floatArrayOf((h + 360f) % 360f, s.coerceIn(0f, 1f), l)))
            val h = p.hue
            val t = p.tint
            /** Step the accent's lightness until it stands out from the background (greens and cyans need darker tones). */
            fun accent(bg: Color): Color {
                if (p.accentSat == 0f) return hsl(0f, 0f, if (dark) 0.92f else 0.13f)
                val sat = if (dark) p.accentSat * 0.85f else p.accentSat
                var l = if (dark) 0.70f else 0.50f
                repeat(25) {
                    val c = hsl(p.accentHue, sat, l)
                    if (contrast(c, bg) >= if (dark) 5.0 else 3.8) return c
                    l += if (dark) 0.02f else -0.02f
                }
                return hsl(p.accentHue, sat, l)
            }
            return if (dark) {
                val bg = if (pureBlack) Color.Black else hsl(h, t * 0.75f, 0.085f)
                KeyboardTheme(
                    p.id, p.name, true,
                    background = bg,
                    key = hsl(h, t * 0.5f, if (pureBlack) 0.135f else 0.195f),
                    specialKey = hsl(h, t * 0.55f, if (pureBlack) 0.085f else 0.14f),
                    text = hsl(h, t * 0.35f, 0.93f),
                    accent = accent(bg),
                )
            } else {
                val bg = hsl(h, t * 0.85f, 0.905f)
                KeyboardTheme(
                    p.id, p.name, false,
                    background = bg,
                    key = hsl(h, t * 0.5f, 0.992f),
                    specialKey = hsl(h, t * 0.8f, 0.83f),
                    text = hsl(h, t * 0.55f, 0.13f),
                    accent = accent(bg),
                )
            }
        }

        private fun KeyboardTheme.withGradient(on: Boolean): KeyboardTheme {
            if (!on) return this
            val other = lerp(background, accent, if (isDark) 0.16f else 0.18f)
            return copy(gradient = listOf(background, other))
        }
    }
}

data class Palette(
    val id: String,
    val name: String,
    /** Hue of the neutral surfaces. */
    val hue: Float,
    /** How strongly the surfaces are tinted by [hue] (0 = pure grey). */
    val tint: Float,
    val accentHue: Float,
    val accentSat: Float,
)
