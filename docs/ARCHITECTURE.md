# EdgeLens architecture (developer perspective)

## 1. Three tiers

```mermaid
flowchart LR
  subgraph Mobile["Mobile tier: Android (Kotlin, Compose, MVVM)"]
    CAM[CameraX] --> AN[AnalysisService]
    SENS[GPS + MEMS] --> VM[ViewModels]
    AN --> ROOM[(Room)]
    ROOM --> WM[WorkManager SyncWorker]
  end
  subgraph Edge["Edge tier: your PC (Docker, Flask)"]
    EA[/analyze/]
    EO[/observations/ privacy + reduction/]
    SQL[(SQLite outbox)]
    EO --> SQL
  end
  subgraph Cloud["Cloud tier: Google Cloud (Terraform)"]
    LB{{HTTP Load Balancer}}
    MIG[VM group + autoscaler<br/>/analyze]
    RUN[Cloud Run<br/>/api/*]
    FS[(Firestore)]
    GCS[(Cloud Storage)]
    FN[Cloud Function<br/>thumbnails]
    LB --> MIG
    LB --> RUN
    RUN --> FS
    RUN --> GCS
    GCS -- object.finalized --> FN
    FN --> FS
  end
  AN -- REST multipart --> EA
  AN -- REST multipart --> LB
  WM -- REST --> EO
  SQL -- store-and-forward REST --> LB
  WM -. fallback: Firebase SDK .-> GCS
  WM -. fallback .-> FS
  VM -- Firestore listener --> FS
  OM[Open-Meteo REST] --> VM
```

* **Same code on edge and cloud** (`server/edgelens_core`): the edge-vs-cloud comparison is fair,
  the only differences are network path and hardware.
* **2-tier path** (Mobile ↔ Cloud): direct Firebase upload and `/api/observations`;
  **3-tier path** (Mobile ↔ Edge ↔ Cloud): `/observations` on the edge, which forwards to the LB.

## 2. Capture → analysis → sync sequence

```mermaid
sequenceDiagram
  participant U as User
  participant V as CameraScreen (View)
  participant VM as CameraViewModel
  participant A as AnalysisService
  participant R as ObservationRepository / Room
  participant W as SyncWorker
  participant E as Edge
  participant C as Cloud (LB)
  U->>V: tap shutter
  V->>V: ImageCapture.takePicture()
  V->>VM: process(file)
  VM->>A: resolveTier(AUTO) (OffloadingPolicy, deadline)
  A->>E: POST /analyze (or DEVICE / CLOUD)
  E-->>A: labels, metrics, server_ms
  VM->>R: save(photo, GPS, orientation, weather, analysis)
  VM->>W: enqueue (network constraint)
  VM-->>V: StateFlow update → navigate to detail + notification
  W->>E: POST /observations
  E->>E: blur faces, resize, cache
  E->>C: POST /api/observations (X-Edge-Key)
  C-->>E: id
  E-->>W: forwarded, cloud_id
  W->>R: SYNCED
```

## 3. Android layers (MVVM + recommended architecture)

| Layer | Package | Notes |
|---|---|---|
| View | `ui/screens`, `ui/components` | Stateless composables, observe `StateFlow` with `collectAsStateWithLifecycle`, send events as callbacks |
| ViewModel | `ui/ViewModels.kt` | Expose immutable `StateFlow`; sensors/GPS use `stateIn(WhileSubscribed)` so they stop when the screen is not visible (battery) |
| Domain (pure Kotlin) | `domain/` | Orientation math, statistics, offloading policy: no Android, fully unit tested |
| Data | `data/` | Repositories (single source of truth = Room), Retrofit, Firebase, DataStore, sensors |
| DI | `di/AppContainer.kt` | Manual dependency injection, one container per process |

Design choices worth discussing at the exam:

* **Offline-first**: the observation is written to Room *before* any network call; WorkManager uploads
  it later. This survives process death and connectivity loss (Android may kill the app at any time).
* **Callback → Flow**: sensors, GPS, Firebase listeners are wrapped with `callbackFlow` + `awaitClose`
  so they are automatically unregistered.
* **Main-safety**: inference and image decoding run on `Dispatchers.Default`, network on `Dispatchers.IO`.
* **Retrofit limitation**: service interfaces cannot inherit, hence `EdgeApi` and `CloudApi` both declare `/health` and `/analyze`.
* **Security**: Firebase ID tokens verified server-side; Firebase Security Rules for direct access;
  edge→cloud with a shared key because forwarded uploads can happen after the user token expired.
* **Privacy at the edge**: faces are blurred on the PC, so raw faces never reach the cloud.

## 4. Offloading model (from the slides)

`T_remote = D/BW + L + O/(R_peak·η)` and a tier is feasible iff `T ≤ T_deadline`.
`OffloadingPolicy.choose()` uses measured averages from the benchmark when available and the
analytical model otherwise, excluding unreachable tiers. AUTO mode uses it for every capture.

## 5. Cloud infrastructure (Terraform)

| File | Resources |
|---|---|
| `apis.tf` | required Google APIs |
| `registry.tf` | Artifact Registry (Docker) |
| `database.tf` | Firestore Native |
| `iam.tf` | 3 service accounts with least-privilege roles, GCS → Pub/Sub for Eventarc |
| `cloudrun.tf` | Cloud Run v2 service (0..5 instances), ingress only from the LB |
| `compute.tf` | COS instance template + regional MIG + CPU autoscaler + health check + firewall |
| `loadbalancer.tf` | global IP, backend services (MIG + serverless NEG), URL map, proxy, forwarding rule |
| `function.tf` | Cloud Function 2nd gen on `object.finalized` |
| `firebase.tf` | Firestore and Storage security rules |
