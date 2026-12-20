package com.example.ui.driver

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.example.data.Ride
import com.example.data.RideStatus
import com.example.data.UiState
import com.example.data.VehicleTier
import com.example.ui.DevezViewModel
import com.example.ui.components.BrandCompactHeader
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ExternalActions
import com.example.ui.components.MetricTile
import com.example.ui.components.RideStatusPill
import com.example.ui.components.TripRatingDialog
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.DutyEmerald
import com.example.ui.theme.DutyEmeraldContainer
import com.example.ui.theme.SedanNavyContainer

@Composable
fun DriverScreen(
    viewModel: DevezViewModel,
    userName: String
) {
    val context = LocalContext.current
    val driverState by viewModel.myDriverProfile.collectAsStateWithLifecycle()
    val assignedState by viewModel.driverAssignedRides.collectAsStateWithLifecycle()
    val openState by viewModel.openRequests.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    val driverProfile = (driverState as? UiState.Success)?.data
    val assignedRides = (assignedState as? UiState.Success)?.data ?: emptyList()
    val openRides = (openState as? UiState.Success)?.data ?: emptyList()

    val activeTrip = assignedRides.firstOrNull {
        it.statusEnum == RideStatus.MATCHED ||
            it.statusEnum == RideStatus.EN_ROUTE_PICKUP ||
            it.statusEnum == RideStatus.ARRIVED ||
            it.statusEnum == RideStatus.IN_PROGRESS
    }
    val completedToRate = assignedRides.filter {
        it.statusEnum == RideStatus.COMPLETED && it.driverRatingGiven == 0L
    }
    val isOnline = driverProfile?.online == true

    var showVehicleDialog by remember { mutableStateOf(false) }
    var passengerToRate by remember { mutableStateOf<Ride?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            BrandCompactHeader(
                title = "DRIVER CONSOLE",
                subtitle = if (isOnline) "DUTY ACTIVE · ACCEPTING TRIPS" else "OFFLINE · READY WHEN YOU ARE",
                trailing = {
                    IconButton(
                        onClick = { showVehicleDialog = true },
                        modifier = Modifier.testTag("edit_vehicle_button")
                    ) {
                        Icon(
                            Icons.Outlined.Edit,
                            contentDescription = "Configure vehicle",
                            tint = ChampagneGold
                        )
                    }
                }
            )
        }

        item {
            DutyToggleCard(
                driver = driverProfile,
                isOnline = isOnline,
                isBusy = isBusy,
                onToggle = { target ->
                    viewModel.toggleDriverOnline(driverProfile, target, userName)
                },
                onConfigureVehicle = { showVehicleDialog = true }
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    label = "Earnings",
                    value = FareCalculator.formatCurrency(driverProfile?.todayEarnings ?: 0.0),
                    accent = ChampagneGold,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Trips",
                    value = "${driverProfile?.tripCount ?: 0L}",
                    accent = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Rating",
                    value = String.format(java.util.Locale.UK, "%.1f ★", driverProfile?.rating ?: 4.9),
                    accent = DutyEmerald,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Active trip card
        if (activeTrip != null) {
            item {
                Text(
                    text = "Active Trip",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            item {
                DriverActiveTripCard(
                    ride = activeTrip,
                    isBusy = isBusy,
                    onAccept = {
                        driverProfile?.let { viewModel.acceptRide(activeTrip, it) }
                    },
                    onDecline = { viewModel.declineRide(activeTrip) },
                    onProgress = { next -> viewModel.progressRideStatus(activeTrip, next) },
                    onNavigate = {
                        val destLat = if (activeTrip.statusEnum == RideStatus.IN_PROGRESS) activeTrip.dropoffLat else activeTrip.pickupLat
                        val destLng = if (activeTrip.statusEnum == RideStatus.IN_PROGRESS) activeTrip.dropoffLng else activeTrip.pickupLng
                        val label = if (activeTrip.statusEnum == RideStatus.IN_PROGRESS) activeTrip.dropoffAddress else activeTrip.pickupAddress
                        ExternalActions.openMapsNavigation(context, destLat, destLng, label)
                    }
                )
            }
        }

        // Completed trips awaiting driver rating of passenger
        if (completedToRate.isNotEmpty()) {
            item {
                Text(
                    text = "Rate Completed Trips",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            items(completedToRate, key = { "rate_${it.id}" }) { ride ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = DutyEmerald)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ride.riderName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "${FareCalculator.formatCurrency(ride.finalFare, ride.currency)} · ${ride.dropoffAddress}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                        Button(
                            onClick = { passengerToRate = ride },
                            modifier = Modifier.testTag("rate_passenger_button")
                        ) {
                            Icon(Icons.Rounded.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Rate")
                        }
                    }
                }
            }
        }

        // Incoming open REQUESTED queue
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Incoming Requests (${openRides.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (!isOnline) {
                    Text(
                        text = "Go online to accept",
                        style = MaterialTheme.typography.labelSmall,
                        color = ChampagneGold
                    )
                }
            }
        }

        if (openRides.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.Inbox,
                    title = "No pending requests",
                    description = "New customer bookings will appear here in real time. Make sure your duty toggle is Online."
                )
            }
        } else {
            items(openRides, key = { it.id }) { ride ->
                IncomingRequestCard(
                    ride = ride,
                    canAccept = isOnline && driverProfile != null && activeTrip == null && !isBusy,
                    onAccept = {
                        driverProfile?.let { viewModel.acceptRide(ride, it) }
                    }
                )
            }
        }
    }

    if (showVehicleDialog) {
        VehicleConfigDialog(
            initial = driverProfile,
            fallbackName = userName,
            onDismiss = { showVehicleDialog = false },
            onSave = { name, model, plate, tier, seats ->
                viewModel.saveDriverVehicleAndDuty(
                    displayName = name,
                    vehicleModel = model,
                    vehiclePlate = plate,
                    vehicleTier = tier,
                    seatCount = seats,
                    online = driverProfile?.online ?: true
                )
                showVehicleDialog = false
            }
        )
    }

    passengerToRate?.let { ride ->
        TripRatingDialog(
            title = stringResource(R.string.rate_passenger_title),
            subtitle = "Rate your trip experience with ${ride.riderName}.",
            quickTags = listOf("Punctual", "Polite", "Clear Pickup", "Respectful", "Cash Ready"),
            onDismiss = { passengerToRate = null },
            onSubmit = { stars, feedback ->
                viewModel.submitDriverRating(ride.id, stars, feedback)
                passengerToRate = null
            }
        )
    }
}

