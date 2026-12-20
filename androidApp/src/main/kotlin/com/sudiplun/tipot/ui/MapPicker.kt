package com.sudiplun.tipot.ui

import android.Manifest
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val mapTileSize = 256
private const val minMapZoom = 3
private const val maxMapZoom = 18

private fun mapWorldSize(zoom: Int): Double = mapTileSize * 2.0.pow(zoom)

private fun mapWorldPx(latitude: Double, longitude: Double, zoom: Int): Offset {
    val world = mapWorldSize(zoom)
    val x = (longitude + 180.0) / 360.0 * world
    val clamped = latitude.coerceIn(-85.05112878, 85.05112878)
    val radians = clamped * PI / 180.0
    val y = (1.0 - ln(Math.tan(radians) + 1.0 / Math.cos(radians)) / PI) / 2.0 * world
    return Offset(x.toFloat(), y.toFloat())
}

private fun mapLatLng(worldPx: Offset, zoom: Int): Pair<Double, Double> {
    val world = mapWorldSize(zoom)
    val longitude = worldPx.x / world * 360.0 - 180.0
    val normalized = (worldPx.y / world).coerceIn(0.0, 1.0)
    val latitude = atan(sinh(PI * (1.0 - 2.0 * normalized))) * 180.0 / PI
    return latitude to longitude
}

private class MapTiles(private val scope: CoroutineScope) {
    val images = mutableStateMapOf<String, ImageBitmap>()
    private val pending = mutableSetOf<String>()
    private val failed = mutableSetOf<String>()

    fun image(zoom: Int, x: Int, y: Int): ImageBitmap? {
        val key = "$zoom/$x/$y"
        images[key]?.let {
            return it
        }
        if (key in pending || key in failed) return null
        pending += key
        scope.launch {
            val loaded =
                withContext(Dispatchers.IO) {
                    runCatching {
                            val connection =
                                URL("https://tile.openstreetmap.org/$key.png").openConnection()
                                    as HttpURLConnection
                            connection.connectTimeout = 10000
                            connection.readTimeout = 10000
                            connection.setRequestProperty("User-Agent", "Tipot/1.0")
                            connection.inputStream.use { BitmapFactory.decodeStream(it) }
                        }
                        .getOrNull()
                }
            pending -= key
            if (loaded == null) failed += key else images[key] = loaded.asImageBitmap()
        }
        return null
    }
}

