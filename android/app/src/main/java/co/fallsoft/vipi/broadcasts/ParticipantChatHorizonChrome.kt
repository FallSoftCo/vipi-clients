package co.fallsoft.vipi.broadcasts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Applies a soft vertical alpha fade-out mask along the top edge of a scrollable timeline so
 * messages smoothly feather into the lower edge of the Living Horizon header with zero hard seam.
 */
internal fun Modifier.topEdgeVerticalFade(fadeHeight: Dp): Modifier {
    if (fadeHeight <= 0.dp) return this
    return this.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            if (size.height <= 0f) return@drawWithContent
            val fadeEndFraction = (fadeHeight.toPx() / size.height).coerceIn(0.01f, 0.30f)
            drawRect(
                brush =
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        fadeEndFraction to Color.Black,
                        1.0f to Color.Black,
                    ),
                blendMode = BlendMode.DstIn,
            )
        }
}

/**
 * Calm, unobtrusive badge rendered directly on the scenic Horizon header when a peer is in
 * downtime, quiet hours, or focus time — replacing any bottom-toolbar "Hold for downtime" bar.
 */
@Composable
internal fun HorizonPeerQuietBadge(
    isFocus: Boolean,
    label: String?,
    modifier: Modifier = Modifier,
) {
    val badgeText = label?.takeIf { it.isNotBlank() } ?: if (isFocus) "Focus" else "Quiet"
    Row(
        modifier =
            modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xFF191529L).copy(alpha = 0.54f))
                .border(0.75.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(999.dp))
                .padding(horizontal = 9.dp, vertical = 3.dp)
                .testTag("horizon-peer-quiet-badge"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = if (isFocus) Icons.Outlined.Schedule else Icons.Outlined.Bedtime,
            contentDescription = null,
            tint = Color(0xFFF6DEB8L),
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = badgeText,
            color = Color(0xFFFFF6ECL),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Subtle translucent grab bar hinting that the compact Chat Horizon pulls down to expand. */
@Composable
internal fun HorizonPullExpandHandle(modifier: Modifier = Modifier) {
    Box(
        modifier =
            modifier
                .width(34.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White.copy(alpha = 0.42f))
                .testTag("chat-horizon-pull-handle")
    )
}
