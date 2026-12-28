package nl.summercam.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Plaats iets op vaste coördinaten van de camerabehuizing. */
fun Modifier.at(x: Int, y: Int, w: Int, h: Int) = offset(x.dp, y.dp).size(w.dp, h.dp)

val Chrome = listOf(Color(0xFFF4F5F8), Color(0xFFA7ABB6), Color(0xFFD9DBE2), Color(0xFF7C808B))
val Plastic = listOf(Color(0xFF55585F), Color(0xFF26282D), Color(0xFF17181B))
val RedButton = listOf(Color(0xFFFF6A6A), Color(0xFFD0142C), Color(0xFF7D0716))

/** Een knop die er ingedrukt uitziet en even tikt. */
@Composable
fun HwButton(
    name: String,
    modifier: Modifier,
    colors: List<Color> = Plastic,
    shape: Shape = CircleShape,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val view = LocalView.current
    Box(
        modifier
            .offset(y = if (pressed) 1.5.dp else 0.dp)
            .shadow(if (pressed) 1.dp else 5.dp, shape)
            .clip(shape)
            .background(Brush.verticalGradient(if (pressed) colors.reversed() else colors))
            .border(1.dp, Color(0x66FFFFFF), shape)
            .semantics { contentDescription = name }
            .clickable(interactionSource = source, indication = null) {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClick()
            },
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
fun Print(text: String, modifier: Modifier = Modifier, size: Int = 11, color: Color = Color(0xFFD5D7DD)) {
    Text(text, modifier, color = color, fontSize = size.sp, fontWeight = FontWeight.Bold, maxLines = 1)
}
