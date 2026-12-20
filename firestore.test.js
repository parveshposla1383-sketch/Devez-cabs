const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const RIDER_UID = "rider_alice";
const DRIVER_UID = "driver_bob";
const OTHER_UID = "other_eve";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

function makeRide(overrides = {}) {
  const ts = pastDate(10000);
  return {
    riderId: RIDER_UID,
    riderName: "Alice Johnson",
    driverId: "",
    driverName: "",
    vehicleModel: "",
    vehiclePlate: "",
    vehicleTier: "EXECUTIVE",
    pickupAddress: "Central Station, High St",
    pickupLat: 51.5074,
    pickupLng: -0.1278,
    dropoffAddress: "Heathrow Terminal 5",
    dropoffLat: 51.47,
    dropoffLng: -0.4543,
    distanceKm: 23.4,
    etaMinutes: 34,
    estimatedFare: 68.34,
    finalFare: 68.34,
    currency: "GBP",
    status: "REQUESTED",
    paymentMethodLabel: "VISA •••• 4242",
    paymentMethodType: "CARD",
    paymentStatus: "AUTHORIZED",
    paymentRef: "DVZ-TEST1234",
    driverLat: 51.5074,
    driverLng: -0.1278,
    riderRatingGiven: 0,
    riderFeedback: "",
    driverRatingGiven: 0,
    driverFeedback: "",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function makeDriver(uid = DRIVER_UID, overrides = {}) {
  const ts = pastDate(10000);
  return {
    driverId: uid,
    displayName: "Bob Smith",
    vehicleModel: "Skoda Superb Navy",
    vehiclePlate: "DV26 CAB",
    vehicleTier: "EXECUTIVE",
    seatCount: 4,
    online: true,
    availability: "AVAILABLE",
    latitude: 51.51,
    longitude: -0.13,
    heading: 90,
    rating: 4.9,
    tripCount: 120,
    todayEarnings: 145.5,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write any Devez Cabs collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("rides").where("status", "==", "REQUESTED").get());
  await assertFails(unauth.collection("drivers").where("online", "==", true).get());
  await assertFails(unauth.collection("users").doc(RIDER_UID).get());
  await assertFails(unauth.collection("rides").doc("ride_1").set(makeRide()));
});

test("User profile and tokenized payment methods stay strictly owner-only", async () => {
  const alice = testEnv.authenticatedContext(RIDER_UID).firestore();
  const eve = testEnv.authenticatedContext(OTHER_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    alice.collection("users").doc(RIDER_UID).set({
      userId: RIDER_UID,
      displayName: "Alice",
      email: "alice@example.com",
      preferredRole: "RIDER",
      riderRating: 5.0,
      riderRatingCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    alice.collection("users").doc(RIDER_UID).collection("paymentMethods").doc("pm_1").set({
      userId: RIDER_UID,
      methodType: "CARD",
      brand: "VISA",
      last4: "4242",
      expiryLabel: "12/28",
      holderName: "Alice Johnson",
      tokenRef: "tok_devez_4242",
      defaultMethod: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Another user cannot read Alice's profile or payment methods
  await assertFails(eve.collection("users").doc(RIDER_UID).get());
  await assertFails(eve.collection("users").doc(RIDER_UID).collection("paymentMethods").get());
  // Owner can list their own payment methods
  await assertSucceeds(alice.collection("users").doc(RIDER_UID).collection("paymentMethods").get());
  // Extra shadow field rejected
  await assertFails(
    alice.collection("users").doc(RIDER_UID).update({
      isAdmin: true,
      updatedAt: pastDate(1000),
    })
  );
});

test("Drivers roster supports online matching query while restricting writes to owner", async () => {
  const bob = testEnv.authenticatedContext(DRIVER_UID).firestore();
  const alice = testEnv.authenticatedContext(RIDER_UID).firestore();
  const eve = testEnv.authenticatedContext(OTHER_UID).firestore();

  await assertSucceeds(bob.collection("drivers").doc(DRIVER_UID).set(makeDriver()));
  // Rider can query online drivers for automated matching
  await assertSucceeds(alice.collection("drivers").where("online", "==", true).get());
  // Unfiltered drivers query denied
  await assertFails(alice.collection("drivers").get());
  // Other user cannot modify Bob's driver profile
  await assertFails(eve.collection("drivers").doc(DRIVER_UID).update({ online: false, updatedAt: pastDate(1000) }));
});

test("Full ride lifecycle: request, automated match, accept, GPS progress, complete, dual rating", async () => {
  const alice = testEnv.authenticatedContext(RIDER_UID).firestore();
  const bob = testEnv.authenticatedContext(DRIVER_UID).firestore();
  const eve = testEnv.authenticatedContext(OTHER_UID).firestore();
  const rideRef = alice.collection("rides").doc("ride_001");

  // 1. Rider requests ride
  await assertSucceeds(rideRef.set(makeRide()));

  // Extra @DocumentId 'id' field rejected on create
  await assertFails(alice.collection("rides").doc("ride_bad").set(makeRide({ id: "ride_bad" })));
  // Future timestamp rejected
  await assertFails(
    alice.collection("rides").doc("ride_future").set(makeRide({ createdAt: new Date(Date.now() + 60000) }))
  );

  // Query alignment checks
  await assertSucceeds(alice.collection("rides").where("riderId", "==", RIDER_UID).get());
  await assertSucceeds(bob.collection("rides").where("status", "==", "REQUESTED").get());
  await assertFails(eve.collection("rides").get());

  // 2. Automated match by rider
  await assertSucceeds(
    rideRef.update({
      driverId: DRIVER_UID,
      driverName: "Bob Smith",
      vehicleModel: "Skoda Superb Navy",
      vehiclePlate: "DV26 CAB",
      etaMinutes: 6,
      driverLat: 51.51,
      driverLng: -0.13,
      status: "MATCHED",
      updatedAt: pastDate(4000),
    })
  );

  // 3. Driver accepts & progresses ride + live GPS update
  const bobRideRef = bob.collection("rides").doc("ride_001");
  await assertSucceeds(
    bobRideRef.update({
      driverId: DRIVER_UID,
      driverName: "Bob Smith",
      vehicleModel: "Skoda Superb Navy",
      vehiclePlate: "DV26 CAB",
      etaMinutes: 5,
      driverLat: 51.509,
      driverLng: -0.129,
      status: "EN_ROUTE_PICKUP",
      updatedAt: pastDate(3000),
    })
  );

  // Unauthorized third party cannot hijack ride
  await assertFails(
    eve.collection("rides").doc("ride_001").update({
      status: "CANCELLED",
      paymentStatus: "REFUNDED",
      updatedAt: pastDate(2500),
    })
  );

  // Driver marks completed and paid
  await assertSucceeds(
    bobRideRef.update({
      status: "COMPLETED",
      driverLat: 51.47,
      driverLng: -0.4543,
      etaMinutes: 0,
      finalFare: 70.0,
      paymentStatus: "PAID",
      updatedAt: pastDate(2000),
    })
  );

  // Terminal state locks non-rating updates
  await assertFails(
    bobRideRef.update({
      finalFare: 999.0,
      status: "COMPLETED",
      driverLat: 51.47,
      driverLng: -0.4543,
      etaMinutes: 0,
      paymentStatus: "PAID",
      updatedAt: pastDate(1500),
    })
  );
  await assertFails(
    rideRef.update({
      status: "CANCELLED",
      paymentStatus: "REFUNDED",
      updatedAt: pastDate(1500),
    })
  );

  // 4. Rider rates driver & Driver rates rider
  await assertSucceeds(
    rideRef.update({
      riderRatingGiven: 5,
      riderFeedback: "Smooth and punctual!",
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    bobRideRef.update({
      driverRatingGiven: 5,
      driverFeedback: "Polite passenger",
      updatedAt: pastDate(900),
    })
  );

  // Invalid rating range denied
  await assertFails(
    rideRef.update({
      riderRatingGiven: 6,
      riderFeedback: "Invalid",
      updatedAt: pastDate(800),
    })
  );
});
