package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class DevezRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to continue.")

    private fun handleStreamError(error: Throwable, op: OperationType, path: String, expectedUid: String?) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val ex = firestoreError ?: (error as? Exception)
        if (ex != null && (expectedUid == null || auth.currentUser?.uid == expectedUid)) {
            handleFirestoreError(ex, op, path)
        }
    }

    // ─── USER PROFILE ────────────────────────────────────────────────────────────────

    fun observeUserProfile(userId: String): Flow<UserProfile?> {
        val path = "users/$userId"
        return db.collection("users").document(userId)
            .snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else null
            }
            .catch { error ->
                handleStreamError(error, OperationType.GET, path, userId)
                throw error
            }
    }

    suspend fun ensureUserProfile(
        displayName: String?,
        email: String?,
        photoUrl: String?
    ): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            path = docRef.path
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val safeName = displayName?.takeIf { it.isNotBlank() }?.take(80) ?: "Devez Guest"
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to safeName,
                    "preferredRole" to UserRole.RIDER.name,
                    "riderRating" to 5.0,
                    "riderRatingCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                email?.takeIf { it.isNotBlank() }?.let { payload["email"] = it.take(160) }
                photoUrl?.takeIf { it.isNotBlank() }?.let { payload["photoUrl"] = it.take(500) }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePreferredRole(role: UserRole): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "preferredRole" to role.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserPhone(phone: String): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "phone" to phone.trim().take(32),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // ─── TOKENIZED PAYMENT METHODS ───────────────────────────────────────────────────

    fun observePaymentMethods(userId: String): Flow<List<PaymentMethod>> {
        val path = "users/$userId/paymentMethods"
        return db.collection("users").document(userId).collection("paymentMethods")
            .snapshots()
            .map { snap ->
                snap.toObjects(PaymentMethod::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedWith(compareByDescending<PaymentMethod> { it.defaultMethod }.thenByDescending { it.createdAt?.seconds ?: 0L })
            }
            .catch { error ->
                handleStreamError(error, OperationType.LIST, path, userId)
                throw error
            }
    }

    suspend fun addPaymentMethod(
        type: PaymentMethodType,
        brand: String,
        last4: String,
        expiryLabel: String,
        holderName: String,
        makeDefault: Boolean
    ): Result<String> {
        var path = "users/unknown/paymentMethods"
        return try {
            val uid = requireUserId()
            val col = db.collection("users").document(uid).collection("paymentMethods")
            val docRef = col.document()
            path = docRef.path

            if (makeDefault) {
                val existing = col.get().await()
                val batch = db.batch()
                for (doc in existing.documents) {
                    if (doc.getBoolean("defaultMethod") == true) {
                        batch.update(
                            doc.reference,
                            mapOf("defaultMethod" to false, "updatedAt" to FieldValue.serverTimestamp())
                        )
                    }
                }
                batch.commit().await()
            }

            val tokenRef = "tok_dvz_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val payload = mapOf(
                "userId" to uid,
                "methodType" to type.name,
                "brand" to brand.take(30).ifBlank { type.label },
                "last4" to last4.take(4),
                "expiryLabel" to expiryLabel.take(10),
                "holderName" to holderName.take(60),
                "tokenRef" to tokenRef,
                "defaultMethod" to makeDefault,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun setDefaultPaymentMethod(methodId: String): Result<Unit> {
        var path = "users/unknown/paymentMethods/$methodId"
        return try {
            val uid = requireUserId()
            val col = db.collection("users").document(uid).collection("paymentMethods")
            path = col.document(methodId).path
            val existing = col.get().await()
            val batch = db.batch()
            for (doc in existing.documents) {
                val shouldBeDefault = doc.id == methodId
                batch.update(
                    doc.reference,
                    mapOf("defaultMethod" to shouldBeDefault, "updatedAt" to FieldValue.serverTimestamp())
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePaymentMethod(methodId: String): Result<Unit> {
        var path = "users/unknown/paymentMethods/$methodId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("paymentMethods").document(methodId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // ─── DRIVER DISPATCH ROSTER ──────────────────────────────────────────────────────

    fun observeOnlineDrivers(userId: String): Flow<List<DriverProfile>> {
        val path = "drivers"
        return db.collection("drivers")
            .whereEqualTo("online", true)
            .snapshots()
            .map { snap ->
                snap.toObjects(DriverProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                handleStreamError(error, OperationType.LIST, path, userId)
                throw error
            }
    }

    fun observeMyDriverProfile(driverId: String): Flow<DriverProfile?> {
        val path = "drivers/$driverId"
        return db.collection("drivers").document(driverId)
            .snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(DriverProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else null
            }
            .catch { error ->
                handleStreamError(error, OperationType.GET, path, driverId)
                throw error
            }
    }

    suspend fun upsertDriverProfile(
        displayName: String,
        vehicleModel: String,
        vehiclePlate: String,
        vehicleTier: VehicleTier,
        seatCount: Long,
        lat: Double,
        lng: Double,
        online: Boolean
    ): Result<Unit> {
        var path = "drivers/unknown"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("drivers").document(uid)
            path = docRef.path
            val snap = docRef.get().await()
            val availability = if (online) DriverAvailability.AVAILABLE.name else DriverAvailability.OFFLINE.name
            if (!snap.exists()) {
                val payload = mapOf(
                    "driverId" to uid,
                    "displayName" to displayName.trim().take(80).ifBlank { "Devez Driver" },
                    "vehicleModel" to vehicleModel.trim().take(80).ifBlank { "Devez Executive Sedan" },
                    "vehiclePlate" to vehiclePlate.trim().uppercase().take(24).ifBlank { "DV26 CAB" },
                    "vehicleTier" to vehicleTier.name,
                    "seatCount" to seatCount.coerceIn(1L, 8L),
                    "online" to online,
                    "availability" to availability,
                    "latitude" to lat.coerceIn(-90.0, 90.0),
                    "longitude" to lng.coerceIn(-180.0, 180.0),
                    "heading" to 0.0,
                    "rating" to 4.9,
                    "tripCount" to 0L,
                    "todayEarnings" to 0.0,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "displayName" to displayName.trim().take(80).ifBlank { "Devez Driver" },
                        "vehicleModel" to vehicleModel.trim().take(80).ifBlank { "Devez Executive Sedan" },
                        "vehiclePlate" to vehiclePlate.trim().uppercase().take(24).ifBlank { "DV26 CAB" },
                        "vehicleTier" to vehicleTier.name,
                        "seatCount" to seatCount.coerceIn(1L, 8L),
                        "online" to online,
                        "availability" to availability,
                        "latitude" to lat.coerceIn(-90.0, 90.0),
                        "longitude" to lng.coerceIn(-180.0, 180.0),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun setDriverDutyStatus(
        online: Boolean,
        availability: DriverAvailability,
        lat: Double,
        lng: Double
    ): Result<Unit> {
        var path = "drivers/unknown"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("drivers").document(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "online" to online,
                    "availability" to availability.name,
                    "latitude" to lat.coerceIn(-90.0, 90.0),
                    "longitude" to lng.coerceIn(-180.0, 180.0),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateDriverGps(lat: Double, lng: Double, heading: Double = 0.0): Result<Unit> {
        var path = "drivers/unknown"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("drivers").document(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "latitude" to lat.coerceIn(-90.0, 90.0),
                    "longitude" to lng.coerceIn(-180.0, 180.0),
                    "heading" to heading.coerceIn(0.0, 360.0),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // ─── RIDES, AUTOMATED MATCHING, GPS TRACKING & RATINGS ──────────────────────────

    fun observeRiderRides(userId: String): Flow<List<Ride>> {
        val path = "rides"
        return db.collection("rides")
            .whereEqualTo("riderId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(Ride::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                handleStreamError(error, OperationType.LIST, path, userId)
                throw error
            }
    }

    fun observeDriverAssignedRides(driverId: String): Flow<List<Ride>> {
        val path = "rides"
        return db.collection("rides")
            .whereEqualTo("driverId", driverId)
            .snapshots()
            .map { snap ->
                snap.toObjects(Ride::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                handleStreamError(error, OperationType.LIST, path, driverId)
                throw error
            }
    }

    fun observeOpenRequests(driverId: String): Flow<List<Ride>> {
        val path = "rides"
        return db.collection("rides")
            .whereEqualTo("status", RideStatus.REQUESTED.name)
            .snapshots()
            .map { snap ->
                snap.toObjects(Ride::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                handleStreamError(error, OperationType.LIST, path, driverId)
                throw error
            }
    }

    suspend fun requestRideAndAutoMatch(
        riderName: String,
        pickupAddress: String,
        pickupLat: Double,
        pickupLng: Double,
        dropoffAddress: String,
        dropoffLat: Double,
        dropoffLng: Double,
        tier: VehicleTier,
        paymentMethod: PaymentMethod?
    ): Result<Ride> {
        var path = "rides"
        return try {
            val uid = requireUserId()
            val safePickup = pickupAddress.trim().take(200).ifBlank { "Current GPS Location" }
            val safeDropoff = dropoffAddress.trim().take(200)
            require(safeDropoff.isNotBlank()) { "Please enter a drop-off destination." }

            val distanceKm = FareCalculator.routeDistanceKm(pickupLat, pickupLng, dropoffLat, dropoffLng)
            val estFare = FareCalculator.estimateFare(distanceKm, tier)
            val estEta = FareCalculator.estimateEtaMinutes(distanceKm, tier)

            // Query real online drivers from Firestore for automated nearest-driver matching
            val onlineDrivers = try {
                db.collection("drivers")
                    .whereEqualTo("online", true)
                    .get()
                    .await()
                    .toObjects(DriverProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } catch (_: Exception) {
                emptyList()
            }

            // Exclude self so a single user testing Rider -> Driver tab can accept manually on Driver tab;
            // if another real driver is online, automatically match them right away!
            val matched = FareCalculator.findBestDriver(
                drivers = onlineDrivers,
                pickupLat = pickupLat,
                pickupLng = pickupLng,
                requestedTier = tier,
                excludeDriverId = uid
            )

            val payType = paymentMethod?.let { PaymentMethodType.fromRaw(it.methodType) } ?: PaymentMethodType.CASH
            val payLabel = paymentMethod?.shortLabel ?: "Cash to Driver"
            val payStatus = if (payType == PaymentMethodType.CASH) PaymentStatus.PENDING else PaymentStatus.AUTHORIZED
            val payRef = "DVZ-${UUID.randomUUID().toString().replace("-", "").take(8).uppercase()}"

            val docRef = db.collection("rides").document()
            path = docRef.path

            val initialStatus = if (matched != null) RideStatus.MATCHED else RideStatus.REQUESTED
            val driverLat = matched?.latitude ?: pickupLat
            val driverLng = matched?.longitude ?: pickupLng
            val pickupEta = matched?.let {
                val approachKm = FareCalculator.haversineKm(it.latitude, it.longitude, pickupLat, pickupLng)
                FareCalculator.estimateEtaMinutes(approachKm.coerceAtLeast(0.5))
            } ?: estEta

            val payload = mapOf(
                "riderId" to uid,
                "riderName" to riderName.trim().take(80).ifBlank { "Devez Guest" },
                "driverId" to (matched?.driverId ?: ""),
                "driverName" to (matched?.displayName ?: ""),
                "vehicleModel" to (matched?.vehicleModel ?: ""),
                "vehiclePlate" to (matched?.vehiclePlate ?: ""),
                "vehicleTier" to tier.name,
                "pickupAddress" to safePickup,
                "pickupLat" to pickupLat.coerceIn(-90.0, 90.0),
                "pickupLng" to pickupLng.coerceIn(-180.0, 180.0),
                "dropoffAddress" to safeDropoff,
                "dropoffLat" to dropoffLat.coerceIn(-90.0, 90.0),
                "dropoffLng" to dropoffLng.coerceIn(-180.0, 180.0),
                "distanceKm" to distanceKm.coerceIn(0.0, 500.0),
                "etaMinutes" to pickupEta.coerceIn(1L, 600L),
                "estimatedFare" to estFare.coerceIn(0.0, 10000.0),
                "finalFare" to estFare.coerceIn(0.0, 10000.0),
                "currency" to "GBP",
                "status" to initialStatus.name,
                "paymentMethodLabel" to payLabel.take(60),
                "paymentMethodType" to payType.name,
                "paymentStatus" to payStatus.name,
                "paymentRef" to payRef,
                "driverLat" to driverLat.coerceIn(-90.0, 90.0),
                "driverLng" to driverLng.coerceIn(-180.0, 180.0),
                "riderRatingGiven" to 0L,
                "riderFeedback" to "",
                "driverRatingGiven" to 0L,
                "driverFeedback" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            val createdRide = Ride(
                id = docRef.id,
                riderId = uid,
                riderName = riderName.ifBlank { "Devez Guest" },
                driverId = matched?.driverId ?: "",
                driverName = matched?.displayName ?: "",
                vehicleModel = matched?.vehicleModel ?: "",
                vehiclePlate = matched?.vehiclePlate ?: "",
                vehicleTier = tier.name,
                pickupAddress = safePickup,
                pickupLat = pickupLat,
                pickupLng = pickupLng,
                dropoffAddress = safeDropoff,
                dropoffLat = dropoffLat,
                dropoffLng = dropoffLng,
                distanceKm = distanceKm,
                etaMinutes = pickupEta,
                estimatedFare = estFare,
                finalFare = estFare,
                currency = "GBP",
                status = initialStatus.name,
                paymentMethodLabel = payLabel,
                paymentMethodType = payType.name,
                paymentStatus = payStatus.name,
                paymentRef = payRef,
                driverLat = driverLat,
                driverLng = driverLng
            )
            Result.success(createdRide)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun cancelRide(rideId: String, currentPaymentStatus: PaymentStatus): Result<Unit> {
        val path = "rides/$rideId"
        return try {
            requireUserId()
            val newPayStatus = if (currentPaymentStatus == PaymentStatus.AUTHORIZED || currentPaymentStatus == PaymentStatus.PAID) {
                PaymentStatus.REFUNDED.name
            } else {
                PaymentStatus.PENDING.name
            }
            db.collection("rides").document(rideId).update(
                mapOf(
                    "status" to RideStatus.CANCELLED.name,
                    "paymentStatus" to newPayStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun acceptRide(ride: Ride, driver: DriverProfile): Result<Unit> {
        val path = "rides/${ride.id}"
        return try {
            val uid = requireUserId()
            val approachKm = FareCalculator.haversineKm(driver.latitude, driver.longitude, ride.pickupLat, ride.pickupLng)
            val eta = FareCalculator.estimateEtaMinutes(approachKm.coerceAtLeast(0.5))
            db.collection("rides").document(ride.id).update(
                mapOf(
                    "driverId" to uid,
                    "driverName" to driver.displayName.take(80),
                    "vehicleModel" to driver.vehicleModel.take(80),
                    "vehiclePlate" to driver.vehiclePlate.take(24),
                    "etaMinutes" to eta.coerceIn(1L, 600L),
                    "driverLat" to driver.latitude.coerceIn(-90.0, 90.0),
                    "driverLng" to driver.longitude.coerceIn(-180.0, 180.0),
                    "status" to RideStatus.EN_ROUTE_PICKUP.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            // Mark driver busy
            db.collection("drivers").document(uid).update(
                mapOf(
                    "availability" to DriverAvailability.BUSY.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun declineMatchedRide(rideId: String): Result<Unit> {
        val path = "rides/$rideId"
        return try {
            requireUserId()
            db.collection("rides").document(rideId).update(
                mapOf(
                    "driverId" to "",
                    "driverName" to "",
                    "vehicleModel" to "",
                    "vehiclePlate" to "",
                    "status" to RideStatus.REQUESTED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun progressRide(
        ride: Ride,
        nextStatus: RideStatus,
        driverLat: Double,
        driverLng: Double
    ): Result<Unit> {
        val path = "rides/${ride.id}"
        return try {
            val uid = requireUserId()
            val eta = when (nextStatus) {
                RideStatus.EN_ROUTE_PICKUP -> {
                    val km = FareCalculator.haversineKm(driverLat, driverLng, ride.pickupLat, ride.pickupLng)
                    FareCalculator.estimateEtaMinutes(km.coerceAtLeast(0.4))
                }
                RideStatus.ARRIVED -> 0L
                RideStatus.IN_PROGRESS -> {
                    val km = FareCalculator.haversineKm(driverLat, driverLng, ride.dropoffLat, ride.dropoffLng)
                    FareCalculator.estimateEtaMinutes(km.coerceAtLeast(0.5))
                }
                RideStatus.COMPLETED -> 0L
                else -> ride.etaMinutes
            }
            val paymentStatus = if (nextStatus == RideStatus.COMPLETED) PaymentStatus.PAID.name else ride.paymentStatus
            val finalFare = ride.estimatedFare.coerceIn(0.0, 10000.0)

            db.collection("rides").document(ride.id).update(
                mapOf(
                    "status" to nextStatus.name,
                    "driverLat" to driverLat.coerceIn(-90.0, 90.0),
                    "driverLng" to driverLng.coerceIn(-180.0, 180.0),
                    "etaMinutes" to eta.coerceIn(0L, 600L),
                    "finalFare" to finalFare,
                    "paymentStatus" to paymentStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            if (nextStatus == RideStatus.COMPLETED) {
                val driverDoc = db.collection("drivers").document(uid)
                val snap = driverDoc.get().await()
                if (snap.exists()) {
                    val prevTrips = snap.getLong("tripCount") ?: 0L
                    val prevEarnings = snap.getDouble("todayEarnings") ?: 0.0
                    driverDoc.update(
                        mapOf(
                            "availability" to DriverAvailability.AVAILABLE.name,
                            "tripCount" to (prevTrips + 1L),
                            "todayEarnings" to (prevEarnings + finalFare),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun pushRideLiveGps(rideId: String, status: RideStatus, lat: Double, lng: Double, etaMinutes: Long, finalFare: Double, paymentStatus: PaymentStatus): Result<Unit> {
        val path = "rides/$rideId"
        return try {
            requireUserId()
            db.collection("rides").document(rideId).update(
                mapOf(
                    "status" to status.name,
                    "driverLat" to lat.coerceIn(-90.0, 90.0),
                    "driverLng" to lng.coerceIn(-180.0, 180.0),
                    "etaMinutes" to etaMinutes.coerceIn(0L, 600L),
                    "finalFare" to finalFare.coerceIn(0.0, 10000.0),
                    "paymentStatus" to paymentStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun submitRiderRating(rideId: String, stars: Int, feedback: String): Result<Unit> {
        val path = "rides/$rideId"
        return try {
            requireUserId()
            val clamped = stars.coerceIn(1, 5).toLong()
            db.collection("rides").document(rideId).update(
                mapOf(
                    "riderRatingGiven" to clamped,
                    "riderFeedback" to feedback.trim().take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun submitDriverRating(rideId: String, stars: Int, feedback: String): Result<Unit> {
        val path = "rides/$rideId"
        return try {
            requireUserId()
            val clamped = stars.coerceIn(1, 5).toLong()
            db.collection("rides").document(rideId).update(
                mapOf(
                    "driverRatingGiven" to clamped,
                    "driverFeedback" to feedback.trim().take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
