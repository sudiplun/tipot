package com.sudiplun.notes

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.sudiplun.notes.core.GeoPosition

/** The desktop build keeps the coordinate form: see [platformHasMapPicker]. */
actual val platformHasMapPicker: Boolean = false

@Composable
actual fun LocationMap(
    selected: GeoPosition,
    focus: GeoPosition?,
    onSelect: (GeoPosition) -> Unit,
    modifier: Modifier,
) {
    // Never composed while platformHasMapPicker is false; kept so the common
    // picker has one map surface to call on every target.
    Box(modifier)
}
