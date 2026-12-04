package com.sudiplun.notes

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.sudiplun.notes.core.GeoPosition

expect val platformHasMapPicker: Boolean

@Composable
expect fun LocationMap(
    selected: GeoPosition,
    focus: GeoPosition?,
    onSelect: (GeoPosition) -> Unit,
    modifier: Modifier = Modifier,
)
