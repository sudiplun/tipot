package com.sudiplun.notes

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.sudiplun.notes.core.GeoPosition

actual val platformHasMapPicker: Boolean = false

@Composable
actual fun LocationMap(
    selected: GeoPosition,
    focus: GeoPosition?,
    onSelect: (GeoPosition) -> Unit,
    modifier: Modifier,
) {
    Box(modifier)
}
