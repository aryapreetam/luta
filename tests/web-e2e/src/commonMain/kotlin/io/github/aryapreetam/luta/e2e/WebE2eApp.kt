package io.github.aryapreetam.luta.e2e

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContent
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.VertexMode
import androidx.compose.ui.graphics.Vertices
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextGranularity
import androidx.compose.ui.text.TextInclusionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner

private val PageBg = Color(0xFFF8FAFC)
private val CardBg = Color(0xFFFFFFFF)
private val SurfaceBg = Color(0xFFF1F5F9)
private val BorderColor = Color(0xFFCBD5E1)
private val TextDark = Color(0xFF0F172A)
private val TextMuted = Color(0xFF475569)
private val Accent = Color(0xFF4F46E5)

// Deterministic 10x40 PNG (red top half, green bottom half) for ContentScale.Crop bleed verification.
private val CROP_FIXTURE_PNG_BYTES = byteArrayOf(
    -119, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 13, 73, 72, 68, 82, 0, 0, 0, 10, 0, 0, 0, 40,
    8, 2, 0, 0, 0, 72, 52, -4, -41, 0, 0, 0, 32, 73, 68, 65, 84, 120, -38, 99, -72, -93, -90,
    -122, 7, 49, -116, 74, -113, 74, 83, 77, 90, 108, -79, 23, 30, 52, 42, 61, 42, 77, 53,
    105, 0, -57, 11, -79, -88, -38, 100, -116, 85, 0, 0, 0, 0, 73, 69, 78, 68, -82, 66, 96, -126
)

