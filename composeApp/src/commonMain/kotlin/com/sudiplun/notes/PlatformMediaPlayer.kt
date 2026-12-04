package com.sudiplun.notes

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
expect fun PlatformMediaPlayer(
    path: String,
    video: Boolean,
    modifier: Modifier = Modifier,
)