@Composable
private fun DutyToggleCard(
    driver: DriverProfile?,
    isOnline: Boolean,
    isBusy: Boolean,
    onToggle: (Boolean) -> Unit,
    onConfigureVehicle: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (isOnline) DutyEmeraldContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (isOnline) DutyEmerald.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(if (isOnline) DutyEmerald.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = null,
                    tint = if (isOnline) DutyEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isOnline) "You're Online" else "You're Offline",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = driver?.let { "${it.vehicleModel} · ${it.vehiclePlate}" } ?: "Tap edit to register vehicle",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = isOnline,
                onCheckedChange = { if (!isBusy) onToggle(it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF062519),
                    checkedTrackColor = DutyEmerald
                ),
                modifier = Modifier.testTag("driver_duty_switch")
            )
        }
    }
}

@Composable
private fun IncomingRequestCard(
    ride: Ride,
    canAccept: Boolean,
    onAccept: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.35f)),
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
                Column {
                    Text(
                        text = ride.riderName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${ride.tierEnum.displayName} · ${ride.distanceKm} km · ${ride.paymentMethodLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = FareCalculator.formatCurrency(ride.estimatedFare, ride.currency),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = ChampagneGold
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("From: ${ride.pickupAddress}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("To: ${ride.dropoffAddress}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            }

            Button(
                onClick = onAccept,
                enabled = canAccept,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("accept_ride_button")
            ) {
                Text(stringResource(R.string.driver_accept), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun DriverActiveTripCard(
    ride: Ride,
    isBusy: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onProgress: (RideStatus) -> Unit,
    onNavigate: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SedanNavyContainer,
        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RideStatusPill(ride.statusEnum)
                Text(
                    text = FareCalculator.formatCurrency(ride.estimatedFare, ride.currency),
                    style = MaterialTheme.typography.titleLarge,
                    color = ChampagneGold
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Passenger: ${ride.riderName}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text("Pickup: ${ride.pickupAddress}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Drop-off: ${ride.dropoffAddress}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                Text("Payment: ${ride.paymentMethodLabel} · Ref ${ride.paymentRef}", style = MaterialTheme.typography.labelSmall, color = ChampagneGold)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onNavigate,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Outlined.Navigation, contentDescription = stringResource(R.string.cd_navigate_maps), modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Navigate")
                }

                when (ride.statusEnum) {
                    RideStatus.MATCHED -> {
                        OutlinedButton(
                            onClick = onDecline,
                            enabled = !isBusy,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertCrimson),
                            border = BorderStroke(1.dp, AlertCrimson.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(stringResource(R.string.driver_decline))
                        }
                        Button(
                            onClick = onAccept,
                            enabled = !isBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("confirm_matched_button")
                        ) {
                            Text("Start Pickup")
                        }
                    }
                    RideStatus.EN_ROUTE_PICKUP -> {
                        Button(
                            onClick = { onProgress(RideStatus.ARRIVED) },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("mark_arrived_button")
                        ) {
                            Text(stringResource(R.string.driver_arrived))
                        }
                    }
                    RideStatus.ARRIVED -> {
                        Button(
                            onClick = { onProgress(RideStatus.IN_PROGRESS) },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("start_trip_button")
                        ) {
                            Text(stringResource(R.string.driver_start_trip))
                        }
                    }
                    RideStatus.IN_PROGRESS -> {
                        Button(
                            onClick = { onProgress(RideStatus.COMPLETED) },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DutyEmerald, contentColor = Color(0xFF062519)),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("complete_trip_button")
                        ) {
                            Text(stringResource(R.string.driver_complete_trip), fontWeight = FontWeight.Bold)
                        }
                    }
                    else -> {}
                }
            }
        }
    }
}

@Composable
private fun VehicleConfigDialog(
    initial: DriverProfile?,
    fallbackName: String,
    onDismiss: () -> Unit,
    onSave: (name: String, model: String, plate: String, tier: VehicleTier, seats: Long) -> Unit
) {
    var name by remember { mutableStateOf(initial?.displayName?.ifBlank { fallbackName } ?: fallbackName) }
    var model by remember { mutableStateOf(initial?.vehicleModel ?: "Skoda Superb Navy") }
    var plate by remember { mutableStateOf(initial?.vehiclePlate ?: "DV26 CAB") }
    var tier by remember { mutableStateOf(VehicleTier.fromRaw(initial?.vehicleTier)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Driver Vehicle Details", style = MaterialTheme.typography.headlineMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 60) name = it },
                    label = { Text("Driver name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { if (it.length <= 60) model = it },
                    label = { Text("Vehicle make & model") },
                    leadingIcon = { Icon(Icons.Outlined.DirectionsCar, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = plate,
                    onValueChange = { if (it.length <= 16) plate = it.uppercase() },
                    label = { Text("Registration plate") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VehicleTier.entries.forEach { t ->
                        FilterChip(
                            selected = t == tier,
                            onClick = { tier = t },
                            label = { Text(t.name.lowercase().replaceFirstChar { it.uppercase() }) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = ChampagneGold
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, model, plate, tier, tier.seats.toLong()) },
                modifier = Modifier.testTag("save_vehicle_button")
            ) {
                Text("Save Vehicle")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
