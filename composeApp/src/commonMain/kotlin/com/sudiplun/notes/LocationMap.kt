package com.sudiplun.notes

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.sudiplun.notes.core.GeoPosition

/**
 * Whether the map picker is available on this platform.
 *
 * Android draws the interactive MapLibre map; the desktop build keeps the
 * coordinate form because MapLibre Compose desktop requires Java 25 at
 * runtime and the build targets JDK 21.
 */
expect val platformHasMapPicker: Boolean

/**
 * `page_location_pick`'s `FlutterMap`: the map the user taps to choose a
 * location. The marker shows [selected], and [focus] is a position the map
 * should move to (the last known or current fix), which arrives outside a
 * tap.
 */
@Composable
expect fun LocationMap(
    selected: GeoPosition,
    focus: GeoPosition?,
    onSelect: (GeoPosition) -> Unit,
    modifier: Modifier = Modifier,
)
