package io.github.aryapreetam.luta.e2e

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.role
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

private val PageBg = Color(0xFFF8FAFC)
private val CardBg = Color(0xFFFFFFFF)
private val SurfaceBg = Color(0xFFF1F5F9)
private val BorderColor = Color(0xFFCBD5E1)
private val TextDark = Color(0xFF0F172A)
private val TextMuted = Color(0xFF475569)
private val Accent = Color(0xFF4F46E5)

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBg)
            .padding(20.dp),
        contentAlignment = Alignment.TopCenter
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
        }
    }

    if (showDialog) {
        Dialog(onDismissRequest = { showDialog = false }) {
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
                BasicTextField(
                    value = dialogText,
                    onValueChange = { dialogText = it },
                    singleLine = true,
                    modifier = inputBoxModifier("e2e_dialog_input"),
                    textStyle = inputTextStyle()
                )
                BasicText(
                    text = dialogText,
                    modifier = Modifier.testTag("e2e_dialog_mirror"),
                    style = mirrorStyle()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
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

private fun mirrorStyle() = TextStyle(
    fontSize = 12.sp,
    fontFamily = FontFamily.Monospace,
    color = TextMuted
)
