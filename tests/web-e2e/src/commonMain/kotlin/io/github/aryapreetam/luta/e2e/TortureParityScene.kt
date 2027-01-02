package io.github.aryapreetam.luta.e2e

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Compose Material 3 & Foundation visual/behavioral parity torture scene (`?scene=torture`).
 * Exercises components that historically diverge between DOM and Skia Canvas:
 *  - TopAppBar enterAlwaysScrollBehavior + PullToRefreshBox
 *  - HorizontalPager with synced page indicators
 *  - ModalBottomSheet (scrim + drag-to-dismiss + Escape)
 *  - DropdownMenu anchored inside a scrolled LazyColumn
 *  - BasicTextField legacy (TextFieldValue) + v2 (TextFieldState) multiline
 *  - AnimatedContent + Crossfade + LazyColumn Modifier.animateItem()
 *  - CompositingStrategy.Offscreen + BlendMode.DstIn fading edge
 *  - Interleaved Modifier.drawWithContent (underlay + drawContent + overlay ribbon)
 *  - HiDPI raw-px Canvas strokeWidth=4F spoke wheel (NiaLoadingWheel parity probe)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TortureParityScene() {
    MaterialTheme {
        val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
        val scope = rememberCoroutineScope()
        val density = LocalDensity.current

        var isRefreshing by remember { mutableStateOf(false) }
        var refreshCount by remember { mutableIntStateOf(0) }
        var showBottomSheet by remember { mutableStateOf(false) }
        var dropdownExpanded by remember { mutableStateOf(false) }
        var selectedMenuOption by remember { mutableStateOf("Alpha") }
        var animStep by remember { mutableIntStateOf(0) }
        var animatedItems by remember { mutableStateOf(listOf("Card 1", "Card 2", "Card 3", "Card 4")) }
        var legacyField by remember { mutableStateOf(TextFieldValue("Legacy single-line")) }
        val v2FieldState = rememberTextFieldState("Multiline v2 field\nLine two\nLine three")
        val pagerState = rememberPagerState(pageCount = { 3 })

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = "Luta M3 Parity Torture",
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    actions = {
                        Text(
                            text = "dpr=${density.density}",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .testTag("torture-dpr-label"),
                        )
                    },
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                )
            },
        ) { innerPadding ->
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    scope.launch {
                        isRefreshing = true
                        delay(350)
                        refreshCount += 1
                        isRefreshing = false
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("torture-lazy-column"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // 1. HiDPI Canvas spoke wheel (raw-px strokeWidth = 4F) + Offscreen DstIn Fade + Interleaved drawWithContent
                    item(key = "graphics-probes") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "HiDPI Canvas, Offscreen Fade & Interleaved Draw",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    // Raw-px strokeWidth = 4F spoke wheel (mirrors NiaLoadingWheel.kt:121)
                                    Surface(
                                        shape = CircleShape,
                                        shadowElevation = 4.dp,
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.size(60.dp),
                                    ) {
                                        Canvas(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .padding(8.dp)
                                                .testTag("torture-hidpi-wheel"),
                                        ) {
                                            repeat(12) { idx ->
                                                rotate(degrees = idx * 30f) {
                                                    drawLine(
                                                        color = if (idx % 3 == 0) Color(0xFF4F46E5) else Color(0xFF1E293B),
                                                        strokeWidth = 4F,
                                                        cap = StrokeCap.Round,
                                                        start = Offset(size.width / 2f, size.height / 4f),
                                                        end = Offset(size.width / 2f, size.height * 0.06f),
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // CompositingStrategy.Offscreen + BlendMode.DstIn fading edge box
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(60.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                            .drawWithContent {
                                                drawContent()
                                                drawRect(
                                                    brush = Brush.horizontalGradient(
                                                        0f to Color.Black,
                                                        0.65f to Color.Black,
                                                        1f to Color.Transparent,
                                                    ),
                                                    blendMode = BlendMode.DstIn,
                                                )
                                            }
                                            .background(Color(0xFF312E81))
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                            .testTag("torture-offscreen-fade"),
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        Text(
                                            text = "Offscreen DstIn Fade Edge",
                                            color = Color.White,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }

                                    // Interleaved drawWithContent (underlay + drawContent() + overlay badge)
                                    Box(
                                        modifier = Modifier
                                            .size(width = 124.dp, height = 60.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .drawWithContent {
                                                // Underlay before drawContent()
                                                drawRoundRect(
                                                    color = Color(0xFFE0E7FF),
                                                    cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                                                )
                                                drawContent()
                                                // Overlay AFTER drawContent(): semi-transparent ribbon + corner dot
                                                drawRect(
                                                    color = Color(0x554F46E5),
                                                    topLeft = Offset(0f, size.height * 0.65f),
                                                    size = Size(size.width, size.height * 0.35f),
                                                )
                                                drawCircle(
                                                    color = Color(0xFFEF4444),
                                                    radius = 5.dp.toPx(),
                                                    center = Offset(size.width - 10.dp.toPx(), 10.dp.toPx()),
                                                )
                                            }
                                            .padding(8.dp)
                                            .testTag("torture-interleaved-draw"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "Under+Over",
                                            color = Color(0xFF1E1B4B),
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 2. HorizontalPager + synced indicator
                    item(key = "horizontal-pager") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "HorizontalPager (Page ${pagerState.currentPage + 1}/3)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                HorizontalPager(
                                    state = pagerState,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(104.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .testTag("torture-pager"),
                                ) { page ->
                                    val bg = when (page) {
                                        0 -> Color(0xFF4F46E5)
                                        1 -> Color(0xFF0F766E)
                                        else -> Color(0xFFB45309)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(bg)
                                            .padding(16.dp),
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        Text(
                                            text = "Pager Slide #${page + 1} — Swipe or tap",
                                            color = Color.White,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    repeat(3) { idx ->
                                        Box(
                                            modifier = Modifier
                                                .padding(horizontal = 4.dp)
                                                .size(if (pagerState.currentPage == idx) 10.dp else 7.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (pagerState.currentPage == idx) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.outlineVariant
                                                    }
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 3. Action controls: ModalBottomSheet, DropdownMenu inside LazyColumn, AnimatedContent / Crossfade
                    item(key = "overlays-and-anim") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "Overlays, AnimatedContent & DropdownMenu (refreshes=$refreshCount)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Button(
                                        onClick = { showBottomSheet = true },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier.testTag("torture-sheet-btn"),
                                    ) {
                                        Text("Sheet")
                                    }

                                    Box {
                                        OutlinedButton(
                                            onClick = { dropdownExpanded = true },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                            modifier = Modifier.testTag("torture-dropdown-btn"),
                                        ) {
                                            Text(selectedMenuOption)
                                        }
                                        DropdownMenu(
                                            expanded = dropdownExpanded,
                                            onDismissRequest = { dropdownExpanded = false },
                                        ) {
                                            listOf("Alpha", "Beta", "Gamma").forEach { option ->
                                                DropdownMenuItem(
                                                    text = { Text(option) },
                                                    onClick = {
                                                        selectedMenuOption = option
                                                        dropdownExpanded = false
                                                    },
                                                )
                                            }
                                        }
                                    }

                                    FilledTonalButton(
                                        onClick = {
                                            animStep += 1
                                            animatedItems = animatedItems.reversed()
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier.testTag("torture-animated-btn"),
                                    ) {
                                        Text("Anim ($animStep)")
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    AnimatedContent(
                                        targetState = animStep % 2,
                                        label = "torture-anim-content",
                                        modifier = Modifier.weight(1f),
                                    ) { state ->
                                        Surface(
                                            color = if (state == 0) Color(0xFFDBEAFE) else Color(0xFFDCFCE7),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(
                                                text = if (state == 0) "AnimatedContent State A" else "AnimatedContent State B",
                                                color = Color(0xFF0F172A),
                                                modifier = Modifier.padding(12.dp),
                                            )
                                        }
                                    }
                                    Crossfade(
                                        targetState = animStep % 2,
                                        label = "torture-crossfade",
                                        modifier = Modifier.weight(1f),
                                    ) { state ->
                                        Surface(
                                            color = if (state == 0) Color(0xFFFEF3C7) else Color(0xFFF3E8FF),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(
                                                text = if (state == 0) "Crossfade View 1" else "Crossfade View 2",
                                                color = Color(0xFF0F172A),
                                                modifier = Modifier.padding(12.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 4. BasicTextField v1 (legacy TextFieldValue) + v2 (TextFieldState) multiline
                    item(key = "text-fields") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "BasicTextField v1 + v2 (TextFieldState)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                BasicTextField(
                                    value = legacyField,
                                    onValueChange = { legacyField = it },
                                    singleLine = true,
                                    textStyle = TextStyle(fontSize = 15.sp, color = Color(0xFF0F172A)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color.White, RoundedCornerShape(8.dp))
                                        .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(8.dp))
                                        .padding(10.dp)
                                        .testTag("torture-btf-v1"),
                                )
                                BasicTextField(
                                    state = v2FieldState,
                                    textStyle = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, color = Color(0xFF0F172A)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(84.dp)
                                        .background(Color.White, RoundedCornerShape(8.dp))
                                        .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(8.dp))
                                        .padding(10.dp)
                                        .testTag("torture-btf-v2"),
                                )
                            }
                        }
                    }

                    // 5. Modifier.animateItem() list items
                    items(items = animatedItems, key = { it }) { label ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            tonalElevation = 2.dp,
                            shadowElevation = 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(text = label, fontWeight = FontWeight.Medium)
                                Text(
                                    text = "animateItem()",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // Extra scroll padding items to verify TopAppBar enterAlways collapse
                    items(6, key = { "filler-$it" }) { idx ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text("Scrollable Row #${idx + 1}", fontWeight = FontWeight.Medium)
                                Spacer(Modifier.height(4.dp))
                                HorizontalDivider()
                            }
                        }
                    }
                }
            }
        }

        if (showBottomSheet) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showBottomSheet = false },
                sheetState = sheetState,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                        .testTag("torture-modal-sheet"),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "ModalBottomSheet Parity",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("Scrim, drag-to-dismiss, and Escape key handling.")
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { showBottomSheet = false }) {
                            Text("Close Sheet")
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}
