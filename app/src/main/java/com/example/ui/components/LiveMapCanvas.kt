package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DriverProfile
import com.example.data.LocationTracker
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ChampagneGoldBright
import com.example.ui.theme.DutyEmerald
import com.example.ui.theme.SedanNavy
import com.example.ui.theme.SedanNavyLight

/**
 * Executive dark-mode vector cartographic map canvas.
 * Maps real lat/lng coordinates for pickup, drop-off, live GPS fix, nearby online drivers,
 * and the active assigned Devez sedan without requiring an external Maps API key.
 */
@Composable
fun LiveMapCanvas(
    pickupLat: Double,
    pickupLng: Double,
    dropoffLat: Double?,
    dropoffLng: Double?,
    driverLat: Double?,
    driverLng: Double?,
    onlineDrivers: List<DriverProfile>,
    liveGpsActive: Boolean,
    hudLabel: String,
    onRecenter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "gps_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_radius"
    )

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color(0xFF10141D),
        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.25f)),
        modifier = modifier
            .fillMaxWidth()
            .height(250.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Atmospheric charcoal-navy backdrop
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF1A2232), Color(0xFF0E121A)),
                        center = Offset(w * 0.5f, h * 0.45f),
                        radius = w * 0.85f
                    )
                )

                // Stylized city blocks & subtle river curve
                drawCityGrid(w, h)

                // Compute bounding projection around active coordinates
                val allLats = buildList {
                    add(pickupLat)
                    if (dropoffLat != null) add(dropoffLat)
                    if (driverLat != null) add(driverLat)
                    onlineDrivers.take(6).forEach { add(it.latitude) }
                }
                val allLngs = buildList {
                    add(pickupLng)
                    if (dropoffLng != null) add(dropoffLng)
                    if (driverLng != null) add(driverLng)
                    onlineDrivers.take(6).forEach { add(it.longitude) }
                }

                val minLat = allLats.minOrNull() ?: (pickupLat - 0.02)
                val maxLat = allLats.maxOrNull() ?: (pickupLat + 0.02)
                val minLng = allLngs.minOrNull() ?: (pickupLng - 0.02)
                val maxLng = allLngs.maxOrNull() ?: (pickupLng + 0.02)

                val latSpan = maxOf(0.018, (maxLat - minLat) * 1.65)
                val lngSpan = maxOf(0.024, (maxLng - minLng) * 1.65)
                val centerLat = (minLat + maxLat) / 2.0
                val centerLng = (minLng + maxLng) / 2.0

                fun project(lat: Double, lng: Double): Offset {
                    val nx = ((lng - (centerLng - lngSpan / 2.0)) / lngSpan).toFloat().coerceIn(0.1f, 0.9f)
                    val ny = (1.0 - (lat - (centerLat - latSpan / 2.0)) / latSpan).toFloat().coerceIn(0.18f, 0.82f)
                    return Offset(nx * w, ny * h)
                }

                val pickupPt = project(pickupLat, pickupLng)
                val dropPt = if (dropoffLat != null && dropoffLng != null) project(dropoffLat, dropoffLng) else null

                // Route curve
                if (dropPt != null) {
                    val mid = Offset((pickupPt.x + dropPt.x) / 2f, minOf(pickupPt.y, dropPt.y) - h * 0.14f)
                    val routePath = Path().apply {
                        moveTo(pickupPt.x, pickupPt.y)
                        quadraticTo(mid.x, mid.y, dropPt.x, dropPt.y)
                    }
                    // Outer soft glow
                    drawPath(
                        path = routePath,
                        color = ChampagneGold.copy(alpha = 0.22f),
                        style = Stroke(width = 14f, cap = StrokeCap.Round)
                    )
                    // Primary gold route line
                    drawPath(
                        path = routePath,
                        color = ChampagneGold,
                        style = Stroke(
                            width = 5f,
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 10f), phase = -pulse * 28f)
                        )
                    )
                }

                // Nearby online drivers
                onlineDrivers.take(6).forEach { driver ->
                    val pt = project(driver.latitude, driver.longitude)
                    drawCabMarker(pt, Color(0xFF3E6CB0), ChampagneGold.copy(alpha = 0.8f), radius = 11f)
                }

                // Pickup pin with live GPS radar pulse
                drawCircle(
                    color = DutyEmerald.copy(alpha = (1f - pulse) * 0.45f),
                    radius = 16f + pulse * 36f,
                    center = pickupPt
                )
                drawCircle(color = DutyEmerald, radius = 11f, center = pickupPt)
                drawCircle(color = Color(0xFF0E1015), radius = 4.5f, center = pickupPt)

                // Drop-off pin
                if (dropPt != null) {
                    drawCircle(color = ChampagneGold.copy(alpha = 0.28f), radius = 20f, center = dropPt)
                    drawCircle(color = ChampagneGoldBright, radius = 10f, center = dropPt)
                    drawCircle(color = Color(0xFF1B1508), radius = 4f, center = dropPt)
                }

                // Active matched/en-route Devez sedan marker
                if (driverLat != null && driverLng != null) {
                    val dPt = project(driverLat, driverLng)
                    drawCircle(
                        color = SedanNavyLight.copy(alpha = (1f - pulse) * 0.55f),
                        radius = 18f + pulse * 26f,
                        center = dPt
                    )
                    drawCabMarker(dPt, SedanNavy, ChampagneGoldBright, radius = 16f)
                }
            }

            // Top floating HUD pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xFF0E1015).copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, if (liveGpsActive) DutyEmerald.copy(alpha = 0.45f) else ChampagneGold.copy(alpha = 0.3f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (liveGpsActive) DutyEmerald else ChampagneGold)
                        )
                        Text(
                            text = hudLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = Color(0xFF0E1015).copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.35f))
                ) {
                    IconButton(
                        onClick = onRecenter,
                        modifier = Modifier.testTag("map_recenter_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MyLocation,
                            contentDescription = stringResource(R.string.cd_recenter_gps),
                            tint = ChampagneGold,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Bottom subtle live coordinate readout
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF0E1015).copy(alpha = 0.82f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
            ) {
                Text(
                    text = "GPS ${LocationTracker.formatCoords(driverLat ?: pickupLat, driverLng ?: pickupLng)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }
    }
}

private fun DrawScope.drawCityGrid(w: Float, h: Float) {
    // Stylized park block
    drawRoundRect(
        color = Color(0xFF162420),
        topLeft = Offset(w * 0.14f, h * 0.24f),
        size = Size(w * 0.18f, h * 0.24f),
        cornerRadius = CornerRadius(14f, 14f)
    )
    // Stylized river ribbon
    val river = Path().apply {
        moveTo(0f, h * 0.72f)
        cubicTo(w * 0.28f, h * 0.56f, w * 0.62f, h * 0.88f, w, h * 0.66f)
    }
    drawPath(
        path = river,
        color = Color(0xFF172740),
        style = Stroke(width = 24f, cap = StrokeCap.Round)
    )

    // Secondary street grid
    val minorColor = Color(0xFF1F2635)
    for (i in 1..7) {
        val x = w * (i / 8f)
        drawLine(minorColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1.6f)
    }
    for (j in 1..5) {
        val y = h * (j / 6f)
        drawLine(minorColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.6f)
    }

    // Major arterial avenues
    val majorColor = Color(0xFF2B3549)
    drawLine(majorColor, Offset(0f, h * 0.34f), Offset(w, h * 0.30f), strokeWidth = 5f)
    drawLine(majorColor, Offset(w * 0.42f, 0f), Offset(w * 0.58f, h), strokeWidth = 5.5f)
    drawLine(majorColor, Offset(w * 0.18f, h), Offset(w * 0.84f, 0f), strokeWidth = 3.5f)
}

private fun DrawScope.drawCabMarker(
    center: Offset,
    bodyColor: Color,
    ringColor: Color,
    radius: Float
) {
    drawCircle(color = ringColor, radius = radius + 2.5f, center = center)
    drawCircle(color = bodyColor, radius = radius, center = center)
    // Stylized sedan roof highlight
    drawRoundRect(
        color = Color.White.copy(alpha = 0.88f),
        topLeft = Offset(center.x - radius * 0.48f, center.y - radius * 0.28f),
        size = Size(radius * 0.96f, radius * 0.56f),
        cornerRadius = CornerRadius(4f, 4f)
    )
}
