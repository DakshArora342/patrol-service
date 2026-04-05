// docker/mongo-init.js
// Seed data for local development and testing.
// Creates a realistic Faridabad Sadar station setup.

db = db.getSiblingDB("copmap");

// ── Officers ──────────────────────────────────────────────────────────────────
db.officers.insertMany([
  {
    _id: "sho-faridabad-001",
    badgeNumber: "HR/FAR/0001",
    name: "Inspector Rajesh Kumar",
    rank: "SHO",
    stationCode: "FAR-SADAR",
    defaultBeatId: null,
    phone: "9812300001",
    active: true,
    createdAt: new Date(),
    updatedAt: new Date()
  },
  {
    _id: "si-faridabad-001",
    badgeNumber: "HR/FAR/0042",
    name: "Sub-Inspector Priya Verma",
    rank: "SI",
    stationCode: "FAR-SADAR",
    defaultBeatId: "beat-market",
    phone: "9812300042",
    active: true,
    createdAt: new Date(),
    updatedAt: new Date()
  },
  {
    _id: "constable-faridabad-001",
    badgeNumber: "HR/FAR/1234",
    name: "Constable Ramesh Sharma",
    rank: "CONSTABLE",
    stationCode: "FAR-SADAR",
    defaultBeatId: "beat-market",
    phone: "9812301234",
    active: true,
    createdAt: new Date(),
    updatedAt: new Date()
  },
  {
    _id: "constable-faridabad-002",
    badgeNumber: "HR/FAR/1235",
    name: "Constable Sunita Devi",
    rank: "CONSTABLE",
    stationCode: "FAR-SADAR",
    defaultBeatId: "beat-highway",
    phone: "9812301235",
    active: true,
    createdAt: new Date(),
    updatedAt: new Date()
  }
]);

// ── Sample Patrol Plan ────────────────────────────────────────────────────────
db.patrols.insertOne({
  _id: "patrol-seed-001",
  stationCode: "FAR-SADAR",
  type: "FOOT_PATROL",
  status: "PLANNED",
  plannedByOfficerId: "si-faridabad-001",
  route: [
    {
      waypointId: "wp-001",
      label: "NIT Market Gate",
      latitude: 28.367,
      longitude: 77.322,
      sequenceOrder: 1,
      reachRadiusMeters: 50
    },
    {
      waypointId: "wp-002",
      label: "Old Faridabad Chowk",
      latitude: 28.371,
      longitude: 77.318,
      sequenceOrder: 2,
      reachRadiusMeters: 50
    },
    {
      waypointId: "wp-003",
      label: "Railway Station Approach",
      latitude: 28.374,
      longitude: 77.313,
      sequenceOrder: 3,
      reachRadiusMeters: 100
    }
  ],
  // Rough bounding polygon around NIT Faridabad market area
  boundary: {
    type: "Polygon",
    coordinates: [[
      [77.318, 28.364],
      [77.325, 28.364],
      [77.325, 28.375],
      [77.318, 28.375],
      [77.318, 28.364]  // close the ring
    ]]
  },
  scheduledStart: new Date(Date.now() + 3600000),   // 1 hour from now
  scheduledEnd: new Date(Date.now() + 21600000),    // 6 hours from now
  briefingNotes: "Increased vigilance due to weekend market crowd. Check all three waypoints every 2 hours.",
  auditTrail: [
    {
      actorId: "si-faridabad-001",
      action: "PATROL_CREATED",
      detail: "Patrol plan created for NIT Market beat",
      timestamp: new Date()
    }
  ],
  createdAt: new Date(),
  updatedAt: new Date()
});

print("✅ CopMap seed data loaded: 4 officers, 1 patrol plan");
