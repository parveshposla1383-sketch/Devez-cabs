package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class UserRole {
    RIDER, DRIVER;
    companion object {
        fun fromRaw(raw: String?): UserRole = entries.firstOrNull { it.name == raw } ?: RIDER
    }
}

enum class VehicleTier(
    val displayName: String,
    val subtitle: String,
    val seats: Int,
    val baseFare: Double,
    val perKmRate: Double,
    val etaOffsetMin: Int
) {
    CLASSIC("Devez Classic", "Comfortable everyday saloon", 4, 4.50, 1.80, 0),
    EXECUTIVE("Devez Executive", "Navy business-class sedan", 4, 7.50, 2.55, 2),
    MPV("Devez MPV", "Spacious 6-seat carrier", 6, 9.50, 3.10, 4);

    companion object {
        fun fromRaw(raw: String?): VehicleTier = entries.firstOrNull { it.name == raw } ?: EXECUTIVE
    }
}

enum class RideStatus(val label: String) {
    REQUESTED("Searching Cab"),
    MATCHED("Driver Matched"),
    EN_ROUTE_PICKUP("En Route"),
    ARRIVED("Driver Arrived"),
    IN_PROGRESS("In Transit"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled");

    val isTerminal: Boolean get() = this == COMPLETED || this == CANCELLED
    val isActive: Boolean get() = !isTerminal

    companion object {
        fun fromRaw(raw: String?): RideStatus = entries.firstOrNull { it.name == raw } ?: REQUESTED
    }
}

enum class PaymentMethodType(val label: String) {
    CARD("Card"),
    GPAY("Google Pay"),
    CASH("Cash"),
    CORPORATE("Corporate");

    companion object {
        fun fromRaw(raw: String?): PaymentMethodType = entries.firstOrNull { it.name == raw } ?: CASH
    }
}

enum class PaymentStatus(val label: String) {
    PENDING("Pending"),
    AUTHORIZED("Authorized"),
    PAID("Paid"),
    REFUNDED("Refunded");

