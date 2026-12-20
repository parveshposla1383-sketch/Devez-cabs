package com.example.ui.rider

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.AirportShuttle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.DriverProfile
import com.example.data.FareCalculator
import com.example.data.PaymentMethod
import com.example.data.PresetLocations
import com.example.data.Ride
import com.example.data.RideStatus
import com.example.data.UiState
import com.example.data.VehicleTier
import com.example.ui.DevezViewModel
import com.example.ui.components.BrandCompactHeader
import com.example.ui.components.ExternalActions
import com.example.ui.components.LiveMapCanvas
import com.example.ui.components.RideStatusPill
import com.example.ui.components.TripRatingDialog
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.DutyEmerald
import com.example.ui.theme.SedanNavy
import com.example.ui.theme.SedanNavyContainer

@Composable
fun RiderScreen(
    viewModel: DevezViewModel,
    userName: String,
    onRequestLocationPermission: () -> Unit,
    onOpenDriverTab: () -> Unit,
    onOpenWalletTab: () -> Unit
) {
    val context = LocalContext.current
    val pickup by viewModel.pickupPoint.collectAsStateWithLifecycle()
    val dropoff by viewModel.dropoffPoint.collectAsStateWithLifecycle()
    val selectedTier by viewModel.selectedTier.collectAsStateWithLifecycle()
    val selectedPaymentId by viewModel.selectedPaymentId.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val hasLocPerm by viewModel.hasLocationPermission.collectAsStateWithLifecycle()
    val gpsFix by viewModel.gpsFix.collectAsStateWithLifecycle()

    val ridesState by viewModel.riderRides.collectAsStateWithLifecycle()
    val driversState by viewModel.onlineDrivers.collectAsStateWithLifecycle()
    val paymentsState by viewModel.paymentMethods.collectAsStateWithLifecycle()

    val onlineDrivers = (driversState as? UiState.Success)?.data ?: emptyList()
    val allRides = (ridesState as? UiState.Success)?.data ?: emptyList()
    val activeRide = allRides.firstOrNull { it.statusEnum.isActive }
    val unratedCompleted = allRides.firstOrNull { it.statusEnum == RideStatus.COMPLETED && it.riderRatingGiven == 0L }
    val paymentMethods = (paymentsState as? UiState.Success)?.data ?: emptyList()
    val chosenPayment = paymentMethods.firstOrNull { it.id == selectedPaymentId }
        ?: paymentMethods.firstOrNull { it.defaultMethod }
        ?: paymentMethods.firstOrNull()

    var ratingTargetRide by remember { mutableStateOf<Ride?>(null) }

    val distanceKm = FareCalculator.routeDistanceKm(pickup.lat, pickup.lng, dropoff.lat, dropoff.lng)
    val estEta = FareCalculator.estimateEtaMinutes(distanceKm, selectedTier)
    val estFare = FareCalculator.estimateFare(distanceKm, selectedTier)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            BrandCompactHeader(
                title = "DEVEZ CABS",
                subtitle = stringResource(R.string.brand_tagline).uppercase(),
                trailing = {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = SedanNavyContainer,
                        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "${onlineDrivers.size} online",
                            style = MaterialTheme.typography.labelSmall,
                            color = ChampagneGold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            )
        }

        if (!hasLocPerm) {
            item {
                LocationPermissionBanner(onRequest = onRequestLocationPermission)
            }
        }

        item {
            val mapHud = when {
                activeRide != null && activeRide.driverId.isNotBlank() ->
                    "${activeRide.statusEnum.label} · ${activeRide.etaMinutes} min ETA"
                activeRide != null -> "Waiting for Devez driver…"
                gpsFix != null -> "Live GPS Active"
                else -> "${onlineDrivers.size} nearby cabs"
            }
            LiveMapCanvas(
                pickupLat = activeRide?.pickupLat ?: pickup.lat,
                pickupLng = activeRide?.pickupLng ?: pickup.lng,
                dropoffLat = activeRide?.dropoffLat ?: dropoff.lat,
                dropoffLng = activeRide?.dropoffLng ?: dropoff.lng,
                driverLat = activeRide?.takeIf { it.driverId.isNotBlank() }?.driverLat,
                driverLng = activeRide?.takeIf { it.driverId.isNotBlank() }?.driverLng,
                onlineDrivers = onlineDrivers,
                liveGpsActive = gpsFix != null,
                hudLabel = mapHud,
                onRecenter = {
                    if (hasLocPerm) viewModel.useCurrentGpsForPickup() else onRequestLocationPermission()
                }
            )
        }

        // Prompt rating for most recently completed unrated trip
        if (activeRide == null && unratedCompleted != null) {
            item {
                PendingRatingBanner(
                    ride = unratedCompleted,
                    onRateClick = { ratingTargetRide = unratedCompleted }
                )
            }
        }

        if (activeRide != null) {
            item {
                ActiveRideCard(
                    ride = activeRide,
                    isBusy = isBusy,
                    onCancel = { viewModel.cancelRide(activeRide) },
                    onOpenDriverTab = onOpenDriverTab,
                    onShare = { ExternalActions.shareReceipt(context, activeRide) }
                )
            }
        } else {
            item {
                BookingCard(
                    pickupAddress = pickup.address,
                    dropoffAddress = dropoff.address,
                    onPickupChange = viewModel::setPickupAddressManual,
                    onDropoffChange = viewModel::setDropoffAddressManual,
                    onUseGps = {
                        if (hasLocPerm) viewModel.useCurrentGpsForPickup() else onRequestLocationPermission()
                    },
                    onPickDropoffPreset = viewModel::setDropoff,
                    distanceKm = distanceKm,
                    etaMin = estEta
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Select Your Fleet",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    VehicleTier.entries.forEach { tier ->
                        val tierFare = FareCalculator.estimateFare(distanceKm, tier)
                        val tierEta = FareCalculator.estimateEtaMinutes(distanceKm, tier)
                        TierOptionCard(
                            tier = tier,
                            fare = tierFare,
                            etaMin = tierEta,
                            selected = tier == selectedTier,
                            onSelect = { viewModel.selectTier(tier) }
                        )
                    }
                }
            }

            item {
                PaymentSelectorRow(
                    payment = chosenPayment,
                    onManageClick = onOpenWalletTab
                )
            }

            item {
                Button(
                    onClick = { viewModel.requestRide(userName, chosenPayment) },
                    enabled = !isBusy && dropoff.address.isNotBlank(),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("request_ride_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Rounded.DirectionsCar, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${stringResource(R.string.request_ride)} · ${FareCalculator.formatCurrency(estFare)}",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }
    }

    ratingTargetRide?.let { ride ->
        TripRatingDialog(
            title = stringResource(R.string.rate_trip_title),
            subtitle = "How was your ride with ${ride.driverName.ifBlank { "your Devez driver" }}?",
            quickTags = listOf("Smooth Driving", "Spotless Cab", "On Time", "Polite", "Great Route"),
            onDismiss = { ratingTargetRide = null },
            onSubmit = { stars, feedback ->
                viewModel.submitRiderRating(ride.id, stars, feedback)
                ratingTargetRide = null
            }
        )
    }
}

@Composable
private fun LocationPermissionBanner(onRequest: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SedanNavyContainer,
        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.GpsFixed,
                contentDescription = null,
                tint = ChampagneGold,
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.location_permission_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.location_permission_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onRequest, modifier = Modifier.testTag("grant_location_button")) {
                Text(stringResource(R.string.grant_location), color = ChampagneGold)
            }
        }
    }
}

