package io.github.aryapreetam.luta.playground

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

private val BgPage = Color(0xFFF8FAFC)
private val BgCard = Color(0xFFFFFFFF)
private val BgSurface = Color(0xFFF1F5F9)
private val BorderSubtle = Color(0xFFE2E8F0)
private val TextPrimary = Color(0xFF0F172A)
private val TextSecondary = Color(0xFF334155)
private val TextMuted = Color(0xFF64748B)
private val SuccessBg = Color(0xFFECFDF5)
private val SuccessText = Color(0xFF065F46)
private val SuccessBorder = Color(0xFFA7F3D0)

private data class AccentPalette(
    val name: String,
    val primary: Color,
    val soft: Color,
    val ring: Color,
    val hex: String,
)

private val Palettes = listOf(
    AccentPalette("Indigo", Color(0xFF4F46E5), Color(0xFFEEF2FF), Color(0xFFC7D2FE), "#4F46E5"),
    AccentPalette("Emerald", Color(0xFF059669), Color(0xFFECFDF5), Color(0xFFA7F3D0), "#059669"),
    AccentPalette("Amber", Color(0xFFD97706), Color(0xFFFEF3C7), Color(0xFFFDE68A), "#D97706"),
    AccentPalette("Rose", Color(0xFFE11D48), Color(0xFFFFE4E6), Color(0xFFFECDD3), "#E11D48"),
)

