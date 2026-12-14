# Implementation plan (one task = one commit)

- [x] Shared Python core: OpenCV pipeline + optional LiteRT classifier + tests
- [x] Edge node: Flask API, SQLite outbox, privacy filter, store-and-forward, Docker
- [x] Cloud service: Flask API, Firestore/GCS repository, auth, Docker, Cloud Build
- [x] Android project setup (Gradle catalog, manifest, permissions)
- [x] Domain layer: orientation math, statistics, offloading policy + unit tests
- [x] Data layer: Room, DataStore, Retrofit (edge/cloud/weather)
- [x] Sensors: GPS and MEMS flows (rotation vector, TRIAD fallback, complementary filter)
- [x] On-device processing: OpenCV, LiteRT MobileNet, ML Kit labeling + live detection
- [x] Firebase: Auth, Firestore feed, Storage upload
- [x] Analysis service (3 tiers + AUTO), repository (offline-first), WorkManager sync, notifications
- [x] UI: navigation, auth, camera, history, detail, benchmark, settings (MVVM)
- [x] Cloud Function (thumbnails) + Firebase security rules
- [x] Terraform: APIs, registry, IAM, Firestore, Cloud Run, MIG + autoscaler, LB, Function, rules
- [x] Evaluation scripts + documentation
- [x] Firebase configured: Auth (email/password + anonymous), Firestore and Storage in europe-west1
- [x] Firestore/Storage security rules deployed from firebase/*.rules
- [x] Direct Mobile → Firebase sync tested (edge offline fallback): documents in observations, images in Storage
- [ ] Build on a device, collect real measurements, fill docs/results
