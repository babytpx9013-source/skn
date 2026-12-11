const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");
const crypto = require("node:crypto");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_uid_1";
const OWNER_UID = "owner_uid_1";
const STAFF_UID = "staff_uid_2";
const PENDING_UID = "pending_uid_4";
const OUTSIDER_UID = "outsider_uid_3";

const OWNER_SALT = "b3duZXJfc2FsdF92MQ==";
const ADMIN_SALT = "YWRtaW5fc2FsdF92MQ==";
const OWNER_TEST_CODE = "test_owner_secret";
const ADMIN_TEST_CODE = "test_admin_secret";

function sha256Hex(input) {
  return crypto.createHash("sha256").update(input, "utf8").digest("hex");
}

const OWNER_CODE_HASH = sha256Hex(`${OWNER_SALT}:${OWNER_TEST_CODE}`);
const ADMIN_CODE_HASH = sha256Hex(`${ADMIN_SALT}:${ADMIN_TEST_CODE}`);

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

async function seedFactoryWithCodes({ staffActive = true, staffApproval = "APPROVED" } = {}) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const past = new Date(Date.now() - 5000);

    await db.collection("factory_meta").doc("config").set({
      factoryName: "SKN PLY & BOARDS",
      adminAuthUid: ADMIN_UID,
      memberUids: [ADMIN_UID, OWNER_UID, STAFF_UID],
      legacyOwnersPurged: true,
      allowSelfRegistration: true,
      maxLoginAttempts: 5,
      lockoutSeconds: 60,
      createdAt: past,
      updatedAt: past,
    });

    await db.collection("access_codes").doc("owner").set({
      codeId: "owner",
      codeHash: OWNER_CODE_HASH,
      salt: OWNER_SALT,
      updatedBy: "SYSTEM",
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("access_codes").doc("admin").set({
      codeId: "admin",
      codeHash: ADMIN_CODE_HASH,
      salt: ADMIN_SALT,
      updatedBy: "SYSTEM",
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("access_code_salts").doc("owner").set({
      codeId: "owner",
      salt: OWNER_SALT,
      configured: true,
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("access_code_salts").doc("admin").set({
      codeId: "admin",
      salt: ADMIN_SALT,
      configured: true,
      createdAt: past,
      updatedAt: past,
    });

    await db.collection("role_sessions").doc(ADMIN_UID).set({
      authUid: ADMIN_UID,
      grantedRole: "ADMIN",
      displayName: "System Admin",
      submittedHash: ADMIN_CODE_HASH,
      createdAt: past,
      updatedAt: past,
    });

    await db.collection("role_sessions").doc(OWNER_UID).set({
      authUid: OWNER_UID,
      grantedRole: "OWNER",
      displayName: "Owner 1",
      submittedHash: OWNER_CODE_HASH,
      createdAt: past,
      updatedAt: past,
    });

    await db.collection("role_sessions").doc(STAFF_UID).set({
      authUid: STAFF_UID,
      grantedRole: "EMPLOYEE",
      displayName: "Ramesh Staff",
      employeeId: "emp_staff",
      createdAt: past,
      updatedAt: past,
    });

    await db.collection("employees_public").doc("emp_staff").set({
      fullName: "Ramesh Staff",
      department: "PEELING",
      role: "STAFF",
      active: staffActive,
      approvalStatus: staffApproval,
      ownerAuthUid: STAFF_UID,
      memberUids: [ADMIN_UID, OWNER_UID, STAFF_UID],
      createdAt: past,
      updatedAt: past,
    });

    await db.collection("employees_private").doc("emp_staff").set({
      employeeId: "emp_staff",
      mobileNumber: "9876500001",
      ownerAuthUid: STAFF_UID,
      createdAt: past,
      updatedAt: past,
    });
  });
}

test("Unauthenticated users and client reads of access_codes are strictly blocked", async () => {
  await seedFactoryWithCodes();
  const unauth = testEnv.unauthenticatedContext().firestore();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();

  await assertFails(unauth.collection("work_jobs").get());
  await assertFails(unauth.collection("employees_private").doc("emp_staff").get());
  await assertFails(unauth.collection("access_codes").doc("owner").get());

  // Even Owner and Admin clients cannot read access_codes directly
  await assertFails(staffDb.collection("access_codes").doc("owner").get());
  await assertFails(ownerDb.collection("access_codes").doc("owner").get());
  await assertFails(adminDb.collection("access_codes").doc("admin").get());
});

test("Secret Access Code Verification: Valid Owner/Admin code hash grants role_sessions; wrong code fails", async () => {
  await seedFactoryWithCodes();
  const past = new Date(Date.now() - 2000);
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();

  // Wrong owner code rejected by backend rule
  await assertFails(
    outsiderDb.collection("role_sessions").doc(OUTSIDER_UID).set({
      authUid: OUTSIDER_UID,
      grantedRole: "OWNER",
      displayName: "Attacker",
      submittedHash: sha256Hex(`${OWNER_SALT}:9999`),
      createdAt: past,
      updatedAt: past,
    })
  );

  // Wrong admin code rejected by backend rule
  await assertFails(
    outsiderDb.collection("role_sessions").doc(OUTSIDER_UID).set({
      authUid: OUTSIDER_UID,
      grantedRole: "ADMIN",
      displayName: "Attacker",
      submittedHash: sha256Hex(`${ADMIN_SALT}:0000`),
      createdAt: past,
      updatedAt: past,
    })
  );

  // Valid owner code accepted
  await assertSucceeds(
    outsiderDb.collection("role_sessions").doc(OUTSIDER_UID).set({
      authUid: OUTSIDER_UID,
      grantedRole: "OWNER",
      displayName: "Owner 2",
      submittedHash: OWNER_CODE_HASH,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Valid admin code accepted
  await assertSucceeds(
    outsiderDb.collection("role_sessions").doc(OUTSIDER_UID).set({
      authUid: OUTSIDER_UID,
      grantedRole: "ADMIN",
      displayName: "Admin",
      submittedHash: ADMIN_CODE_HASH,
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Self-Registration Security: Staff/Manager allowed only as PENDING; cannot self-assign OWNER/ADMIN or APPROVED", async () => {
  await seedFactoryWithCodes();
  const past = new Date(Date.now() - 2000);
  const pendingDb = testEnv.authenticatedContext(PENDING_UID).firestore();

  // Valid pending Staff registration succeeds
  await assertSucceeds(
    pendingDb.collection("employees_public").doc("emp_pending_1").set({
      fullName: "Kiran Supervisor",
      department: "DRYER",
      role: "SUPERVISOR",
      active: false,
      approvalStatus: "PENDING",
      ownerAuthUid: PENDING_UID,
      memberUids: [ADMIN_UID, OWNER_UID, STAFF_UID, PENDING_UID],
      createdAt: past,
      updatedAt: past,
    })
  );

  // Attempting self-approval or active=true on create fails
  await assertFails(
    pendingDb.collection("employees_public").doc("emp_hack_active").set({
      fullName: "Evil User",
      department: "PRESS",
      role: "SUPERVISOR",
      active: true,
      approvalStatus: "APPROVED",
      ownerAuthUid: PENDING_UID,
      memberUids: [PENDING_UID],
      createdAt: past,
      updatedAt: past,
    })
  );

  // Attempting to register as OWNER or ADMIN fails
  await assertFails(
    pendingDb.collection("employees_public").doc("emp_hack_owner").set({
      fullName: "Evil Owner",
      department: "MANAGEMENT",
      role: "OWNER",
      active: false,
      approvalStatus: "PENDING",
      ownerAuthUid: PENDING_UID,
      memberUids: [PENDING_UID],
      createdAt: past,
      updatedAt: past,
    })
  );

  // Non-Owner/Non-Admin staff cannot approve pending registration or change roles
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  await assertFails(
    staffDb.collection("employees_public").doc("emp_pending_1").update({
      active: true,
      approvalStatus: "APPROVED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Owner CAN approve pending registration
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  await assertSucceeds(
    ownerDb.collection("employees_public").doc("emp_pending_1").update({
      active: true,
      approvalStatus: "APPROVED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Admin & Owner Separation: Owner can terminate/manage employees; only Admin can rotate access codes or delete work logs", async () => {
  await seedFactoryWithCodes();
  const past = new Date(Date.now() - 3000);
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();

  // Create a work job by Ramesh Staff first
  await assertSucceeds(
    staffDb.collection("work_jobs").doc("job_peel_1").set({
      department: "PEELING",
      workTitle: "Log peeling",
      supervisorName: "Mahesh",
      staffWorking: "Ramesh, Suresh",
      employeeId: "emp_staff",
      employeeName: "Ramesh Staff",
      status: "RUNNING",
      istDate: "2026-12-11",
      startTimeIst: "08:30 AM",
      startEpochMs: Date.now() - 60000,
      ownerAuthUid: STAFF_UID,
      memberUids: [ADMIN_UID, OWNER_UID, STAFF_UID],
      createdAt: past,
      updatedAt: past,
    })
  );

  // Owner terminates Ramesh Staff with reason and IST timestamp
  await assertSucceeds(
    ownerDb.collection("employees_public").doc("emp_staff").update({
      active: false,
      approvalStatus: "TERMINATED",
      terminationReason: "Repeated absence without notice",
      terminatedBy: "Owner 1",
      terminatedAtIst: "2026-12-11 03:15 PM",
      updatedAt: new Date(Date.now() - 1500),
    })
  );

  // Terminated employee is immediately blocked by Firestore Security Rules from creating/listing operational records
  await assertFails(
    staffDb.collection("work_jobs").where("memberUids", "array-contains", STAFF_UID).get()
  );
  await assertFails(
    staffDb.collection("department_updates").doc("upd_after_term").set({
      department: "PEELING",
      category: "WORK_UPDATE",
      title: "Unauthorized",
      description: "Should be blocked",
      employeeId: "emp_staff",
      employeeName: "Ramesh Staff",
      employeeRole: "Staff",
      istDate: "2026-12-11",
      istTime: "03:20 PM",
      cloudHosted: false,
      ownerAuthUid: STAFF_UID,
      memberUids: [ADMIN_UID, OWNER_UID, STAFF_UID],
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Historical work record remains preserved and readable by Owner
  await assertSucceeds(ownerDb.collection("work_jobs").doc("job_peel_1").get());

  // Owner cannot rotate access_codes (Admin only) or delete work_jobs (Admin only)
  const newSalt = "bmV3X3NhbHRfdjI=";
  const newHash = sha256Hex(`${newSalt}:new_code_123`);
  await assertFails(
    ownerDb.collection("access_codes").doc("owner").update({
      codeHash: newHash,
      salt: newSalt,
      updatedBy: "Owner 1",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(ownerDb.collection("work_jobs").doc("job_peel_1").delete());

  // Admin CAN rotate access_codes
  await assertSucceeds(
    adminDb.collection("access_codes").doc("owner").update({
      codeHash: newHash,
      salt: newSalt,
      updatedBy: "System Admin",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Audit Logs: Immutable (cannot be updated or deleted by anyone, including Admin)", async () => {
  await seedFactoryWithCodes();
  const past = new Date(Date.now() - 2000);
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();

  await assertSucceeds(
    ownerDb.collection("audit_logs").doc("log_1").set({
      actionType: "EMPLOYEE_TERMINATED",
      actorName: "Owner 1",
      actorRole: "OWNER",
      targetName: "Ramesh Staff",
      details: "Terminated with reason preserved",
      istDate: "2026-12-11",
      istTime: "03:15 PM",
      ownerAuthUid: OWNER_UID,
      memberUids: [ADMIN_UID, OWNER_UID],
      createdAt: past,
    })
  );

  await assertFails(
    adminDb.collection("audit_logs").doc("log_1").update({
      details: "Tampered audit log",
    })
  );
  await assertFails(adminDb.collection("audit_logs").doc("log_1").delete());
});

test("WorkJobs, Instructions, and Emergencies: Operational workflow and terminal locks", async () => {
  await seedFactoryWithCodes();
  const staffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const past = new Date(Date.now() - 3000);

  // WorkJob start & complete
  await assertSucceeds(
    staffDb.collection("work_jobs").doc("job_dryer_1").set({
      department: "DRYER",
      workTitle: "Core drying",
      supervisorName: "Suresh",
      staffWorking: "Ramesh",
      employeeId: "emp_staff",
      employeeName: "Ramesh Staff",
      status: "RUNNING",
      istDate: "2026-12-11",
      startTimeIst: "09:00 AM",
      startEpochMs: Date.now() - 60000,
      ownerAuthUid: STAFF_UID,
      memberUids: [ADMIN_UID, OWNER_UID, STAFF_UID],
      createdAt: past,
      updatedAt: past,
    })
  );

  // Outsider fails to list work_jobs
  await assertFails(
    outsiderDb.collection("work_jobs").where("memberUids", "array-contains", STAFF_UID).get()
  );

  await assertSucceeds(
    staffDb.collection("work_jobs").doc("job_dryer_1").update({
      status: "COMPLETED",
      endTimeIst: "10:30 AM",
      endEpochMs: Date.now(),
      durationMinutes: 90,
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Completed job locked against non-admin edit
  await assertFails(
    staffDb.collection("work_jobs").doc("job_dryer_1").update({
      workTitle: "Tampered",
      updatedAt: new Date(Date.now() - 1500),
    })
  );

  // Owner sends instruction
  await assertSucceeds(
    ownerDb.collection("instructions").doc("inst_1").set({
      department: "DRYER",
      senderId: "owner_1",
      senderName: "Owner 1",
      senderRole: "Owner",
      title: "Check dryer temperature",
      details: "Verify steam pressure.",
      priority: "URGENT",
      status: "PENDING",
      istDate: "2026-12-11",
      istTime: "09:15 AM",
      ownerAuthUid: OWNER_UID,
      memberUids: [ADMIN_UID, OWNER_UID, STAFF_UID],
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    staffDb.collection("instructions").doc("inst_1").update({
      status: "COMPLETED",
      acknowledgedBy: "Dryer Supervisor",
      acknowledgedAtIst: "2026-12-11 09:30 AM",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Emergency alert non-deletable by staff, owner, or admin
  await assertSucceeds(
    staffDb.collection("emergencies").doc("emg_fire_1").set({
      emergencyType: "FIRE",
      description: "Smoke near dryer",
      department: "DRYER",
      reporterId: "emp_staff",
      reporterName: "Ramesh Staff",
      reporterRole: "Staff",
      istDate: "2026-12-11",
      istTime: "02:35 PM",
      status: "ACTIVE",
      acknowledgedBy: [],
      emergencyInstructions: [],
      ownerAuthUid: STAFF_UID,
      memberUids: [ADMIN_UID, OWNER_UID, STAFF_UID],
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(staffDb.collection("emergencies").doc("emg_fire_1").delete());
  await assertFails(ownerDb.collection("emergencies").doc("emg_fire_1").delete());
  await assertFails(adminDb.collection("emergencies").doc("emg_fire_1").delete());
});

test("Production Reports (Section 17): Dept isolation, 6-month retention, immutability, Manager view-all & Owner search", async () => {
  await seedFactoryWithCodes();
  const DRYER_UID = "dryer_staff_uid";
  const MANAGER_UID = "manager_uid_1";
  const past = new Date(Date.now() - 4000);
  const nowMs = Date.now();
  const retention183Ms = nowMs + 183 * 86400000;

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("factory_meta").doc("config").update({
      memberUids: [ADMIN_UID, OWNER_UID, STAFF_UID, DRYER_UID, MANAGER_UID],
      reportRetentionDays: 183,
      autoArchiveEnabled: true,
    });
    await db.collection("role_sessions").doc(DRYER_UID).set({
      authUid: DRYER_UID,
      grantedRole: "EMPLOYEE",
      displayName: "Suresh Dryer",
      employeeId: "emp_dryer",
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("employees_public").doc("emp_dryer").set({
      fullName: "Suresh Dryer",
      department: "DRYER",
      role: "STAFF",
      active: true,
      approvalStatus: "APPROVED",
      ownerAuthUid: DRYER_UID,
      memberUids: [ADMIN_UID, OWNER_UID, STAFF_UID, DRYER_UID, MANAGER_UID],
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("role_sessions").doc(MANAGER_UID).set({
      authUid: MANAGER_UID,
      grantedRole: "EMPLOYEE",
      displayName: "Vikram Manager",
      employeeId: "emp_mgr",
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("employees_public").doc("emp_mgr").set({
      fullName: "Vikram Manager",
      department: "MANAGEMENT",
      role: "MANAGER",
      active: true,
      approvalStatus: "APPROVED",
      ownerAuthUid: MANAGER_UID,
      memberUids: [ADMIN_UID, OWNER_UID, STAFF_UID, DRYER_UID, MANAGER_UID],
      createdAt: past,
      updatedAt: past,
    });
  });

  const peelingStaffDb = testEnv.authenticatedContext(STAFF_UID).firestore();
  const dryerStaffDb = testEnv.authenticatedContext(DRYER_UID).firestore();
  const managerDb = testEnv.authenticatedContext(MANAGER_UID).firestore();
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();

  const members = [ADMIN_UID, OWNER_UID, STAFF_UID, DRYER_UID, MANAGER_UID];

  // 1. Peeling staff uploads Peeling production report -> SUCCEEDS
  await assertSucceeds(
    peelingStaffDb.collection("production_reports").doc("rep_peel_1").set({
      department: "PEELING",
      employeeId: "emp_staff",
      employeeName: "Ramesh Staff",
      employeeRole: "Staff",
      istDate: "2026-12-11",
      istTime: "09:10 AM",
      uploadedEpochMs: nowMs,
      retentionDays: 183,
      retentionUntilDateIst: "2027-06-12",
      retentionUntilEpochMs: retention183Ms,
      storagePath: "production_reports/PEELING/2026-12-11/rep_peel_1.jpg",
      fallbackPhotoId: "prp_peel_1",
      cloudStorageBacked: true,
      fileName: "peeling_shift_1.jpg",
      mimeType: "image/jpeg",
      sizeBytes: 120000,
      remarks: "Log peeling batch 1",
      archived: false,
      ownerAuthUid: STAFF_UID,
      memberUids: members,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    peelingStaffDb.collection("production_report_photos").doc("prp_peel_1").set({
      reportId: "rep_peel_1",
      department: "PEELING",
      employeeId: "emp_staff",
      employeeName: "Ramesh Staff",
      istDate: "2026-12-11",
      istTime: "09:10 AM",
      fileName: "peeling_shift_1.jpg",
      mimeType: "image/jpeg",
      sizeBytes: 120000,
      base64Data: "AAAA",
      ownerAuthUid: STAFF_UID,
      memberUids: members,
      createdAt: past,
    })
  );

  // 2. Peeling staff CANNOT upload report to Dryer department
  await assertFails(
    peelingStaffDb.collection("production_reports").doc("rep_cross_dept").set({
      department: "DRYER",
      employeeId: "emp_staff",
      employeeName: "Ramesh Staff",
      employeeRole: "Staff",
      istDate: "2026-12-11",
      istTime: "09:15 AM",
      uploadedEpochMs: nowMs,
      retentionDays: 183,
      retentionUntilDateIst: "2027-06-12",
      retentionUntilEpochMs: retention183Ms,
      storagePath: "production_reports/DRYER/2026-12-11/rep_cross_dept.jpg",
      cloudStorageBacked: true,
      fileName: "hack.jpg",
      mimeType: "image/jpeg",
      sizeBytes: 100000,
      remarks: "",
      archived: false,
      ownerAuthUid: STAFF_UID,
      memberUids: members,
      createdAt: past,
      updatedAt: past,
    })
  );

  // 3. Cannot create report with retention < 180 days (< 6 months)
  await assertFails(
    peelingStaffDb.collection("production_reports").doc("rep_short_ret").set({
      department: "PEELING",
      employeeId: "emp_staff",
      employeeName: "Ramesh Staff",
      employeeRole: "Staff",
      istDate: "2026-12-11",
      istTime: "09:15 AM",
      uploadedEpochMs: nowMs,
      retentionDays: 30,
      retentionUntilDateIst: "2027-01-10",
      retentionUntilEpochMs: nowMs + 30 * 86400000,
      storagePath: "production_reports/PEELING/2026-12-11/rep_short_ret.jpg",
      cloudStorageBacked: true,
      fileName: "short.jpg",
      mimeType: "image/jpeg",
      sizeBytes: 100000,
      remarks: "",
      archived: false,
      ownerAuthUid: STAFF_UID,
      memberUids: members,
      createdAt: past,
      updatedAt: past,
    })
  );

  // 4. Dryer staff uploads Dryer production report -> SUCCEEDS
  await assertSucceeds(
    dryerStaffDb.collection("production_reports").doc("rep_dryer_1").set({
      department: "DRYER",
      employeeId: "emp_dryer",
      employeeName: "Suresh Dryer",
      employeeRole: "Staff",
      istDate: "2026-12-11",
      istTime: "09:20 AM",
      uploadedEpochMs: nowMs,
      retentionDays: 183,
      retentionUntilDateIst: "2027-06-12",
      retentionUntilEpochMs: retention183Ms,
      storagePath: "production_reports/DRYER/2026-12-11/rep_dryer_1.jpg",
      cloudStorageBacked: true,
      fileName: "dryer_shift_1.jpg",
      mimeType: "image/jpeg",
      sizeBytes: 140000,
      remarks: "Dryer output sheet",
      archived: false,
      ownerAuthUid: DRYER_UID,
      memberUids: members,
      createdAt: past,
      updatedAt: past,
    })
  );

  // 5. Staff CANNOT read or query unauthorized department records
  await assertFails(peelingStaffDb.collection("production_reports").doc("rep_dryer_1").get());
  await assertFails(
    peelingStaffDb.collection("production_reports").where("department", "==", "DRYER").where("memberUids", "array-contains", STAFF_UID).get()
  );
  await assertSucceeds(
    peelingStaffDb.collection("production_reports").where("department", "==", "PEELING").where("memberUids", "array-contains", STAFF_UID).get()
  );

  // 6. Manager CAN view all departments
  await assertSucceeds(
    managerDb.collection("production_reports").where("memberUids", "array-contains", MANAGER_UID).get()
  );
  await assertSucceeds(managerDb.collection("production_reports").doc("rep_peel_1").get());
  await assertSucceeds(managerDb.collection("production_reports").doc("rep_dryer_1").get());

  // 7. Staff cannot modify remarks or delete submitted reports
  await assertFails(
    peelingStaffDb.collection("production_reports").doc("rep_peel_1").update({
      remarks: "Tampered remarks",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(peelingStaffDb.collection("production_reports").doc("rep_peel_1").delete());
  await assertFails(managerDb.collection("production_reports").doc("rep_peel_1").delete());

  // 8. Owner cannot delete unarchived live report; midnight archiving preserves record and unlocks Owner/Admin archive management
  await assertFails(ownerDb.collection("production_reports").doc("rep_peel_1").delete());
  await assertSucceeds(
    ownerDb.collection("production_reports").doc("rep_peel_1").update({
      archived: true,
      archivedAtIst: "2026-12-12 12:00 AM IST",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // 9. Owner searches archived reports by department + date
  await assertSucceeds(
    ownerDb.collection("production_reports").where("department", "==", "PEELING").where("istDate", "==", "2026-12-11").get()
  );
  await assertSucceeds(ownerDb.collection("production_reports").doc("rep_peel_1").get());
  await assertSucceeds(ownerDb.collection("production_reports").doc("rep_peel_1").delete());
});

