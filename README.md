# EdgeLens: Mobile · Edge · Cloud field observations

Exam project for **Mobile, Cloud and Edge Computing** (Sapienza). It is a **3-tier project**
(Mobile ↔ Edge ↔ Cloud) that also contains the 2-tier path (Mobile ↔ Cloud).

**What the app does.** Point the camera at something. CameraX shows the preview with ML Kit
bounding boxes, a compass and a bubble level driven by the MEMS sensors, and the GPS fix. Take a
photo and EdgeLens analyses it on the **device** (OpenCV + ML Kit + MobileNet/LiteRT), on the
**edge** (your PC: same pipeline in Docker) or in the **cloud** (Compute Engine VMs behind a Load
Balancer). In AUTO mode the deadline-based offloading policy from the course picks the tier.

The observation is stored offline-first in Room, together with position, orientation and weather
from the Open-Meteo REST API. WorkManager then uploads it through the edge, which blurs faces,
shrinks the image by about 95 % and forwards it to Cloud Run, Firestore and Cloud Storage. A
serverless function then creates a thumbnail. If the edge is down, the app falls back to Firebase
directly. The **Benchmark** screen measures latency, bandwidth and battery use on the three tiers.

```
android/          Kotlin + Jetpack Compose app (MVVM)
server/           Python: shared OpenCV/LiteRT core, edge node (Flask), cloud service (Flask), Dockerfiles, tests
functions/        Cloud Function (2nd gen) - thumbnails
firebase/         Firestore / Storage security rules
infra/terraform/  Whole Google Cloud tier as code
evaluation/       analyze.py (plots/tables from the app CSV), load_test.py
docs/             FORM_CHECKLIST.md, ARCHITECTURE.md, DEPLOY.md
SPEC.md TASKS.md AGENTS.md   spec-driven development files
```

## Course form coverage

Every item of the project form is implemented. See **[docs/FORM_CHECKLIST.md](docs/FORM_CHECKLIST.md)**
for the exact file of each one.

| Area | Items |
|---|---|
| Mobile features | GPS · MEMS sensors · 2D graphics · CameraX · Notifications · Coroutines/Flow · REST API · Other (WorkManager, FileProvider, Navigation, battery) |
| Processing | OpenCV · ML Kit · on-device NN (LiteRT MobileNet) · other libraries |
| Storage | Local DB (Room + files + SQLite on edge) · External cloud storage (Firebase Storage/GCS) · Other (DataStore) |
| Architecture & quality | MVVM · Unit tests (Kotlin + pytest) · Other (offline-first, repository pattern, spec-driven) |
| Cloud | Firebase · Authentication · VM/Container · Serverless · Autoscaling · Load Balancer · Database · Terraform · Other (Artifact Registry, Cloud Build, Eventarc, Security Rules) |
| Edge tier | Flask/Docker node: analysis, privacy filter, data reduction, store-and-forward |
| Evaluation | latency, compute vs network, bandwidth, energy, load test |

## Quick start

```bash
# server tests (edge + cloud + shared core)
cd server && pip install -r requirements-dev.txt && pytest
# edge + fake local cloud
docker compose --profile local-cloud up --build
```
Then open `android/` in Android Studio. Full guide (Firebase, Terraform, deployment):
**[docs/DEPLOY.md](docs/DEPLOY.md)**. Architecture for the oral exam:
**[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)**.
