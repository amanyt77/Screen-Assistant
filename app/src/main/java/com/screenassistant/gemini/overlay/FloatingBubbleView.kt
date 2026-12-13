package com.screenassistant.gemini.overlay

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.screenassistant.gemini.R
import com.screenassistant.gemini.ui.theme.DeepCharcoal
import com.screenassistant.gemini.ui.theme.ElectricCyan
import com.screenassistant.gemini.ui.theme.LuminousBlue
import com.screenassistant.gemini.ui.theme.ObsidianBlack

/**
 * Custom vector-based draggable floating AI bubble rendered inside WindowManager.
 */
@Composable
fun FloatingBubbleContent(
    isPanelActive: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "bubble_pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.86f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Box(
        modifier = modifier.size(64.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(64.dp)) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ElectricCyan.copy(alpha = if (isPanelActive) 0.55f else 0.34f * pulse),
                        LuminousBlue.copy(alpha = 0.14f * pulse),
                        Color.Transparent
                    )
                ),
                radius = (size.minDimension / 2f) * pulse
            )
        }

        Box(
            modifier = Modifier
                .size(54.dp)
                .shadow(elevation = 10.dp, shape = CircleShape, ambientColor = ElectricCyan, spotColor = ElectricCyan)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(DeepCharcoal, ObsidianBlack)
                    )
                )
                .border(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(ElectricCyan, LuminousBlue)
                    ),
                    shape = CircleShape
                )
                .padding(10.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_ai_bubble),
                contentDescription = stringResource(id = R.string.cd_floating_bubble),
                modifier = Modifier.size(32.dp)
            )
        }
    }
}
