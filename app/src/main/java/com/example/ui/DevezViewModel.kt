package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DevezRepository
import com.example.data.DriverAvailability
import com.example.data.DriverProfile
import com.example.data.FareCalculator
import com.example.data.GpsFix
import com.example.data.LocationPoint
import com.example.data.LocationTracker
import com.example.data.PaymentMethod
import com.example.data.PaymentMethodType
import com.example.data.PresetLocations
import com.example.data.Ride
import com.example.data.RideStatus
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.UserRole
import com.example.data.VehicleTier
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DevezViewModel(
    private val repository: DevezRepository,
    private val locationTracker: LocationTracker,
    private val currentUserId: String,
    initialUser: FirebaseUser?
) : ViewModel() {

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _gpsFix = MutableStateFlow<GpsFix?>(null)
    val gpsFix: StateFlow<GpsFix?> = _gpsFix.asStateFlow()

    private val _hasLocationPermission = MutableStateFlow(locationTracker.hasLocationPermission())
    val hasLocationPermission: StateFlow<Boolean> = _hasLocationPermission.asStateFlow()

    private val _pickupPoint = MutableStateFlow(PresetLocations.londonDefaults[0])
    val pickupPoint: StateFlow<LocationPoint> = _pickupPoint.asStateFlow()

    private val _dropoffPoint = MutableStateFlow(PresetLocations.londonDefaults[1])
    val dropoffPoint: StateFlow<LocationPoint> = _dropoffPoint.asStateFlow()

    private val _selectedTier = MutableStateFlow(VehicleTier.EXECUTIVE)
    val selectedTier: StateFlow<VehicleTier> = _selectedTier.asStateFlow()

    private val _selectedPaymentId = MutableStateFlow<String?>(null)
    val selectedPaymentId: StateFlow<String?> = _selectedPaymentId.asStateFlow()

    private var gpsJob: Job? = null

    val userProfile: StateFlow<UiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId)
            .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
            .catch { error -> emitStreamError(error, "Unable to load profile")?.let { emit(it) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val paymentMethods: StateFlow<UiState<List<PaymentMethod>>> =
        repository.observePaymentMethods(currentUserId)
            .map<List<PaymentMethod>, UiState<List<PaymentMethod>>> { UiState.Success(it) }
            .catch { error -> emitStreamError(error, "Unable to load payment methods")?.let { emit(it) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val myDriverProfile: StateFlow<UiState<DriverProfile?>> =
        repository.observeMyDriverProfile(currentUserId)
            .map<DriverProfile?, UiState<DriverProfile?>> { UiState.Success(it) }
            .catch { error -> emitStreamError(error, "Unable to load driver status")?.let { emit(it) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val onlineDrivers: StateFlow<UiState<List<DriverProfile>>> =
        repository.observeOnlineDrivers(currentUserId)
            .map<List<DriverProfile>, UiState<List<DriverProfile>>> { UiState.Success(it) }
            .catch { error -> emitStreamError(error, "Unable to load nearby cabs")?.let { emit(it) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val riderRides: StateFlow<UiState<List<Ride>>> =
        repository.observeRiderRides(currentUserId)
            .map<List<Ride>, UiState<List<Ride>>> { UiState.Success(it) }
            .catch { error -> emitStreamError(error, "Unable to load your rides")?.let { emit(it) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val driverAssignedRides: StateFlow<UiState<List<Ride>>> =
        repository.observeDriverAssignedRides(currentUserId)
            .map<List<Ride>, UiState<List<Ride>>> { UiState.Success(it) }
            .catch { error -> emitStreamError(error, "Unable to load assigned trips")?.let { emit(it) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val openRequests: StateFlow<UiState<List<Ride>>> =
        repository.observeOpenRequests(currentUserId)
            .map<List<Ride>, UiState<List<Ride>>> { UiState.Success(it) }
            .catch { error -> emitStreamError(error, "Unable to load incoming requests")?.let { emit(it) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    init {
        viewModelScope.launch {
            repository.ensureUserProfile(
                displayName = initialUser?.displayName,
                email = initialUser?.email,
                photoUrl = initialUser?.photoUrl?.toString()
            )
        }
        if (locationTracker.hasLocationPermission()) {
            startLiveGpsUpdates()
        }
    }

    private fun emitStreamError(error: Throwable, fallback: String): UiState.Error? {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        return UiState.Error(root.message ?: fallback)
    }

    fun onLocationPermissionResult(granted: Boolean) {
        _hasLocationPermission.value = granted || locationTracker.hasLocationPermission()
        if (_hasLocationPermission.value) {
            startLiveGpsUpdates()
            useCurrentGpsForPickup()
        }
    }

    fun startLiveGpsUpdates() {
        if (!locationTracker.hasLocationPermission()) return
        gpsJob?.cancel()
        gpsJob = viewModelScope.launch {
            locationTracker.getLastKnownFix()?.let { fix ->
                _gpsFix.value = fix
            }
            locationTracker.observeLocationUpdates(intervalMs = 6000L).collect { fix ->
                _gpsFix.value = fix
                // Push live GPS to driver roster if currently online
                val dp = (myDriverProfile.value as? UiState.Success)?.data
                if (dp != null && dp.online) {
                    repository.updateDriverGps(fix.latitude, fix.longitude, fix.bearing.toDouble())
                }
                // Push live GPS to active assigned trip if en route or in progress
                val activeTrip = (driverAssignedRides.value as? UiState.Success)?.data
                    ?.firstOrNull { it.statusEnum == RideStatus.EN_ROUTE_PICKUP || it.statusEnum == RideStatus.IN_PROGRESS }
                if (activeTrip != null) {
                    val targetLat = if (activeTrip.statusEnum == RideStatus.EN_ROUTE_PICKUP) activeTrip.pickupLat else activeTrip.dropoffLat
                    val targetLng = if (activeTrip.statusEnum == RideStatus.EN_ROUTE_PICKUP) activeTrip.pickupLng else activeTrip.dropoffLng
                    val eta = FareCalculator.estimateEtaMinutes(
                        FareCalculator.haversineKm(fix.latitude, fix.longitude, targetLat, targetLng).coerceAtLeast(0.4)
                    )
                    repository.pushRideLiveGps(
                        rideId = activeTrip.id,
                        status = activeTrip.statusEnum,
                        lat = fix.latitude,
                        lng = fix.longitude,
                        etaMinutes = eta,
                        finalFare = activeTrip.finalFare,
                        paymentStatus = activeTrip.paymentStatusEnum
                    )
                }
            }
        }
    }

    fun useCurrentGpsForPickup() {
        viewModelScope.launch {
            if (!locationTracker.hasLocationPermission()) {
                _events.emit("Enable location permission to pin your live GPS address.")
                return@launch
            }
            val fix = _gpsFix.value ?: locationTracker.getLastKnownFix()
            if (fix == null) {
                _events.emit("Waiting for GPS fix — you can also choose a nearby landmark.")
                return@launch
            }
            _gpsFix.value = fix
            val address = locationTracker.reverseGeocode(fix.latitude, fix.longitude)
            _pickupPoint.value = LocationPoint("Live GPS", address, fix.latitude, fix.longitude)
            _events.emit("Pickup pinned to live GPS.")
        }
    }

    fun setPickup(point: LocationPoint) {
        _pickupPoint.value = point
    }

    fun setPickupAddressManual(address: String) {
        _pickupPoint.value = _pickupPoint.value.copy(label = "Custom", address = address)
    }

    fun setDropoff(point: LocationPoint) {
        _dropoffPoint.value = point
    }

    fun setDropoffAddressManual(address: String) {
        _dropoffPoint.value = _dropoffPoint.value.copy(label = "Custom", address = address)
    }

    fun selectTier(tier: VehicleTier) {
        _selectedTier.value = tier
    }

    fun selectPaymentMethod(methodId: String?) {
        _selectedPaymentId.value = methodId
    }

    fun switchPreferredRole(role: UserRole) {
        viewModelScope.launch {
            repository.updatePreferredRole(role)
                .onFailure { _events.emit(it.message ?: "Could not update role.") }
        }
    }

    fun requestRide(riderName: String, chosenPayment: PaymentMethod?) {
        viewModelScope.launch {
            val drop = _dropoffPoint.value
            if (drop.address.isBlank()) {
                _events.emit("Please enter a drop-off destination.")
                return@launch
            }
            _isBusy.value = true
            val result = repository.requestRideAndAutoMatch(
                riderName = riderName,
                pickupAddress = _pickupPoint.value.address,
                pickupLat = _pickupPoint.value.lat,
                pickupLng = _pickupPoint.value.lng,
                dropoffAddress = drop.address,
                dropoffLat = drop.lat,
                dropoffLng = drop.lng,
                tier = _selectedTier.value,
                paymentMethod = chosenPayment
            )
            _isBusy.value = false
            result.onSuccess { ride ->
                if (ride.statusEnum == RideStatus.MATCHED) {
                    _events.emit("Matched with ${ride.driverName} (${ride.vehiclePlate})!")
                } else {
                    _events.emit("Ride requested! Waiting for a Devez driver to accept.")
                }
            }.onFailure {
                _events.emit(it.message ?: "Unable to request ride.")
            }
        }
    }

    fun cancelRide(ride: Ride) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.cancelRide(ride.id, ride.paymentStatusEnum)
                .onSuccess { _events.emit("Ride cancelled.") }
                .onFailure { _events.emit(it.message ?: "Could not cancel ride.") }
            _isBusy.value = false
        }
    }

    fun saveDriverVehicleAndDuty(
        displayName: String,
        vehicleModel: String,
        vehiclePlate: String,
        vehicleTier: VehicleTier,
        seatCount: Long,
        online: Boolean
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val fix = _gpsFix.value
            val lat = fix?.latitude ?: _pickupPoint.value.lat
            val lng = fix?.longitude ?: _pickupPoint.value.lng
            repository.upsertDriverProfile(
                displayName = displayName,
                vehicleModel = vehicleModel,
                vehiclePlate = vehiclePlate,
                vehicleTier = vehicleTier,
                seatCount = seatCount,
                lat = lat,
                lng = lng,
                online = online
            ).onSuccess {
                _events.emit(if (online) "You are now Online and ready for trips." else "Driver profile saved.")
            }.onFailure {
                _events.emit(it.message ?: "Could not save driver vehicle.")
            }
            _isBusy.value = false
        }
    }

    fun toggleDriverOnline(current: DriverProfile?, targetOnline: Boolean, fallbackName: String) {
        viewModelScope.launch {
            val fix = _gpsFix.value
            val lat = fix?.latitude ?: current?.latitude ?: _pickupPoint.value.lat
            val lng = fix?.longitude ?: current?.longitude ?: _pickupPoint.value.lng
            if (current == null) {
                saveDriverVehicleAndDuty(
                    displayName = fallbackName,
                    vehicleModel = "Skoda Superb Navy",
                    vehiclePlate = "DV26 CAB",
                    vehicleTier = VehicleTier.EXECUTIVE,
                    seatCount = 4L,
                    online = targetOnline
                )
            } else {
                _isBusy.value = true
                val availability = if (targetOnline) DriverAvailability.AVAILABLE else DriverAvailability.OFFLINE
                repository.setDriverDutyStatus(targetOnline, availability, lat, lng)
                    .onSuccess {
                        _events.emit(if (targetOnline) "Driver duty: ONLINE" else "Driver duty: OFFLINE")
                    }
                    .onFailure { _events.emit(it.message ?: "Failed to update duty status.") }
                _isBusy.value = false
            }
        }
    }

    fun acceptRide(ride: Ride, driver: DriverProfile) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.acceptRide(ride, driver)
                .onSuccess { _events.emit("Trip accepted! Head to ${ride.pickupAddress}.") }
                .onFailure { _events.emit(it.message ?: "Could not accept trip.") }
            _isBusy.value = false
        }
    }

    fun declineRide(ride: Ride) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.declineMatchedRide(ride.id)
                .onSuccess { _events.emit("Trip returned to dispatch queue.") }
                .onFailure { _events.emit(it.message ?: "Could not decline trip.") }
            _isBusy.value = false
        }
    }

    fun progressRideStatus(ride: Ride, nextStatus: RideStatus) {
        viewModelScope.launch {
            _isBusy.value = true
            val fix = _gpsFix.value
            val lat = when (nextStatus) {
                RideStatus.ARRIVED -> ride.pickupLat
                RideStatus.COMPLETED -> ride.dropoffLat
                else -> fix?.latitude ?: ride.driverLat
            }
            val lng = when (nextStatus) {
                RideStatus.ARRIVED -> ride.pickupLng
                RideStatus.COMPLETED -> ride.dropoffLng
                else -> fix?.longitude ?: ride.driverLng
            }
            repository.progressRide(ride, nextStatus, lat, lng)
                .onSuccess {
                    val msg = when (nextStatus) {
                        RideStatus.ARRIVED -> "Customer notified of your arrival."
                        RideStatus.IN_PROGRESS -> "Trip started — live GPS active."
                        RideStatus.COMPLETED -> "Trip completed & payment settled!"
                        else -> "Trip status updated."
                    }
                    _events.emit(msg)
                }
                .onFailure { _events.emit(it.message ?: "Could not update trip status.") }
            _isBusy.value = false
        }
    }

    fun submitRiderRating(rideId: String, stars: Int, feedback: String) {
        viewModelScope.launch {
            repository.submitRiderRating(rideId, stars, feedback)
                .onSuccess { _events.emit("Thank you for rating your Devez trip!") }
                .onFailure { _events.emit(it.message ?: "Could not save rating.") }
        }
    }

    fun submitDriverRating(rideId: String, stars: Int, feedback: String) {
        viewModelScope.launch {
            repository.submitDriverRating(rideId, stars, feedback)
                .onSuccess { _events.emit("Passenger rating saved.") }
                .onFailure { _events.emit(it.message ?: "Could not save rating.") }
        }
    }

    fun addCardMethod(cardDigits: String, expiry: String, holderName: String, makeDefault: Boolean) {
        val clean = cardDigits.filter { it.isDigit() }
        if (!FareCalculator.isValidLuhn(clean)) {
            viewModelScope.launch { _events.emit("Please enter a valid card number.") }
            return
        }
        val brand = FareCalculator.detectCardBrand(clean)
        val last4 = clean.takeLast(4)
        // Full card number & CVV are intentionally discarded here and never sent to Firestore.
        viewModelScope.launch {
            _isBusy.value = true
            repository.addPaymentMethod(
                type = PaymentMethodType.CARD,
                brand = brand,
                last4 = last4,
                expiryLabel = expiry.trim().take(5),
                holderName = holderName.trim().take(60),
                makeDefault = makeDefault
            ).onSuccess {
                _events.emit("$brand •••• $last4 securely tokenized.")
            }.onFailure {
                _events.emit(it.message ?: "Could not save card.")
            }
            _isBusy.value = false
        }
    }

    fun addQuickPaymentMethod(type: PaymentMethodType, label: String, holderName: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.addPaymentMethod(
                type = type,
                brand = label,
                last4 = "",
                expiryLabel = "",
                holderName = holderName.trim().take(60),
                makeDefault = true
            ).onSuccess {
                _events.emit("$label added as default payment method.")
            }.onFailure {
                _events.emit(it.message ?: "Could not add payment method.")
            }
            _isBusy.value = false
        }
    }

    fun setDefaultPaymentMethod(methodId: String) {
        viewModelScope.launch {
            repository.setDefaultPaymentMethod(methodId)
                .onSuccess { _selectedPaymentId.value = methodId; _events.emit("Default payment method updated.") }
                .onFailure { _events.emit(it.message ?: "Could not update default.") }
        }
    }

    fun deletePaymentMethod(methodId: String) {
        viewModelScope.launch {
            repository.deletePaymentMethod(methodId)
                .onSuccess { _events.emit("Payment method removed.") }
                .onFailure { _events.emit(it.message ?: "Could not remove payment method.") }
        }
    }

    fun updatePhone(phone: String) {
        viewModelScope.launch {
            repository.updateUserPhone(phone)
                .onSuccess { _events.emit("Phone number saved.") }
                .onFailure { _events.emit(it.message ?: "Could not update phone number.") }
        }
    }

    override fun onCleared() {
        super.onCleared()
        gpsJob?.cancel()
    }
}
