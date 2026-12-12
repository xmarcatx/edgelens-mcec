package it.uniroma1.edgelens.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

val EdgeBlue = Color(0xFF1E5AA8)
val TierDevice = Color(0xFF2E7D32)
val TierEdge = Color(0xFFEF6C00)
val TierCloud = Color(0xFF1565C0)

@Composable
fun EdgeLensTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(LocalContext.current) else dynamicLightColorScheme(LocalContext.current)
        dark -> darkColorScheme(primary = EdgeBlue)
        else -> lightColorScheme(primary = EdgeBlue)
    }
    MaterialTheme(colorScheme = colors, content = content)
}
