package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.AbyssNight
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.SkyPrism
import com.example.ui.theme.SlateMuted
import kotlinx.coroutines.launch

private data class FeatureSlide(
    val badge: String,
    val title: String,
    val subtitle: String,
    val highlights: List<String>,
    val accent: Color,
    val icon: ImageVector,
    val imageRes: Int? = null
)

private val featureSlides = listOf(
    FeatureSlide(
        badge = "WELCOME TO FULL MARK",
        title = "Turn Books Into a\nFull-Year Plan",
        subtitle = "Upload one or multiple PDFs per subject in Arabic or English and AI builds a complete study roadmap.",
        highlights = listOf(
            "Combine textbook & workbook PDFs together",
            "Term 1, Term 2, Term 3 & final exam pacing",
            "Supports full Arabic RTL & English plans"
        ),
        accent = GlacierCyan,
        icon = Icons.Rounded.MenuBook,
        imageRes = R.drawable.ic_full_mark_mascot_1798426604435
    ),
    FeatureSlide(
        badge = "DAILY CALENDAR",
        title = "Scheduled Around\nYour Teachers",
        subtitle = "Add your private lesson times manually or paste Arabic/English text so every day stays conflict-free.",
        highlights = listOf(
            "Interactive 7-day calendar strip",
            "Automatic daily self-study pacing",
            "AI parses pasted teacher schedules instantly"
        ),
        accent = PeriwinkleIris,
        icon = Icons.Rounded.CalendarMonth,
        imageRes = R.drawable.img_study_hero_glass_1798357185649
    ),
    FeatureSlide(
        badge = "ALARMS & REMINDERS",
        title = "Never Miss a\nStudy Session",
        subtitle = "Stay consistent with real daily notifications, alarm-style study sounds, and weekly lesson alerts.",
        highlights = listOf(
            "Custom daily reminder time & alarm sound",
            "Weekly alerts before each teacher lesson",
            "One-tap test notification anytime"
        ),
        accent = AuroraMint,
        icon = Icons.Rounded.Alarm,
        imageRes = R.drawable.img_empty_books_glass_1798357186051
    ),
    FeatureSlide(
        badge = "AI COACH & EXAMS",
        title = "Smart Tutor,\nSearch & Quizzes",
        subtitle = "Chat with your personal coach, upload homework photos, explore Google Search, and take graded exams.",
        highlights = listOf(
            "Send homework photos for step-by-step help",
            "Google Search & Images links inside chat",
            "Interactive MCQ, True/False & essay exams"
        ),
        accent = SkyPrism,
        icon = Icons.Rounded.AutoAwesome,
        imageRes = null
    )
)

@Composable
fun OnboardingScreen(
    onContinueToAuth: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pagerState = rememberPagerState(pageCount = { featureSlides.size })
    val scope = rememberCoroutineScope()
    val isLastPage = pagerState.currentPage == featureSlides.lastIndex
    val activeSlide = featureSlides[pagerState.currentPage]

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar with branding and Skip action
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "FULL MARK",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = GlacierCyan
                )
                Text(
                    text = if (isLastPage) "" else "Skip",
                    style = MaterialTheme.typography.labelLarge,
                    color = MistSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .testTag("onboarding_skip_button")
                        .clickable(enabled = !isLastPage, onClick = onContinueToAuth)
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }

            // Swipeable feature pages
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { page ->
                FeatureSlidePage(slide = featureSlides[page])
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Animated dot indicators
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(featureSlides.size) { index ->
                    val selected = pagerState.currentPage == index
                    val width by animateDpAsState(
                        targetValue = if (selected) 26.dp else 8.dp,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "dot_width"
                    )
                    val color by animateColorAsState(
                        targetValue = if (selected) activeSlide.accent else Color.White.copy(alpha = 0.25f),
                        label = "dot_color"
                    )
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(width)
                            .clip(CircleShape)
                            .background(color)
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Primary Next / Get Started button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Brush.linearGradient(listOf(GlacierCyan, SkyPrism, PeriwinkleIris)))
                    .border(1.2.dp, Color.White.copy(alpha = 0.72f), RoundedCornerShape(999.dp))
                    .testTag(if (isLastPage) "onboarding_get_started_button" else "onboarding_next_button")
                    .clickable {
                        if (isLastPage) {
                            onContinueToAuth()
                        } else {
                            scope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isLastPage) "Continue to Log In" else "Next",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = AbyssNight
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = AbyssNight,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Swipe to explore • ${pagerState.currentPage + 1} of ${featureSlides.size}",
                style = MaterialTheme.typography.labelSmall,
                color = SlateMuted
            )
        }
    }
}

@Composable
private fun FeatureSlidePage(slide: FeatureSlide) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Visual hero card
        Box(
            modifier = Modifier
                .size(190.dp)
                .clip(RoundedCornerShape(36.dp))
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            slide.accent.copy(alpha = 0.34f),
                            Color(0xFF0B1633)
                        )
                    )
                )
                .border(
                    width = 1.4.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.White.copy(alpha = 0.65f), slide.accent.copy(alpha = 0.30f))
                    ),
                    shape = RoundedCornerShape(36.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (slide.imageRes != null) {
                Image(
                    painter = painterResource(id = slide.imageRes),
                    contentDescription = slide.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(36.dp))
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0x66060C22))
                            )
                        )
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(92.dp)
                        .clip(CircleShape)
                        .background(slide.accent.copy(alpha = 0.22f))
                        .border(1.5.dp, slide.accent.copy(alpha = 0.65f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = slide.icon,
                        contentDescription = null,
                        tint = slide.accent,
                        modifier = Modifier.size(48.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(26.dp))

        GlassBadge(text = slide.badge, accent = slide.accent)

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = slide.title,
            style = MaterialTheme.typography.headlineLarge,
            color = IceWhite,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = slide.subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MistSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        )

        Spacer(modifier = Modifier.height(20.dp))

        LiquidGlassCard(
            cornerRadius = 22.dp,
            accentTint = slide.accent,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                slide.highlights.forEach { point ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = slide.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = point,
                            style = MaterialTheme.typography.bodyMedium,
                            color = IceWhite
                        )
                    }
                }
            }
        }
    }
}