    companion object {
        fun fromRaw(raw: String?): PaymentStatus = entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class DriverAvailability {
    AVAILABLE, BUSY, OFFLINE;
    companion object {
        fun fromRaw(raw: String?): DriverAvailability = entries.firstOrNull { it.name == raw } ?: OFFLINE
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Devez Guest",
    val email: String? = null,
    val phone: String? = null,
    val photoUrl: String? = null,
    val preferredRole: String = UserRole.RIDER.name,
    val riderRating: Double = 5.0,
    val riderRatingCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PaymentMethod(
    @DocumentId val id: String = "",
    val userId: String = "",
    val methodType: String = PaymentMethodType.CARD.name,
    val brand: String = "VISA",
    val last4: String = "",
    val expiryLabel: String = "",
    val holderName: String = "",
    val tokenRef: String = "",
    val defaultMethod: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val shortLabel: String
        get() = when (PaymentMethodType.fromRaw(methodType)) {
            PaymentMethodType.CARD -> "$brand •••• $last4"
            PaymentMethodType.GPAY -> "Google Pay"
            PaymentMethodType.CASH -> "Cash to Driver"
            PaymentMethodType.CORPORATE -> "Corporate Account"
        }
}

@Keep
@IgnoreExtraProperties
data class DriverProfile(
    @DocumentId val id: String = "",
    val driverId: String = "",
    val displayName: String = "",
    val vehicleModel: String = "Devez Executive Sedan",
    val vehiclePlate: String = "DV26 CAB",
    val vehicleTier: String = VehicleTier.EXECUTIVE.name,
    val seatCount: Long = 4L,
    val online: Boolean = false,
    val availability: String = DriverAvailability.OFFLINE.name,
    val latitude: Double = 51.5074,
    val longitude: Double = -0.1278,
    val heading: Double = 0.0,
    val rating: Double = 4.9,
    val tripCount: Long = 0L,
    val todayEarnings: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Ride(
    @DocumentId val id: String = "",
    val riderId: String = "",
    val riderName: String = "",
    val driverId: String = "",
    val driverName: String = "",
    val vehicleModel: String = "",
    val vehiclePlate: String = "",
    val vehicleTier: String = VehicleTier.EXECUTIVE.name,
    val pickupAddress: String = "",
    val pickupLat: Double = 51.5074,
    val pickupLng: Double = -0.1278,
    val dropoffAddress: String = "",
    val dropoffLat: Double = 51.5155,
    val dropoffLng: Double = -0.1419,
    val distanceKm: Double = 0.0,
    val etaMinutes: Long = 0L,
    val estimatedFare: Double = 0.0,
    val finalFare: Double = 0.0,
    val currency: String = "GBP",
    val status: String = RideStatus.REQUESTED.name,
    val paymentMethodLabel: String = "Cash to Driver",
    val paymentMethodType: String = PaymentMethodType.CASH.name,
    val paymentStatus: String = PaymentStatus.PENDING.name,
    val paymentRef: String = "",
    val driverLat: Double = 51.5074,
    val driverLng: Double = -0.1278,
    val riderRatingGiven: Long = 0L,
    val riderFeedback: String = "",
    val driverRatingGiven: Long = 0L,
    val driverFeedback: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val statusEnum: RideStatus get() = RideStatus.fromRaw(status)
    val tierEnum: VehicleTier get() = VehicleTier.fromRaw(vehicleTier)
    val paymentStatusEnum: PaymentStatus get() = PaymentStatus.fromRaw(paymentStatus)
    val paymentTypeEnum: PaymentMethodType get() = PaymentMethodType.fromRaw(paymentMethodType)
}

data class LocationPoint(
    val label: String,
    val address: String,
    val lat: Double,
    val lng: Double
)

object PresetLocations {
    val londonDefaults = listOf(
        LocationPoint("Central Station", "Central Station, Euston Rd", 51.5282, -0.1337),
        LocationPoint("Airport Terminal", "Heathrow Terminal 5 Arrivals", 51.4700, -0.4543),
        LocationPoint("Canary Wharf", "1 Canada Square, Canary Wharf", 51.5054, -0.0235),
        LocationPoint("Mayfair Hotel", "Park Lane, Mayfair", 51.5076, -0.1526),
        LocationPoint("Royal Hospital", "Whitechapel Rd, London", 51.5186, -0.0598),
        LocationPoint("Tech Park", "King's Cross Innovation Hub", 51.5352, -0.1246)
    )
}

object FareCalculator {
    fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
        val c = 2 * asin(minOf(1.0, sqrt(a)))
        return ((r * c) * 10.0).roundToInt() / 10.0
    }

    fun routeDistanceKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val straight = haversineKm(lat1, lng1, lat2, lng2)
        // Apply realistic urban road factor so street distance feels accurate.
        val road = max(1.2, straight * 1.28)
        return (road * 10.0).roundToInt() / 10.0
    }

    fun estimateEtaMinutes(distanceKm: Double, tier: VehicleTier = VehicleTier.CLASSIC): Long {
        val driveMinutes = (distanceKm / 28.0 * 60.0).roundToInt()
        return max(4, driveMinutes + 2 + tier.etaOffsetMin).toLong()
    }

    fun estimateFare(distanceKm: Double, tier: VehicleTier): Double {
        val raw = tier.baseFare + (distanceKm * tier.perKmRate)
        return (raw * 100.0).roundToInt() / 100.0
    }

    fun formatCurrency(amount: Double, currency: String = "GBP"): String {
        val symbol = when (currency) {
            "USD" -> "$"
            "INR" -> "₹"
            "EUR" -> "€"
            else -> "£"
        }
        return "$symbol${String.format(java.util.Locale.UK, "%.2f", amount)}"
    }

    /**
     * Scores online available drivers for automated nearest-driver matching.
     * Lower score = better match (distance in km minus tier bonus & rating bonus).
     */
    fun findBestDriver(
        drivers: List<DriverProfile>,
        pickupLat: Double,
        pickupLng: Double,
        requestedTier: VehicleTier,
        excludeDriverId: String? = null
    ): DriverProfile? {
        return drivers
            .filter {
                it.online &&
                    DriverAvailability.fromRaw(it.availability) == DriverAvailability.AVAILABLE &&
                    (excludeDriverId == null || it.driverId != excludeDriverId)
            }
            .minByOrNull { driver ->
                val distKm = haversineKm(pickupLat, pickupLng, driver.latitude, driver.longitude)
                val tierBonus = if (VehicleTier.fromRaw(driver.vehicleTier) == requestedTier) 1.5 else 0.0
                val ratingBonus = (driver.rating - 4.0).coerceIn(0.0, 1.0) * 0.8
                distKm - tierBonus - ratingBonus
            }
    }

    fun isValidLuhn(cardNumberDigits: String): Boolean {
        if (cardNumberDigits.length < 13 || cardNumberDigits.length > 19) return false
        var sum = 0
        var doubleIt = false
        for (i in cardNumberDigits.length - 1 downTo 0) {
            var d = cardNumberDigits[i] - '0'
            if (d !in 0..9) return false
            if (doubleIt) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
            doubleIt = !doubleIt
        }
        return sum % 10 == 0
    }

    fun detectCardBrand(digits: String): String = when {
        digits.startsWith("4") -> "VISA"
        digits.startsWith("5") || digits.startsWith("2") -> "Mastercard"
        digits.startsWith("34") || digits.startsWith("37") -> "Amex"
        else -> "Card"
    }
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