@Composable
private fun BookingCard(
    pickupAddress: String,
    dropoffAddress: String,
    onPickupChange: (String) -> Unit,
    onDropoffChange: (String) -> Unit,
    onUseGps: () -> Unit,
    onPickDropoffPreset: (com.example.data.LocationPoint) -> Unit,
    distanceKm: Double,
    etaMin: Long
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Plan Your Journey",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "$distanceKm km · ~$etaMin min",
                    style = MaterialTheme.typography.labelSmall,
                    color = ChampagneGold
                )
            }

            OutlinedTextField(
                value = pickupAddress,
                onValueChange = onPickupChange,
                label = { Text(stringResource(R.string.pickup_label)) },
                leadingIcon = {
                    Icon(Icons.Outlined.MyLocation, contentDescription = null, tint = DutyEmerald)
                },
                trailingIcon = {
                    IconButton(onClick = onUseGps, modifier = Modifier.testTag("use_gps_pickup_button")) {
                        Icon(Icons.Rounded.GpsFixed, contentDescription = stringResource(R.string.use_current_gps), tint = ChampagneGold)
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pickup_input")
            )

            OutlinedTextField(
                value = dropoffAddress,
                onValueChange = onDropoffChange,
                label = { Text(stringResource(R.string.dropoff_label)) },
                leadingIcon = {
                    Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = ChampagneGold)
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dropoff_input")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PresetLocations.londonDefaults.forEach { loc ->
                    val active = dropoffAddress == loc.address
                    FilterChip(
                        selected = active,
                        onClick = { onPickDropoffPreset(loc) },
                        label = { Text(loc.label, style = MaterialTheme.typography.bodySmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = ChampagneGold
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun TierOptionCard(
    tier: VehicleTier,
    fare: Double,
    etaMin: Long,
    selected: Boolean,
    onSelect: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) ChampagneGold else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .testTag("tier_${tier.name.lowercase()}")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) SedanNavy else MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (tier == VehicleTier.MPV) Icons.Rounded.AirportShuttle else Icons.Rounded.DirectionsCar,
                    contentDescription = null,
                    tint = if (selected) ChampagneGold else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tier.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${tier.subtitle} · ${tier.seats} seats · ~$etaMin min",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = FareCalculator.formatCurrency(fare),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (selected) ChampagneGold else MaterialTheme.colorScheme.onSurface
                )
                if (selected) {
                    Text(
                        text = "Selected",
                        style = MaterialTheme.typography.labelSmall,
                        color = ChampagneGold
                    )
                }
            }
        }
    }
}

