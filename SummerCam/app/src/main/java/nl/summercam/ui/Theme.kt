package nl.summercam.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Ink = Color(0xFF3A1C4A)
val Sun = Color(0xFFFF8A1F)
val Pink = Color(0xFFFF4F8B)
val Sea = Color(0xFF0AA6B8)
val Paper = Color(0xFFFFFAF0)


@Composable
fun SummerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Sun, onPrimary = Color.White, secondary = Sea,
            background = Paper, onBackground = Ink, surface = Paper, onSurface = Ink
        ),
        content = content
    )
}

/** Glimmende Y2K-knop. */
@Composable
fun Pill(text: String, modifier: Modifier = Modifier, color: Color = Sun, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(
        text,
        modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(color.copy(alpha = .7f), color)))
            .border(2.dp, Color.White, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp
    )
}
