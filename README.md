# CopMap — Patrol & Nakabandi Microservice

A production-grade backend service for Indian law enforcement operations. Built
for the CopMap B2G SaaS platform screening task.

---

## Domain Understanding

### What is Patrolling?
Patrolling is the scheduled movement of police officers through a defined geographic
beat — a zone like a market, residential colony, or highway segment. The Station
House Officer (SHO) plans the patrol: defines the route (waypoints), assigns officers,
and sets the time window. The SI (Sub-Inspector) typically commands the field team.
Officers walk or drive the beat, check in at waypoints, and the monitoring dashboard
shows their live position. Non-compliance (officer not at expected waypoint) triggers
an alert to the SHO.

### What is Nakabandi?
Nakabandi is a vehicle checkpoint operation — officers set up at a fixed point (typically
a highway intersection or entry/exit of a town) and systematically check vehicles:
  - Verify documents (RC, licence, insurance)
  - Check for wanted persons/vehicles
  - Log suspicious vehicles
  
Nakabandi is almost always in areas with poor connectivity. Officers log checks offline
on their mobile devices and sync when coverage is available.

### What is Bandobast?
Bandobast is large-scale deployment for events (elections, rallies, festivals) or VIP
security. Multiple units are divided by sector. Each sector has a Team Leader and field
officers. This service handles assignment and live tracking; inter-unit communication is
a separate service.

### Who Does What?

| Role | Responsibility |
|------|---------------|
| **SP / DSP** | District-level oversight, views all station operations |
| **SHO** | Plans patrol/bandobast, assigns officers, monitors compliance, closes operations |
| **SI / Inspector** | Creates patrol plans, leads field teams |
| **Constable / HC / ASI** | Executes field duty, logs vehicle checks, sends location pings |

---

## Architecture

```
┌─────────────────────────────────────────────────────────────────────────┐
│                         API Gateway (auth layer)                        │
│                  Validates JWT, injects X-Officer-Id header             │
└─────────────────────────────┬───────────────────────────────────────────┘
                              │
                              ▼
┌─────────────────────────────────────────────────────────────────────────┐
│                      Patrol Service (this service)                      │
│                                                                         │
│   PatrolController ──► PatrolService ──► PatrolRepository               │
│   TelemetryController ──► TelemetryService ──► TelemetryRepository      │
│                              │                                          │
│                              ├──► GeofenceService ──► AlertService       │
│                              └──► Redis GEO + Presence                  │
│                                                                         │
│   AssignmentController ──► AssignmentService ──► AssignmentRepository   │
│                                   │                                     │
│                                   └──► Redissonlock (Redlock)            │
└──────────────────────┬────────────────────────┬────────────────────────┘
                       │                        │
              ┌────────▼────────┐     ┌─────────▼────────┐
              │    MongoDB      │     │      Redis        │
              │  (persistence)  │     │  (state + locks)  │
              └─────────────────┘     └───────────────────┘
```

### Why These Boundaries?
- **Patrol Service** owns the operation lifecycle — planning, assignment, monitoring, closure.
- **Auth** is upstream — we trust the gateway's X-Officer-Id header.
- **Notifications** are decoupled via Spring ApplicationEvents — geofence alerts don't block telemetry.
- **PDF generation** is fire-and-forget — a future async job consuming patrol closure events.

---

## Redis Key Schema

| Key Pattern | Type | TTL | Purpose |
|---|---|---|---|
| `idempotency:{key}` | String | 24h | Deduplicates retried requests from mobile clients |
| `geo:patrol:{patrolId}` | Geo (Sorted Set) | No TTL (deleted on close) | Officer positions for live dashboard |
| `presence:officer:{officerId}` | String | 90s | Online/offline status (expires if no ping) |
| `lock:assign:{officerId}` | String (Redlock) | 10s | Prevents concurrent assignment race conditions |

---

## MongoDB Schema Design Decisions

### Why Separate Collections (not embedded)?
- **Officers** are not embedded in patrols — an officer appears in many operations over years.
- **Assignments** are separate from Patrols — allows full history per officer, and concurrency
  control via compound unique index `(officerId, patrolId)`.
- **TelemetryEvents** are never embedded — high-volume writes would make patrol documents
  grow unbounded and invalidate the document cache.

### TTL Index on Telemetry
Telemetry events expire after 90 days via a MongoDB TTL index on `serverReceivedAt`.
This satisfies data minimisation requirements without a cron job.

### Database Schema (ERD)
```mermaid
erDiagram
    PATROL ||--o{ WAYPOINT : contains
    PATROL ||--o{ AUDIT_ENTRY : tracks
    PATROL ||--o{ ASSIGNMENT : has
    PATROL {
        String id PK
        String stationCode
        Enum type "PATROL, NAKABANDI, BANDOBAST"
        Enum status "PLANNED, ACTIVE, CLOSED"
        Polygon boundary "2dsphere index"
    }
    ASSIGNMENT {
        String id PK
        String patrolId FK
        String officerId FK
        Enum status "ASSIGNED, EN_ROUTE, ACTIVE"
    }
    TELEMETRY_EVENT {
        String id PK
        String officerId FK
        String patrolId FK
        Float latitude
        Float longitude
        Instant deviceTimestamp
        Boolean offlineSynced
    }
```
---

## Key Design Decisions & Trade-offs