@Composable
fun MapPickerDialog(
    initial: LocationInfo?,
    onDismiss: () -> Unit,
    onPick: (Double, Double) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tiles = remember { MapTiles(scope) }
    var zoom by remember { mutableIntStateOf(15) }
    var center by remember {
        mutableStateOf(
            if (initial != null) initial.latitude to initial.longitude else 20.5937 to 78.9629
        )
    }
    var selected by remember {
        mutableStateOf(if (initial != null) initial.latitude to initial.longitude else null)
    }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var message by remember { mutableStateOf<String?>(null) }
    var locating by remember { mutableStateOf(false) }

    fun useCurrentLocation() {
        val position = currentLocation(context)
        if (position == null) {
            message = "Location is not available. Enable location services."
            return
        }
        center = position
        selected = position
        message = null
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            result ->
            locating = false
            if (result.values.any { it }) useCurrentLocation()
            else message = "Location permission is required."
        }

    LaunchedEffect(Unit) {
        if (initial == null) {
            val granted =
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) {
                locating = true
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    )
                )
            } else {
                useCurrentLocation()
            }
        }
    }

    val placeholderColor = MaterialTheme.colorScheme.surfaceContainerHigh

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close")
                    }
                    Text("Pick location", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            val point = selected
                            if (point != null) onPick(point.first, point.second)
                        },
                        enabled = selected != null,
                    ) {
                        Text("Save")
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Canvas(
                        modifier =
                            Modifier.fillMaxSize()
                                .onSizeChanged { canvasSize = it }
                                .pointerInput(zoom) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val start = down.position
                                        var last = start
                                        var moved = false
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change =
                                                event.changes.firstOrNull { it.id == down.id }
                                                    ?: break
                                            if (change.changedToUpIgnoreConsumed()) break
                                            val delta = change.position - last
                                            if (
                                                (change.position - start).getDistance() >
                                                    viewConfiguration.touchSlop
                                            ) {
                                                moved = true
                                            }
                                            if (moved && delta != Offset.Zero) {
                                                val current =
                                                    mapWorldPx(center.first, center.second, zoom)
                                                center =
                                                    mapLatLng(
                                                        Offset(
                                                            current.x - delta.x,
                                                            current.y - delta.y,
                                                        ),
                                                        zoom,
                                                    )
                                                change.consume()
                                            }
                                            last = change.position
                                        }
                                        if (!moved) {
                                            val size = canvasSize
                                            if (size.width > 0 && size.height > 0) {
                                                val current =
                                                    mapWorldPx(center.first, center.second, zoom)
                                                val topLeft =
                                                    Offset(
                                                        current.x - size.width / 2f,
                                                        current.y - size.height / 2f,
                                                    )
                                                selected =
                                                    mapLatLng(
                                                        Offset(
                                                            topLeft.x + start.x,
                                                            topLeft.y + start.y,
                                                        ),
                                                        zoom,
                                                    )
                                            }
                                        }
                                    }
                                }
                    ) {
                        val current = mapWorldPx(center.first, center.second, zoom)
                        val topLeft =
                            Offset(current.x - size.width / 2f, current.y - size.height / 2f)
                        val firstX = floor(topLeft.x / mapTileSize).toInt()
                        val lastX = floor((topLeft.x + size.width) / mapTileSize).toInt()
                        val firstY = floor(topLeft.y / mapTileSize).toInt()
                        val lastY = floor((topLeft.y + size.height) / mapTileSize).toInt()
                        val count = 1 shl zoom
                        for (tileX in firstX..lastX) {
                            for (tileY in firstY..lastY) {
                                if (tileY < 0 || tileY >= count) continue
                                val wrappedX = ((tileX % count) + count) % count
                                val left = tileX * mapTileSize - topLeft.x
                                val top = tileY * mapTileSize - topLeft.y
                                val image = tiles.image(zoom, wrappedX, tileY)
                                if (image != null) {
                                    drawImage(
                                        image = image,
                                        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                                        dstSize = IntSize(mapTileSize, mapTileSize),
                                    )
                                } else {
                                    drawRect(
                                        color = placeholderColor,
                                        topLeft = Offset(left, top),
                                        size = Size(mapTileSize.toFloat(), mapTileSize.toFloat()),
                                    )
                                }
                            }
                        }
                        selected?.let { point ->
                            val marker = mapWorldPx(point.first, point.second, zoom)
                            val markerOffset = Offset(marker.x - topLeft.x, marker.y - topLeft.y)
                            drawCircle(
                                color = Color(0xFFE53935),
                                radius = 12f,
                                center = markerOffset,
                            )
                            drawCircle(color = Color.White, radius = 5f, center = markerOffset)
                        }
                    }
                    Column(
                        modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MapControl(onClick = { zoom = (zoom + 1).coerceAtMost(maxMapZoom) }) {
                            Icon(Icons.Filled.Add, contentDescription = "Zoom in")
                        }
                        MapControl(onClick = { zoom = (zoom - 1).coerceAtLeast(minMapZoom) }) {
                            Icon(Icons.Filled.Remove, contentDescription = "Zoom out")
                        }
                        MapControl(
                            onClick = {
                                if (
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
                                        ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                ) {
                                    useCurrentLocation()
                                } else {
                                    permissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                        )
                                    )
                                }
                            }
                        ) {
                            Icon(Icons.Filled.MyLocation, contentDescription = "My location")
                        }
                    }
                    if (locating) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    Text(
                        "© OpenStreetMap",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp,
                        modifier =
                            Modifier.align(Alignment.BottomStart)
                                .padding(6.dp)
                                .background(
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                                    CircleShape,
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val point = selected
                    Text(
                        if (point == null) "Tap the map to pick a point"
                        else
                            String.format(
                                java.util.Locale.US,
                                "%.5f, %.5f",
                                point.first,
                                point.second,
                            ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    message?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                    Button(
                        onClick = {
                            val chosen = selected ?: return@Button
                            onPick(chosen.first, chosen.second)
                        },
                        enabled = selected != null,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null)
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("Use this location")
                    }
                }
            }
        }
    }
}

@Composable
private fun MapControl(onClick: () -> Unit, content: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = Modifier.size(44.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) { content() }
    }
}
