package com.example.ui.trips

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.FareCalculator
import com.example.data.Ride
import com.example.data.RideStatus
import com.example.data.UiState
import com.example.ui.DevezViewModel
import com.example.ui.components.BrandCompactHeader
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ExternalActions
import com.example.ui.components.RideStatusPill
import com.example.ui.components.TripRatingDialog
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.DutyEmerald
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun TripsScreen(
    viewModel: DevezViewModel
) {
    val context = LocalContext.current
    val riderRidesState by viewModel.riderRides.collectAsStateWithLifecycle()
    val driverRidesState by viewModel.driverAssignedRides.collectAsStateWithLifecycle()

    val riderRides = (riderRidesState as? UiState.Success)?.data ?: emptyList()
    val driverRides = (driverRidesState as? UiState.Success)?.data ?: emptyList()

    var tabIndex by remember { mutableIntStateOf(0) } // 0 = Rider, 1 = Driver
    val displayed = if (tabIndex == 0) riderRides else driverRides

    var ratingTarget by remember { mutableStateOf<Pair<Ride, Boolean>?>(null) } // Pair(ride, isRiderRatingDriver)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            BrandCompactHeader(
                title = "TRIPS & RECEIPTS",
                subtitle = "${riderRides.size} RIDES · ${driverRides.size} DRIVEN"
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(
                    selected = tabIndex == 0,
                    onClick = { tabIndex = 0 },
                    label = { Text("As Customer (${riderRides.size})") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = ChampagneGold
                    ),
                    modifier = Modifier.testTag("trips_customer_filter")
                )
                FilterChip(
                    selected = tabIndex == 1,
                    onClick = { tabIndex = 1 },
                    label = { Text("As Driver (${driverRides.size})") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = ChampagneGold
                    ),
                    modifier = Modifier.testTag("trips_driver_filter")
                )
            }
        }

        if (displayed.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.ReceiptLong,
                    title = if (tabIndex == 0) "No rides booked yet" else "No completed driver trips yet",
                    description = if (tabIndex == 0) {
                        "Book a Devez Cab from the Ride tab to track live GPS updates and receive digital receipts."
                    } else {
                        "Accept an incoming trip request from the Driver Console to track earnings and ratings here."
                    }
                )
            }
        } else {
            items(displayed, key = { "${tabIndex}_${it.id}" }) { ride ->
                TripReceiptCard(
                    ride = ride,
                    asRider = tabIndex == 0,
                    onShare = { ExternalActions.shareReceipt(context, ride) },
                    onRate = { ratingTarget = ride to (tabIndex == 0) }
                )
            }
        }
    }

    ratingTarget?.let { (ride, isRider) ->
        TripRatingDialog(
            title = if (isRider) stringResource(R.string.rate_trip_title) else stringResource(R.string.rate_passenger_title),
            subtitle = if (isRider) {
                "Rate your driver ${ride.driverName.ifBlank { "for this trip" }}."
            } else {
                "Rate your passenger ${ride.riderName}."
            },
            quickTags = if (isRider) {
                listOf("Smooth Driving", "Spotless Cab", "On Time", "Polite")
            } else {
                listOf("Punctual", "Polite", "Clear Pickup", "Respectful")
            },
            onDismiss = { ratingTarget = null },
            onSubmit = { stars, feedback ->
                if (isRider) viewModel.submitRiderRating(ride.id, stars, feedback)
                else viewModel.submitDriverRating(ride.id, stars, feedback)
                ratingTarget = null
            }
        )
    }
}

@Composable
private fun TripReceiptCard(
    ride: Ride,
    asRider: Boolean,
    onShare: () -> Unit,
    onRate: () -> Unit
) {
    val formatter = remember { SimpleDateFormat("dd MMM · HH:mm", Locale.UK) }
    val dateLabel = ride.createdAt?.toDate()?.let { formatter.format(it) } ?: "Just now"
    val givenRating = if (asRider) ride.riderRatingGiven else ride.driverRatingGiven
    val needsRating = ride.statusEnum == RideStatus.COMPLETED && givenRating == 0L

    Surface(
        shape = RoundedCornerShape(18.dp),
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
                RideStatusPill(ride.statusEnum)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    IconButton(onClick = onShare, modifier = Modifier.testTag("share_receipt_${ride.id}")) {
                        Icon(
                            Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.cd_share_receipt),
                            tint = ChampagneGold,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = ride.dropoffAddress,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "From: ${ride.pickupAddress}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (asRider && ride.driverName.isNotBlank()) {
                    Text(
                        text = "Driver: ${ride.driverName} · ${ride.vehiclePlate}",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChampagneGold
                    )
                } else if (!asRider) {
                    Text(
                        text = "Passenger: ${ride.riderName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChampagneGold
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "${ride.paymentMethodLabel} · ${ride.paymentStatusEnum.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (ride.paymentStatusEnum.name == "PAID") DutyEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Ref ${ride.paymentRef} · ${ride.distanceKm} km",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = FareCalculator.formatCurrency(ride.finalFare, ride.currency),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = ChampagneGold
                )
            }

            if (needsRating) {
                Spacer(modifier = Modifier.height(2.dp))
                Button(
                    onClick = onRate,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (asRider) "Rate Driver" else "Rate Passenger")
                }
            } else if (givenRating > 0L) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.Star, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(16.dp))
                    Text(
                        text = "You rated $givenRating/5 stars",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChampagneGold
                    )
                }
            }
        }
    }
}
