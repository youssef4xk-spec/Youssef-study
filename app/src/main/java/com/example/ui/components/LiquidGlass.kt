package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AbyssDeep
import com.example.ui.theme.AbyssMid
import com.example.ui.theme.AbyssNight
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.GlassFillBase
import com.example.ui.theme.GlassFillElevated
import com.example.ui.theme.GlassRimBottom
import com.example.ui.theme.GlassRimMid
import com.example.ui.theme.GlassRimTop
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.PrismIndigo
import com.example.ui.theme.SkyPrism
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Animated deep-sapphire liquid ocean backdrop with drifting iridescent caustic orbs.
 */
@Composable
fun LiquidGlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "liquid_backdrop")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_phase"
    )
    val drift by infiniteTransition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 11000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_drift"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(AbyssNight, AbyssMid, AbyssDeep, AbyssNight)
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Top-left cyan caustic glow
            val c1 = Offset(
                x = w * (0.18f + 0.14f * cos(phase)),
                y = h * (0.12f + 0.06f * sin(phase))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(GlacierCyan.copy(alpha = 0.28f), Color.Transparent),
                    center = c1,
                    radius = w * 0.72f
                ),
                center = c1,
                radius = w * 0.72f
            )

            // Mid-right iridescent violet/indigo glass pool
            val c2 = Offset(
                x = w * (0.86f - 0.10f * sin(phase)),
                y = h * (0.34f + 0.09f * drift)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(PrismIndigo.copy(alpha = 0.30f), PeriwinkleIris.copy(alpha = 0.14f), Color.Transparent),
                    center = c2,
                    radius = w * 0.76f
                ),
                center = c2,
                radius = w * 0.76f
            )

            // Bottom liquid aqua refraction
            val c3 = Offset(
                x = w * (0.36f + 0.16f * drift),
                y = h * (0.84f - 0.05f * cos(phase))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(SkyPrism.copy(alpha = 0.24f), AuroraMint.copy(alpha = 0.10f), Color.Transparent),
                    center = c3,
                    radius = w * 0.80f
                ),
                center = c3,
                radius = w * 0.80f
            )
        }
        content()
    }
}

/**
 * Multi-layered frosted liquid glass card with diagonal specular rim and inner caustic highlight.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    accentTint: Color? = null,
    elevated: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if ((onClick != null || onLongClick != null) && isPressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
        label = "card_press_scale"
    )

    val fillColors = if (accentTint != null) {
        listOf(
            accentTint.copy(alpha = if (elevated) 0.22f else 0.14f),
            GlassFillBase,
            Color.White.copy(alpha = 0.04f)
        )
    } else if (elevated) {
        listOf(
            Color.White.copy(alpha = 0.19f),
            GlassFillElevated,
            Color.White.copy(alpha = 0.06f)
        )
    } else {
        listOf(
            Color.White.copy(alpha = 0.13f),
            GlassFillBase,
            Color.White.copy(alpha = 0.04f)
        )
    }

    val rimBrush = Brush.linearGradient(
        colors = listOf(
            GlassRimTop,
            accentTint?.copy(alpha = 0.45f) ?: GlassRimMid,
            accentTint?.copy(alpha = 0.35f) ?: GlassRimBottom
        )
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (elevated) 14.dp else 8.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.45f),
                spotColor = (accentTint ?: GlacierCyan).copy(alpha = 0.22f)
            )
            .clip(shape)
            .background(Brush.linearGradient(fillColors))
            .drawWithContent {
                drawContent()
                // Top inner specular meniscus highlight
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.White.copy(alpha = 0.22f), Color.Transparent),
                        startY = 0f,
                        endY = size.height * 0.28f
                    ),
                    cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
                )
            }
            .border(width = 1.dp, brush = rimBrush, shape = shape)
            .then(
                if (onClick != null || onLongClick != null) {
                    Modifier.combinedClickable(
                        interactionSource = interactionSource,
                        indication = ripple(color = GlacierCyan.copy(alpha = 0.28f)),
                        onClick = { onClick?.invoke() },
                        onLongClick = onLongClick
                    )
                } else {
                    Modifier
                }
            ),
        content = content
    )
}

/**
 * Luminous liquid glass primary action button with spring press bounce.
 */
@Composable
fun LiquidGlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    testTag: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "btn_scale"
    )
    val shape = RoundedCornerShape(999.dp)

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.5f
            }
            .heightIn(min = 52.dp)
            .shadow(
                elevation = if (enabled) 12.dp else 0.dp,
                shape = shape,
                spotColor = GlacierCyan.copy(alpha = 0.45f)
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        GlacierCyan,
                        SkyPrism,
                        PeriwinkleIris
                    )
                )
            )
            .drawWithContent {
                drawContent()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.White.copy(alpha = 0.40f), Color.Transparent),
                        startY = 0f,
                        endY = size.height * 0.55f
                    ),
                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                )
            }
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.72f), Color.White.copy(alpha = 0.18f))
                ),
                shape = shape
            )
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = ripple(color = Color.White.copy(alpha = 0.35f)),
                onClick = onClick
            )
            .padding(horizontal = 22.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = AbyssNight,
                    modifier = Modifier.size(19.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = AbyssNight
            )
        }
    }
}

@Composable
fun LiquidGlassSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    testTag: String? = null
) {
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.10f))
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(listOf(GlassRimTop, GlassRimBottom)),
                shape = shape
            )
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clickable(
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = IceWhite,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = IceWhite
            )
        }
    }
}

@Composable
fun LiquidGlassChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = GlacierCyan,
    enabled: Boolean = true
) {
    val shape = CircleShape
    val bgColor = if (selected) accent.copy(alpha = 0.24f) else Color.White.copy(alpha = if (enabled) 0.08f else 0.04f)
    val rim = if (selected) {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.65f), accent.copy(alpha = 0.7f)))
    } else {
        Brush.linearGradient(listOf(GlassRimMid.copy(alpha = if (enabled) 0.5f else 0.25f), Color.White.copy(alpha = 0.06f)))
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(bgColor)
            .border(1.dp, rim, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = (if (selected) IceWhite else MistSecondary).copy(alpha = if (enabled) 1f else 0.5f)
        )
    }
}

@Composable
fun LiquidProgressRing(
    progress: Float,
    size: Dp = 88.dp,
    strokeWidth: Dp = 9.dp,
    label: String,
    subLabel: String? = null,
    modifier: Modifier = Modifier
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 120f),
        label = "ring_progress"
    )

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2f
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            val topLeft = Offset(inset, inset)

            // Frosted glass track
            drawArc(
                color = Color.White.copy(alpha = 0.14f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )

            // Luminous liquid sweep arc
            if (animatedProgress > 0.005f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(GlacierCyan, SkyPrism, PeriwinkleIris, AuroraMint, GlacierCyan)
                    ),
                    startAngle = -90f,
                    sweepAngle = 360f * animatedProgress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleLarge,
                color = IceWhite
            )
            if (subLabel != null) {
                Text(
                    text = subLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MistSecondary
                )
            }
        }
    }
}

@Composable
fun GlassBadge(
    text: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = accent.copy(alpha = 0.18f),
        modifier = modifier
            .border(0.8.dp, accent.copy(alpha = 0.50f), RoundedCornerShape(999.dp))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = accent,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}
