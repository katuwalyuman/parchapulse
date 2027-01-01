const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_patient";
const BOB_UID = "bob_other";
const PROVIDER_UID = "prov_user";
const ADMIN_UID = "admin_allowlisted";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function nowMinus(ms = 2000) {
  return new Date(Date.now() - ms);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules, host: emulatorHost, port: emulatorPort },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Client cannot grant role/admin privileges on profile create or update", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = nowMinus(5000);

  // Valid baseline profile succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Sharma",
      email: "alice@example.com",
      preferredLanguage: "en",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Injecting role / isAdmin fails
  await assertFails(
    aliceDb.collection("users").doc("evil_user").set({
      userId: "evil_user",
      displayName: "Evil",
      email: "evil@example.com",
      preferredLanguage: "en",
      role: "SUPER_ADMIN",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: nowMinus(1000),
    })
  );

  // Writing directly to /admins/{uid} fails
  await assertFails(
    aliceDb.collection("admins").doc(ALICE_UID).set({ active: true })
  );

  // Valid language toggle succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredLanguage: "ne",
      updatedAt: nowMinus(1000),
    })
  );

  // Cross-user profile read fails
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());
});

test("Cross-user medical privacy: prescriptions & medicationSchedules are strictly owner-only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = nowMinus(5000);

  await assertSucceeds(
    aliceDb.collection("prescriptions").doc("rx_1").set({
      patientUid: ALICE_UID,
      doctorName: "Dr. Example",
      prescriptionDate: "2026-12-30",
      localImageName: "rx_local_01.jpg",
      medicines: [
        {
          name: "Paracetamol",
          activeIngredient: "paracetamol",
          dosage: "500mg",
          frequency: "PRN",
          duration: "3 days",
          instructions: "After food",
          uncertainty: "LOW",
        },
      ],
      confirmedByUser: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Owner filtered query succeeds
  await assertSucceeds(
    aliceDb.collection("prescriptions").where("patientUid", "==", ALICE_UID).get()
  );

  // Unfiltered query rejected
  await assertFails(aliceDb.collection("prescriptions").get());

  // Cross-user read/update/delete/list rejected
  await assertFails(bobDb.collection("prescriptions").doc("rx_1").get());
  await assertFails(
    bobDb.collection("prescriptions").where("patientUid", "==", ALICE_UID).get()
  );
  await assertFails(
    bobDb.collection("prescriptions").doc("rx_1").update({
      doctorName: "Hijacked",
      updatedAt: nowMinus(1000),
    })
  );
  await assertFails(bobDb.collection("prescriptions").doc("rx_1").delete());

  // Unconfirmed prescription rejected
  await assertFails(
    aliceDb.collection("prescriptions").doc("rx_unconfirmed").set({
      patientUid: ALICE_UID,
      doctorName: "Dr. Example",
      prescriptionDate: "2026-12-30",
      medicines: [{ name: "Test" }],
      confirmedByUser: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("prescriptions").doc("rx_future").set({
      patientUid: ALICE_UID,
      doctorName: "Dr. Example",
      prescriptionDate: "2026-12-30",
      medicines: [{ name: "Test" }],
      confirmedByUser: true,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: ts,
    })
  );

  // Medication schedule ownership
  await assertSucceeds(
    aliceDb.collection("medicationSchedules").doc("sched_1").set({
      patientUid: ALICE_UID,
      prescriptionId: "rx_1",
      medicineName: "Paracetamol",
      activeIngredient: "paracetamol",
      dosage: "500mg",
      timeSlots: ["MORNING", "NIGHT"],
      instructions: "After food",
      activeStatus: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(bobDb.collection("medicationSchedules").doc("sched_1").get());
});

test("Hospitals: PENDING on create, owner cannot self-verify, only allowlisted admin approves", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("admins").doc(ADMIN_UID).set({ enabled: true });
  });

  const provDb = testEnv.authenticatedContext(PROVIDER_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = nowMinus(5000);

  // Cannot create directly as VERIFIED
  await assertFails(
    provDb.collection("hospitals").doc("hosp_cheat").set({
      ownerUid: PROVIDER_UID,
      name: "Cheat Hospital",
      licenseNumber: "LIC-999",
      city: "Kathmandu",
      address: "Main Rd",
      phone: "01-5550000",
      emergencyPhone: "01-5550001",
      departments: ["General"],
      hours: "24/7",
      description: "Desc",
      status: "VERIFIED",
      demoData: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Valid PENDING application succeeds
  await assertSucceeds(
    provDb.collection("hospitals").doc("hosp_1").set({
      ownerUid: PROVIDER_UID,
      name: "Community Test Hospital",
      licenseNumber: "LIC-101",
      city: "Kathmandu",
      address: "Ring Road",
      phone: "01-5551111",
      emergencyPhone: "01-5551112",
      departments: ["Emergency", "General"],
      hours: "24/7",
      description: "Partner application",
      status: "PENDING",
      demoData: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Public/other user cannot read PENDING hospital
  await assertFails(bobDb.collection("hospitals").doc("hosp_1").get());
  await assertFails(unauthDb.collection("hospitals").doc("hosp_1").get());

  // Owner cannot self-approve
  await assertFails(
    provDb.collection("hospitals").doc("hosp_1").update({
      status: "VERIFIED",
      updatedAt: nowMinus(1000),
    })
  );

  // Other user cannot edit provider's hospital
  await assertFails(
    bobDb.collection("hospitals").doc("hosp_1").update({
      name: "Tampered",
      updatedAt: nowMinus(1000),
    })
  );

  // Owner can edit allowed profile fields while keeping status PENDING
  await assertSucceeds(
    provDb.collection("hospitals").doc("hosp_1").update({
      hours: "06:00 - 22:00",
      updatedAt: nowMinus(1000),
    })
  );

  // Non-admin cannot approve
  await assertFails(
    bobDb.collection("hospitals").doc("hosp_1").update({
      status: "VERIFIED",
      reviewNote: "Fake approval",
      updatedAt: nowMinus(1000),
    })
  );

  // Allowlisted admin approves
  await assertSucceeds(
    adminDb.collection("hospitals").doc("hosp_1").update({
      status: "VERIFIED",
      reviewNote: "Verified license",
      updatedAt: nowMinus(1000),
    })
  );

  // Now public verified directory query succeeds
  await assertSucceeds(
    unauthDb.collection("hospitals").where("status", "==", "VERIFIED").get()
  );
  await assertSucceeds(bobDb.collection("hospitals").doc("hosp_1").get());
});

test("Ambulance provider & emergencyRequests: explicit acceptance, simulated flag, ownership", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("admins").doc(ADMIN_UID).set({ enabled: true });
  });

  const provDb = testEnv.authenticatedContext(PROVIDER_UID).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const ts = nowMinus(5000);

  await assertSucceeds(
    provDb.collection("ambulanceProviders").doc("ap_1").set({
      ownerUid: PROVIDER_UID,
      serviceName: "Test Ambulance Co",
      licenseNumber: "AMB-101",
      contactPhone: "9800000000",
      serviceArea: "Lalitpur",
      vehicleCount: 2,
      status: "PENDING",
      demoData: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Cannot self-verify provider
  await assertFails(
    provDb.collection("ambulanceProviders").doc("ap_1").update({
      status: "VERIFIED",
      updatedAt: nowMinus(1000),
    })
  );

  // Admin approves provider
  await assertSucceeds(
    adminDb.collection("ambulanceProviders").doc("ap_1").update({
      status: "VERIFIED",
      reviewNote: "Checked",
      updatedAt: nowMinus(1000),
    })
  );

  // Patient creates simulated request (must be REQUESTED & simulatedDispatch: true)
  await assertFails(
    aliceDb.collection("emergencyRequests").doc("req_real").set({
      patientUid: ALICE_UID,
      ambulanceId: "amb_1",
      providerOwnerUid: PROVIDER_UID,
      note: "Help",
      status: "ACCEPTED",
      simulatedDispatch: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("emergencyRequests").doc("req_1").set({
      patientUid: ALICE_UID,
      ambulanceId: "amb_1",
      providerOwnerUid: PROVIDER_UID,
      note: "Simulated test request",
      status: "REQUESTED",
      simulatedDispatch: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Stranger cannot view request
  await assertFails(bobDb.collection("emergencyRequests").doc("req_1").get());

  // Patient cannot mark request ACCEPTED
  await assertFails(
    aliceDb.collection("emergencyRequests").doc("req_1").update({
      status: "ACCEPTED",
      updatedAt: nowMinus(1000),
    })
  );

  // Provider explicitly accepts request
  await assertSucceeds(
    provDb.collection("emergencyRequests").doc("req_1").update({
      status: "ACCEPTED",
      updatedAt: nowMinus(1000),
    })
  );

  // Provider completes request -> terminal state locked
  await assertSucceeds(
    provDb.collection("emergencyRequests").doc("req_1").update({
      status: "COMPLETED",
      updatedAt: nowMinus(500),
    })
  );
  await assertFails(
    aliceDb.collection("emergencyRequests").doc("req_1").update({
      status: "CANCELLED",
      updatedAt: nowMinus(100),
    })
  );
});

// --- What the reviewer checked must stay what patients see ---

// Seeds the allowlisted admin and returns the clients the next tests use.
async function reviewClients() {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("admins").doc(ADMIN_UID).set({ enabled: true });
  });
  const as = (uid) => testEnv.authenticatedContext(uid).firestore();
  return { owner: as(PROVIDER_UID), admin: as(ADMIN_UID), patient: as(ALICE_UID), stranger: as(BOB_UID) };
}

function hospitalData() {
  const ts = nowMinus(5000);
  return {
    ownerUid: PROVIDER_UID,
    name: "Community Test Hospital",
    licenseNumber: "LIC-101",
    city: "Biratnagar",
    address: "Test Road",
    phone: "021-000000",
    emergencyPhone: "021-000001",
    departments: ["Emergency"],
    hours: "24/7",
    description: "",
    docReference: "",
    status: "PENDING",
    demoData: false,
    createdAt: ts,
    updatedAt: ts,
  };
}

function providerData() {
  const ts = nowMinus(5000);
  return {
    ownerUid: PROVIDER_UID,
    serviceName: "Test Driver",
    licenseNumber: "D-101",
    contactPhone: "9800000000",
    serviceArea: "Biratnagar",
    vehicleCount: 1,
    docReference: "",
    status: "PENDING",
    demoData: false,
    createdAt: ts,
    updatedAt: ts,
  };
}

function ambulanceData() {
  const ts = nowMinus(5000);
  return {
    providerId: "ap_1",
    ownerUid: PROVIDER_UID,
    vehicleReg: "KO 1 CHA 1",
    ambulanceType: "BASIC",
    driverName: "Test Driver",
    driverPhone: "9800000000",
    availability: "OFFLINE",
    providerVerified: false,
    demoData: false,
    createdAt: ts,
    updatedAt: ts,
  };
}

const change = (ref, fields) => ref.update({ ...fields, updatedAt: nowMinus(1000) });

// The same batch the app sends when a reviewer decides on a driver.
function reviewDriver(db, status) {
  const batch = db.batch();
  const updatedAt = nowMinus(1000);
  batch.update(db.collection("ambulanceProviders").doc("ap_1"), { status, reviewNote: "Checked", updatedAt });
  batch.update(db.collection("ambulances").doc("amb_1"), {
    providerVerified: status === "VERIFIED",
    availability: "OFFLINE",
    updatedAt,
  });
  return batch.commit();
}

const HOSPITAL_EDITS = {
  name: "Other Hospital",
  licenseNumber: "LIC-999",
  city: "Dharan",
  address: "Other Road",
  departments: ["Dental"],
  hours: "10:00 - 11:00",
  description: "Changed",
  latitude: 26.4,
  longitude: 87.2,
  docReference: "Other paper",
};

const PROVIDER_EDITS = {
  serviceName: "Other Service",
  licenseNumber: "D-999",
  serviceArea: "Dharan",
  vehicleCount: 9,
  docReference: "Other paper",
};

test("Hospital owner: details open while PENDING, phone numbers never, nothing after review", async () => {
  const { owner, admin } = await reviewClients();
  const mine = owner.collection("hospitals").doc("hosp_1");
  await assertSucceeds(mine.set(hospitalData()));

  for (const [field, value] of Object.entries(HOSPITAL_EDITS)) {
    await assertSucceeds(change(mine, { [field]: value }));
  }
  await assertFails(change(mine, { phone: "9899999999" }));
  await assertFails(change(mine, { emergencyPhone: "9899999999" }));

  for (const status of ["VERIFIED", "REJECTED", "SUSPENDED"]) {
    await assertSucceeds(change(admin.collection("hospitals").doc("hosp_1"), { status, reviewNote: "Checked" }));
    await testEnv.withSecurityRulesDisabled((ctx) =>
      ctx.firestore().collection("hospitals").doc("hosp_1").update({ ...hospitalData(), status })
    );
    for (const [field, value] of Object.entries({ ...HOSPITAL_EDITS, phone: "9899999999", emergencyPhone: "9899999999" })) {
      await assertFails(change(mine, { [field]: value }));
    }
    await assertFails(change(mine, { status: "PENDING" }));
  }
});

test("Ambulance provider: details open while PENDING, phone number never, nothing after review", async () => {
  const { owner, admin } = await reviewClients();
  const mine = owner.collection("ambulanceProviders").doc("ap_1");
  await assertSucceeds(mine.set(providerData()));

  for (const [field, value] of Object.entries(PROVIDER_EDITS)) {
    await assertSucceeds(change(mine, { [field]: value }));
  }
  await assertFails(change(mine, { contactPhone: "9899999999" }));

  for (const status of ["VERIFIED", "REJECTED", "SUSPENDED"]) {
    await assertSucceeds(change(admin.collection("ambulanceProviders").doc("ap_1"), { status, reviewNote: "Checked" }));
    await testEnv.withSecurityRulesDisabled((ctx) =>
      ctx.firestore().collection("ambulanceProviders").doc("ap_1").update({ ...providerData(), status })
    );
    for (const [field, value] of Object.entries({ ...PROVIDER_EDITS, contactPhone: "9899999999" })) {
      await assertFails(change(mine, { [field]: value }));
    }
    await assertFails(change(mine, { status: "PENDING" }));
  }
});

test("Ambulance sign-up: own provider only, same phone number, never verified by the driver", async () => {
  const { owner, stranger } = await reviewClients();
  const unit = owner.collection("ambulances").doc("amb_1");

  // No provider application yet
  await assertFails(unit.set(ambulanceData()));
  await assertSucceeds(owner.collection("ambulanceProviders").doc("ap_1").set(providerData()));

  await assertFails(unit.set({ ...ambulanceData(), driverPhone: "9899999999" }));
  await assertFails(unit.set({ ...ambulanceData(), providerVerified: true }));
  await assertFails(stranger.collection("ambulances").doc("amb_2").set({ ...ambulanceData(), ownerUid: BOB_UID }));
  await assertSucceeds(unit.set(ambulanceData()));
});

test("Ambulance driver: reports duty and position only, before and after approval", async () => {
  const { owner, admin, patient, stranger } = await reviewClients();
  const unit = owner.collection("ambulances").doc("amb_1");
  await assertSucceeds(owner.collection("ambulanceProviders").doc("ap_1").set(providerData()));
  await assertSucceeds(unit.set(ambulanceData()));

  const mayReportOnlyDutyAndPosition = async () => {
    for (const availability of ["BUSY", "OFFLINE", "AVAILABLE"]) {
      await assertSucceeds(change(unit, { availability }));
    }
    await assertSucceeds(change(unit, { latitude: 26.45, longitude: 87.27, lastLocationUpdatedAt: nowMinus(1000) }));
    // "Still here" sends the time alone
    await assertSucceeds(unit.update({ updatedAt: nowMinus(500) }));

    await assertFails(change(unit, { driverPhone: "9899999999" }));
    await assertFails(change(unit, { driverName: "Somebody Else" }));
    await assertFails(change(unit, { vehicleReg: "XX 9 XX 9" }));
    await assertFails(change(unit, { ambulanceType: "ADVANCED" }));
    await assertFails(change(unit, { providerId: "ap_2" }));
    await assertFails(change(stranger.collection("ambulances").doc("amb_1"), { availability: "OFFLINE" }));
  };

  await mayReportOnlyDutyAndPosition();
  await assertFails(change(unit, { providerVerified: true }));
  // Not approved yet, so patients do not see it
  await assertFails(patient.collection("ambulances").doc("amb_1").get());

  await assertFails(reviewDriver(owner, "VERIFIED"));
  await assertSucceeds(reviewDriver(admin, "VERIFIED"));
  await mayReportOnlyDutyAndPosition();
  await assertSucceeds(
    patient
      .collection("ambulances")
      .where("providerVerified", "==", true)
      .where("availability", "==", "AVAILABLE")
      .get()
  );

  await assertSucceeds(reviewDriver(admin, "REJECTED"));
  await assertFails(change(unit, { providerVerified: true }));
  await assertFails(patient.collection("ambulances").doc("amb_1").get());
});
