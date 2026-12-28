package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.AppTab
import com.example.ui.theme.AbyssNight
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.GlassRimBottom
import com.example.ui.theme.GlassRimTop
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.SkyPrism
import kotlin.math.abs

private data class NavTabItem(
    val tab: AppTab,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val navItems = listOf(
    NavTabItem(AppTab.HOME, "Home", Icons.Rounded.Home, Icons.Outlined.Home, "nav_home_tab"),
    NavTabItem(AppTab.YEAR, "Calendar", Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth, "nav_year_tab"),
    NavTabItem(AppTab.BOOKS, "Books", Icons.Rounded.MenuBook, Icons.Outlined.MenuBook, "nav_books_tab"),
    NavTabItem(AppTab.COACH, "Coach", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_coach_tab")
)

/**
 * Signature Motion Liquid Glass floating toolbar:
 * - Translucent frosted capsule with animated top specular light sweep
 * - Elastic spring-physics liquid droplet active pill that stretches while gliding between tabs
 * - Detached glowing "+" liquid glass orb for instant PDF upload / plan merge from any screen
 */
@Composable
fun MotionLiquidToolbar(
    activeTab: AppTab,
    onTabSelected: (AppTab) -> Unit,
    onAddPdfClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedIndex = navItems.indexOfFirst { it.tab == activeTab }.coerceAtLeast(0)

    val infiniteTransition = rememberInfiniteTransition(label = "toolbar_shimmer")
    val shimmerProgress by infiniteTransition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_x"
    )
    val orbPulse by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_pulse"
    )

    val smoothIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = 260f
        ),
        label = "liquid_index"
    )
    // Elastic droplet squish/stretch while transitioning between tabs
    val travelFraction = abs(selectedIndex - smoothIndex).coerceIn(0f, 1f)
    val pillScaleX = 1f + (travelFraction * 0.16f)
    val pillScaleY = 1f - (travelFraction * 0.08f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Main floating liquid glass navigation dock
            val dockShape = RoundedCornerShape(999.dp)
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .height(66.dp)
                    .shadow(
                        elevation = 22.dp,
                        shape = dockShape,
                        ambientColor = Color.Black.copy(alpha = 0.65f),
                        spotColor = GlacierCyan.copy(alpha = 0.30f)
                    )
                    .clip(dockShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xCC182852),
                                Color(0xBD0D1838)
                            )
                        )
                    )
                    .drawWithContent {
                        drawContent()
                        // Subtle moving liquid light sweep across the top glass edge
                        val glintX = size.width * shimmerProgress
                        drawRoundRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.22f),
                                    GlacierCyan.copy(alpha = 0.08f),
                                    Color.Transparent
                                ),
                                center = Offset(glintX, 0f),
                                radius = size.width * 0.38f
                            ),
                            cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                        )
                    }
                    .border(
                        width = 1.2.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                GlassRimTop,
                                Color.White.copy(alpha = 0.16f),
                                GlassRimBottom
                            )
                        ),
                        shape = dockShape
                    )
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                val tabWidth = maxWidth / navItems.size
                val indicatorOffset by animateDpAsState(
                    targetValue = tabWidth * selectedIndex,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = 280f
                    ),
                    label = "pill_offset"
                )

                // Morphing liquid glass active pill
                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(tabWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = pillScaleX
                            scaleY = pillScaleY
                        }
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    GlacierCyan.copy(alpha = 0.34f),
                                    SkyPrism.copy(alpha = 0.22f),
                                    PeriwinkleIris.copy(alpha = 0.16f)
                                )
                            )
                        )
                        .border(
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.65f),
                                    GlacierCyan.copy(alpha = 0.32f)
                                )
                            ),
                            shape = RoundedCornerShape(999.dp)
                        )
                )

                // Tab icons & labels
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    navItems.forEach { item ->
                        val isSelected = item.tab == activeTab
                        val contentColor by animateColorAsState(
                            targetValue = if (isSelected) IceWhite else MistSecondary.copy(alpha = 0.78f),
                            animationSpec = tween(220),
                            label = "tab_color"
                        )
                        val iconScale by animateFloatAsState(
                            targetValue = if (isSelected) 1.12f else 1f,
                            animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
                            label = "icon_scale"
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(999.dp))
                                .testTag(item.testTag)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(bounded = false, color = GlacierCyan.copy(alpha = 0.25f)),
                                    onClick = { onTabSelected(item.tab) }
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = item.label,
                                tint = contentColor,
                                modifier = Modifier
                                    .size(22.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = contentColor
                            )
                        }
                    }
                }
            }

            // Detached glowing liquid glass "+" orb to upload/merge a PDF anywhere
            val orbInteraction = remember { MutableInteractionSource() }
            val orbPressed by orbInteraction.collectIsPressedAsState()
            val orbPressScale by animateFloatAsState(
                targetValue = if (orbPressed) 0.90f else 1f,
                animationSpec = spring(dampingRatio = 0.55f, stiffness = 520f),
                label = "orb_press"
            )

            Box(
                modifier = Modifier
                    .size(62.dp)
                    .graphicsLayer {
                        scaleX = orbPressScale * (if (orbPressed) 1f else orbPulse * 0.99f)
                        scaleY = orbPressScale * (if (orbPressed) 1f else orbPulse * 0.99f)
                    }
                    .shadow(
                        elevation = 20.dp,
                        shape = CircleShape,
                        spotColor = GlacierCyan.copy(alpha = 0.55f)
                    )
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(GlacierCyan, SkyPrism, PeriwinkleIris)
                        )
                    )
                    .drawWithContent {
                        drawContent()
                        drawCircle(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.White.copy(alpha = 0.45f), Color.Transparent),
                                startY = 0f,
                                endY = size.height * 0.55f
                            )
                        )
                    }
                    .border(
                        width = 1.4.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = 0.85f), Color.White.copy(alpha = 0.2f))
                        ),
                        shape = CircleShape
                    )
                    .testTag("toolbar_add_pdf_button")
                    .clickable(
                        interactionSource = orbInteraction,
                        indication = ripple(color = Color.White.copy(alpha = 0.4f)),
                        onClick = onAddPdfClick
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add or merge study PDF",
                    tint = AbyssNight,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}
