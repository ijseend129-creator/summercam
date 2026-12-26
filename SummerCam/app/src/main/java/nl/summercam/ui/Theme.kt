package nl.summercam.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Ink = Color(0xFF3A1C4A)
val Sun = Color(0xFFFF8A1F)
val Pink = Color(0xFFFF4F8B)
val Sea = Color(0xFF0AA6B8)
val Paper = Color(0xFFFFFAF0)

val Sky = Brush.verticalGradient(listOf(Color(0xFF35C3E8), Color(0xFFFFE29A), Color(0xFFFF9A5C), Color(0xFFFF5F8F)))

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

@Composable
fun TopBar(title: String, onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
        Pill("Home", color = Pink, onClick = onClose)
    }
}