private val SampleInputs = listOf(
    "English" to "Zero Skiko DOM Engine",
    "संस्कृतम्" to "नमस्ते लूता",
    "日本語" to "こんにちは Luta",
    "Emoji" to "⚡ 0 KB Skiko · Native DOM"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaygroundApp() {
    var clicks by rememberSaveable { mutableIntStateOf(3) }
    var note by rememberSaveable { mutableStateOf("नमस्ते लूता") }
    var themeIndex by rememberSaveable { mutableIntStateOf(0) }
    var wideLayout by rememberSaveable { mutableStateOf(false) }
    var formEmail by rememberSaveable { mutableStateOf("") }
    var formPassword by remember { mutableStateOf("") }
    var submittedEmail by rememberSaveable { mutableStateOf("") }
    var selectedDate by rememberSaveable { mutableStateOf("2026-12-06") }
    var showOverlayDialog by remember { mutableStateOf(false) }
    var inputFocused by remember { mutableStateOf(false) }
    var formEmailFocused by remember { mutableStateOf(false) }
    var formPasswordFocused by remember { mutableStateOf(false) }

    val density = LocalDensity.current
    val initialWidthPx = LocalWindowInfo.current.containerSize.width.takeIf { it > 0 } ?: 1024
    var viewportWidthPx by remember { mutableIntStateOf(initialWidthPx) }
    val viewportWidthDp = with(density) { viewportWidthPx.toDp() }
    val isWide = viewportWidthDp >= 760.dp
    val canUseThreeColumns = viewportWidthDp >= 1040.dp
    val useThreeColumns = canUseThreeColumns && wideLayout
    val columnCount = when {
        useThreeColumns -> 3
        isWide -> 2
        else -> 1
    }

    val containerMaxWidth = if (canUseThreeColumns) 1420.dp else 980.dp
    val activeGridMaxWidth = if (useThreeColumns) 1420.dp else 980.dp
    val palette = Palettes[themeIndex]
    val isDomEngine = remember { isLutaDomEngine() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { if (it.width > 0) viewportWidthPx = it.width }
            .background(BgPage)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isWide) 28.dp else 16.dp, vertical = 24.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = containerMaxWidth)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = activeGridMaxWidth)
                    .fillMaxWidth()
            ) {
                HeaderCard(
                    isDomEngine = isDomEngine,
                    isWide = isWide,
                    canUseThreeColumns = canUseThreeColumns,
                    wideLayout = wideLayout,
                    onSelectWideLayout = { wideLayout = it },
                    palette = palette,
                    themeIndex = themeIndex,
                    onSelectTheme = { themeIndex = it }
                )
            }

            AnimatedCardGrid(
                columns = columnCount,
                targetMaxWidth = activeGridMaxWidth,
                spacing = 18.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                CounterCard(
                    isDomEngine = isDomEngine,
                    clicks = clicks,
                    palette = palette,
                    onIncrement = { clicks++ },
                    onDecrement = { clicks = (clicks - 1).coerceAtLeast(0) },
                    onReset = { clicks = 0 }
                )
                ImeInputCard(
                    note = note,
                    onNoteChange = { note = it },
                    inputFocused = inputFocused,
                    onFocusChange = { inputFocused = it },
                    palette = palette
                )
                SearchableDomCard(
                    isDomEngine = isDomEngine,
                    clicks = clicks,
                    note = note,
                    palette = palette
                )
                WebInteropCard(
                    isDomEngine = isDomEngine,
                    selectedDate = selectedDate,
                    onDateChange = { selectedDate = it },
                    onOpenDialog = { showOverlayDialog = true },
                    palette = palette
                )
                FormAutofillCard(
                    isDomEngine = isDomEngine,
                    email = formEmail,
                    onEmailChange = { formEmail = it },
                    password = formPassword,
                    onPasswordChange = { formPassword = it },
                    submittedEmail = submittedEmail,
                    onSubmitForm = { submittedEmail = formEmail },
                    emailFocused = formEmailFocused,
                    onEmailFocusChange = { formEmailFocused = it },
                    passwordFocused = formPasswordFocused,
                    onPasswordFocusChange = { formPasswordFocused = it },
                    palette = palette
                )
                VectorSvgCard(
                    isDomEngine = isDomEngine,
                    clicks = clicks,
                    palette = palette
                )
            }
        }
    }

    if (showOverlayDialog) {
        Dialog(onDismissRequest = { showOverlayDialog = false }) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .shadow(8.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .background(BgCard)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
                    .testTag("playground_interop_dialog")
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BasicText(
                    text = "Compose Dialog Over WebElementView",
                    style = TextStyle(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif,
                        color = TextPrimary
                    )
                )
                BasicText(
                    text = if (isDomEngine) {
                        "Engine.DOM mounts WebElementView inside its LayoutNode DOM subtree, so this Compose Dialog stacks cleanly above the native <input type=\"date\"> picker (selected: $selectedDate) without z-order punch-through."
                    } else {
                        "Engine.CANVAS renders WebElementView in a separate overlay layer above <canvas>, so the native <input type=\"date\"> picker (selected: $selectedDate) punches through this Compose Dialog and modal scrim."
                    },
                    style = bodyTextStyle()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    ActionButton(
                        label = "Close",
                        tag = "playground_close_dialog",
                        description = "Close Compose dialog",
                        bg = palette.primary,
                        fg = Color.White,
                        border = palette.primary,
                        onClick = { showOverlayDialog = false }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeaderCard(
    isDomEngine: Boolean,
    isWide: Boolean,
    canUseThreeColumns: Boolean,
    wideLayout: Boolean,
    onSelectWideLayout: (Boolean) -> Unit,
    palette: AccentPalette,
    themeIndex: Int,
    onSelectTheme: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(2.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(BgCard)
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            .padding(horizontal = if (isWide) 24.dp else 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BasicText(
                    text = "Luta HMR Works",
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
                        .background(if (isDomEngine) SuccessBg else Color(0xFFFEF3C7))
                        .border(
                            1.dp,
                            if (isDomEngine) SuccessBorder else Color(0xFFFCD34D),
                            RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                        .testTag("zero_skiko_badge"),
                    contentAlignment = Alignment.Center
                ) {
                    BasicText(
                        text = if (isDomEngine) "0 KB Skiko · Native HTML DOM" else "Skia Canvas · Engine.CANVAS",
                        style = TextStyle(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.SansSerif,
                            color = if (isDomEngine) SuccessText else Color(0xFF92400E)
                        )
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Palettes.forEachIndexed { index, candidate ->
                    val selected = index == themeIndex
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) candidate.primary else candidate.soft)
                            .border(
                                width = 1.dp,
                                color = if (selected) candidate.primary else candidate.ring,
                                shape = RoundedCornerShape(999.dp)
                            )
                            .testTag("playground_theme_$index")
                            .semantics {
                                role = Role.Button
                                contentDescription = "Switch accent to ${candidate.name}"
                            }
                            .clickable { onSelectTheme(index) }
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) Color.White else candidate.primary)
                            )
                            BasicText(
                                text = candidate.name,
                                style = TextStyle(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = FontFamily.SansSerif,
                                    color = if (selected) Color.White else candidate.primary
                                )
                            )
                        }
                    }
                }

                if (canUseThreeColumns) {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 2.dp)
                            .width(1.dp)
                            .height(20.dp)
                            .background(BorderSubtle)
                    )

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(BgSurface)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                            .padding(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LayoutModeIconButton(
                            columns = 2,
                            isSelected = !wideLayout,
                            tag = "playground_layout_centered",
                            description = "Centered 2-column layout",
                            palette = palette,
                            onClick = { onSelectWideLayout(false) }
                        )
                        LayoutModeIconButton(
                            columns = 3,
                            isSelected = wideLayout,
                            tag = "playground_layout_wide",
                            description = "Wide 3-column layout",
                            palette = palette,
                            onClick = { onSelectWideLayout(true) }
                        )
                    }
                }
            }
        }

        BasicText(
            text = if (isDomEngine) {
                "Shared commonMain Compose Foundation UI with zero Material 3. Inspect real <button>, <form>, <input>, <span>, <svg>, and WebElementView DOM nodes, drag-select text, or type with Google Input Tools / OS IME."
            } else {
                "Identical commonMain Compose Foundation UI running on JetBrains Skia Canvas (Engine.CANVAS). Compare <canvas> rendering against Engine.DOM's native HTML, SVG, <form>, text selection, and overlay stacking."
            },
            style = TextStyle(
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
                fontFamily = FontFamily.SansSerif,
                color = TextSecondary
            )
        )
    }
}

