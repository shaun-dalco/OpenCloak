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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.hotmail.shaundalco.opencloak.data.GeoPoint
import com.hotmail.shaundalco.opencloak.data.Location
import com.hotmail.shaundalco.opencloak.data.MAP_HEIGHT
import com.hotmail.shaundalco.opencloak.data.MAP_WIDTH
import com.hotmail.shaundalco.opencloak.data.project
import com.hotmail.shaundalco.opencloak.vpn.VpnState
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Where the map rests when nothing on it is selected. */
private val Europe = GeoPoint(45.0, 15.0)

/**
 * The world map, centred on the selected location. The selected country is filled in, faintly while
 * disconnected and in the "connected" colour once the VPN is up. The map wraps around sideways.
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
    val assets = LocalContext.current.assets
    val outlines = remember { loadWorldOutlines(assets) }
    val connecting = vpn is VpnState.Connecting

    val colors = MaterialTheme.colorScheme
    val land = lerp(colors.background, colors.outlineVariant, 0.7f)
    val landWithServers = lerp(colors.outlineVariant, colors.outline, 0.25f)
    val accent by animateColorAsState(
        if (vpn is VpnState.On) colors.tertiary else colors.primary, tween(600), label = "accent"
    )
    val strength by animateFloatAsState(
        when (vpn) {
            is VpnState.On -> 1f
            is VpnState.Connecting -> 0.7f
            else -> 0.45f
        },
        tween(600),
        label = "strength",
    )
    val served = remember(locations) { locations.mapNotNull { it.countryCode }.toSet() }

    val target = selected?.position ?: Europe
    val centre = remember { Animatable(project(target).toOffset(), Offset.VectorConverter) }
    LaunchedEffect(target) {
        val end = project(target).toOffset().nearestTo(centre.value.x)
        centre.animateTo(end, tween(700, easing = LinearOutSlowInEasing))
    }

    val scope = rememberCoroutineScope()
    BoxWithConstraints(modifier.clipToBounds().background(colors.background)) {
        // Large screens zoom in, so the world is never shown twice side by side.
        val density = LocalDensity.current
        val unit = with(density) { maxOf(1.8.dp.toPx(), constraints.maxWidth / 680f) }
        val focus = with(density) {
            Offset(constraints.maxWidth / 2f, (constraints.maxHeight - bottomInset.toPx()) * 0.54f)
        }

        fun place(position: GeoPoint): Offset =
            (project(position).toOffset().nearestTo(centre.value.x) - centre.value) * unit + focus

        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(unit) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        scope.launch {
                            val moved = centre.value - drag / unit
                            centre.snapTo(Offset(moved.x, moved.y.coerceIn(0f, MAP_HEIGHT)))
                        }
                    }
                }
        ) {
            val origin = focus - centre.value * unit
            val visible = Rect(-origin / unit, size / unit)
            val border = Stroke(0.75.dp.toPx() / unit)
            withTransform({
                translate(origin.x, origin.y)
                scale(unit, unit, Offset.Zero)
            }) {
                val firstCopy = floor(visible.left / MAP_WIDTH).toInt()
                val lastCopy = floor(visible.right / MAP_WIDTH).toInt()
                for (copy in firstCopy..lastCopy) {
                    val shift = copy * MAP_WIDTH
                    translate(left = shift) {
                        for (country in outlines) {
                            if (!country.bounds.translate(shift, 0f).overlaps(visible)) continue
                            val fill = when (country.code) {
                                selected?.countryCode -> lerp(land, accent, strength)
                                in served -> landWithServers
                                else -> land
                            }
                            drawPath(country.path, fill)
                            drawPath(country.path, colors.background, style = border)
                        }
                    }
                }
            }
        }

        if (connecting) {
            val point = selected?.position ?: Europe
            Pulse(accent, Modifier.centredAt { place(point) })
        }

        locations.forEach { location ->
            val position = location.position ?: return@forEach
            key(location.key) {
                Pin(
                    name = location.name,
                    selected = location.key == selected?.key,
                    accent = accent,
                    onClick = { onSelect(location) },
                    modifier = Modifier.centredAt { place(position) },
                )
            }
        }
    }
}

/** The copy of this point that is closest to [x] on a map that repeats sideways. */
private fun Offset.nearestTo(x: Float) =
    copy(x = this.x + MAP_WIDTH * ((x - this.x) / MAP_WIDTH).roundToInt())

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
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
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
        if (selected) Box(Modifier.size(28.dp).background(accent.copy(alpha = 0.25f), CircleShape))
        Box(
            Modifier
                .size(if (selected) 12.dp else 10.dp)
                .background(colors.background, CircleShape)
                .padding(2.dp)
                .background(if (selected) accent else colors.onSurfaceVariant, CircleShape)
        )
    }
}

@Composable
private fun Pulse(color: Color, modifier: Modifier) {
    val progress by rememberInfiniteTransition(label = "pulse").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1600, easing = LinearOutSlowInEasing)), label = "pulse"
    )
    Canvas(modifier) {
        drawCircle(
            color.copy(alpha = 1f - progress),
            radius = (12 + 60 * progress).dp.toPx(),
            style = Stroke(2.dp.toPx()),
        )
    }
}

private fun Pair<Float, Float>.toOffset() = Offset(first, second)
