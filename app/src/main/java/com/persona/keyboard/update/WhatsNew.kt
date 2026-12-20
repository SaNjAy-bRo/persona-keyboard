package com.persona.keyboard.update

/**
 * What this version brings, shown once in the "updated" notice. It lives in the app rather than the update feed so
 * that it shows even after updating from versions that never read the feed's notes. Rewrite it for every release.
 */
object WhatsNew {
    const val SUMMARY = "A roomier landscape keyboard, clearer dark mode and update notices."

    const val DETAILS =
        "• Sideways, the keyboard keeps to just over half the screen, so the app stays visible.\n" +
            "• Keys never get crunched: the number row and large font or display sizes still fit.\n" +
            "• Landscape has its own height and padding in Settings → Layout.\n" +
            "• Every setting reads clearly in dark mode."
}
