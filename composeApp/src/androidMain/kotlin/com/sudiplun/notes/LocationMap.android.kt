package com.sudiplun.notes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudiplun.notes.core.GeoPosition
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.camera.CameraUpdate
import org.maplibre.compose.interaction.ClickResult
import org.maplibre.compose.interaction.MapInteractions
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.rememberMapState
import org.maplibre.compose.overlay.GeographicLayout
import org.maplibre.compose.style.BaseStyle
import org.maplibre.spatialk.geojson.Position

actual val platformHasMapPicker: Boolean = true

/** Flutter's `TileLayer` over `tile.openstreetmap.org`, with attribution. */
private const val OSM_STYLE = """
{
  "version": 8,
  "sources": {
    "osm": {
      "type": "raster",
      "tiles": ["https://tile.openstreetmap.org/{z}/{x}/{y}.png"],
      "tileSize": 256,
      "minzoom": 0,
      "maxzoom": 19,
      "attribution": "© OpenStreetMap contributors"
    }
  },
  "layers": [{"id": "osm", "type": "raster", "source": "osm"}]
}
"""

/** Flutter starts at zoom 5 and moves to 13 for a fix. */
private const val INITIAL_ZOOM = 5.0
private const val FOCUS_ZOOM = 13.0

@Composable
actual fun LocationMap(
    selected: GeoPosition,
    focus: GeoPosition?,
    onSelect: (GeoPosition) -> Unit,
    modifier: Modifier,
) {
    val initial = remember(selected.latitude, selected.longitude) {
        CameraPosition(
            center = Position(selected.longitude, selected.latitude),
            zoom = INITIAL_ZOOM,
        )
    }
    val state = rememberMapState(
        baseStyle = BaseStyle.Json(OSM_STYLE),
        initialCameraPosition = initial,
    )
    // A fix moves the camera; a tap only moves the marker.
    LaunchedEffect(focus) {
        val target = focus ?: return@LaunchedEffect
        state.animateCamera(
            CameraUpdate(
                center = Position(target.longitude, target.latitude),
                zoom = FOCUS_ZOOM,
            ),
        )
    }
    val interactions = remember(onSelect) {
        MapInteractions {
            callbacks {
                click {
                    onEvent { event ->
                        event.position?.let {
                            onSelect(GeoPosition(it.latitude, it.longitude))
                        }
                        ClickResult.Consume
                    }
                }
            }
        }
    }

    MaplibreMap(
        state = state,
        interactions = interactions,
        modifier = modifier,
    ) {
        GeographicLayout(Modifier.fillMaxSize()) {
            Marker(selected)
            Text(
                "© OpenStreetMap contributors",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 10.sp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        }
    }
}

/** The map pin: a filled circle with a small stem, drawn without an asset. */
@Composable
private fun org.maplibre.compose.overlay.MapOverlayScope.Marker(position: GeoPosition) {
    Canvas(
        modifier = Modifier
            .size(28.dp)
            .placedAt(Position(position.longitude, position.latitude)),
    ) {
        drawCircle(color = Color(0xFFFF0707), radius = size.minDimension / 2f)
        drawCircle(color = Color.White, radius = size.minDimension / 4f)
    }
}