### 1. Idempotency via Redis (not DB)
**Decision**: Store idempotency keys in Redis with 24h TTL.
**Why**: Fast reads on the hot path. DB-based idempotency would add a round trip to
every mutation.
**Trade-off**: If Redis restarts without persistence, in-flight idempotency keys are lost.
Mitigated with `--save 60 1` in Redis config.

### 2. Redlock for Assignment Concurrency
**Decision**: Use Redisson's Redlock for officer assignment.
**Why**: Two commanders could simultaneously assign the same officer. A DB unique index
alone doesn't prevent two concurrent reads from both seeing the officer as available.
**Trade-off**: Redlock adds ~5ms per assignment. Acceptable — assignment is not on the
telemetry hot path.
**Fallback**: The MongoDB compound unique index `(officerId, patrolId)` is a second safety net.

### 3. Last Write Wins for Offline Sync
**Decision**: For Redis GEO state, only the latest `deviceTimestamp` from an offline
batch is applied.
**Why**: Location data has no meaningful "merge" — the most recent position is always
the most correct one for the current-state view.
**Trade-off**: Intermediate positions are only in MongoDB, not in the live dashboard.
This is fine — the dashboard shows current location, not trajectory.

### 4. Alert Suppression for Stale Offline Events
**Decision**: Geofence alerts are NOT fired for offline-synced events.
**Why**: Alerts for events 45 minutes ago are irrelevant — commanders can't act on them,
and they erode trust in the alert system.
**What we do instead**: Flag breaches in the MongoDB record for the post-patrol audit report.

### 5. Spring ApplicationEvents for Alerts (not direct calls)
**Decision**: AlertService publishes Spring events; a separate listener handles dispatch.
**Why**: Notification latency (WhatsApp API, FCM) must not slow down telemetry ingestion.
**Production gap**: In-process events don't survive crashes. Production should use
a MongoDB outbox pattern + message queue (Kafka/SQS) for guaranteed delivery.

### 6. GPS Accuracy Buffer for Geofence Alerts
**Decision**: Downgrade geofence breaches to "low confidence" warnings if the officer's GPS accuracy is >100m.
**Why**: In dense urban areas (markets, near flyovers), GPS accuracy degrades significantly. Without this check, hardware drift causes officers just inside a building to trigger false strict-breach alerts constantly.

---

## What Was Implemented vs. Skipped

### Implemented
- Patrol lifecycle: create, start, close (PLANNED → ACTIVE → CLOSED)
- Officer assignment with Redlock distributed locking
- Live telemetry ingestion with Redis GEO + presence tracking
- Offline batch sync with LWW conflict resolution and deduplication
- Geofence breach detection (MongoDB 2dsphere point-in-polygon)
- GPS accuracy-aware alert gating
- Idempotency interceptor (Idempotency-Key header → Redis cache)
- Audit trail (append-only on every patrol state change)
- India bounding box coordinate validation
- Role-based access (rank-gated patrol creation)
- Global exception handler with structured error responses
- Unit tests for assignment concurrency and offline sync edge cases
- MongoDB TTL index for telemetry retention
- Multi-stage Docker build with layer caching
- Docker Compose with health checks and seed data
- Nakabandi vehicle check logging: Nakabandi vehicle check logging (POST /api/patrols/{id}/vehicle-checks logs checks directly to the operation's immutable audit trail).

### Skipped / Stubbed
- **Authentication**: Mocked via X-Officer-Id header. Production: JWT validation in API gateway.
- **WebSocket for live dashboard**: The geofence alert publishes a Spring event. A WebSocket
  handler would consume this and push to the SHO's browser. Infra exists; handler not wired.
- **PDF generation**: Patrol closure queues a job. The async report generator is a separate service.
- **WhatsApp/FCM notifications**: AlertService publishes events. A @EventListener with
  WhatsApp Business API client would consume them.
- **Bandobast sector management**: Assignment model has sectorId. The sector CRUD and
  sector-specific geofence polygons need a Sector document and endpoints.

---

## Running Locally

**Prerequisites**: Docker, Docker Compose

```bash
# Clone and start everything
git clone <your-repo>
cd copmap-patrol-service
docker compose up --build

# Service is ready when you see:
# patrol-service | Started PatrolServiceApplication in X.XXX seconds
```

**Health check:**
```bash
curl http://localhost:8080/actuator/health
```

**Import the Postman collection** (`CopMap-Patrol-API.postman_collection.json`) and
run through the numbered requests in order to test the full patrol lifecycle.

---

## API Reference

| Method | Path | Who | Description |
|--------|------|-----|-------------|
| `POST` | `/api/patrols` | SI+ | Create patrol plan |
| `GET` | `/api/patrols/{id}` | Any | Get patrol details |
| `GET` | `/api/patrols?stationCode=&status=` | Any | List patrols |
| `POST` | `/api/patrols/{id}/start` | SHO+ | Start patrol |
| `POST` | `/api/patrols/{id}/close` | SHO+ | Close patrol |
| `POST` | `/api/patrols/{id}/assignments` | SHO/SI | Assign officer |
| `POST` | `/api/patrols/{id}/assignments/{aid}/confirm` | Officer | Confirm duty |
| `POST` | `/api/telemetry` | Officer | Live location ping |
| `POST` | `/api/telemetry/sync` | Officer | Offline batch sync |

**Required headers on all mutating requests:**
- `Idempotency-Key: {uuid}` — unique per request attempt
- `X-Officer-Id: {officerId}` — injected by gateway from JWT
- `X-Officer-Role: {RANK}` — injected by gateway (for role gates)