@Composable
private fun LayoutModeIconButton(
    columns: Int,
    isSelected: Boolean,
    tag: String,
    description: String,
    palette: AccentPalette,
    onClick: () -> Unit,
) {
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) BgCard else Color.Transparent,
        animationSpec = tween(160),
        label = "layout_btn_bg_$columns"
    )
    val iconColor by animateColorAsState(
        targetValue = if (isSelected) palette.primary else TextMuted,
        animationSpec = tween(160),
        label = "layout_btn_fg_$columns"
    )
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .border(
                width = 1.dp,
                color = if (isSelected) BorderSubtle else Color.Transparent,
                shape = RoundedCornerShape(6.dp)
            )
            .testTag(tag)
            .semantics {
                role = Role.Button
                selected = isSelected
                contentDescription = description
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(16.dp)) {
            val gap = 2.dp.toPx()
            val insetX = if (columns == 2) 2.dp.toPx() else 0.5.dp.toPx()
            val usableW = size.width - insetX * 2f - gap * (columns - 1)
            val colW = usableW / columns
            val rowH = (size.height - 2.dp.toPx() - gap) / 2f
            val radius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
            for (r in 0..1) {
                val y = 1.dp.toPx() + r * (rowH + gap)
                for (c in 0 until columns) {
                    val x = insetX + c * (colW + gap)
                    drawRoundRect(
                        color = iconColor,
                        topLeft = Offset(x, y),
                        size = Size(colW, rowH),
                        cornerRadius = radius
                    )
                }
            }
        }
    }
}

