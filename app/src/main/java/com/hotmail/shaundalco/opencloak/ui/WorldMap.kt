package com.hotmail.shaundalco.opencloak.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.VectorConverter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.hotmail.shaundalco.opencloak.R
import com.hotmail.shaundalco.opencloak.data.GeoPoint
import com.hotmail.shaundalco.opencloak.data.Location
import com.hotmail.shaundalco.opencloak.data.MAP_HEIGHT
import com.hotmail.shaundalco.opencloak.data.MAP_WIDTH
import com.hotmail.shaundalco.opencloak.data.project
import com.hotmail.shaundalco.opencloak.ui.theme.MapColors
import com.hotmail.shaundalco.opencloak.vpn.VpnState
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Where the map rests when nothing on it is selected. */
private val Europe = GeoPoint(45.0, 15.0)

/**
 * The world map, centred on the selected location. It is dim while disconnected; a live connection
 * lights the area around its server and leaves the rest of the world dark.
 *
 * [bottomInset] is how much of the bottom is covered by other content.
 */
@Composable
fun WorldMap(
    locations: List<Location>,
    selected: Location?,
    vpn: VpnState,
    onSelect: (Location) -> Unit,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val image = ImageBitmap.imageResource(R.drawable.worldmap)
    val connected = vpn is VpnState.On
    val connecting = vpn is VpnState.Connecting

    val target = selected?.position ?: Europe
    val centre = remember { Animatable(project(target).toOffset(), Offset.VectorConverter) }
    LaunchedEffect(target) {
        centre.animateTo(project(target).toOffset(), tween(700, easing = LinearOutSlowInEasing))
    }

    val brightness by animateFloatAsState(
        when {
            connected -> 1.75f
            connecting -> 1.25f
            else -> 1.05f
        },
        tween(900),
        label = "brightness",
    )
    val saturation by animateFloatAsState(if (connected) 1.15f else 0.75f, tween(900), label = "saturation")
    val shade by animateFloatAsState(if (connected) 0.86f else 0f, tween(900), label = "shade")

    val scope = rememberCoroutineScope()
    BoxWithConstraints(modifier.clipToBounds().background(MapColors.Ground)) {
        // Large screens zoom in, so the edge of the artwork stays out of sight.
        val density = LocalDensity.current
        val unit = with(density) { maxOf(1.5.dp.toPx(), constraints.maxWidth / 680f) }
        val focus = with(density) {
            Offset(constraints.maxWidth / 2f, (constraints.maxHeight - bottomInset.toPx()) * 0.54f)
        }

        fun place(position: GeoPoint): Offset =
            (project(position).toOffset() - centre.value) * unit + focus

        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(unit) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        scope.launch {
                            val moved = centre.value - drag / unit
                            centre.snapTo(
                                Offset(
                                    moved.x.coerceIn(0f, MAP_WIDTH),
                                    moved.y.coerceIn(0f, MAP_HEIGHT),
                                )
                            )
                        }
                    }
                }
        ) {
            val origin = focus - centre.value * unit
            val filter = ColorMatrix().apply {
                setToSaturation(saturation)
                timesAssign(ColorMatrix().apply { setToScale(brightness, brightness, brightness, 1f) })
            }
            drawImage(
                image,
                dstOffset = IntOffset(origin.x.roundToInt(), origin.y.roundToInt()),
                dstSize = IntSize((MAP_WIDTH * unit).roundToInt(), (MAP_HEIGHT * unit).roundToInt()),
                colorFilter = ColorFilter.colorMatrix(filter),
                filterQuality = FilterQuality.Medium,
            )
            val light = selected?.position?.let(::place) ?: focus
            drawRect(
                Brush.radialGradient(
                    0.26f to Color.Transparent,
                    1f to MapColors.Ground.copy(alpha = shade),
                    center = light,
                    radius = 230.dp.toPx(),
                )
            )
            // Keeps the title and the status bar readable over bright land.
            drawRect(
                Brush.verticalGradient(
                    listOf(MapColors.Ground.copy(alpha = 0.6f), Color.Transparent),
                    endY = 120.dp.toPx(),
                )
            )
        }

        if (connecting) {
            val point = selected?.position ?: Europe
            Pulse(Modifier.centredAt { place(point) })
        }

        locations.forEach { location ->
            val position = location.position ?: return@forEach
            key(location.key) {
                Pin(
                    name = location.name,
                    selected = location.key == selected?.key,
                    connected = connected,
                    onClick = { onSelect(location) },
                    modifier = Modifier.centredAt { place(position) },
                )
            }
        }
    }
}

private val PinTouchSize = 44.dp

private fun Modifier.centredAt(point: () -> Offset) = this
    .offset {
        val half = PinTouchSize.toPx() / 2
        IntOffset((point().x - half).roundToInt(), (point().y - half).roundToInt())
    }
    .size(PinTouchSize)

@Composable
private fun Pin(
    name: String,
    selected: Boolean,
    connected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val ring by animateColorAsState(
        if (connected) MapColors.Connected else MapColors.Bronze, label = "ring"
    )
    Box(
        modifier
            .semantics {
                contentDescription = name
                this.selected = selected
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(Modifier.size(22.dp).background(MapColors.Ground, CircleShape).border(5.dp, ring, CircleShape))
        } else {
            Box(
                Modifier.size(12.dp).background(MapColors.Ink, CircleShape)
                    .border(2.dp, MapColors.Ground, CircleShape)
            )
        }
    }
}

@Composable
private fun Pulse(modifier: Modifier) {
    val progress by rememberInfiniteTransition(label = "pulse").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1600, easing = LinearOutSlowInEasing)), label = "pulse"
    )
    Canvas(modifier) {
        drawCircle(
            MapColors.Bronze.copy(alpha = 1f - progress),
            radius = (28 + 60 * progress).dp.toPx(),
            style = Stroke(2.dp.toPx()),
        )
    }
}

private fun Pair<Float, Float>.toOffset() = Offset(first, second)
