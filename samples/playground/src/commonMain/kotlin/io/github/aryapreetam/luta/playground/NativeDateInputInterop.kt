package io.github.aryapreetam.luta.playground

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
expect fun NativeDateInputInterop(
    value: String,
    accentHex: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
)

expect fun isLutaDomEngine(): Boolean
