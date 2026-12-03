package io.github.aryapreetam.luta.demo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val BgPage = Color(0xFFF8FAFC)
private val BgCard = Color(0xFFFFFFFF)
private val BorderSubtle = Color(0xFFE2E8F0)
private val TextPrimary = Color(0xFF0F172A)
private val TextMuted = Color(0xFF475569)
private val SuccessBg = Color(0xFFECFDF5)
private val SuccessText = Color(0xFF065F46)

private data class AccentTheme(val name: String, val solid: Color, val soft: Color)

private val AccentThemes = listOf(
    AccentTheme("Indigo", Color(0xFF4F46E5), Color(0xFFEEF2FF)),
    AccentTheme("Emerald", Color(0xFF059669), Color(0xFFECFDF5)),
    AccentTheme("Amber", Color(0xFFD97706), Color(0xFFFEF3C7)),
    AccentTheme("Rose", Color(0xFFE11D48), Color(0xFFFFE4E6)),
)

@Composable
fun DemoApp() {
    var clicks by rememberSaveable { mutableIntStateOf(0) }
    var note by rememberSaveable { mutableStateOf("Hello from Luta") }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var themeIndex by rememberSaveable { mutableIntStateOf(0) }
    val theme = AccentThemes[themeIndex]
    val tabs = listOf("DOM & State", "Inline SVG", "Reactive CSS")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgPage)
            .padding(24.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(BgCard)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BasicText(
                        text = "Luta Live Demo",
                        style = TextStyle(
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif,
                            color = TextPrimary
                        )
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(SuccessBg)
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                            .testTag("zero_skiko_badge"),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(
                            text = "0 KB Skiko · Native HTML DOM",
                            style = TextStyle(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.SansSerif,
                                color = SuccessText
                            )
                        )
                    }
                }
                BasicText(
                    text = "Compiled from commonMain Compose Multiplatform to Kotlin/Wasm. Right-click any element in DevTools to inspect real HTML and SVG nodes (0 <canvas>).",
                    style = TextStyle(
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        fontFamily = FontFamily.SansSerif,
                        color = TextMuted
                    )
                )
                Spacer(modifier = Modifier.height(2.dp))
            }

            // Tab Switcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tabs.forEachIndexed { index, label ->
                    val active = selectedTab == index
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) theme.solid else BgCard)
                            .border(1.dp, if (active) theme.solid else BorderSubtle, RoundedCornerShape(8.dp))
                            .testTag("demo_tab_$index")
                            .clickable { selectedTab = index }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(
                            text = label,
                            style = TextStyle(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = FontFamily.SansSerif,
                                color = if (active) Color.White else TextPrimary
                            )
                        )
                    }
                }
            }

            // Tab 0: Synchronous Click Dispatch & State
            if (selectedTab == 0) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(BgCard)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BasicText(
                        text = "1. Synchronous DOM Events & rememberSaveable State",
                        style = TextStyle(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.SansSerif,
                            color = TextPrimary
                        )
                    )
                    BasicText(
                        text = "Clicks run synchronously inside browser click handlers, preserving transient user activation. Modifier.testTag(...) emits data-testid directly onto HTML nodes.",
                        style = TextStyle(
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            fontFamily = FontFamily.SansSerif,
                            color = TextMuted
                        )
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(theme.solid)
                                .testTag("demo_increment")
                                .clickable { clicks++ }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            BasicText(
                                text = "Increment",
                                style = TextStyle(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = FontFamily.SansSerif,
                                    color = Color.White
                                )
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(theme.soft)
                                .testTag("demo_reset")
                                .clickable { clicks = 0 }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            BasicText(
                                text = "Reset",
                                style = TextStyle(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = FontFamily.SansSerif,
                                    color = theme.solid
                                )
                            )
                        }
                        BasicText(
                            text = "Count: $clicks",
                            modifier = Modifier.testTag("demo_count"),
                            style = TextStyle(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                color = TextPrimary
                            )
                        )
                    }
                }

                // Native <input> via BasicTextField
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(BgCard)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BasicText(
                        text = "2. Native <input> via BasicTextField",
                        style = TextStyle(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.SansSerif,
                            color = TextPrimary
                        )
                    )
                    BasicText(
                        text = "Upstream compose.foundation BasicTextField mounts a native HTML <input> and syncs edits directly into Compose state.",
                        style = TextStyle(
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            fontFamily = FontFamily.SansSerif,
                            color = TextMuted
                        )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(BgPage)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        BasicTextField(
                            value = note,
                            onValueChange = { note = it },
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("demo_text_field"),
                            textStyle = TextStyle(
                                fontSize = 15.sp,
                                fontFamily = FontFamily.SansSerif,
                                color = TextPrimary
                            )
                        )
                    }
                    BasicText(
                        text = "Live state (${note.length} chars): $note",
                        modifier = Modifier.testTag("demo_text_mirror"),
                        style = TextStyle(
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            color = theme.solid
                        )
                    )
                }
            }

            // Tab 1: Inline SVG Vector Path Rendering
            if (selectedTab == 1) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(BgCard)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BasicText(
                        text = "2. Compose Canvas -> Inline W3C SVG",
                        style = TextStyle(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.SansSerif,
                            color = TextPrimary
                        )
                    )
                    BasicText(
                        text = "Compose DrawScope calls compile through DomCanvas to CSS fast paths and inline <svg data-luta-svg=\"true\"> vector paths.",
                        style = TextStyle(
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            fontFamily = FontFamily.SansSerif,
                            color = TextMuted
                        )
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Canvas(
                            modifier = Modifier
                                .size(88.dp)
                                .testTag("demo_svg_canvas")
                        ) {
                            drawRoundRect(
                                color = theme.soft,
                                topLeft = Offset.Zero,
                                size = size,
                                cornerRadius = CornerRadius(16f, 16f)
                            )
                            val path = Path().apply {
                                moveTo(size.width * 0.22f, size.height * 0.52f)
                                lineTo(size.width * 0.42f, size.height * 0.72f)
                                lineTo(size.width * 0.78f, size.height * 0.30f)
                            }
                            drawPath(
                                path = path,
                                color = theme.solid,
                                style = Stroke(width = 8f)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            BasicText(
                                text = "Vector Checkmark + Progress Bar",
                                style = TextStyle(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.SansSerif,
                                    color = TextPrimary
                                )
                            )
                            BasicText(
                                text = "Inspect the icon on the left in DevTools to see an inline <svg><path> element instead of a rasterized bitmap.",
                                style = TextStyle(
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    fontFamily = FontFamily.SansSerif,
                                    color = TextMuted
                                )
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    val progress = ((clicks % 8) + 3).coerceAtMost(10) / 10f
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(12.dp)
                    ) {
                        drawRoundRect(
                            color = BorderSubtle,
                            topLeft = Offset.Zero,
                            size = size,
                            cornerRadius = CornerRadius(6f, 6f)
                        )
                        drawRoundRect(
                            color = theme.solid,
                            topLeft = Offset.Zero,
                            size = Size(size.width * progress, size.height),
                            cornerRadius = CornerRadius(6f, 6f)
                        )
                    }
                }
            }

            // Tab 2: Reactive CSS Styling & Clipping
            if (selectedTab == 2) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(BgCard)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BasicText(
                        text = "3. Reactive CSS Fast Path & Shape Clipping",
                        style = TextStyle(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.SansSerif,
                            color = TextPrimary
                        )
                    )
                    BasicText(
                        text = "Selecting a swatch updates Compose state and mutates CSS background-color and border properties directly on existing DOM nodes.",
                        style = TextStyle(
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            fontFamily = FontFamily.SansSerif,
                            color = TextMuted
                        )
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AccentThemes.forEachIndexed { idx, candidate ->
                            val selected = idx == themeIndex
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) candidate.solid else candidate.soft)
                                    .border(1.dp, candidate.solid, RoundedCornerShape(8.dp))
                                    .testTag("demo_theme_$idx")
                                    .clickable { themeIndex = idx }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                BasicText(
                                    text = candidate.name,
                                    style = TextStyle(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        fontFamily = FontFamily.SansSerif,
                                        color = if (selected) Color.White else candidate.solid
                                    )
                                )
                            }
                        }
                    }
                    BasicText(
                        text = "Active theme: ${theme.name}",
                        modifier = Modifier.testTag("demo_active_theme"),
                        style = TextStyle(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            color = theme.solid
                        )
                    )
                }
            }
        }
    }
}
