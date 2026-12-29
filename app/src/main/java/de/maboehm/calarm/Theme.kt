package de.maboehm.calarm

import android.app.UiModeManager
import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext

private val nightModes = listOf(UiModeManager.MODE_NIGHT_AUTO, UiModeManager.MODE_NIGHT_NO, UiModeManager.MODE_NIGHT_YES)

/**
 * Android applies this to every screen of the app, including the ringing one. It is supposed to remember it
 * but can lose it in a reboot, so this is called again on every start.
 */
fun applyTheme(ctx: Context, theme: Int) =
    ctx.getSystemService(UiModeManager::class.java).setApplicationNightMode(nightModes[theme])

/** Black or white, whichever reads better. Below this luminance white wins; either way the contrast is at least 4.5:1. */
fun textOn(background: Color) = if (background.luminance() > 0.179f) Color.Black else Color.White

@Composable
fun CalarmTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    MaterialTheme(if (isSystemInDarkTheme()) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx), content = content)
}
