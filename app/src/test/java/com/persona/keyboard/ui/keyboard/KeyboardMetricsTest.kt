package com.persona.keyboard.ui.keyboard

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.persona.keyboard.core.KeyboardSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardMetricsTest {
    private val defaults = KeyboardSettings()

    /** Share of the screen the keyboard covers, counting the system strip under it. */
    private fun share(m: KeyboardMetrics, screen: Dp, systemBottom: Dp) = (m.total + m.bottomPadding + systemBottom) / screen

    private fun rowHeight(m: KeyboardMetrics, s: KeyboardSettings) = m.keys / (if (s.numberRow) 5 else 4)

    @Test fun landscapePhoneLeavesTheAppMostOfTheScreen() {
        // A typical phone on its side: 411 dp tall, with Android 15's 53 dp strip under the keyboard.
        val m = keyboardMetrics(defaults, 411.dp, landscape = true, systemBottom = 53.dp)
        assertTrue("covers ${share(m, 411.dp, 53.dp)}", share(m, 411.dp, 53.dp) <= Dimens.LANDSCAPE_SHARE + 0.001f)
        assertTrue(rowHeight(m, defaults) >= Dimens.minLandscapeRow)
        assertEquals(0.dp, m.bottomPadding)
    }

    @Test fun shortScreensKeepKeysBigEnoughToHit() {
        // A large display size leaves only 345 dp; the number row adds a fifth row.
        val s = defaults.copy(numberRow = true)
        val m = keyboardMetrics(s, 345.dp, landscape = true, systemBottom = 53.dp)
        assertEquals(Dimens.minLandscapeRow.value, rowHeight(m, s).value, 0.01f)
    }

    @Test fun landscapeHeightSettingChangesOnlyLandscape() {
        val taller = defaults.copy(landscapeHeightScale = 1.2f)
        val land = keyboardMetrics(defaults, 411.dp, landscape = true, systemBottom = 53.dp)
        val landTaller = keyboardMetrics(taller, 411.dp, landscape = true, systemBottom = 53.dp)
        assertTrue(landTaller.keys > land.keys)
        assertEquals(
            keyboardMetrics(defaults, 914.dp, landscape = false, systemBottom = 48.dp),
            keyboardMetrics(taller, 914.dp, landscape = false, systemBottom = 48.dp),
        )
    }

    @Test fun portraitKeepsItsUsualSize() {
        val m = keyboardMetrics(defaults, 914.dp, landscape = false, systemBottom = 48.dp)
        assertEquals((Dimens.baseRow * 4).value, m.keys.value, 0.01f)
        assertEquals(defaults.bottomPaddingDp.dp, m.bottomPadding)
    }

    @Test fun tabletsDoNotGrowGiantKeys() {
        val m = keyboardMetrics(defaults, 800.dp, landscape = true, systemBottom = 48.dp)
        assertEquals((Dimens.landscapeRow * 4).value, m.keys.value, 0.01f)
    }
}