@Composable
private fun CounterCard(
    isDomEngine: Boolean,
    clicks: Int,
    palette: AccentPalette,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    onReset: () -> Unit
) {
    PlaygroundCard(
        tag = "card_counter",
        eyebrow = "01 · SEMANTIC DOM & STATE",
        title = "Stateful Counter",
        palette = palette
    ) {
        BasicText(
            text = "Synchronous browser clicks preserve transient user activation and persist rememberSaveable state across hot swaps.",
            style = bodyTextStyle()
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(BgSurface)
                .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(
                    text = "Current count",
                    style = TextStyle(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.SansSerif,
                        color = TextMuted
                    )
                )
                BasicText(
                    text = clicks.toString(),
                    modifier = Modifier.testTag("playground_count"),
                    style = TextStyle(
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = TextPrimary
                    )
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton(
                    label = "-1",
                    tag = "playground_decrement",
                    description = "Decrement counter",
                    bg = BgCard,
                    fg = TextPrimary,
                    border = BorderSubtle,
                    onClick = onDecrement
                )
                ActionButton(
                    label = "+1",
                    tag = "playground_increment",
                    description = "Increment counter",
                    bg = palette.primary,
                    fg = Color.White,
                    border = palette.primary,
                    onClick = onIncrement
                )
                ActionButton(
                    label = "Reset",
                    tag = "playground_reset",
                    description = "Reset counter",
                    bg = palette.soft,
                    fg = palette.primary,
                    border = palette.ring,
                    onClick = onReset
                )
            }
        }

        CalloutStrip(
            text = if (isDomEngine) {
                "DevTools check: Right-click +1 -> <button data-testid=\"playground_increment\"> · 0 <canvas> nodes"
            } else {
                "Canvas baseline: Controls paint into one <canvas>; Skiko blocks the right-click contextmenu."
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImeInputCard(
    note: String,
    onNoteChange: (String) -> Unit,
    inputFocused: Boolean,
    onFocusChange: (Boolean) -> Unit,
    palette: AccentPalette
) {
    PlaygroundCard(
        tag = "card_ime",
        eyebrow = "02 · BROWSER & OS IME BRIDGE",
        title = "Multi-Script Text & Google Input Tools",
        palette = palette
    ) {
        BasicText(
            text = "Supports native keyboard typing, Cmd/Ctrl+C/X/V/Z shortcuts, OS IMEs, and Google Input Tools transliteration.",
            style = bodyTextStyle()
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(BgCard)
                    .border(
                        width = if (inputFocused) 2.dp else 1.dp,
                        color = if (inputFocused) palette.primary else BorderSubtle,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (note.isEmpty()) {
                        BasicText(
                            text = "Type with keyboard, OS IME, or Google Input Tools...",
                            style = TextStyle(
                                fontSize = 14.sp,
                                fontFamily = FontFamily.SansSerif,
                                color = TextMuted
                            )
                        )
                    }
                    BasicTextField(
                        value = note,
                        onValueChange = onNoteChange,
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { onFocusChange(it.isFocused) }
                            .testTag("playground_text_field"),
                        textStyle = TextStyle(
                            fontSize = 14.sp,
                            fontFamily = FontFamily.SansSerif,
                            color = TextPrimary
                        )
                    )
                }

                if (note.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(BgSurface)
                            .testTag("playground_clear_text")
                            .semantics {
                                role = Role.Button
                                contentDescription = "Clear input text"
                            }
                            .clickable { onNoteChange("") }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(
                            text = "Clear",
                            style = TextStyle(
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = FontFamily.SansSerif,
                                color = TextMuted
                            )
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SampleInputs.forEachIndexed { idx, (label, sample) ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(BgSurface)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(6.dp))
                            .testTag("playground_sample_$idx")
                            .semantics {
                                role = Role.Button
                                contentDescription = "Insert $label sample text"
                            }
                            .clickable { onNoteChange(sample) }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        BasicText(
                            text = label,
                            style = TextStyle(
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = FontFamily.SansSerif,
                                color = TextSecondary
                            )
                        )
                    }
                }
            }
        }

        CalloutStrip(
            text = "Live state (${note.length} chars): $note",
            tag = "playground_text_mirror",
            accent = palette.primary
        )
    }
}

@Composable
private fun SearchableDomCard(
    isDomEngine: Boolean,
    clicks: Int,
    note: String,
    palette: AccentPalette
) {
    PlaygroundCard(
        tag = "card_dom_text",
        eyebrow = "03 · NATIVE TEXT SELECTION & COPY",
        title = "Selectable DOM Text vs Canvas Bitmaps",
        palette = palette
    ) {
        BasicText(
            text = "Drag-select any line below to copy it, right-click for browser Copy/Search menus, or press Cmd/Ctrl+F to highlight visible text in place.",
            style = bodyTextStyle()
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(BgSurface)
                .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BasicText(
                text = if (isDomEngine) {
                    "engine = \"Engine.DOM\" · skiko.wasm = 0 B"
                } else {
                    "engine = \"Engine.CANVAS\" · renderer = \"Skia <canvas>\""
                },
                style = monoStyle(palette.primary)
            )
            BasicText(
                text = "state = { count: $clicks, theme: \"${palette.name}\" }",
                style = monoStyle(TextPrimary)
            )
            BasicText(
                text = "keywords = [\"Devanagari\", \"Selection\", \"SVG\"]",
                style = monoStyle(TextSecondary)
            )
            BasicText(
                text = "echo = \"${note.ifEmpty { "(empty)" }}\"",
                modifier = Modifier.testTag("playground_dom_echo"),
                style = monoStyle(TextSecondary)
            )
        }

        CalloutStrip(
            text = if (isDomEngine) {
                "DOM output: real <span> nodes with user-select: text, native Copy, and contextmenu."
            } else {
                "Canvas output: non-selectable pixels (user-select: none) with right-click contextmenu blocked."
            }
        )
    }
}

@Composable
private fun WebInteropCard(
    isDomEngine: Boolean,
    selectedDate: String,
    onDateChange: (String) -> Unit,
    onOpenDialog: () -> Unit,
    palette: AccentPalette
) {
    PlaygroundCard(
        tag = "card_interop",
        eyebrow = "04 · NATIVE HTML INTEROP & Z-ORDER",
        title = "WebElementView Inside Compose",
        palette = palette
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(BgSurface)
                .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            NativeDateInputInterop(
                value = selectedDate,
                accentHex = palette.hex,
                onValueChange = onDateChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ActionButton(
                    label = "Open Compose Dialog",
                    tag = "playground_open_dialog",
                    description = "Open a Compose Dialog over WebElementView",
                    bg = palette.primary,
                    fg = Color.White,
                    border = palette.primary,
                    onClick = onOpenDialog
                )
                BasicText(
                    text = selectedDate.ifEmpty { "(none)" },
                    modifier = Modifier.testTag("playground_date_mirror"),
                    style = monoStyle(TextSecondary)
                )
            }
        }

        BasicText(
            text = if (isDomEngine) {
                "Mounts a native <input type=\"date\"> inside its Compose LayoutNode DOM host so rounded clipping and Compose Dialog z-order stay intact."
            } else {
                "Canvas overlays native HTML widgets above <canvas>. Click \"Open Compose Dialog\" to watch <input type=\"date\"> punch through the modal."
            },
            style = bodyTextStyle()
        )

        CalloutStrip(
            text = if (isDomEngine) {
                "DOM stacking: Dialog scrim and card cleanly cover <input type=\"date\">."
            } else {
                "Canvas contrast: <input type=\"date\"> punches above the Dialog scrim and card."
            }
        )
    }
}

@Composable
private fun FormAutofillCard(
    isDomEngine: Boolean,
    email: String,
    onEmailChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    submittedEmail: String,
    onSubmitForm: () -> Unit,
    emailFocused: Boolean,
    onEmailFocusChange: (Boolean) -> Unit,
    passwordFocused: Boolean,
    onPasswordFocusChange: (Boolean) -> Unit,
    palette: AccentPalette
) {
    PlaygroundCard(
        tag = "card_form_autofill",
        eyebrow = "05 · <FORM>, AUTOFILL & CONTEXT MENU",
        title = "Native Forms & Right-Click Menu",
        palette = palette
    ) {
        BasicText(
            text = if (isDomEngine) {
                "Single-line fields mount inside <form data-luta-form=\"true\"> with HTML autocomplete tokens. Press Enter to submit or right-click a field for Paste / Spellcheck."
            } else {
                "Canvas renders fields into pixels with an offscreen autocomplete=\"off\" backing element outside <form>, while right-click contextmenu is suppressed."
            },
            style = bodyTextStyle()
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(BgSurface)
                .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(BgCard)
                    .border(
                        width = if (emailFocused) 2.dp else 1.dp,
                        color = if (emailFocused) palette.primary else BorderSubtle,
                        shape = RoundedCornerShape(8.dp)
                    )
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (email.isEmpty()) {
                    BasicText(
                        text = "Email (ContentType.EmailAddress)",
                        style = TextStyle(
                            fontSize = 13.sp,
                            fontFamily = FontFamily.SansSerif,
                            color = TextMuted
                        )
                    )
                }
                BasicTextField(
                    value = email,
                    onValueChange = onEmailChange,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { onSubmitForm() }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { onEmailFocusChange(it.isFocused) }
                        .testTag("playground_form_email")
                        .semantics { contentType = ContentType.EmailAddress },
                    textStyle = TextStyle(
                        fontSize = 13.sp,
                        fontFamily = FontFamily.SansSerif,
                        color = TextPrimary
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(BgCard)
                        .border(
                            width = if (passwordFocused) 2.dp else 1.dp,
                            color = if (passwordFocused) palette.primary else BorderSubtle,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (password.isEmpty()) {
                        BasicText(
                            text = "New password (NewPassword)",
                            style = TextStyle(
                                fontSize = 13.sp,
                                fontFamily = FontFamily.SansSerif,
                                color = TextMuted
                            )
                        )
                    }
                    BasicTextField(
                        value = password,
                        onValueChange = onPasswordChange,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { onSubmitForm() }
                        ),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { onPasswordFocusChange(it.isFocused) }
                            .testTag("playground_form_password")
                            .semantics { contentType = ContentType.NewPassword },
                        textStyle = TextStyle(
                            fontSize = 13.sp,
                            fontFamily = FontFamily.SansSerif,
                            color = TextPrimary
                        )
                    )
                }

                ActionButton(
                    label = "Submit",
                    tag = "playground_form_submit_btn",
                    description = "Submit form",
                    bg = palette.primary,
                    fg = Color.White,
                    border = palette.primary,
                    onClick = onSubmitForm
                )
            }
        }

        val submitSummary = if (submittedEmail.isNotEmpty()) {
            "Submitted ($submittedEmail)"
        } else {
            "Press Enter or Submit"
        }
        CalloutStrip(
            text = if (isDomEngine) {
                "$submitSummary · <form> + autocomplete=\"email\" / \"new-password\""
            } else {
                "$submitSummary · Canvas backing: autocomplete=\"off\", no <form>, contextmenu blocked"
            },
            tag = "playground_form_status",
            accent = palette.primary
        )
    }
}

@Composable
private fun VectorSvgCard(
    isDomEngine: Boolean,
    clicks: Int,
    palette: AccentPalette
) {
    PlaygroundCard(
        tag = "card_svg",
        eyebrow = "06 · INLINE W3C SVG & GRADIENTS",
        title = "Resolution-Independent Vector Path",
        palette = palette
    ) {
        BasicText(
            text = if (isDomEngine) {
                "Compose DrawScope translates directly into <svg><linearGradient><path> DOM nodes. Zoom browser to 400% (Cmd++) to inspect edge sharpness."
            } else {
                "Draws the same Compose DrawScope wave into Skia's <canvas> bitmap with zero inspectable <svg> or <path> nodes in DOM."
            },
            style = bodyTextStyle()
        )

        val peakFactor = ((clicks % 6) + 2) / 7f

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(BgSurface)
                .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                .padding(10.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("playground_svg_canvas")
            ) {
                val w = size.width
                val h = size.height

                // Horizontal guide grid
                for (step in 1..3) {
                    val y = h * step / 4f
                    drawLine(
                        color = BorderSubtle,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1f
                    )
                }

                val points = listOf(
                    Offset(0f, h * 0.78f),
                    Offset(w * 0.20f, h * (0.64f - 0.14f * peakFactor)),
                    Offset(w * 0.40f, h * (0.50f + 0.12f * (1f - peakFactor))),
                    Offset(w * 0.62f, h * (0.28f + 0.14f * (1f - peakFactor))),
                    Offset(w * 0.82f, h * (0.42f - 0.16f * peakFactor)),
                    Offset(w, h * (0.18f + 0.10f * (1f - peakFactor)))
                )

                val areaPath = Path().apply {
                    moveTo(0f, h)
                    points.forEach { lineTo(it.x, it.y) }
                    lineTo(w, h)
                    close()
                }
                drawPath(
                    path = areaPath,
                    brush = Brush.linearGradient(
                        colors = listOf(palette.primary.copy(alpha = 0.28f), palette.primary.copy(alpha = 0.02f)),
                        start = Offset.Zero,
                        end = Offset(0f, h)
                    )
                )

                val linePath = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    points.drop(1).forEach { lineTo(it.x, it.y) }
                }
                drawPath(
                    path = linePath,
                    color = palette.primary,
                    style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                points.forEach { pt ->
                    drawCircle(color = Color.White, radius = 5f, center = pt)
                    drawCircle(color = palette.primary, radius = 3f, center = pt)
                }
            }
        }

        CalloutStrip(
            text = if (isDomEngine) {
                "Reactive wave driven by counter (${clicks % 6 + 1}/6) · rendered inside inline <svg>"
            } else {
                "Reactive wave driven by counter (${clicks % 6 + 1}/6) · rasterized inside <canvas> (0 <svg>)"
            }
        )
    }
}

@Composable
private fun AnimatedCardGrid(
    columns: Int,
    targetMaxWidth: Dp,
    spacing: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val animatables = remember { mutableListOf<Animatable<IntOffset, AnimationVector2D>>() }
    val lastTargets = remember { mutableListOf<IntOffset>() }
    val initialized = remember { mutableListOf<Boolean>() }

    Layout(
        content = content,
        modifier = modifier
    ) { measurables, constraints ->
        val cols = columns.coerceAtLeast(1)
        val gapPx = spacing.roundToPx()
        val maxW = constraints.maxWidth
        val gridW = minOf(maxW, targetMaxWidth.roundToPx())
        val startX = ((maxW - gridW) / 2).coerceAtLeast(0)
        val colW = ((gridW - gapPx * (cols - 1)) / cols).coerceAtLeast(0)

        val rowCount = (measurables.size + cols - 1) / cols
        val finalPlaceables = if (cols == 1) {
            val itemConstraints = Constraints(
                minWidth = colW,
                maxWidth = colW,
                minHeight = 0,
                maxHeight = Constraints.Infinity
            )
            measurables.map { it.measure(itemConstraints) }
        } else {
            val rowHeights = IntArray(rowCount)
            for (i in measurables.indices) {
                val row = i / cols
                val h = measurables[i].maxIntrinsicHeight(colW)
                if (h > rowHeights[row]) rowHeights[row] = h
            }
            measurables.mapIndexed { i, m ->
                val rowH = rowHeights[i / cols]
                if (rowH > 0) {
                    m.measure(Constraints.fixed(colW, rowH))
                } else {
                    m.measure(
                        Constraints(
                            minWidth = colW,
                            maxWidth = colW,
                            minHeight = 0,
                            maxHeight = Constraints.Infinity
                        )
                    )
                }
            }
        }

        val rowHeights = IntArray(rowCount)
        for (i in finalPlaceables.indices) {
            val row = i / cols
            val h = finalPlaceables[i].height
            if (h > rowHeights[row]) rowHeights[row] = h
        }

        val rowTops = IntArray(rowCount)
        var yCursor = 0
        for (r in 0 until rowCount) {
            rowTops[r] = yCursor
            yCursor += rowHeights[r]
            if (r < rowCount - 1) yCursor += gapPx
        }
        val totalHeight = yCursor

        while (animatables.size < finalPlaceables.size) {
            animatables.add(Animatable(IntOffset.Zero, IntOffset.VectorConverter))
            lastTargets.add(IntOffset.Zero)
            initialized.add(false)
        }

        for (i in finalPlaceables.indices) {
            val row = i / cols
            val col = i % cols
            val target = IntOffset(startX + col * (colW + gapPx), rowTops[row])
            if (!initialized[i]) {
                initialized[i] = true
                lastTargets[i] = target
                animatables[i] = Animatable(target, IntOffset.VectorConverter)
            } else if (lastTargets[i] != target) {
                lastTargets[i] = target
                val anim = animatables[i]
                scope.launch {
                    anim.animateTo(
                        targetValue = target,
                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                    )
                }
            }
        }

        layout(maxW, totalHeight) {
            for (i in finalPlaceables.indices) {
                val pos = animatables[i].value
                finalPlaceables[i].placeRelative(pos.x, pos.y)
            }
        }
    }
}

@Composable
private fun PlaygroundCard(
    tag: String,
    eyebrow: String,
    title: String,
    palette: AccentPalette,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .shadow(2.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(BgCard)
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            .testTag(tag)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BasicText(
                text = eyebrow,
                style = TextStyle(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp,
                    fontFamily = FontFamily.Monospace,
                    color = palette.primary
                )
            )
            BasicText(
                text = title,
                style = TextStyle(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.SansSerif,
                    color = TextPrimary
                )
            )
        }
        content()
        Spacer(modifier = Modifier.weight(1f, fill = false))
    }
}

@Composable
private fun ActionButton(
    label: String,
    tag: String,
    description: String,
    bg: Color,
    fg: Color,
    border: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .testTag(tag)
            .semantics {
                role = Role.Button
                contentDescription = description
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.SansSerif,
                color = fg
            )
        )
    }
}

@Composable
private fun CalloutStrip(
    text: String,
    tag: String? = null,
    accent: Color = TextMuted
) {
    val base = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(8.dp))
        .background(BgSurface)
        .padding(horizontal = 10.dp, vertical = 8.dp)
    Box(modifier = if (tag != null) base.testTag(tag) else base) {
        BasicText(
            text = text,
            style = TextStyle(
                fontSize = 12.sp,
                lineHeight = 17.sp,
                fontFamily = FontFamily.Monospace,
                color = accent
            )
        )
    }
}

private fun bodyTextStyle() = TextStyle(
    fontSize = 13.sp,
    lineHeight = 19.sp,
    fontFamily = FontFamily.SansSerif,
    color = TextMuted
)

private fun monoStyle(color: Color) = TextStyle(
    fontSize = 12.5.sp,
    lineHeight = 18.sp,
    fontFamily = FontFamily.Monospace,
    color = color
)
