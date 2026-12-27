package com.example.ui.components

import android.graphics.Bitmap
import android.speech.tts.TextToSpeech
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.ui.NarratedLesson
import com.example.ui.theme.AbyssNight
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.SkyPrism
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Narrated animated multi-scene visual lesson player combining Gemini lesson scripts,
 * optional AI-generated visual diagram photo, and real Android Text-to-Speech voice narration.
 * Clearly labeled as animated slides + voice (not an .mp4 video file).
 */
@Composable
fun NarratedLessonPlayer(
    lesson: NarratedLesson,
    backgroundDiagram: Bitmap?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var sceneIndex by remember(lesson) { mutableIntStateOf(0) }
    var isPlaying by remember(lesson) { mutableStateOf(false) }
    var ttsReady by remember { mutableStateOf(false) }

    val tts = remember {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context) { status ->
            ttsReady = (status == TextToSpeech.SUCCESS)
        }
        instance
    }

    DisposableEffect(Unit) {
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }

    val safeScenes = lesson.scenes
    if (safeScenes.isEmpty()) return
    val currentScene = safeScenes[sceneIndex.coerceIn(0, safeScenes.lastIndex)]

    LaunchedEffect(isPlaying, sceneIndex, ttsReady) {
        if (isPlaying) {
            if (ttsReady) {
                val targetLocale = if (lesson.isRtl) Locale("ar") else Locale.ENGLISH
                tts.language = targetLocale
                tts.speak(
                    "${currentScene.heading}. ${currentScene.narration}",
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "scene_${currentScene.sceneNumber}"
                )
            }
            delay(currentScene.durationSeconds * 1000L)
            if (sceneIndex < safeScenes.lastIndex) {
                sceneIndex += 1
            } else {
                isPlaying = false
            }
        } else {
            tts.stop()
        }
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides if (lesson.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        LiquidGlassCard(
            elevated = true,
            cornerRadius = 24.dp,
            accentTint = PeriwinkleIris,
            modifier = modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassBadge(
                        text = if (lesson.isRtl) "درس مرئي صوتي (شرائح + صوت)" else "AI VISUAL LESSON • SLIDES + VOICE",
                        accent = PeriwinkleIris
                    )
                    Text(
                        text = "${sceneIndex + 1} / ${safeScenes.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = GlacierCyan
                    )
                }

                // Visual animated scene stage
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 10f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(Color(0xFF0A1636), Color(0xFF172554), Color(0xFF0E294D))
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(18.dp))
                ) {
                    if (backgroundDiagram != null) {
                        Image(
                            bitmap = backgroundDiagram.asImageBitmap(),
                            contentDescription = "Lesson visual illustration",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(Color(0xB8050916))
                        )
                    }

                    AnimatedContent(
                        targetState = currentScene,
                        transitionSpec = {
                            (fadeIn(tween(350)) + slideInHorizontally { it / 6 })
                                .togetherWith(fadeOut(tween(240)) + slideOutHorizontally { -it / 6 })
                        },
                        label = "lesson_scene"
                    ) { scene ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GlassBadge(
                                text = if (lesson.isRtl) "المشهد ${scene.sceneNumber}" else "SCENE ${scene.sceneNumber}",
                                accent = AuroraMint
                            )
                            Text(
                                text = scene.heading,
                                style = MaterialTheme.typography.titleLarge,
                                color = IceWhite
                            )
                            if (scene.keyPoint.isNotBlank()) {
                                Text(
                                    text = scene.keyPoint,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = GlacierCyan
                                )
                            }
                            Text(
                                text = scene.narration,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MistSecondary
                            )
                        }
                    }
                }

                // Segmented scene progress bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    safeScenes.forEachIndexed { idx, _ ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        idx < sceneIndex -> AuroraMint
                                        idx == sceneIndex -> GlacierCyan
                                        else -> Color.White.copy(alpha = 0.16f)
                                    }
                                )
                        )
                    }
                }

                // Playback Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { if (sceneIndex > 0) sceneIndex -= 1 },
                        enabled = sceneIndex > 0
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.NavigateBefore,
                            contentDescription = "Previous scene",
                            tint = if (sceneIndex > 0) IceWhite else MistSecondary.copy(alpha = 0.4f)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(GlacierCyan, SkyPrism, PeriwinkleIris))),
                        contentAlignment = Alignment.Center
                    ) {
                        IconButton(onClick = { isPlaying = !isPlaying }) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause narration" else "Play narration",
                                tint = AbyssNight,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = { if (sceneIndex < safeScenes.lastIndex) sceneIndex += 1 },
                        enabled = sceneIndex < safeScenes.lastIndex
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.NavigateNext,
                            contentDescription = "Next scene",
                            tint = if (sceneIndex < safeScenes.lastIndex) IceWhite else MistSecondary.copy(alpha = 0.4f)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RecordVoiceOver,
                        contentDescription = null,
                        tint = MistSecondary,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(14.dp)
                    )
                    Text(
                        text = if (lesson.isRtl) "يُقرأ صوتياً بالذكاء (ليس ملف MP4)" else "Narrated slide lesson via device voice (not MP4 video)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MistSecondary
                    )
                }
            }
        }
    }
}