@Composable
private fun PaymentSelectorRow(
    payment: PaymentMethod?,
    onManageClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onManageClick)
            .testTag("payment_selector_row")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.CreditCard,
                contentDescription = null,
                tint = ChampagneGold,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = payment?.shortLabel ?: "Cash to Driver",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (payment != null) "Tokenized secure checkout" else "Tap to add a card or Google Pay",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "Change",
                style = MaterialTheme.typography.labelLarge,
                color = ChampagneGold
            )
        }
    }
}

@Composable
private fun ActiveRideCard(
    ride: Ride,
    isBusy: Boolean,
    onCancel: () -> Unit,
    onOpenDriverTab: () -> Unit,
    onShare: () -> Unit
) {
    val progress = when (ride.statusEnum) {
        RideStatus.REQUESTED -> 0.16f
        RideStatus.MATCHED -> 0.34f
        RideStatus.EN_ROUTE_PICKUP -> 0.54f
        RideStatus.ARRIVED -> 0.72f
        RideStatus.IN_PROGRESS -> 0.88f
        RideStatus.COMPLETED -> 1.0f
        RideStatus.CANCELLED -> 0f
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RideStatusPill(ride.statusEnum)
                IconButton(onClick = onShare, modifier = Modifier.testTag("share_active_ride")) {
                    Icon(
                        Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.cd_share_receipt),
                        tint = ChampagneGold
                    )
                }
            }

            LinearProgressIndicator(
                progress = { progress },
                color = ChampagneGold,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
            )

            if (ride.driverId.isBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = ChampagneGold,
                        strokeWidth = 2.5.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.matching_driver),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Automated dispatch is scanning nearby online cabs.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedButton(
                    onClick = onOpenDriverTab,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Open Driver Dashboard to Accept")
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SedanNavyContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(SedanNavy),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.Person, contentDescription = null, tint = ChampagneGold)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ride.driverName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${ride.vehicleModel} · ${ride.vehiclePlate}",
                                style = MaterialTheme.typography.bodySmall,
                                color = ChampagneGold
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = if (ride.etaMinutes > 0) "${ride.etaMinutes} min" else "Here",
                                style = MaterialTheme.typography.titleMedium,
                                color = DutyEmerald
                            )
                            Text(
                                text = "ETA",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Pickup: ${ride.pickupAddress}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Drop-off: ${ride.dropoffAddress}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${ride.paymentMethodLabel} (${ride.paymentStatusEnum.label})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = FareCalculator.formatCurrency(ride.estimatedFare, ride.currency),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = ChampagneGold
                    )
                }
            }

            OutlinedButton(
                onClick = onCancel,
                enabled = !isBusy,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, AlertCrimson.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertCrimson),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("cancel_ride_button")
            ) {
                Text(stringResource(R.string.cancel_ride))
            }
        }
    }
}

@Composable
private fun PendingRatingBanner(
    ride: Ride,
    onRateClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = DutyEmerald, modifier = Modifier.size(28.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Trip Completed · ${FareCalculator.formatCurrency(ride.finalFare, ride.currency)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "Rate ${ride.driverName.ifBlank { "your driver" }} to complete your receipt.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(onClick = onRateClick, modifier = Modifier.testTag("rate_completed_ride_button")) {
                Icon(Icons.Rounded.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Rate")
            }
        }
    }
}