@Composable
fun WebE2eApp() {
    var singleText by remember { mutableStateOf("") }
    var multilineText by remember { mutableStateOf("") }
    var passwordText by remember { mutableStateOf("") }
    var readOnlyText by remember { mutableStateOf("ReadOnly-Immutable") }
    var emailText by remember { mutableStateOf("") }
    var submittedEmail by remember { mutableStateOf("") }
    var newPasswordText by remember { mutableStateOf("") }
    var complianceStatus by remember { mutableStateOf("idle") }
    var showDialog by remember { mutableStateOf(false) }
    var dialogText by remember { mutableStateOf("") }
    var routeDepth by remember { mutableIntStateOf(0) }
    var focusedBox by remember { mutableStateOf("none") }
    var paragraphMetrics by remember { mutableStateOf("pending") }
    var unsupportedClicks by remember { mutableIntStateOf(0) }
    var topBarClicks by remember { mutableIntStateOf(0) }
    var cardClicks by remember { mutableIntStateOf(0) }
    var chipClicks by remember { mutableIntStateOf(0) }
    var toggleClicks by remember { mutableIntStateOf(0) }
    var toggleChecked by remember { mutableStateOf(false) }
    var rectCallbacks by remember { mutableIntStateOf(0) }
    var maxPointerCount by remember { mutableIntStateOf(0) }
    var lastPointerTypeLabel by remember { mutableStateOf("None") }
    var lastPointerButtonLabel by remember { mutableStateOf("None") }
    var pinchZoomAccum by remember { mutableFloatStateOf(1f) }
    var hoverBtnFocused by remember { mutableStateOf(false) }
    var hoverBtnClicks by remember { mutableIntStateOf(0) }
    var dialogFocusLabel by remember { mutableStateOf("none") }
    var behindDialogClicks by remember { mutableIntStateOf(0) }
    var animItems by remember { mutableStateOf(listOf(10, 20, 30)) }
    var explicitLayerRevealed by remember { mutableStateOf(false) }
    var spinnerActive by remember { mutableStateOf(false) }
    val explicitTestLayer = rememberGraphicsLayer()
    val drawLayerSample = rememberGraphicsLayer()
    LaunchedEffect(explicitLayerRevealed) {
        explicitTestLayer.alpha = if (explicitLayerRevealed) 1f else 0.15f
        explicitTestLayer.translationX = if (explicitLayerRevealed) 24f else 0f
    }
    var lifecycleTransitions by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var lifecycleStateName by remember { mutableStateOf(lifecycleOwner.lifecycle.currentState.name) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { source, _ ->
            lifecycleStateName = source.lifecycle.currentState.name
            lifecycleTransitions += 1
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val inputModeManager = LocalInputModeManager.current
    val cropBitmap = remember { CROP_FIXTURE_PNG_BYTES.decodeToImageBitmap() }
    val pageScrollState = rememberScrollState()
    val lazyFeedState = rememberLazyListState()
    val lazyRowState = rememberLazyListState()
    val focusRequesterA = remember { FocusRequester() }
    val focusRequesterB = remember { FocusRequester() }
    val density = LocalDensity.current
    val safeTop = WindowInsets.safeDrawing.getTop(density)
    val safeContentTop = WindowInsets.safeContent.getTop(density)
    val imeBottom = WindowInsets.ime.getBottom(density)
    val navDispatcher = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher
    val routeBackHandler = remember {
        E2eRouteBackHandler {
            if (routeDepth > 0) {
                routeDepth -= 1
            }
        }
    }
    DisposableEffect(navDispatcher) {
        if (navDispatcher != null) {
            navDispatcher.addHandler(routeBackHandler)
        }
        onDispose {
            routeBackHandler.remove()
        }
    }
    SideEffect {
        routeBackHandler.isBackEnabled = routeDepth > 0
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(pageScrollState)
            .background(PageBg)
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 68.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 1040.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            BasicText(
                text = "Luta Web E2E Verification Matrix",
                style = TextStyle(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif,
                    color = TextDark
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Column 1: Text input matrix (0.0.3 test coverage)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardBg)
                        .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BasicText(
                        text = "Text Input Matrix",
                        style = sectionTitleStyle()
                    )

                    // 1. Single-line input
                    LabeledInputBlock(
                        label = "Single-line BasicTextField",
                        mirrorTag = "e2e_single_mirror",
                        mirrorValue = singleText
                    ) {
                        BasicTextField(
                            value = singleText,
                            onValueChange = { singleText = it },
                            singleLine = true,
                            modifier = inputBoxModifier("e2e_single_input"),
                            textStyle = inputTextStyle()
                        )
                    }

                    // 2. Multiline textarea
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        BasicText(text = "Multiline BasicTextField", style = labelStyle())
                        BasicTextField(
                            value = multilineText,
                            onValueChange = { multilineText = it },
                            singleLine = false,
                            minLines = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(72.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(SurfaceBg)
                                .border(1.dp, BorderColor, RoundedCornerShape(8.dp))
                                .padding(8.dp)
                                .testTag("e2e_multiline_input"),
                            textStyle = inputTextStyle()
                        )
                        BasicText(
                            text = multilineText,
                            modifier = Modifier.testTag("e2e_multiline_mirror"),
                            style = mirrorStyle()
                        )
                        BasicText(
                            text = multilineText.replace("\n", "\\n"),
                            modifier = Modifier.testTag("e2e_multiline_escaped"),
                            style = mirrorStyle()
                        )
                    }

                    // 3. Password input
                    LabeledInputBlock(
                        label = "Password BasicTextField",
                        mirrorTag = "e2e_password_mirror",
                        mirrorValue = passwordText
                    ) {
                        BasicTextField(
                            value = passwordText,
                            onValueChange = { passwordText = it },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = inputBoxModifier("e2e_password_input"),
                            textStyle = inputTextStyle()
                        )
                    }

                    // 4. Read-only input
                    LabeledInputBlock(
                        label = "ReadOnly BasicTextField",
                        mirrorTag = "e2e_readonly_mirror",
                        mirrorValue = readOnlyText
                    ) {
                        BasicTextField(
                            value = readOnlyText,
                            onValueChange = { readOnlyText = it },
                            readOnly = true,
                            singleLine = true,
                            modifier = inputBoxModifier("e2e_readonly_input"),
                            textStyle = inputTextStyle()
                        )
                    }

                    // 5. Dialog-hosted input trigger
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        E2eButton(
                            label = "Open Input Dialog",
                            tag = "e2e_open_dialog",
                            onClick = { showDialog = true }
                        )
                        BasicText(
                            text = dialogText,
                            modifier = Modifier.testTag("e2e_dialog_outer_mirror"),
                            style = mirrorStyle()
                        )
                    }

                    // 6. Enterprise Precision & Web Crypto compliance verification trigger
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        E2eButton(
                            label = "Run Compliance Suite",
                            tag = "e2e_run_compliance",
                            onClick = {
                                complianceStatus = "running"
                                PrecisionCompliance.executeAll { result ->
                                    complianceStatus = result
                                }
                            }
                        )
                        BasicText(
                            text = complianceStatus,
                            modifier = Modifier.testTag("e2e_compliance_status"),
                            style = mirrorStyle()
                        )
                    }
                }

                // Column 2: Phase 2 Layout & Visual Baseline
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardBg)
                        .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BasicText(
                        text = "Layout & Visual Baseline",
                        style = sectionTitleStyle()
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(SurfaceBg)
                            .padding(10.dp)
                            .testTag("e2e_layout_space_between"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BasicText(
                            text = "Start",
                            modifier = Modifier.testTag("e2e_sb_start"),
                            style = labelStyle()
                        )
                        BasicText(
                            text = "End",
                            modifier = Modifier.testTag("e2e_sb_end"),
                            style = labelStyle()
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("e2e_layout_weighted_row"),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFFEEF2FF))
                                .border(1.dp, Color(0xFFC7D2FE), RoundedCornerShape(8.dp))
                                .testTag("e2e_weight_1"),
                            contentAlignment = Alignment.Center
                        ) {
                            BasicText(text = "1f", style = labelStyle())
                        }
                        Box(
                            modifier = Modifier
                                .weight(2f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFFECFDF5))
                                .border(1.dp, Color(0xFFA7F3D0), RoundedCornerShape(8.dp))
                                .testTag("e2e_weight_2"),
                            contentAlignment = Alignment.Center
                        ) {
                            BasicText(text = "2f", style = labelStyle())
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .shadow(4.dp, RoundedCornerShape(10.dp))
                            .clip(RoundedCornerShape(10.dp))
                            .background(CardBg)
                            .border(1.dp, BorderColor, RoundedCornerShape(10.dp))
                            .testTag("e2e_shadow_box"),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(
                            text = "Centered Shadow & Clip Box",
                            style = inputTextStyle()
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SurfaceBg)
                            .border(1.dp, BorderColor, RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("e2e_svg_baseline")
                        ) {
                            val w = size.width
                            val h = size.height
                            val area = Path().apply {
                                moveTo(0f, h)
                                lineTo(0f, h * 0.7f)
                                lineTo(w * 0.45f, h * 0.35f)
                                lineTo(w, h * 0.15f)
                                lineTo(w, h)
                                close()
                            }
                            drawPath(
                                path = area,
                                brush = Brush.linearGradient(
                                    colors = listOf(Accent.copy(alpha = 0.35f), Accent.copy(alpha = 0.05f)),
                                    start = Offset.Zero,
                                    end = Offset(0f, h)
                                )
                            )
                            val stroke = Path().apply {
                                moveTo(0f, h * 0.7f)
                                lineTo(w * 0.45f, h * 0.35f)
                                lineTo(w, h * 0.15f)
                            }
                            drawPath(
                                path = stroke,
                                color = Accent,
                                style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                    }

                    LabeledInputBlock(
                        label = "Email Form Submit (ContentType.EmailAddress)",
                        mirrorTag = "e2e_form_submit_mirror",
                        mirrorValue = "submitted:$submittedEmail"
                    ) {
                        BasicTextField(
                            value = emailText,
                            onValueChange = { emailText = it },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { submittedEmail = emailText }
                            ),
                            modifier = inputBoxModifier("e2e_email_input")
                                .semantics { contentType = ContentType.EmailAddress },
                            textStyle = inputTextStyle()
                        )
                    }

                    LabeledInputBlock(
                        label = "New Password (ContentType.NewPassword)",
                        mirrorTag = "e2e_new_password_mirror",
                        mirrorValue = newPasswordText
                    ) {
                        BasicTextField(
                            value = newPasswordText,
                            onValueChange = { newPasswordText = it },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = inputBoxModifier("e2e_new_password_input")
                                .semantics { contentType = ContentType.NewPassword },
                            textStyle = inputTextStyle()
                        )
                    }
                }
            }

            // Completeness Matrix: RTL, History Back, WindowInsets, Focus, Multiline Inline Text, Dev Diagnostics
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardBg)
                        .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BasicText(
                        text = "RTL, History Back & WindowInsets",
                        style = sectionTitleStyle()
                    )

                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("e2e_rtl_row"),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 64.dp, height = 28.dp)
                                        .background(SurfaceBg)
                                        .testTag("e2e_rtl_first"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    BasicText(text = "First", style = labelStyle())
                                }
                                Box(
                                    modifier = Modifier
                                        .size(width = 64.dp, height = 28.dp)
                                        .background(SurfaceBg)
                                        .testTag("e2e_rtl_second"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    BasicText(text = "Second", style = labelStyle())
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(width = 80.dp, height = 28.dp)
                                    .clip(RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp, topEnd = 0.dp, bottomEnd = 0.dp))
                                    .background(Accent)
                                    .testTag("e2e_rtl_shape")
                            )

                            BasicText(
                                text = "שלום Luta",
                                modifier = Modifier.testTag("e2e_rtl_text"),
                                style = inputTextStyle().copy(textDirection = TextDirection.Rtl)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        E2eButton(
                            label = "Push Route",
                            tag = "e2e_push_route",
                            onClick = { routeDepth += 1 }
                        )
                        BasicText(
                            text = "depth:$routeDepth",
                            modifier = Modifier.testTag("e2e_route_depth"),
                            style = mirrorStyle()
                        )
                    }

                    BasicText(
                        text = "top:$safeTop|content:$safeContentTop|ime:$imeBottom",
                        modifier = Modifier.testTag("e2e_insets_status"),
                        style = mirrorStyle()
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardBg)
                        .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BasicText(
                        text = "Focus, Inline Rich Text & Dev Warnings",
                        style = sectionTitleStyle()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 72.dp, height = 32.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(SurfaceBg)
                                .border(1.dp, BorderColor, RoundedCornerShape(6.dp))
                                .pointerInput(Unit) {
                                    detectTapGestures { focusRequesterA.requestFocus() }
                                }
                                .focusRequester(focusRequesterA)
                                .onFocusChanged { if (it.isFocused) focusedBox = "a" }
                                .focusable()
                                .testTag("e2e_focus_a"),
                            contentAlignment = Alignment.Center
                        ) {
                            BasicText(text = "Focus A", style = labelStyle())
                        }
                        Box(
                            modifier = Modifier
                                .size(width = 72.dp, height = 32.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(SurfaceBg)
                                .border(1.dp, BorderColor, RoundedCornerShape(6.dp))
                                .pointerInput(Unit) {
                                    detectTapGestures { focusRequesterB.requestFocus() }
                                }
                                .focusRequester(focusRequesterB)
                                .onFocusChanged { if (it.isFocused) focusedBox = "b" }
                                .focusable()
                                .testTag("e2e_focus_b"),
                            contentAlignment = Alignment.Center
                        ) {
                            BasicText(text = "Focus B", style = labelStyle())
                        }
                        BasicText(
                            text = "focused:$focusedBox",
                            modifier = Modifier.testTag("e2e_focus_status"),
                            style = mirrorStyle()
                        )
                    }

                    val richText = remember {
                        buildAnnotatedString {
                            append("Luta multiline rich text ")
                            appendInlineContent("badge", "[badge]")
                            append(" with wrapped line metrics and range query check.")
                        }
                    }
                    val inlineContent = remember {
                        mapOf(
                            "badge" to InlineTextContent(
                                Placeholder(48.sp, 18.sp, PlaceholderVerticalAlign.TextCenter)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Accent)
                                        .testTag("e2e_inline_badge")
                                )
                            }
                        )
                    }
                    Box(modifier = Modifier.width(220.dp)) {
                        BasicText(
                            text = richText,
                            inlineContent = inlineContent,
                            modifier = Modifier.testTag("e2e_multiline_rich_text"),
                            style = inputTextStyle(),
                            onTextLayout = { res ->
                                val lines = res.lineCount
                                val ph = res.placeholderRects.count { it != null }
                                val l1 = if (lines > 1) res.getLineStart(1) else -1
                                val last = res.getLineForOffset((res.layoutInput.text.length - 1).coerceAtLeast(0))
                                val range = res.multiParagraph.getRangeForRect(
                                    Rect(0f, 0f, res.size.width.toFloat(), res.size.height.toFloat()),
                                    TextGranularity.Character,
                                    TextInclusionStrategy.AnyOverlap
                                )
                                val next = "lines:$lines|ph:$ph|l1:$l1|last:$last|range:${range.start}-${range.end}"
                                if (paragraphMetrics != next) {
                                    paragraphMetrics = next
                                }
                            }
                        )
                    }
                    BasicText(
                        text = paragraphMetrics,
                        modifier = Modifier.testTag("e2e_paragraph_metrics"),
                        style = mirrorStyle()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        E2eButton(
                            label = "Invoke Unsupported API",
                            tag = "e2e_trigger_unsupported",
                            onClick = { unsupportedClicks += 1 }
                        )
                        Canvas(
                            modifier = Modifier
                                .size(16.dp)
                                .testTag("e2e_unsupported_canvas")
                        ) {
                            val trigger = unsupportedClicks
                            if (trigger > 0) {
                                drawIntoCanvas { c ->
                                    c.drawVertices(
                                        Vertices(
                                            vertexMode = VertexMode.Triangles,
                                            positions = listOf(Offset(0f, 0f), Offset(8f, 0f), Offset(4f, 8f)),
                                            textureCoordinates = listOf(Offset.Zero, Offset.Zero, Offset.Zero),
                                            colors = listOf(Color.Red, Color.Green, Color.Blue),
                                            indices = listOf(0, 1, 2)
                                        ),
                                        BlendMode.SrcOver,
                                        Paint()
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 0.1.1 Adversarial Mobile, Hybrid, Clip Hit-Test, Lazy Recycling, Image Crop & Lifecycle Matrix
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardBg)
                    .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BasicText(
                    text = "Mobile, Hybrid, Clipped Lazy & Lifecycle Matrix",
                    style = sectionTitleStyle()
                )

                // Clipped LazyColumn rendered AFTER fixed TopBar sibling so unclipped hit-tests would steal TopBar clicks.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, BorderColor, RoundedCornerShape(8.dp))
                        .testTag("e2e_clipped_chrome_box")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .background(Color(0xFF1E293B))
                            .padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        E2eButton(
                            label = "Top Action",
                            tag = "e2e_chrome_top_btn",
                            onClick = { topBarClicks += 1 }
                        )
                        BasicText(
                            text = "top:$topBarClicks|card:$cardClicks|chip:$chipClicks|tog:$toggleClicks:$toggleChecked|rect:$rectCallbacks",
                            modifier = Modifier.testTag("e2e_chrome_counts"),
                            style = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Color.White)
                        )
                    }

                    LazyColumn(
                        state = lazyFeedState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clipToBounds()
                            .testTag("e2e_lazy_feed"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            count = 80,
                            key = { it },
                            contentType = { if (it % 2 == 0) "card" else "banner" }
                        ) { index ->
                            if (index % 2 == 0) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(64.dp)
                                        .padding(horizontal = 8.dp)
                                        .shadow(2.dp, RoundedCornerShape(8.dp))
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(SurfaceBg)
                                        .onLayoutRectChanged { rectCallbacks += 1 }
                                        .clickable { cardClicks += 1 }
                                        .testTag("e2e_lazy_card_$index")
                                        .padding(horizontal = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    BasicText(text = "Feed Card #$index", style = inputTextStyle())
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color(0xFFE0E7FF))
                                                .clickable { chipClicks += 1 }
                                                .semantics { role = Role.Button }
                                                .testTag("e2e_lazy_chip_$index")
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            BasicText(text = "Chip $index", style = labelStyle())
                                        }
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (toggleChecked) Accent else BorderColor)
                                                .clickable {
                                                    toggleChecked = !toggleChecked
                                                    toggleClicks += 1
                                                }
                                                .semantics {
                                                    role = Role.Checkbox
                                                    selected = toggleChecked
                                                }
                                                .testTag("e2e_lazy_toggle_$index")
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            BasicText(
                                                text = if (toggleChecked) "ON" else "OFF",
                                                style = TextStyle(fontSize = 11.sp, color = Color.White, fontFamily = FontFamily.SansSerif)
                                            )
                                        }
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .padding(horizontal = 8.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFFF8FAFC))
                                        .border(1.dp, BorderColor, RoundedCornerShape(6.dp))
                                        .testTag("e2e_lazy_banner_$index")
                                        .padding(horizontal = 10.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    BasicText(text = "Banner Row #$index", style = labelStyle())
                                }
                            }
                        }
                    }
                }

                // Horizontal LazyRow for touch pan-x verification
                LazyRow(
                    state = lazyRowState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clipToBounds()
                        .testTag("e2e_lazy_row"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(20, key = { it }) { idx ->
                        Box(
                            modifier = Modifier
                                .size(width = 88.dp, height = 38.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(SurfaceBg)
                                .border(1.dp, BorderColor, RoundedCornerShape(8.dp))
                                .testTag("e2e_hitem_$idx"),
                            contentAlignment = Alignment.Center
                        ) {
                            BasicText(text = "Topic $idx", style = labelStyle())
                        }
                    }
                }

                // Multi-touch, pointer type, secondary button & hover/state-layer compositing checks
                val hoverInteraction = remember { MutableInteractionSource() }
                val isHovered by hoverInteraction.collectIsHoveredAsState()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 180.dp, height = 52.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFEEF2FF))
                            .border(1.dp, Accent, RoundedCornerShape(8.dp))
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                                        val pressedCount = ev.changes.count { it.pressed }
                                        if (pressedCount > maxPointerCount) maxPointerCount = pressedCount
                                        ev.changes.firstOrNull()?.let { ch ->
                                            lastPointerTypeLabel = when (ch.type) {
                                                PointerType.Touch -> "Touch"
                                                PointerType.Stylus -> "Stylus"
                                                PointerType.Mouse -> "Mouse"
                                                else -> "Other"
                                            }
                                        }
                                        when {
                                            ev.buttons.isSecondaryPressed -> lastPointerButtonLabel = "Secondary"
                                            ev.buttons.isTertiaryPressed -> lastPointerButtonLabel = "Tertiary"
                                            ev.buttons.isPrimaryPressed -> lastPointerButtonLabel = "Primary"
                                        }
                                    }
                                }
                            }
                            .pointerInput(Unit) {
                                detectTransformGestures { _, _, zoom, _ ->
                                    if (zoom != 1f) pinchZoomAccum *= zoom
                                }
                            }
                            .testTag("e2e_multitouch_box"),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(text = "Multi-Touch / Right-Click", style = labelStyle())
                    }

                    Box(
                        modifier = Modifier
                            .size(width = 160.dp, height = 44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1E40AF))
                            .drawBehind {
                                if (isHovered || hoverBtnFocused) {
                                    drawRect(Color.White.copy(alpha = 0.2f))
                                }
                            }
                            .hoverable(hoverInteraction)
                            .onFocusChanged { hoverBtnFocused = it.isFocused }
                            .focusable()
                            .clickable { hoverBtnClicks += 1 }
                            .semantics { role = Role.Button }
                            .testTag("e2e_hover_focus_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText(
                            text = "Hover/Focus ($hoverBtnClicks)",
                            style = TextStyle(fontSize = 12.sp, color = Color.White, fontFamily = FontFamily.SansSerif)
                        )
                    }

                    E2eButton(
                        label = "Behind Dialog",
                        tag = "e2e_behind_dialog_btn",
                        onClick = { behindDialogClicks += 1 }
                    )
                }

                BasicText(
                    text = "maxPts:$maxPointerCount|type:$lastPointerTypeLabel|btn:$lastPointerButtonLabel|zoom:${(pinchZoomAccum * 100).toInt()}",
                    modifier = Modifier.testTag("e2e_pointer_telemetry"),
                    style = mirrorStyle()
                )

                val modeLabel = if (inputModeManager.inputMode == InputMode.Keyboard) "Keyboard" else "Touch"
                BasicText(
                    text = "hovered:$isHovered|focused:$hoverBtnFocused|mode:$modeLabel|behind:$behindDialogClicks|scroll:${pageScrollState.value}",
                    modifier = Modifier.testTag("e2e_hover_focus_state"),
                    style = mirrorStyle()
                )

                // ContentScale.Crop raster bleed check & Lifecycle state check
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier
                                .size(width = 120.dp, height = 40.dp)
                                .clipToBounds()
                                .testTag("e2e_crop_image_box")
                        ) {
                            Image(
                                bitmap = cropBitmap,
                                contentDescription = "Crop Fixture",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        BasicText(
                            text = "Below Crop Text",
                            modifier = Modifier.testTag("e2e_crop_below_text"),
                            style = labelStyle()
                        )
                    }

                    BasicText(
                        text = "state:$lifecycleStateName|transitions:$lifecycleTransitions",
                        modifier = Modifier.testTag("e2e_lifecycle_state"),
                        style = mirrorStyle()
                    )
                }

                // 0.1.1 Engine Contract Matrix: animateItem(), explicit GraphicsLayer, Rich SpanStyle/Brush Text, ClipOp.Difference & Leaf Spinner
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            E2eButton(
                                label = "Insert Anim Item",
                                tag = "e2e_animate_item_toggle",
                                onClick = {
                                    animItems = if (1 in animItems) listOf(10, 20, 30) else listOf(1, 30, 10, 20)
                                }
                            )
                            E2eButton(
                                label = "Toggle Explicit Layer",
                                tag = "e2e_explicit_layer_btn",
                                onClick = { explicitLayerRevealed = !explicitLayerRevealed }
                            )
                        }
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(104.dp)
                                .clipToBounds()
                                .border(1.dp, BorderColor, RoundedCornerShape(6.dp))
                                .testTag("e2e_animate_item_list"),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(
                                count = animItems.size,
                                key = { animItems[it] }
                            ) { idx ->
                                val itemId = animItems[idx]
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(28.dp)
                                        .animateItem(
                                            fadeInSpec = tween(120),
                                            placementSpec = tween(120),
                                            fadeOutSpec = tween(120),
                                        )
                                        .background(Color(0xFFE0E7FF))
                                        .testTag("e2e_anim_item_$itemId")
                                        .padding(horizontal = 8.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    BasicText(text = "Anim #$itemId", style = labelStyle())
                                }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 110.dp, height = 28.dp)
                                    .layout { measurable, constraints ->
                                        val p = measurable.measure(constraints)
                                        layout(p.width, p.height) {
                                            p.placeWithLayer(0, 0, explicitTestLayer)
                                        }
                                    }
                                    .background(Accent)
                                    .testTag("e2e_explicit_layer_box"),
                                contentAlignment = Alignment.Center
                            ) {
                                BasicText(
                                    text = "ExplicitLayer",
                                    style = TextStyle(fontSize = 11.sp, color = Color.White, fontFamily = FontFamily.SansSerif)
                                )
                            }
                            Canvas(
                                modifier = Modifier
                                    .size(width = 48.dp, height = 28.dp)
                                    .testTag("e2e_drawlayer_canvas")
                            ) {
                                drawLayerSample.record {
                                    drawRect(Accent)
                                }
                                drawLayerSample.alpha = 0.5f
                                drawLayer(drawLayerSample)
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val styledAnnotated = remember {
                            buildAnnotatedString {
                                append("Plain ")
                                withStyle(
                                    SpanStyle(
                                        color = Color(0xFFDC2626),
                                        fontWeight = FontWeight.Bold,
                                        fontStyle = FontStyle.Italic,
                                        textDecoration = TextDecoration.Underline,
                                    )
                                ) {
                                    append("BoldRed")
                                }
                                append(" ")
                                withStyle(
                                    SpanStyle(
                                        brush = Brush.linearGradient(listOf(Color(0xFF4F46E5), Color(0xFFEC4899)))
                                    )
                                ) {
                                    append("GradSpan")
                                }
                            }
                        }
                        BasicText(
                            text = styledAnnotated,
                            modifier = Modifier.testTag("e2e_rich_span_text"),
                            style = inputTextStyle()
                        )
                        BasicText(
                            text = "Gradient Headline",
                            modifier = Modifier.testTag("e2e_brush_text"),
                            style = TextStyle(
                                brush = Brush.linearGradient(listOf(Color(0xFF0EA5E9), Color(0xFF6366F1))),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.SansSerif,
                            )
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .size(width = 80.dp, height = 40.dp)
                                    .testTag("e2e_clip_diff_canvas")
                            ) {
                                clipRect(20f, 10f, 60f, 30f, ClipOp.Difference) {
                                    drawRect(Color(0xFFEF4444))
                                }
                                val hole = Path().apply {
                                    addOval(Rect(4f, 4f, 16f, 16f))
                                }
                                clipPath(hole, ClipOp.Difference) {
                                    drawRect(Color(0xFF10B981), topLeft = Offset(0f, 0f), size = androidx.compose.ui.geometry.Size(20f, 20f))
                                }
                            }
                            E2eButton(
                                label = if (spinnerActive) "Stop Spinner" else "Start Spinner",
                                tag = "e2e_spinner_toggle",
                                onClick = { spinnerActive = !spinnerActive }
                            )
                            if (spinnerActive) {
                                val inf = rememberInfiniteTransition(label = "e2e_spin")
                                val rot by inf.animateFloat(
                                    initialValue = 0f,
                                    targetValue = 360f,
                                    animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
                                    label = "e2e_rot"
                                )
                                Canvas(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .graphicsLayer { rotationZ = rot }
                                        .testTag("e2e_leaf_spinner")
                                ) {
                                    drawLine(Accent, Offset(size.width / 2f, 2f), Offset(size.width / 2f, size.height - 2f), strokeWidth = 3f)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Viewport-bottom anchored bar to verify 100dvh / dynamic viewport height on mobile browsers.
    Row(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(44.dp)
            .background(Color(0xFF0F172A))
            .padding(horizontal = 16.dp)
            .testTag("e2e_bottom_anchor_bar"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicText(
            text = "Bottom Nav Anchor",
            style = TextStyle(fontSize = 12.sp, color = Color.White, fontFamily = FontFamily.SansSerif)
        )
        BasicText(
            text = "top:$safeTop",
            style = TextStyle(fontSize = 12.sp, color = Color(0xFF94A3B8), fontFamily = FontFamily.Monospace)
        )
    }
    }

    if (showDialog) {
        Dialog(onDismissRequest = { showDialog = false }) {
            val dialogSafeTop = WindowInsets.safeDrawing.getTop(density)
            Column(
                modifier = Modifier
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .shadow(8.dp, RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .background(CardBg)
                    .border(1.dp, BorderColor, RoundedCornerShape(14.dp))
                    .testTag("e2e_dialog_surface")
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BasicText(text = "Dialog Hosted Text Field", style = sectionTitleStyle())
                BasicText(
                    text = "dialogTop:$dialogSafeTop|focus:$dialogFocusLabel",
                    modifier = Modifier.testTag("e2e_dialog_meta"),
                    style = mirrorStyle()
                )
                BasicTextField(
                    value = dialogText,
                    onValueChange = { dialogText = it },
                    singleLine = true,
                    modifier = inputBoxModifier("e2e_dialog_input")
                        .onFocusChanged { if (it.isFocused) dialogFocusLabel = "input" },
                    textStyle = inputTextStyle()
                )
                BasicText(
                    text = dialogText,
                    modifier = Modifier.testTag("e2e_dialog_mirror"),
                    style = mirrorStyle()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(SurfaceBg)
                            .border(1.dp, BorderColor, RoundedCornerShape(8.dp))
                            .onFocusChanged { if (it.isFocused) dialogFocusLabel = "secondary" }
                            .focusable()
                            .clickable { dialogFocusLabel = "secondary_clicked" }
                            .semantics { role = Role.Button }
                            .testTag("e2e_dialog_secondary_btn")
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        BasicText(text = "Secondary", style = labelStyle())
                    }
                    E2eButton(
                        label = "Close",
                        tag = "e2e_close_dialog",
                        onClick = { showDialog = false }
                    )
                }
            }
        }
    }
}

@Composable
private fun LabeledInputBlock(
    label: String,
    mirrorTag: String,
    mirrorValue: String,
    field: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BasicText(text = label, style = labelStyle())
        field()
        BasicText(
            text = mirrorValue,
            modifier = Modifier.testTag(mirrorTag),
            style = mirrorStyle()
        )
    }
}

@Composable
private fun E2eButton(
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Accent)
            .testTag(tag)
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.SansSerif,
                color = Color.White
            )
        )
    }
}

private fun inputBoxModifier(tag: String): Modifier = Modifier
    .fillMaxWidth()
    .height(36.dp)
    .clip(RoundedCornerShape(8.dp))
    .background(SurfaceBg)
    .border(1.dp, BorderColor, RoundedCornerShape(8.dp))
    .padding(horizontal = 10.dp, vertical = 8.dp)
    .testTag(tag)

private fun sectionTitleStyle() = TextStyle(
    fontSize = 15.sp,
    fontWeight = FontWeight.SemiBold,
    fontFamily = FontFamily.SansSerif,
    color = TextDark
)

private fun labelStyle() = TextStyle(
    fontSize = 12.sp,
    fontWeight = FontWeight.Medium,
    fontFamily = FontFamily.SansSerif,
    color = TextMuted
)

private fun inputTextStyle() = TextStyle(
    fontSize = 13.5.sp,
    fontFamily = FontFamily.SansSerif,
    color = TextDark
)

private object E2eRouteNavInfo : NavigationEventInfo()

private class E2eRouteBackHandler(
    private val onBack: () -> Unit,
) : NavigationEventHandler<NavigationEventInfo>(
    initialInfo = E2eRouteNavInfo,
    isBackEnabled = false,
) {
    override fun onBackCompleted() {
        if (isBackEnabled) {
            onBack()
        }
    }
}

private fun mirrorStyle() = TextStyle(
    fontSize = 12.sp,
    fontFamily = FontFamily.Monospace,
    color = TextMuted
)
